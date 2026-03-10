package com.psi.bitcoin.wallet

import com.psi.bitcoin.math.PsiMathEngine
import com.psi.bitcoin.network.BlockchainApi
import java.io.ByteArrayOutputStream
import java.math.BigInteger

/**
 * Builds and signs real Bitcoin transactions using Ψ-Mathematics SHA-256.
 * Implements P2PKH spending (standard legacy transactions).
 */
object TransactionBuilder {

    data class TxInput(
        val txid: String,
        val vout: Int,
        val value: Long,        // satoshis
        val scriptPubKey: ByteArray  // locking script of the UTXO being spent
    )

    data class TxOutput(
        val address: String,
        val value: Long         // satoshis
    )

    /**
     * Build, sign, and serialize a P2PKH transaction.
     * Returns the raw transaction hex ready for broadcast.
     */
    fun buildAndSign(
        inputs: List<TxInput>,
        outputs: List<TxOutput>,
        privateKeyBytes: ByteArray,
        publicKeyBytes: ByteArray,
        walletManager: WalletManager
    ): String {
        // Step 1: Create signing preimage for each input
        val signatures = inputs.mapIndexed { idx, input ->
            val preimage = buildSigningPreimage(inputs, outputs, idx, input.scriptPubKey)
            val txHash = PsiMathEngine.nativeDoubleSha256(preimage)
            walletManager.signTransaction(txHash, privateKeyBytes)
        }

        // Step 2: Build final signed transaction
        val raw = buildSignedTx(inputs, outputs, signatures, publicKeyBytes)
        return PsiMathEngine.bytesToHex(raw)
    }

    private fun buildSigningPreimage(
        inputs: List<TxInput>,
        outputs: List<TxOutput>,
        signIdx: Int,
        scriptCode: ByteArray
    ): ByteArray {
        val buf = ByteArrayOutputStream()
        // Version (4 bytes LE)
        buf.writeLE32(1)
        // Input count
        buf.writeVarInt(inputs.size.toLong())
        // Inputs
        inputs.forEachIndexed { i, inp ->
            buf.writeTxid(inp.txid)
            buf.writeLE32(inp.vout)
            if (i == signIdx) {
                buf.writeVarInt(scriptCode.size.toLong())
                buf.write(scriptCode)
            } else {
                buf.writeVarInt(0)
            }
            buf.writeLE32(0xFFFFFFFFL.toInt()) // sequence
        }
        // Output count
        buf.writeVarInt(outputs.size.toLong())
        // Outputs
        outputs.forEach { out ->
            buf.writeLE64(out.value)
            val scriptPubKey = addressToScriptPubKey(out.address)
            buf.writeVarInt(scriptPubKey.size.toLong())
            buf.write(scriptPubKey)
        }
        // Locktime (4 bytes LE)
        buf.writeLE32(0)
        // SIGHASH_ALL (4 bytes LE)
        buf.writeLE32(1)
        return buf.toByteArray()
    }

    private fun buildSignedTx(
        inputs: List<TxInput>,
        outputs: List<TxOutput>,
        signatures: List<ByteArray>,
        publicKeyBytes: ByteArray
    ): ByteArray {
        val buf = ByteArrayOutputStream()
        buf.writeLE32(1) // version
        buf.writeVarInt(inputs.size.toLong())
        inputs.forEachIndexed { i, inp ->
            buf.writeTxid(inp.txid)
            buf.writeLE32(inp.vout)
            // scriptSig = <sig> <pubkey>
            val sig = signatures[i] + byteArrayOf(0x01) // append SIGHASH_ALL
            val scriptSig = byteArrayOf(sig.size.toByte()) + sig +
                            byteArrayOf(publicKeyBytes.size.toByte()) + publicKeyBytes
            buf.writeVarInt(scriptSig.size.toLong())
            buf.write(scriptSig)
            buf.writeLE32(0xFFFFFFFFL.toInt()) // sequence
        }
        buf.writeVarInt(outputs.size.toLong())
        outputs.forEach { out ->
            buf.writeLE64(out.value)
            val spk = addressToScriptPubKey(out.address)
            buf.writeVarInt(spk.size.toLong())
            buf.write(spk)
        }
        buf.writeLE32(0) // locktime
        return buf.toByteArray()
    }

    // ── Address → scriptPubKey ─────────────────────────────────────────────

    private fun addressToScriptPubKey(address: String): ByteArray {
        // Decode Base58Check
        val decoded = base58Decode(address)
        if (decoded.size < 21) throw IllegalArgumentException("Invalid address")
        val version = decoded[0].toInt() and 0xFF
        val hash160 = decoded.slice(1..20).toByteArray()
        return when (version) {
            0x00 -> { // P2PKH mainnet
                byteArrayOf(0x76.toByte(), 0xa9.toByte(), 0x14.toByte()) +
                hash160 + byteArrayOf(0x88.toByte(), 0xac.toByte())
            }
            0x05 -> { // P2SH mainnet
                byteArrayOf(0xa9.toByte(), 0x14.toByte()) + hash160 + byteArrayOf(0x87.toByte())
            }
            else -> throw IllegalArgumentException("Unknown address version $version")
        }
    }

    fun scriptPubKeyForAddress(address: String): ByteArray = addressToScriptPubKey(address)

    private val BASE58 = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"

    private fun base58Decode(input: String): ByteArray {
        var num = BigInteger.ZERO
        val base = BigInteger.valueOf(58)
        for (ch in input) {
            val idx = BASE58.indexOf(ch)
            if (idx < 0) throw IllegalArgumentException("Invalid Base58 char: $ch")
            num = num.multiply(base).add(BigInteger.valueOf(idx.toLong()))
        }
        val leadingZeros = input.takeWhile { it == '1' }.length
        val bytes = num.toByteArray().let { arr -> if (arr[0] == 0.toByte()) arr.drop(1).toByteArray() else arr }
        return ByteArray(leadingZeros) + bytes
    }

    // ── Serialization helpers ─────────────────────────────────────────────

    private fun ByteArrayOutputStream.writeLE32(v: Int) {
        write(v and 0xFF); write((v shr 8) and 0xFF)
        write((v shr 16) and 0xFF); write((v shr 24) and 0xFF)
    }

    private fun ByteArrayOutputStream.writeLE64(v: Long) {
        for (i in 0..7) write(((v shr (8*i)) and 0xFF).toInt())
    }

    private fun ByteArrayOutputStream.writeVarInt(v: Long) {
        when {
            v < 0xFD -> write(v.toInt())
            v <= 0xFFFF -> { write(0xFD); write((v and 0xFF).toInt()); write(((v shr 8) and 0xFF).toInt()) }
            v <= 0xFFFFFFFFL -> { write(0xFE); writeLE32(v.toInt()) }
            else -> { write(0xFF); writeLE64(v) }
        }
    }

    private fun ByteArrayOutputStream.writeTxid(txid: String) {
        // txid is already in little-endian display format; reverse for wire
        val bytes = PsiMathEngine.hexToBytes(txid)
        write(bytes.reversedArray())
    }

    // ── Fee calculation ───────────────────────────────────────────────────

    fun estimateFee(inputCount: Int, outputCount: Int, feeRateSatPerVbyte: Long = 10): Long {
        // P2PKH tx: 10 base + 148/input + 34/output bytes
        val vbytes = 10 + 148 * inputCount + 34 * outputCount
        return vbytes * feeRateSatPerVbyte
    }

    /**
     * Full send flow: fetch UTXOs, build tx, sign, broadcast.
     * Returns txid or throws on failure.
     */
    suspend fun sendBitcoin(
        fromAddress: String,
        toAddress: String,
        amountSatoshi: Long,
        walletManager: WalletManager,
        onStatus: (String) -> Unit
    ): String {
        onStatus("Fetching UTXOs...")
        val utxos = BlockchainApi.getUtxos(fromAddress)
        if (utxos.isEmpty()) throw Exception("No UTXOs found for address")

        onStatus("Estimating fees...")
        val feeRate = BlockchainApi.getFeeRate()
        val fee = estimateFee(utxos.size, 2, feeRate) // 2 outputs: recipient + change

        val totalIn = utxos.sumOf { it.value }
        if (totalIn < amountSatoshi + fee)
            throw Exception("Insufficient funds: ${totalIn}sat available, need ${amountSatoshi + fee}sat")

        val changeAmount = totalIn - amountSatoshi - fee

        onStatus("Building transaction...")
        val privKey = walletManager.loadPrivateKey()
            ?: throw Exception("Private key unavailable")
        val pubKeyHex = walletManager.loadWallet()?.publicKeyHex
            ?: throw Exception("Public key unavailable")

        val inputs = utxos.map { utxo ->
            TxInput(
                txid = utxo.txid,
                vout = utxo.vout,
                value = utxo.value,
                scriptPubKey = scriptPubKeyForAddress(fromAddress)
            )
        }

        val outputs = mutableListOf(TxOutput(toAddress, amountSatoshi))
        if (changeAmount > 546) outputs.add(TxOutput(fromAddress, changeAmount)) // dust threshold

        onStatus("Signing with Ψ-Mathematics...")
        val rawTxHex = buildAndSign(
            inputs, outputs, privKey,
            PsiMathEngine.hexToBytes(pubKeyHex), walletManager
        )

        onStatus("Broadcasting to Bitcoin network...")
        val txid = BlockchainApi.broadcastTransaction(rawTxHex)
            ?: throw Exception("Broadcast failed")

        return txid
    }
}
