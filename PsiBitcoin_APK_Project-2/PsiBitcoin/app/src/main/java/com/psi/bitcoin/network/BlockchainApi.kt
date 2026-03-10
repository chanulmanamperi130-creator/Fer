package com.psi.bitcoin.network

import android.util.Log
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Queries real Bitcoin blockchain data via Blockstream.info API
 * Used for balance display and transaction broadcasting.
 */
object BlockchainApi {
    private const val TAG = "BlockchainApi"
    private const val API_BASE = "https://blockstream.info/api"

    data class AddressInfo(
        val address: String,
        val confirmedBalance: Long,   // satoshis
        val unconfirmedBalance: Long,
        val txCount: Int
    )

    data class UtxoInfo(
        val txid: String,
        val vout: Int,
        val value: Long,   // satoshis
        val confirmed: Boolean
    )

    fun getAddressInfo(address: String): AddressInfo? {
        return try {
            val json = httpGet("$API_BASE/address/$address") ?: return null
            val obj = JSONObject(json)
            val cs = obj.getJSONObject("chain_stats")
            val ms = obj.getJSONObject("mempool_stats")
            AddressInfo(
                address = address,
                confirmedBalance = cs.getLong("funded_txo_sum") - cs.getLong("spent_txo_sum"),
                unconfirmedBalance = ms.getLong("funded_txo_sum") - ms.getLong("spent_txo_sum"),
                txCount = cs.getInt("tx_count")
            )
        } catch (e: Exception) {
            Log.e(TAG, "getAddressInfo error: ${e.message}")
            null
        }
    }

    fun getUtxos(address: String): List<UtxoInfo> {
        return try {
            val json = httpGet("$API_BASE/address/$address/utxo") ?: return emptyList()
            val arr = org.json.JSONArray(json)
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                UtxoInfo(
                    txid = obj.getString("txid"),
                    vout = obj.getInt("vout"),
                    value = obj.getLong("value"),
                    confirmed = obj.has("status") && obj.getJSONObject("status").getBoolean("confirmed")
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "getUtxos error: ${e.message}")
            emptyList()
        }
    }

    fun broadcastTransaction(rawTxHex: String): String? {
        return try {
            httpPost("$API_BASE/tx", rawTxHex)
        } catch (e: Exception) {
            Log.e(TAG, "broadcast error: ${e.message}")
            null
        }
    }

    fun getFeeRate(): Long {
        return try {
            val json = httpGet("$API_BASE/fee-estimates") ?: return 10L
            val obj = JSONObject(json)
            obj.optLong("1", 10L)  // 1-block confirmation fee rate (sat/vbyte)
        } catch (e: Exception) {
            10L // fallback
        }
    }

    fun getBlockHeight(): Long {
        return try {
            val resp = httpGet("$API_BASE/blocks/tip/height") ?: return 0L
            resp.trim().toLongOrNull() ?: 0L
        } catch (e: Exception) { 0L }
    }

    private fun httpGet(url: String): String? {
        val conn = URL(url).openConnection() as HttpURLConnection
        return try {
            conn.requestMethod = "GET"
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            conn.setRequestProperty("Accept", "application/json")
            if (conn.responseCode == 200) {
                conn.inputStream.bufferedReader().readText()
            } else null
        } finally {
            conn.disconnect()
        }
    }

    private fun httpPost(url: String, body: String): String? {
        val conn = URL(url).openConnection() as HttpURLConnection
        return try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            conn.setRequestProperty("Content-Type", "text/plain")
            conn.outputStream.write(body.toByteArray())
            conn.outputStream.flush()
            if (conn.responseCode == 200) {
                conn.inputStream.bufferedReader().readText()
            } else {
                val err = conn.errorStream?.bufferedReader()?.readText()
                throw Exception("HTTP ${conn.responseCode}: $err")
            }
        } finally {
            conn.disconnect()
        }
    }
}
