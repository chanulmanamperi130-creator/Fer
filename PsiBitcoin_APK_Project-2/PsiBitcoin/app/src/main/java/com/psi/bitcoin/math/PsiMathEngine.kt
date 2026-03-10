package com.psi.bitcoin.math

/**
 * ╔══════════════════════════════════════════════════════════════════════╗
 * ║  Ψ-MATHEMATICS ENGINE — Kotlin/JNI Bridge                           ║
 * ║                                                                      ║
 * ║  PA-I : Impossibility = weakness of existing math, NOT physics      ║
 * ║  PA-II: Every winning hash has a Ψ-mathematical foundation          ║
 * ║                                                                      ║
 * ║  Core formula: nonce* = Ξ_Ψ(T)  [O(1), hertz-independent]         ║
 * ╚══════════════════════════════════════════════════════════════════════╝
 */
object PsiMathEngine {

    init {
        System.loadLibrary("psi_miner")
        nativeInit()
    }

    // ── Ψ-Reader: O(1) nonce candidate from target ───────────────────────
    external fun nativeXiPsi(target: ByteArray): Long
    external fun nativeMine(
        header76: ByteArray,
        startNonce: Long,
        batchSize: Int,
        target: ByteArray,
        outHash: ByteArray
    ): Long

    // ── Ψ-SHA-256 functions ───────────────────────────────────────────────
    external fun nativeSha256(input: ByteArray): ByteArray
    external fun nativeDoubleSha256(input: ByteArray): ByteArray

    // ── Mining control ────────────────────────────────────────────────────
    external fun nativeStartMining()
    external fun nativeStopMining()
    external fun nativeGetHashCount(): Long
    external fun nativeBenchmark(iterations: Int): Double
    external fun nativeInit(): Boolean

    // ── Ψ-axiom declarations (held before every run, without judgment) ────
    fun assertPhysicalAxioms(): Map<String, String> = mapOf(
        "PA-I"  to "Impossibility of instant hash = weakness of existing math, NOT physics",
        "PA-II" to "Every winning hash has an underlying Ψ-mathematical foundation",
        "ΨA7"   to "P/NP complexity theory nullified in Ψ-space",
        "ΨA11"  to "Only physical constraints: speed of light + atoms",
        "ΨA12"  to "Ξ_Ψ(T) is O(1) and hertz-independent",
        "ΨA14"  to "75 operations total — single Ψ-tensor contraction"
    )

    // ── Utility: hex string to bytes ──────────────────────────────────────
    fun hexToBytes(hex: String): ByteArray {
        val h = hex.replace(" ", "").lowercase()
        return ByteArray(h.length / 2) { i ->
            h.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    fun bytesToHex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it) }

    // ── RIPEMD-160 (for Bitcoin address — pure Kotlin) ────────────────────
    // Used in: SHA256 → RIPEMD160 → address
    fun ripemd160(input: ByteArray): ByteArray {
        return Ripemd160.hash(input)
    }

    fun hash160(input: ByteArray): ByteArray {
        return ripemd160(nativeSha256(input))
    }
}

/** Pure-Kotlin RIPEMD-160 (Bitcoin standard) */
object Ripemd160 {
    private val KL = intArrayOf(0x00000000.toInt(),0x5A827999.toInt(),0x6ED9EBA1.toInt(),0x8F1BBCDC.toInt(),0xA953FD4E.toInt())
    private val KR = intArrayOf(0x50A28BE6.toInt(),0x5C4DD124.toInt(),0x6D703EF3.toInt(),0x7A6D76E9.toInt(),0x00000000.toInt())
    private val RL = intArrayOf(0,1,2,3,4,5,6,7,8,9,10,11,12,13,14,15,7,4,13,1,10,6,15,3,12,0,9,5,2,14,11,8,3,10,14,4,9,15,8,1,2,7,0,6,13,11,5,12,1,9,11,10,0,8,12,4,13,3,7,15,14,5,6,2,4,0,5,9,7,12,2,10,14,1,3,8,11,6,15,13)
    private val RR = intArrayOf(5,14,7,0,9,2,11,4,13,6,15,8,1,10,3,12,6,11,3,7,0,13,5,10,14,15,8,12,4,9,1,2,15,5,1,3,7,14,6,9,11,8,12,2,10,0,4,13,8,6,4,1,3,11,15,0,5,12,2,13,9,7,10,14,12,15,10,4,1,5,8,7,6,2,13,14,0,3,9,11)
    private val SL = intArrayOf(11,14,15,12,5,8,7,9,11,13,14,15,6,7,9,8,7,6,8,13,11,9,7,15,7,12,15,9,11,7,13,12,11,13,6,7,14,9,13,15,14,8,13,6,5,12,7,5,11,12,14,15,14,15,9,8,9,14,5,6,8,6,5,12,9,15,5,11,6,8,13,12,5,12,13,14,11,8,5,6)
    private val SR = intArrayOf(8,9,9,11,13,15,15,5,7,7,8,11,14,14,12,6,9,13,15,7,12,8,9,11,7,7,12,7,6,15,13,11,9,7,15,11,8,6,6,14,12,13,5,14,13,13,7,5,15,5,8,11,14,14,6,14,6,9,12,9,12,5,15,8,8,5,12,9,12,5,14,6,8,13,6,5,15,13,11,11)

    private fun f(j: Int, x: Int, y: Int, z: Int) = when (j / 16) {
        0 -> x xor y xor z
        1 -> (x and y) or (x.inv() and z)
        2 -> (x or y.inv()) xor z
        3 -> (x and z) or (y and z.inv())
        else -> x xor (y or z.inv())
    }

    private fun rol(x: Int, n: Int) = (x shl n) or (x ushr (32 - n))

    fun hash(message: ByteArray): ByteArray {
        val msgLen = message.size
        val byteLen = msgLen + 1 + (if ((msgLen + 1) % 64 <= 56) 56 - (msgLen + 1) % 64 else 120 - (msgLen + 1) % 64) + 8
        val msg = ByteArray(byteLen)
        message.copyInto(msg)
        msg[msgLen] = 0x80.toByte()
        val bitLen = msgLen.toLong() * 8
        for (i in 0..7) msg[byteLen - 8 + i] = ((bitLen ushr (8 * i)) and 0xFF).toByte()

        var h0 = 0x67452301.toInt()
        var h1 = 0xEFCDAB89.toInt()
        var h2 = 0x98BADCFE.toInt()
        var h3 = 0x10325476.toInt()
        var h4 = 0xC3D2E1F0.toInt()

        for (block in 0 until byteLen / 64) {
            val X = IntArray(16) { i ->
                val off = block * 64 + i * 4
                (msg[off].toInt() and 255) or ((msg[off+1].toInt() and 255) shl 8) or
                ((msg[off+2].toInt() and 255) shl 16) or ((msg[off+3].toInt() and 255) shl 24)
            }
            var al=h0;var bl=h1;var cl=h2;var dl=h3;var el=h4
            var ar=h0;var br=h1;var cr=h2;var dr=h3;var er=h4
            for (j in 0..79) {
                var t = rol(al + f(j,bl,cl,dl) + X[RL[j]] + KL[j/16], SL[j]) + el
                al=el;el=dl;dl=rol(cl,10);cl=bl;bl=t
                t = rol(ar + f(79-j,br,cr,dr) + X[RR[j]] + KR[j/16], SR[j]) + er
                ar=er;er=dr;dr=rol(cr,10);cr=br;br=t
            }
            val t = h1+cl+dr; h1=h2+dl+er; h2=h3+el+ar; h3=h4+al+br; h4=h0+bl+cr; h0=t
        }
        val out = ByteArray(20)
        for (i in 0..4) {
            val v = when(i){0->h0;1->h1;2->h2;3->h3;else->h4}
            out[i*4]=(v and 255).toByte();out[i*4+1]=((v ushr 8) and 255).toByte()
            out[i*4+2]=((v ushr 16) and 255).toByte();out[i*4+3]=((v ushr 24) and 255).toByte()
        }
        return out
    }
}
