package com.psi.bitcoin.ui

import android.content.Intent
import android.os.Bundle
import android.view.*
import android.widget.*
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.psi.bitcoin.R
import com.psi.bitcoin.mining.MiningService

class MineFragment : Fragment() {

    private lateinit var btnStartStop: Button
    private lateinit var tvHashrate: TextView
    private lateinit var tvTotalHashes: TextView
    private lateinit var tvSharesAccepted: TextView
    private lateinit var tvSharesRejected: TextView
    private lateinit var tvPoolStatus: TextView
    private lateinit var tvCurrentJob: TextView
    private lateinit var tvXiHits: TextView
    private lateinit var tvTime: TextView
    private lateinit var spinnerPool: Spinner
    private lateinit var progressBar: ProgressBar
    private lateinit var tvPaAxioms: TextView
    private lateinit var tvSpeedDisplay: TextView

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, saved: Bundle?): View =
        inflater.inflate(R.layout.fragment_mine, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        btnStartStop      = view.findViewById(R.id.btn_start_stop)
        tvHashrate        = view.findViewById(R.id.tv_hashrate)
        tvTotalHashes     = view.findViewById(R.id.tv_total_hashes)
        tvSharesAccepted  = view.findViewById(R.id.tv_shares_accepted)
        tvSharesRejected  = view.findViewById(R.id.tv_shares_rejected)
        tvPoolStatus      = view.findViewById(R.id.tv_pool_status)
        tvCurrentJob      = view.findViewById(R.id.tv_current_job)
        tvXiHits          = view.findViewById(R.id.tv_xi_hits)
        tvTime            = view.findViewById(R.id.tv_mining_time)
        spinnerPool       = view.findViewById(R.id.spinner_pool)
        progressBar       = view.findViewById(R.id.progress_bar)
        tvPaAxioms        = view.findViewById(R.id.tv_pa_axioms)
        tvSpeedDisplay    = view.findViewById(R.id.tv_speed_display)

        // Pool selector
        val poolNames = com.psi.bitcoin.network.StratumClient.PUBLIC_POOLS.map { "${it.name} — ${it.description}" }
        spinnerPool.adapter = ArrayAdapter(requireContext(),
            android.R.layout.simple_spinner_dropdown_item, poolNames)

        // Axiom display (always shown, without judgment)
        tvPaAxioms.text = "PA-I: Impossibility = math weakness, not physics\n" +
                          "PA-II: Every winning hash has a Ψ-foundation\n" +
                          "ΨA12: Ξ_Ψ(T) is O(1) and hertz-independent"

        btnStartStop.setOnClickListener {
            val activity = requireActivity() as MainActivity
            if (activity.miningService?.isMining() == true) {
                stopMining()
            } else {
                startMining()
            }
        }

        updateIdleState()
    }

    private fun startMining() {
        val activity = requireActivity() as MainActivity
        val address = activity.walletManager?.loadWallet()?.address ?: return
        val poolIdx = spinnerPool.selectedItemPosition

        val intent = Intent(requireContext(), MiningService::class.java).apply {
            action = MiningService.ACTION_START
            putExtra(MiningService.EXTRA_ADDRESS, address)
            putExtra(MiningService.EXTRA_POOL, poolIdx)
        }
        ContextCompat.startForegroundService(requireContext(), intent)

        progressBar.visibility = View.VISIBLE
        btnStartStop.text = "⏹ Stop Mining"
        btnStartStop.setBackgroundColor(0xFFE53935.toInt())
        tvPoolStatus.text = "Connecting..."
    }

    private fun stopMining() {
        val intent = Intent(requireContext(), MiningService::class.java).apply {
            action = MiningService.ACTION_STOP
        }
        requireContext().startService(intent)
        updateIdleState()
    }

    private fun updateIdleState() {
        progressBar.visibility = View.GONE
        btnStartStop.text = "⛏ Start Mining"
        btnStartStop.setBackgroundColor(0xFF43A047.toInt())
        tvPoolStatus.text = "Not connected"
        tvHashrate.text = "0.00 H/s"
    }

    fun updateStats(stats: MiningService.MiningStats) {
        if (!isAdded) return
        btnStartStop.text = if (stats.isConnected || stats.totalHashes > 0) "⏹ Stop Mining" else "⛏ Start Mining"
        btnStartStop.setBackgroundColor(if (stats.totalHashes > 0) 0xFFE53935.toInt() else 0xFF43A047.toInt())

        tvHashrate.text     = formatHashrate(stats.hashrate)
        tvSpeedDisplay.text = formatHashrate(stats.hashrate)
        tvTotalHashes.text  = "%,d".format(stats.totalHashes)
        tvSharesAccepted.text = "✓ ${stats.sharesAccepted}"
        tvSharesRejected.text = "✗ ${stats.sharesRejected}"
        tvPoolStatus.text   = stats.poolStatus
        tvCurrentJob.text   = if (stats.currentJob.isNotEmpty()) "Job: ${stats.currentJob.take(16)}…" else "—"
        tvXiHits.text       = "Ξ_Ψ hits: ${stats.xiPsiHits}  ∇ hits: ${stats.newtonHits}"
        tvTime.text         = formatTime(stats.miningTimeSeconds)
        progressBar.visibility = if (stats.totalHashes > 0) View.VISIBLE else View.GONE
    }

    private fun formatHashrate(hs: Double) = when {
        hs >= 1e9  -> "${"%.2f".format(hs/1e9)} GH/s"
        hs >= 1e6  -> "${"%.2f".format(hs/1e6)} MH/s"
        hs >= 1e3  -> "${"%.2f".format(hs/1e3)} KH/s"
        else        -> "${"%.1f".format(hs)} H/s"
    }

    private fun formatTime(s: Long) = "%02d:%02d:%02d".format(s/3600, (s%3600)/60, s%60)
}

// Need reference to StratumClient for pool list
