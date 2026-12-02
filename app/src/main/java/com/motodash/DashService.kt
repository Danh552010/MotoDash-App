package com.motodash

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.LocationListener
import android.location.LocationManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import org.json.JSONObject
import java.util.UUID

@SuppressLint("MissingPermission")
class DashService : Service() {
    private val h = Handler(Looper.getMainLooper())
    private var gatt: BluetoothGatt? = null
    private var modeC: BluetoothGattCharacteristic? = null
    private var gpsC: BluetoothGattCharacteristic? = null
    private var want = false
    private var lastKmh = -1f
    private var lastTs = 0L
    private lateinit var lm: LocationManager

    private fun u(n: Int) = UUID.fromString("12345678-1234-1234-1234-12345678900$n")

    override fun onCreate() {
        super.onCreate()
        Hub.svc = this
        lm = getSystemService(LocationManager::class.java)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("md", "MotoDash", NotificationManager.IMPORTANCE_LOW))
        val pi = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, "md")
            .setContentTitle("MotoDash đang chạy")
            .setContentText("Giữ kết nối ESP32 và GPS")
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentIntent(pi).setOngoing(true).build()
        startForeground(
            1, n,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION or ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        )
    }

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        if (i?.getBooleanExtra("connect", false) == true) startAll()
        return START_NOT_STICKY
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onDestroy() {
        stopAll()
        Hub.svc = null
        super.onDestroy()
    }

    private fun status(t: String, ok: Boolean) {
        Hub.lastStatus = t
        Hub.emit(JSONObject().put("t", "status").put("v", t).put("ok", ok))
    }

    fun startAll() {
        if (want) return
        want = true
        startScan()
        try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, locL, Looper.getMainLooper())
        } catch (e: Exception) {
            Hub.emit(JSONObject().put("t", "gps").put("v", -1.0))
        }
        h.post(tick)
    }

    fun stopAll() {
        want = false
        h.removeCallbacksAndMessages(null)
        stopScan()
        try { lm.removeUpdates(locL) } catch (e: Exception) {}
        gatt?.close()
        gatt = null; modeC = null; gpsC = null
        status("Đã ngắt kết nối", false)
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!want) return
            if (SystemClock.elapsedRealtime() - lastTs < 3000) sendGps()
            h.postDelayed(this, 1000)
        }
    }

    private val locL = LocationListener { loc ->
        lastKmh = if (loc.hasSpeed()) loc.speed * 3.6f else -1f
        lastTs = SystemClock.elapsedRealtime()
        Hub.emit(JSONObject().put("t", "gps").put("v", lastKmh.toDouble()))
        sendGps()
    }

    private fun sendGps() {
        val g = gatt ?: return
        val c = gpsC ?: return
        if (lastKmh < 0) return
        val n = minOf(65535, Math.round(lastKmh * 10))
        c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        c.value = byteArrayOf((n and 255).toByte(), (n shr 8).toByte())
        g.writeCharacteristic(c)
    }

    fun setMode(m: Int) {
        val g = gatt ?: return
        val c = modeC ?: return
        c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        c.value = byteArrayOf(m.toByte())
        g.writeCharacteristic(c)
    }

    private fun adapter() = getSystemService(BluetoothManager::class.java).adapter

    private fun startScan() {
        val ad = adapter()
        if (ad == null || !ad.isEnabled) {
            status("Hãy bật Bluetooth", false)
            retryLater(); return
        }
        status("Đang tìm MotoDash...", false)
        val s = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        ad.bluetoothLeScanner.startScan(null, s, scanCb)
    }

    private fun stopScan() {
        try { adapter()?.bluetoothLeScanner?.stopScan(scanCb) } catch (e: Exception) {}
    }

    private fun retryLater() {
        h.postDelayed({ if (want && gatt == null) startScan() }, 2500)
    }

    private val scanCb = object : ScanCallback() {
        override fun onScanResult(type: Int, r: ScanResult) {
            if (gatt != null) return
            if (r.scanRecord?.deviceName != "MotoDash") return
            stopScan()
            status("Đang kết nối...", false)
            gatt = r.device.connectGatt(this@DashService, false, gattCb, BluetoothDevice.TRANSPORT_LE)
        }
        override fun onScanFailed(code: Int) {
            status("Lỗi quét BLE: $code", false)
            retryLater()
        }
    }

    private val gattCb = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, st: Int, ns: Int) {
            if (ns == BluetoothProfile.STATE_CONNECTED) {
                g.discoverServices()
            } else if (ns == BluetoothProfile.STATE_DISCONNECTED) {
                g.close()
                if (gatt === g) gatt = null
                modeC = null; gpsC = null
                if (want) {
                    status("Mất kết nối, đang nối lại...", false)
                    retryLater()
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, st: Int) {
            val s = g.getService(u(0))
            val d = s?.getCharacteristic(u(3))
            if (s == null || d == null) {
                status("Không thấy dịch vụ MotoDash", false)
                g.disconnect(); return
            }
            modeC = s.getCharacteristic(u(1))
            gpsC = s.getCharacteristic(u(2))
            g.setCharacteristicNotification(d, true)
            val cc = d.getDescriptor(UUID.fromString("00002902-0000-1000-8000-00805f9b34fb"))
            cc.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            g.writeDescriptor(cc)
            status("Đã kết nối", true)
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            Hub.emit(JSONObject().put("t", "data").put("v", String(c.value)))
        }
    }
}
