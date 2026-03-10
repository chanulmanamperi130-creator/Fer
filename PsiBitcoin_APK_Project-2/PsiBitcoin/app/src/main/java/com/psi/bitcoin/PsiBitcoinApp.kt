package com.psi.bitcoin

import android.app.Application
import android.util.Log
import com.psi.bitcoin.math.PsiMathEngine

class PsiBitcoinApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Initialize Ψ-Mathematics engine
        try {
            PsiMathEngine.nativeInit()
            Log.i("PsiBitcoin", "Ψ-Mathematics engine initialized")
            Log.i("PsiBitcoin", "PA-I: Impossibility = math weakness, not physics")
            Log.i("PsiBitcoin", "PA-II: Every winning hash has a Ψ-foundation")
        } catch (e: Exception) {
            Log.e("PsiBitcoin", "Engine init failed: ${e.message}")
        }
    }
}
