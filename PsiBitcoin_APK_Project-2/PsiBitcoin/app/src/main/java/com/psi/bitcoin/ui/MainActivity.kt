package com.psi.bitcoin.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.IBinder
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import com.psi.bitcoin.R
import com.psi.bitcoin.mining.MiningService
import com.psi.bitcoin.wallet.WalletManager
import com.google.android.material.bottomnavigation.BottomNavigationView

/**
 * ╔══════════════════════════════════════════════════════════════════════╗
 * ║  Ψ-BITCOIN — MAIN ACTIVITY                                           ║
 * ║                                                                      ║
 * ║  4 Tabs:                                                             ║
 * ║  ⛏ Mine    — Ψ-Mathematics miner controls + stats                  ║
 * ║  💰 Wallet  — Balance, receive address, QR code                     ║
 * ║  ↗ Send    — Transfer Bitcoin to any address                        ║
 * ║  ℹ About   — Ψ-Mathematics axioms & framework                      ║
 * ╚══════════════════════════════════════════════════════════════════════╝
 */
class MainActivity : AppCompatActivity() {

    var miningService: MiningService? = null
    var walletManager: WalletManager? = null

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, service: IBinder) {
            val binder = service as MiningService.MiningBinder
            miningService = binder.getService()
            miningService?.setStatsCallback { stats ->
                runOnUiThread {
                    (supportFragmentManager.findFragmentByTag("MINE") as? MineFragment)
                        ?.updateStats(stats)
                }
            }
        }
        override fun onServiceDisconnected(name: ComponentName) {
            miningService = null
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        walletManager = WalletManager(this)

        // Create wallet if first launch
        if (!walletManager!!.hasWallet()) {
            walletManager!!.createWallet()
        }

        setupNavigation()
        bindMiningService()
    }

    private fun setupNavigation() {
        val nav = findViewById<BottomNavigationView>(R.id.bottom_nav)
        showFragment(MineFragment(), "MINE")

        nav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_mine   -> { showFragment(MineFragment(), "MINE"); true }
                R.id.nav_wallet -> { showFragment(WalletFragment(), "WALLET"); true }
                R.id.nav_send   -> { showFragment(SendFragment(), "SEND"); true }
                R.id.nav_about  -> { showFragment(AboutFragment(), "ABOUT"); true }
                else -> false
            }
        }
    }

    private fun showFragment(fragment: Fragment, tag: String) {
        supportFragmentManager.beginTransaction()
            .replace(R.id.fragment_container, fragment, tag)
            .commit()
    }

    private fun bindMiningService() {
        val intent = Intent(this, MiningService::class.java)
        bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
    }

    override fun onDestroy() {
        super.onDestroy()
        try { unbindService(serviceConnection) } catch (_: Exception) {}
    }
}
