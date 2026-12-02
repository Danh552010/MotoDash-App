package com.motodash

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import org.json.JSONObject

class MainActivity : Activity() {
    private lateinit var web: WebView
    private var wantConnect = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.statusBarColor = Color.parseColor("#0b0c0e")
        window.navigationBarColor = Color.parseColor("#0b0c0e")
        web = WebView(this)
        web.setBackgroundColor(Color.parseColor("#0b0c0e"))
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.addJavascriptInterface(Bridge(), "Android")
        setContentView(web)
        Hub.sink = { js -> runOnUiThread { web.evaluateJavascript("onNative($js)", null) } }
        web.loadUrl("file:///android_asset/index.html")
    }

    override fun onDestroy() {
        Hub.sink = null
        super.onDestroy()
    }

    private fun needed(): List<String> {
        val l = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= 31) {
            l.add(Manifest.permission.BLUETOOTH_SCAN)
            l.add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        return l
    }

    private fun granted(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    private fun go() {
        val miss = needed().filter { !granted(it) }.toMutableList()
        if (Build.VERSION.SDK_INT >= 33 && !granted(Manifest.permission.POST_NOTIFICATIONS))
            miss.add(Manifest.permission.POST_NOTIFICATIONS)
        if (miss.isNotEmpty() && !needed().all { granted(it) }) {
            requestPermissions(miss.toTypedArray(), 1); return
        }
        startForegroundService(Intent(this, DashService::class.java).putExtra("connect", true))
    }

    override fun onRequestPermissionsResult(rc: Int, p: Array<out String>, r: IntArray) {
        if (!wantConnect) return
        if (needed().all { granted(it) }) go()
        else Hub.emit(JSONObject().put("t", "status").put("v", "Chưa cấp đủ quyền vị trí/Bluetooth").put("ok", false))
    }

    inner class Bridge {
        @JavascriptInterface fun connect() { runOnUiThread { wantConnect = true; go() } }
        @JavascriptInterface fun disconnect() {
            runOnUiThread {
                wantConnect = false
                Hub.svc?.stopAll()
                stopService(Intent(this@MainActivity, DashService::class.java))
            }
        }
        @JavascriptInterface fun setMode(m: Int) { Hub.svc?.setMode(m) }
        @JavascriptInterface fun status(): String = Hub.lastStatus
        @JavascriptInterface fun keepAwake(on: Boolean) {
            runOnUiThread {
                if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }
}
