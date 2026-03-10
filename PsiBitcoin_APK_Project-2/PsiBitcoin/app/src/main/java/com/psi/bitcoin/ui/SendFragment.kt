package com.psi.bitcoin.ui

import android.os.Bundle
import android.view.*
import android.widget.*
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.psi.bitcoin.R
import com.psi.bitcoin.network.BlockchainApi
import com.psi.bitcoin.wallet.TransactionBuilder
import kotlinx.coroutines.*

class SendFragment : Fragment() {

    private lateinit var etRecipient: EditText
    private lateinit var etAmount: EditText
    private lateinit var tvFeeEstimate: TextView
    private lateinit var btnSend: Button
    private lateinit var tvStatus: TextView
    private lateinit var progressSend: ProgressBar
    private lateinit var tvAvailableBalance: TextView
    private lateinit var btnMaxAmount: Button

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, saved: Bundle?): View =
        inflater.inflate(R.layout.fragment_send, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        etRecipient        = view.findViewById(R.id.et_recipient)
        etAmount           = view.findViewById(R.id.et_amount)
        tvFeeEstimate      = view.findViewById(R.id.tv_fee_estimate)
        btnSend            = view.findViewById(R.id.btn_send)
        tvStatus           = view.findViewById(R.id.tv_send_status)
        progressSend       = view.findViewById(R.id.progress_send)
        tvAvailableBalance = view.findViewById(R.id.tv_available_balance)
        btnMaxAmount       = view.findViewById(R.id.btn_max_amount)

        loadBalance()
        updateFeeEstimate()

        etAmount.setOnFocusChangeListener { _, _ -> updateFeeEstimate() }

        btnMaxAmount.setOnClickListener {
            val wm = (requireActivity() as MainActivity).walletManager
            val addr = wm?.loadWallet()?.address ?: return@setOnClickListener
            lifecycleScope.launch(Dispatchers.IO) {
                val info = BlockchainApi.getAddressInfo(addr)
                val fee = BlockchainApi.getFeeRate()
                val feeAmount = TransactionBuilder.estimateFee(1, 1, fee)
                val maxSend = (info?.confirmedBalance ?: 0L) - feeAmount
                withContext(Dispatchers.Main) {
                    etAmount.setText(if (maxSend > 0) "%.8f".format(maxSend / 1e8) else "0")
                }
            }
        }

        btnSend.setOnClickListener { sendBitcoin() }
    }

    private fun loadBalance() {
        val wm = (requireActivity() as MainActivity).walletManager ?: return
        val addr = wm.loadWallet()?.address ?: return
        lifecycleScope.launch(Dispatchers.IO) {
            val info = BlockchainApi.getAddressInfo(addr)
            withContext(Dispatchers.Main) {
                tvAvailableBalance.text = "Available: %.8f BTC".format((info?.confirmedBalance ?: 0L) / 1e8)
            }
        }
    }

    private fun updateFeeEstimate() {
        lifecycleScope.launch(Dispatchers.IO) {
            val rate = BlockchainApi.getFeeRate()
            val fee = TransactionBuilder.estimateFee(1, 2, rate)
            withContext(Dispatchers.Main) {
                tvFeeEstimate.text = "Estimated fee: %.8f BTC ($rate sat/vbyte)".format(fee / 1e8)
            }
        }
    }

    private fun sendBitcoin() {
        val recipient = etRecipient.text.toString().trim()
        val amountStr = etAmount.text.toString().trim()

        if (recipient.isEmpty()) { showError("Enter recipient address"); return }
        if (amountStr.isEmpty()) { showError("Enter amount"); return }

        val amountBtc = amountStr.toDoubleOrNull()
        if (amountBtc == null || amountBtc <= 0) { showError("Invalid amount"); return }
        val amountSat = (amountBtc * 1e8).toLong()

        val activity = requireActivity() as MainActivity
        val wm = activity.walletManager ?: return
        val wallet = wm.loadWallet() ?: return

        setLoading(true)
        tvStatus.text = "Preparing transaction..."

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val txid = TransactionBuilder.sendBitcoin(
                    fromAddress = wallet.address,
                    toAddress = recipient,
                    amountSatoshi = amountSat,
                    walletManager = wm
                ) { status ->
                    lifecycleScope.launch(Dispatchers.Main) { tvStatus.text = status }
                }

                withContext(Dispatchers.Main) {
                    setLoading(false)
                    tvStatus.text = "✓ Sent!\nTxID: ${txid.take(32)}…"
                    tvStatus.setTextColor(0xFF43A047.toInt())
                    etRecipient.text.clear()
                    etAmount.text.clear()
                    loadBalance()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    setLoading(false)
                    showError(e.message ?: "Transaction failed")
                }
            }
        }
    }

    private fun showError(msg: String) {
        tvStatus.text = "✗ $msg"
        tvStatus.setTextColor(0xFFE53935.toInt())
    }

    private fun setLoading(loading: Boolean) {
        progressSend.visibility = if (loading) View.VISIBLE else View.GONE
        btnSend.isEnabled = !loading
    }
}
