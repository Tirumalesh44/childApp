package com.example.childcontrol

import android.app.*
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.*
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import org.json.JSONObject
import android.content.pm.ServiceInfo

class AppMonitorService : Service() {

    companion object {
        var deviceLocked = false
    }

    private val handler = Handler(Looper.getMainLooper())
    private val client = OkHttpClient()

    private var blockedApps: List<String> = listOf()

    private var currentApp: String? = null
    private var sessionStart: Long = System.currentTimeMillis()

    private var lockTriggered = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                1,
                buildNotification(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(1, buildNotification())
        }

        fetchBlockedApps()

        handler.post(object : Runnable {
            override fun run() {
                checkForegroundApp()
                handler.postDelayed(this, 8000)
            }
        })

        handler.post(object : Runnable {
            override fun run() {
                fetchBlockedApps()
                handler.postDelayed(this, 30000)
            }
        })

        return START_NOT_STICKY
    }

    private fun checkForegroundApp() {

        if (deviceLocked) {

            if (!lockTriggered) {
                goHome()
                lockTriggered = true
            }

            return

        } else {
            lockTriggered = false
        }

        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager

        val end = System.currentTimeMillis()
        val start = end - 15000

        val stats = usm.queryUsageStats(
            UsageStatsManager.INTERVAL_DAILY,
            start,
            end
        )

        if (stats.isNullOrEmpty()) return

        val recentApp = stats.maxByOrNull { it.lastTimeUsed }?.packageName ?: return

        if (
            recentApp.contains("launcher") ||
            recentApp.contains("systemui") ||
            recentApp == packageName
        ) {
            return
        }

        Log.d("APP", "Current: $recentApp")

        val now = System.currentTimeMillis()

        // First detected app
        if (currentApp == null) {
            currentApp = recentApp
            sessionStart = now
            return
        }

        // App changed
        if (recentApp != currentApp) {

            val duration = (now - sessionStart) / 1000

            if (duration >= 10) {

                sendUsage(
                    packageName = currentApp!!,
                    start = sessionStart,
                    end = now,
                    duration = duration
                )

                Log.d("USAGE", "Sent $currentApp for $duration sec")
            }

            currentApp = recentApp
            sessionStart = now
        }

        // 🔧 Safety flush every 60 seconds
        val runningDuration = (now - sessionStart) / 1000

        if (runningDuration >= 60) {

            sendUsage(
                packageName = currentApp!!,
                start = sessionStart,
                end = now,
                duration = runningDuration
            )

            Log.d("USAGE", "Periodic flush $currentApp $runningDuration sec")

            sessionStart = now
        }
    }

    private fun sendUsage(
        packageName: String,
        start: Long,
        end: Long,
        duration: Long
    ) {

        Thread {

            try {

                val deviceId = Settings.Secure.getString(
                    contentResolver,
                    Settings.Secure.ANDROID_ID
                )

                val json = JSONObject()

                json.put("device_id", deviceId)
                json.put("package_name", packageName)
                json.put("started_at", start)
                json.put("ended_at", end)
                json.put("duration_seconds", duration)

                val body = RequestBody.create(
                    "application/json".toMediaTypeOrNull(),
                    json.toString()
                )

                val request = Request.Builder()
                    .url("https://parental-nsfw-cloud.onrender.com/app-usage")

                     .post(body)
                    .build()

                val response = client.newCall(request).execute()

                val responseBody = response.body?.string() ?: ""

                Log.d("USAGE_API", "HTTP ${response.code} → $responseBody")

            } catch (e: Exception) {

                Log.e("USAGE", "Error sending usage", e)

            }

        }.start()
    }

    private fun goHome() {

        val intent = Intent(Intent.ACTION_MAIN)
        intent.addCategory(Intent.CATEGORY_HOME)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK

        startActivity(intent)
    }

    private fun fetchBlockedApps() {

        Thread {

            try {

                val deviceId = Settings.Secure.getString(
                    contentResolver,
                    Settings.Secure.ANDROID_ID
                )

                val url = "https://parental-nsfw-cloud.onrender.com/blocked-apps/$deviceId"

                Log.d("API_CALL", "GET $url")

                val request = Request.Builder()
                    .url(url)
                    .build()

                val response = client.newCall(request).execute()

                val body = response.body?.string() ?: ""

                Log.d("BLOCKED_API", "HTTP ${response.code} → $body")

                if (!response.isSuccessful) return@Thread

                val json = JSONObject(body)

                val arr = json.getJSONArray("blocked_apps")

                val list = mutableListOf<String>()

                for (i in 0 until arr.length()) {
                    list.add(arr.getString(i))
                }

                blockedApps = list

                Log.d("BLOCKED_APPS", blockedApps.toString())

            } catch (e: Exception) {

                Log.e("BLOCK_FETCH", "Error", e)

            }

        }.start()
    }

    private fun buildNotification(): Notification {

        val channelId = "monitor"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {

            val channel = NotificationChannel(
                channelId,
                "Monitoring",
                NotificationManager.IMPORTANCE_LOW
            )

            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }

        return NotificationCompat.Builder(this, channelId)
            .setContentTitle("Child Monitoring Active")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setOngoing(true)
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}