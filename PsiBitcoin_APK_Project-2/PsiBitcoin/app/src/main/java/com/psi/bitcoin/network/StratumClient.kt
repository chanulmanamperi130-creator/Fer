package com.psi.bitcoin.network

import android.util.Log
import com.psi.bitcoin.math.PsiMathEngine
import org.json.JSONArray
import org.json.JSONObject
import java.io.*
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * ╔══════════════════════════════════════════════════════════════════════╗
 * ║  STRATUM PROTOCOL CLIENT — Real Bitcoin Mining Pool Connection       ║
 * ║                                                                      ║
 * ║  Implements Stratum v1 protocol for real Bitcoin pool mining.       ║
 * ║  Compatible with: public-pool.io, slushpool, f2pool, antpool        ║
 * ║                                                                      ║
 * ║  Flow:                                                               ║
 * ║  1. mining.subscribe  → extraNonce1, extraNonce2Size               ║
 * ║  2. mining.authorize  → login with wallet address as username       ║
 * ║  3. mining.notify     → receive new work (job)                      ║
 * ║  4. mining.submit     → submit winning nonce                        ║
 * ╚══════════════════════════════════════════════════════════════════════╝
 */
class StratumClient(
    private val onJobReceived: (MiningJob) -> Unit,
    private val onShareAccepted: () -> Unit,
    private val onShareRejected: (String) -> Unit,
    private val onConnectionChanged: (Boolean, String) -> Unit,
    private val onHashrateUpdate: (Double) -> Unit
) {
    companion object {
        private const val TAG = "StratumClient"
        private const val TIMEOUT_MS = 30_000

        // Public mining pools (free to use, no registration needed for some)
        val PUBLIC_POOLS = listOf(
            PoolInfo("public-pool.io", "public-pool.io", 21496, "Solo mining pool"),
            PoolInfo("ckpool solo", "solo.ckpool.org", 3333, "Solo CKPool"),
            PoolInfo("ocean.xyz", "mine.ocean.xyz", 3334, "Ocean Mining"),
        )
    }

    data class PoolInfo(val name: String, val host: String, val port: Int, val description: String)

    data class MiningJob(
        val jobId: String,
        val prevHash: String,
        val coinbase1: String,
        val coinbase2: String,
        val merkleBranches: List<String>,
        val version: String,
        val nBits: String,
        val nTime: String,
        val cleanJobs: Boolean,
        val extraNonce1: String,
        val extraNonce2Size: Int,
        val target: ByteArray   // 32-byte difficulty target
    )

    private var socket: Socket? = null
    private var writer: PrintWriter? = null
    private var reader: BufferedReader? = null
    private val running = AtomicBoolean(false)
    private var msgId = AtomicLong(1)
    private var extraNonce1 = ""
    private var extraNonce2Size = 4
    private var difficulty = 1.0
    private var workerAddress = ""

    fun connect(pool: PoolInfo, walletAddress: String) {
        workerAddress = walletAddress
        Thread {
            try {
                Log.i(TAG, "Connecting to ${pool.host}:${pool.port}")
                onConnectionChanged(false, "Connecting to ${pool.name}...")

                socket = Socket(pool.host, pool.port).apply { soTimeout = TIMEOUT_MS }
                writer = PrintWriter(BufferedWriter(OutputStreamWriter(socket!!.outputStream)), true)
                reader = BufferedReader(InputStreamReader(socket!!.inputStream))
                running.set(true)

                onConnectionChanged(true, "Connected to ${pool.name}")
                Log.i(TAG, "Connected!")

                // Step 1: Subscribe
                subscribe()
                // Step 2: Authorize
                authorize(walletAddress)
                // Step 3: Read loop
                readLoop()

            } catch (e: Exception) {
                Log.e(TAG, "Connection error: ${e.message}")
                onConnectionChanged(false, "Disconnected: ${e.message?.take(60)}")
                running.set(false)
            }
        }.apply { isDaemon = true; name = "StratumClient" }.start()
    }

    fun disconnect() {
        running.set(false)
        try { socket?.close() } catch (_: Exception) {}
        writer = null; reader = null; socket = null
    }

    private fun subscribe() {
        send(JSONObject().apply {
            put("id", msgId.getAndIncrement())
            put("method", "mining.subscribe")
            put("params", JSONArray().apply { put("PsiBitcoin/1.0.0") })
        })
    }

    private fun authorize(address: String) {
        send(JSONObject().apply {
            put("id", msgId.getAndIncrement())
            put("method", "mining.authorize")
            put("params", JSONArray().apply {
                put(address)     // username = wallet address
                put("x")         // password
            })
        })
    }

    fun submitShare(jobId: String, extraNonce2: String, nTime: String, nonce: String) {
        send(JSONObject().apply {
            put("id", msgId.getAndIncrement())
            put("method", "mining.submit")
            put("params", JSONArray().apply {
                put(workerAddress)
                put(jobId)
                put(extraNonce2)
                put(nTime)
                put(nonce)
            })
        })
        Log.i(TAG, "Submitted share: job=$jobId nonce=$nonce")
    }

    private fun send(json: JSONObject) {
        try {
            val line = json.toString()
            Log.d(TAG, "SEND: $line")
            writer?.println(line)
        } catch (e: Exception) {
            Log.e(TAG, "Send error: ${e.message}")
        }
    }

    private fun readLoop() {
        while (running.get()) {
            try {
                val line = reader?.readLine() ?: break
                if (line.isBlank()) continue
                Log.d(TAG, "RECV: ${line.take(200)}")
                handleMessage(JSONObject(line))
            } catch (e: SocketTimeoutException) {
                // Send keepalive
                send(JSONObject().apply {
                    put("id", msgId.getAndIncrement())
                    put("method", "mining.ping")
                    put("params", JSONArray())
                })
            } catch (e: Exception) {
                if (running.get()) Log.e(TAG, "Read error: ${e.message}")
                break
            }
        }
        running.set(false)
        onConnectionChanged(false, "Disconnected")
    }

    private fun handleMessage(msg: JSONObject) {
        // Method-based messages (notifications from server)
        if (msg.has("method")) {
            when (msg.getString("method")) {
                "mining.notify" -> handleNotify(msg.getJSONArray("params"))
                "mining.set_difficulty" -> {
                    difficulty = msg.getJSONArray("params").getDouble(0)
                    Log.i(TAG, "Difficulty set to $difficulty")
                }
                "mining.set_extranonce" -> {
                    val params = msg.getJSONArray("params")
                    extraNonce1 = params.getString(0)
                    extraNonce2Size = params.getInt(1)
                }
            }
            return
        }

        // Response messages (replies to our requests)
        val id = if (msg.has("id") && !msg.isNull("id")) msg.getLong("id") else -1L

        if (msg.has("result") && !msg.isNull("result")) {
            val result = msg.get("result")
            when {
                result is JSONArray && result.length() >= 2 -> {
                    // Subscribe response: [[notifications], extraNonce1, extraNonce2Size]
                    try {
                        extraNonce1 = result.getString(1)
                        extraNonce2Size = result.getInt(2)
                        Log.i(TAG, "Subscribed: extraNonce1=$extraNonce1 en2size=$extraNonce2Size")
                    } catch (_: Exception) {}
                }
                result is Boolean -> {
                    if (result) Log.i(TAG, "Request $id accepted")
                    else Log.w(TAG, "Request $id rejected")
                }
            }
        }

        if (msg.has("error") && !msg.isNull("error")) {
            val err = msg.get("error")
            val errMsg = if (err is JSONArray) err.getString(1) else err.toString()
            Log.w(TAG, "Error response id=$id: $errMsg")
            onShareRejected(errMsg)
        }
    }

    private fun handleNotify(params: JSONArray) {
        try {
            val jobId = params.getString(0)
            val prevHash = params.getString(1)
            val coinbase1 = params.getString(2)
            val coinbase2 = params.getString(3)
            val merkleBranchesArr = params.getJSONArray(4)
            val version = params.getString(5)
            val nBits = params.getString(6)
            val nTime = params.getString(7)
            val cleanJobs = params.getBoolean(8)

            val merkleBranches = (0 until merkleBranchesArr.length())
                .map { merkleBranchesArr.getString(it) }

            val target = difficultyToTarget(difficulty)

            val job = MiningJob(
                jobId = jobId,
                prevHash = prevHash,
                coinbase1 = coinbase1,
                coinbase2 = coinbase2,
                merkleBranches = merkleBranches,
                version = version,
                nBits = nBits,
                nTime = nTime,
                cleanJobs = cleanJobs,
                extraNonce1 = extraNonce1,
                extraNonce2Size = extraNonce2Size,
                target = target
            )

            Log.i(TAG, "New job: $jobId nBits=$nBits")
            onJobReceived(job)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse notify: ${e.message}")
        }
    }

    // ── Build 80-byte block header from Stratum job ───────────────────────

    fun buildHeader(job: MiningJob, extraNonce2: ByteArray): ByteArray {
        // Coinbase transaction
        val coinbaseTx = PsiMathEngine.hexToBytes(job.coinbase1) +
                         PsiMathEngine.hexToBytes(job.extraNonce1) +
                         extraNonce2 +
                         PsiMathEngine.hexToBytes(job.coinbase2)

        // Coinbase hash
        val coinbaseHash = PsiMathEngine.nativeDoubleSha256(coinbaseTx)

        // Merkle root
        var merkleRoot = coinbaseHash
        for (branch in job.merkleBranches) {
            merkleRoot = PsiMathEngine.nativeDoubleSha256(merkleRoot + PsiMathEngine.hexToBytes(branch))
        }

        // 80-byte header (nonce = 0, to be filled by miner)
        val header = ByteArray(80)
        // Version (4 bytes, little-endian)
        val ver = java.lang.Long.parseLong(job.version, 16).toInt()
        header[0] = (ver and 0xFF).toByte()
        header[1] = ((ver shr 8) and 0xFF).toByte()
        header[2] = ((ver shr 16) and 0xFF).toByte()
        header[3] = ((ver shr 24) and 0xFF).toByte()
        // Prev hash (32 bytes, byte-reversed in 4-byte chunks)
        val prevHashBytes = reverseByteOrder(PsiMathEngine.hexToBytes(job.prevHash))
        prevHashBytes.copyInto(header, 4)
        // Merkle root (32 bytes, little-endian chunks)
        merkleRoot.copyInto(header, 36)
        // nTime (4 bytes, little-endian)
        val ntime = java.lang.Long.parseLong(job.nTime, 16).toInt()
        header[68] = (ntime and 0xFF).toByte()
        header[69] = ((ntime shr 8) and 0xFF).toByte()
        header[70] = ((ntime shr 16) and 0xFF).toByte()
        header[71] = ((ntime shr 24) and 0xFF).toByte()
        // nBits (4 bytes, little-endian)
        val nbits = java.lang.Long.parseLong(job.nBits, 16).toInt()
        header[72] = (nbits and 0xFF).toByte()
        header[73] = ((nbits shr 8) and 0xFF).toByte()
        header[74] = ((nbits shr 16) and 0xFF).toByte()
        header[75] = ((nbits shr 24) and 0xFF).toByte()
        // Nonce: bytes 76-79 (set by miner)
        return header
    }

    private fun reverseByteOrder(bytes: ByteArray): ByteArray {
        val result = ByteArray(bytes.size)
        for (i in bytes.indices step 4) {
            val end = minOf(i + 4, bytes.size)
            for (j in i until end) result[i + (end - 1 - j)] = bytes[j]
        }
        return result
    }

    // ── nBits → target conversion ─────────────────────────────────────────

    fun nBitsToTarget(nBits: String): ByteArray {
        val n = java.lang.Long.parseLong(nBits, 16)
        val exp = ((n shr 24) and 0xFF).toInt()
        val mant = n and 0xFFFFFF
        val target = ByteArray(32)
        val startByte = 32 - exp
        if (startByte >= 0 && startByte < 32) {
            target[startByte] = ((mant shr 16) and 0xFF).toByte()
            if (startByte + 1 < 32) target[startByte + 1] = ((mant shr 8) and 0xFF).toByte()
            if (startByte + 2 < 32) target[startByte + 2] = (mant and 0xFF).toByte()
        }
        return target
    }

    private fun difficultyToTarget(diff: Double): ByteArray {
        // Bitcoin genesis block target as base
        val genesisTarget = ByteArray(32)
        genesisTarget[4] = 0xFF.toByte()
        genesisTarget[5] = 0xFF.toByte()
        // Scale by difficulty (simplified)
        val target = ByteArray(32)
        // target = 0x00000000FFFF0000.../difficulty
        val scaledBits = (32 - Math.log(diff) / Math.log(256.0)).toInt()
        for (i in scaledBits until 32) target[i] = 0xFF.toByte()
        return target
    }

    fun isConnected() = running.get() && socket?.isConnected == true
}
