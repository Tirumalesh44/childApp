package com.example.childcontrol

import android.app.Service
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.provider.Settings

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Callback
import okhttp3.Call
import okhttp3.Response

import org.json.JSONObject

class AppUsageService : Service() {

    private val handler = Handler()
    private val client = OkHttpClient()

    private val runnable = object : Runnable {
        override fun run() {

            sendUsage()

            handler.postDelayed(this, 15000) // every 15 seconds
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {

        handler.post(runnable)

        return START_STICKY
    }

    private fun sendUsage() {

        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager

        val end = System.currentTimeMillis()
        val start = end - 1000 * 60 * 10   // last 10 minutes

        val stats = usm.queryUsageStats(
            UsageStatsManager.INTERVAL_DAILY,
            start,
            end
        )

        val deviceId = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ANDROID_ID
        )

        stats.forEach {

            if (it.totalTimeInForeground > 0) {

                val json = JSONObject()

                json.put("device_id", deviceId)
                json.put("package_name", it.packageName)
                json.put("started_at", start)
                json.put("ended_at", end)
                json.put("duration_seconds", it.totalTimeInForeground / 1000)

                val body = json.toString()
                    .toRequestBody("application/json".toMediaType())

                val request = Request.Builder()
                    .url("https://parental-nsfw-cloud.onrender.com/app-usage")
                    .post(body)
                    .build()

                client.newCall(request).enqueue(object : Callback {

                    override fun onFailure(call: Call, e: java.io.IOException) {}

                    override fun onResponse(call: Call, response: Response) {
                        response.close()
                    }
                })
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null
}