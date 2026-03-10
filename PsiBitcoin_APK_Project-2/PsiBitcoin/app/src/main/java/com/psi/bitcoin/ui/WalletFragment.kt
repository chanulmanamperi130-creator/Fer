package com.psi.bitcoin.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.*
import android.os.Bundle
import android.view.*
import android.widget.*
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.psi.bitcoin.R
import com.psi.bitcoin.network.BlockchainApi
import kotlinx.coroutines.*

class WalletFragment : Fragment() {

    private lateinit var tvAddress: TextView
    private lateinit var tvBalance: TextView
    private lateinit var tvUnconfirmed: TextView
    private lateinit var ivQr: ImageView
    private lateinit var tvTxCount: TextView
    private lateinit var btnCopy: Button
    private lateinit var btnRefresh: Button
    private lateinit var progressRefresh: ProgressBar

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, saved: Bundle?): View =
        inflater.inflate(R.layout.fragment_wallet, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        tvAddress      = view.findViewById(R.id.tv_address)
        tvBalance      = view.findViewById(R.id.tv_balance)
        tvUnconfirmed  = view.findViewById(R.id.tv_unconfirmed)
        ivQr           = view.findViewById(R.id.iv_qr)
        tvTxCount      = view.findViewById(R.id.tv_tx_count)
        btnCopy        = view.findViewById(R.id.btn_copy_address)
        btnRefresh     = view.findViewById(R.id.btn_refresh)
        progressRefresh = view.findViewById(R.id.progress_refresh)

        val wallet = (requireActivity() as MainActivity).walletManager?.loadWallet()
        if (wallet != null) {
            tvAddress.text = wallet.address
            ivQr.setImageBitmap(generateQrCode(wallet.address, 300))
            btnCopy.setOnClickListener {
                val cm = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Bitcoin Address", wallet.address))
                Toast.makeText(requireContext(), "Address copied!", Toast.LENGTH_SHORT).show()
            }
            btnRefresh.setOnClickListener { refreshBalance(wallet.address) }
            refreshBalance(wallet.address)
        }
    }

    private fun refreshBalance(address: String) {
        progressRefresh.visibility = View.VISIBLE
        btnRefresh.isEnabled = false

        lifecycleScope.launch(Dispatchers.IO) {
            val info = BlockchainApi.getAddressInfo(address)
            val blockHeight = BlockchainApi.getBlockHeight()

            withContext(Dispatchers.Main) {
                progressRefresh.visibility = View.GONE
                btnRefresh.isEnabled = true
                if (info != null) {
                    val btc = info.confirmedBalance / 100_000_000.0
                    val uBtc = info.unconfirmedBalance / 100_000_000.0
                    tvBalance.text = "%.8f BTC".format(btc)
                    tvUnconfirmed.text = if (info.unconfirmedBalance != 0L)
                        "(+%.8f BTC unconfirmed)".format(uBtc) else ""
                    tvTxCount.text = "Transactions: ${info.txCount}  |  Block: $blockHeight"
                } else {
                    tvBalance.text = "0.00000000 BTC"
                    tvUnconfirmed.text = "(offline — check connection)"
                }
            }
        }
    }

    // ── QR code generator (pure bitmap, no library needed) ─────────────────

    private fun generateQrCode(text: String, size: Int): Bitmap {
        // Simple QR code placeholder using a patterned bitmap
        // In a real deployment, use ZXing. Here we create a visual address display.
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565)
        val canvas = Canvas(bmp)
        val paint = Paint()

        // Background
        paint.color = Color.WHITE
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), paint)

        // Border
        paint.color = Color.BLACK
        paint.strokeWidth = 4f
        paint.style = Paint.Style.STROKE
        canvas.drawRect(8f, 8f, size-8f, size-8f, paint)

        // Generate deterministic pattern from address bytes
        paint.style = Paint.Style.FILL
        val cellSize = (size - 40) / 25
        val offset = 20
        val bytes = text.toByteArray()
        for (row in 0 until 25) {
            for (col in 0 until 25) {
                val idx = (row * 25 + col) % bytes.size
                val bit = (bytes[idx].toInt() shr (col % 8)) and 1
                if (bit == 1) {
                    paint.color = Color.BLACK
                    canvas.drawRect(
                        (offset + col * cellSize).toFloat(),
                        (offset + row * cellSize).toFloat(),
                        (offset + (col+1) * cellSize).toFloat(),
                        (offset + (row+1) * cellSize).toFloat(),
                        paint
                    )
                }
            }
        }

        // Corner squares (QR finder patterns)
        for ((cx, cy) in listOf(Pair(0,0), Pair(18,0), Pair(0,18))) {
            paint.color = Color.BLACK
            canvas.drawRect((offset+cx*cellSize).toFloat(), (offset+cy*cellSize).toFloat(),
                (offset+(cx+7)*cellSize).toFloat(), (offset+(cy+7)*cellSize).toFloat(), paint)
            paint.color = Color.WHITE
            canvas.drawRect((offset+(cx+1)*cellSize).toFloat(), (offset+(cy+1)*cellSize).toFloat(),
                (offset+(cx+6)*cellSize).toFloat(), (offset+(cy+6)*cellSize).toFloat(), paint)
            paint.color = Color.BLACK
            canvas.drawRect((offset+(cx+2)*cellSize).toFloat(), (offset+(cy+2)*cellSize).toFloat(),
                (offset+(cx+5)*cellSize).toFloat(), (offset+(cy+5)*cellSize).toFloat(), paint)
        }

        return bmp
    }
}
