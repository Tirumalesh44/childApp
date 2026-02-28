package com.example.childcontrol

import android.app.*
import android.app.usage.UsageStatsManager
import android.content.Intent
import android.os.*
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import java.net.HttpURLConnection
import java.net.URL

class AppMonitorService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var lastApp: String? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {

        startForeground(2, buildNotification())

        handler.post(object : Runnable {
            override fun run() {
                checkForegroundApp()
                handler.postDelayed(this, 2000)
            }
        })

        return START_STICKY
    }

    private fun checkForegroundApp() {

        val usm = getSystemService(USAGE_STATS_SERVICE) as UsageStatsManager
        val time = System.currentTimeMillis()

        val stats = usm.queryUsageStats(
            UsageStatsManager.INTERVAL_DAILY,
            time - 10000,
            time
        )

        if (stats.isNullOrEmpty()) return

        val recentApp = stats.maxByOrNull { it.lastTimeUsed }?.packageName ?: return

        if (recentApp != lastApp) {
            lastApp = recentApp
            Log.d("APP_MONITOR", "Foreground App: $recentApp")
            sendToBackend(recentApp)
        }
    }

    private fun sendToBackend(packageName: String) {

        Thread {
            try {
                val deviceId = Settings.Secure.getString(
                    applicationContext.contentResolver,
                    Settings.Secure.ANDROID_ID
                )
                Log.d("DEVICE_ID", "Sending device ID: $deviceId")

                val url = URL("https://parental-nsfw-cloud.onrender.com/app-event")
                val conn = url.openConnection() as HttpURLConnection

                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")

                val json = """
                    {
                        "device_id": "$deviceId",
                        "package_name": "$packageName"
                    }
                """.trimIndent()

                conn.outputStream.write(json.toByteArray())
                conn.outputStream.flush()

                Log.d("APP_MONITOR", "Sent app event: $packageName")

            } catch (e: Exception) {
                Log.e("APP_MONITOR", "Error", e)
            }
        }.start()
    }

    private fun buildNotification(): Notification =
        NotificationCompat.Builder(this, "monitoring")
            .setContentTitle("App Monitoring Active")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setOngoing(true)
            .build()

    override fun onBind(intent: Intent?) = null
}