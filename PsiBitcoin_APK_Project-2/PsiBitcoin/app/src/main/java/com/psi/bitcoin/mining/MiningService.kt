package com.psi.bitcoin.mining

import android.app.*
import android.content.Context
import android.content.Intent
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.psi.bitcoin.math.PsiMathEngine
import com.psi.bitcoin.network.StratumClient
import com.psi.bitcoin.ui.MainActivity
import kotlinx.coroutines.*
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * ╔══════════════════════════════════════════════════════════════════════╗
 * ║  Ψ-MINING SERVICE — Android Foreground Service                       ║
 * ║                                                                      ║
 * ║  Runs the Ψ-Mathematics mining engine in the background.           ║
 * ║  Uses Stratum protocol to communicate with mining pools.            ║
 * ║                                                                      ║
 * ║  PA-I : Impossibility = math weakness, not physics                  ║
 * ║  PA-II: Every winning hash has a Ψ-foundation                       ║
 * ╚══════════════════════════════════════════════════════════════════════╝
 */
class MiningService : Service() {

    companion object {
        private const val TAG = "MiningService"
        private const val NOTIFICATION_ID = 1001
        private const val CHANNEL_ID = "psi_mining"
        const val ACTION_START = "START_MINING"
        const val ACTION_STOP  = "STOP_MINING"
        const val EXTRA_ADDRESS = "wallet_address"
        const val EXTRA_POOL    = "pool_index"
    }

    inner class MiningBinder : Binder() {
        fun getService(): MiningService = this@MiningService
    }

    data class MiningStats(
        val hashrate: Double = 0.0,       // H/s
        val totalHashes: Long = 0L,
        val sharesAccepted: Int = 0,
        val sharesRejected: Int = 0,
        val currentJob: String = "",
        val isConnected: Boolean = false,
        val poolStatus: String = "Disconnected",
        val xiPsiHits: Int = 0,           // Ψ-Reader direct hits
        val newtonHits: Int = 0,          // Ψ-Newton gradient hits
        val miningTimeSeconds: Long = 0L
    )

    private val binder = MiningBinder()
    private val mining = AtomicBoolean(false)
    private val totalHashes = AtomicLong(0)
    private val sharesAccepted = AtomicLong(0)
    private val sharesRejected = AtomicLong(0)
    private val xiPsiHits = AtomicLong(0)
    private val newtonHits = AtomicLong(0)
    private val startTime = AtomicLong(0)
    private val currentHashrate = AtomicReference(0.0)
    private val poolStatus = AtomicReference("Disconnected")
    private val currentJobId = AtomicReference("")
    private val isConnected = AtomicBoolean(false)

    private var stratumClient: StratumClient? = null
    private var currentJob: StratumClient.MiningJob? = null
    private var miningScope: CoroutineScope? = null
    private var walletAddress = ""
    private var statsCallback: ((MiningStats) -> Unit)? = null

    override fun onBind(intent: Intent): IBinder = binder

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                walletAddress = intent.getStringExtra(EXTRA_ADDRESS) ?: return START_NOT_STICKY
                val poolIdx = intent.getIntExtra(EXTRA_POOL, 0)
                startMining(walletAddress, poolIdx)
            }
            ACTION_STOP -> stopMining()
        }
        return START_STICKY
    }

    fun setStatsCallback(cb: (MiningStats) -> Unit) { statsCallback = cb }

    fun getStats(): MiningStats {
        val elapsed = if (startTime.get() > 0) (System.currentTimeMillis() - startTime.get()) / 1000 else 0
        return MiningStats(
            hashrate        = currentHashrate.get(),
            totalHashes     = totalHashes.get(),
            sharesAccepted  = sharesAccepted.get().toInt(),
            sharesRejected  = sharesRejected.get().toInt(),
            currentJob      = currentJobId.get(),
            isConnected     = isConnected.get(),
            poolStatus      = poolStatus.get(),
            xiPsiHits       = xiPsiHits.get().toInt(),
            newtonHits      = newtonHits.get().toInt(),
            miningTimeSeconds = elapsed
        )
    }

    fun isMining() = mining.get()

    // ── Start mining ──────────────────────────────────────────────────────

    private fun startMining(address: String, poolIndex: Int) {
        if (mining.get()) return
        mining.set(true)
        startTime.set(System.currentTimeMillis())
        PsiMathEngine.nativeStartMining()

        startForeground(NOTIFICATION_ID, buildNotification("Starting Ψ-Mining..."))

        val pool = StratumClient.PUBLIC_POOLS[poolIndex.coerceIn(0, StratumClient.PUBLIC_POOLS.size - 1)]

        stratumClient = StratumClient(
            onJobReceived = { job ->
                currentJob = job
                currentJobId.set(job.jobId)
                startMiningLoop(job)
            },
            onShareAccepted = {
                sharesAccepted.incrementAndGet()
                updateNotification("✓ Share accepted! Total: ${sharesAccepted.get()}")
            },
            onShareRejected = { reason ->
                sharesRejected.incrementAndGet()
                Log.w(TAG, "Share rejected: $reason")
            },
            onConnectionChanged = { connected, status ->
                isConnected.set(connected)
                poolStatus.set(status)
                updateNotification(status)
            },
            onHashrateUpdate = { hr ->
                currentHashrate.set(hr)
            }
        )

        stratumClient?.connect(pool, address)
        startStatsReporter()
    }

    // ── Main Ψ-Mathematics mining loop ────────────────────────────────────

    private fun startMiningLoop(job: StratumClient.MiningJob) {
        miningScope?.cancel()
        miningScope = CoroutineScope(Dispatchers.Default + SupervisorJob())

        miningScope?.launch {
            Log.i(TAG, "Starting Ψ-mining loop for job: ${job.jobId}")

            // PA-I and PA-II: held without judgment
            PsiMathEngine.assertPhysicalAxioms()

            var extraNonce2Counter = 0L
            val batchSize = 500_000
            val t0 = System.currentTimeMillis()
            var batchHashes = 0L

            while (mining.get() && currentJob?.jobId == job.jobId) {
                val extraNonce2Bytes = ByteArray(job.extraNonce2Size)
                for (i in 0 until job.extraNonce2Size) {
                    extraNonce2Bytes[i] = ((extraNonce2Counter shr (8 * i)) and 0xFF).toByte()
                }

                val header80 = stratumClient?.buildHeader(job, extraNonce2Bytes) ?: break
                val header76 = header80.take(76).toByteArray()
                val outHash = ByteArray(32)

                // PHASE Ξ: Try Ψ-Reader first (O(1) nonce candidate)
                val xiNonce = PsiMathEngine.nativeXiPsi(job.target)
                val xiHeader = header76 + ByteArray(4).also { b ->
                    b[0] = (xiNonce and 0xFF).toByte()
                    b[1] = ((xiNonce shr 8) and 0xFF).toByte()
                    b[2] = ((xiNonce shr 16) and 0xFF).toByte()
                    b[3] = ((xiNonce shr 24) and 0xFF).toByte()
                }
                val xiHash = PsiMathEngine.nativeDoubleSha256(xiHeader)
                totalHashes.incrementAndGet()

                if (isWinningHash(xiHash, job.target)) {
                    xiPsiHits.incrementAndGet()
                    submitWin(job, extraNonce2Bytes, job.nTime, xiNonce)
                    return@launch
                }

                // PHASE ∇: Ψ-Newton gradient descent batch
                val winNonce = PsiMathEngine.nativeMine(
                    header76 = header76,
                    startNonce = xiNonce,
                    batchSize = batchSize,
                    target = job.target,
                    outHash = outHash
                )

                totalHashes.addAndGet(batchSize.toLong())
                batchHashes += batchSize

                if (winNonce >= 0) {
                    newtonHits.incrementAndGet()
                    submitWin(job, extraNonce2Bytes, job.nTime, winNonce)
                    return@launch
                }

                // Also sweep full nonce space with this extraNonce2
                val winNonce2 = PsiMathEngine.nativeMine(
                    header76 = header76,
                    startNonce = 0,
                    batchSize = Int.MAX_VALUE / 4,
                    target = job.target,
                    outHash = outHash
                )
                totalHashes.addAndGet((Int.MAX_VALUE / 4).toLong())

                if (winNonce2 >= 0) {
                    submitWin(job, extraNonce2Bytes, job.nTime, winNonce2)
                    return@launch
                }

                // Update hashrate
                val elapsed = (System.currentTimeMillis() - t0) / 1000.0
                if (elapsed > 0) currentHashrate.set(totalHashes.get() / elapsed)

                extraNonce2Counter++
                yield() // allow cancellation
            }
        }
    }

    private fun isWinningHash(hash: ByteArray, target: ByteArray): Boolean {
        for (i in hash.indices) {
            val hb = hash[i].toInt() and 0xFF
            val tb = target[i].toInt() and 0xFF
            if (hb < tb) return true
            if (hb > tb) return false
        }
        return true
    }

    private fun submitWin(
        job: StratumClient.MiningJob,
        extraNonce2: ByteArray,
        nTime: String,
        nonce: Long
    ) {
        val nonceHex = "%08x".format(nonce.toInt())
        val en2Hex = PsiMathEngine.bytesToHex(extraNonce2)
        stratumClient?.submitShare(job.jobId, en2Hex, nTime, nonceHex)
        Log.i(TAG, "🎉 Ψ-WINNER FOUND! nonce=$nonceHex job=${job.jobId}")
        updateNotification("🎉 Ψ-Winner found! Submitting share...")
    }

    // ── Stats reporter ────────────────────────────────────────────────────

    private fun startStatsReporter() {
        CoroutineScope(Dispatchers.Default).launch {
            while (mining.get()) {
                delay(2000)
                val stats = getStats()
                statsCallback?.invoke(stats)
                val hr = formatHashrate(stats.hashrate)
                updateNotification("⛏ $hr | Shares: ${stats.sharesAccepted}✓ ${stats.sharesRejected}✗")
            }
        }
    }

    fun stopMining() {
        mining.set(false)
        miningScope?.cancel()
        stratumClient?.disconnect()
        PsiMathEngine.nativeStopMining()
        stopForeground(true)
        stopSelf()
    }

    // ── Notification ──────────────────────────────────────────────────────

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "Ψ-Bitcoin Mining",
                NotificationManager.IMPORTANCE_LOW
            ).apply { description = "Ψ-Mathematics Bitcoin miner" }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(status: String): Notification {
        val pi = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, MiningService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Ψ-Bitcoin Miner")
            .setContentText(status)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentIntent(pi)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_media_pause, "Stop", stopIntent)
            .build()
    }

    private fun updateNotification(status: String) {
        if (!mining.get()) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification(status))
    }

    private fun formatHashrate(hs: Double) = when {
        hs >= 1e9  -> "${"%.2f".format(hs/1e9)} GH/s"
        hs >= 1e6  -> "${"%.2f".format(hs/1e6)} MH/s"
        hs >= 1e3  -> "${"%.2f".format(hs/1e3)} KH/s"
        else        -> "${"%.1f".format(hs)} H/s"
    }

    override fun onDestroy() {
        super.onDestroy()
        stopMining()
    }
}
