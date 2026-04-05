package com.example.childcontrol

import android.annotation.SuppressLint
import android.app.Service
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.provider.Settings
import okhttp3.*
import org.json.JSONObject
import java.io.IOException
import android.os.Looper
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody

class CommandPollingService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private val client = OkHttpClient()

    private val backend = "https://parental-nsfw-cloud.onrender.com"

    private val pollRunnable = object : Runnable {
        override fun run() {
            checkForCommand()
            handler.postDelayed(this, 5000) // every 5 seconds
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {

        handler.post(pollRunnable)

        return START_STICKY
    }

    private fun checkForCommand() {

        @SuppressLint("HardwareIds")
        val deviceId = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ANDROID_ID
        )

        val request = Request.Builder()
            .url("$backend/commands/pending/$deviceId")
            .get()
            .build()

        client.newCall(request).enqueue(object : Callback {

            override fun onFailure(call: Call, e: IOException) {
                // ignore errors
            }

            override fun onResponse(call: Call, response: Response) {

                val body = response.body?.string() ?: return

                try {

                    if(body.isEmpty()) return

                    val json = JSONObject(body)

                    val commandObj = json.optJSONObject("command")

                    if (commandObj != null) {

                        val commandId = commandObj.getInt("id")
                        val commandType = commandObj.getString("command_type")

                        if (commandType == "LOCK") {

                            AppMonitorService.deviceLocked = true

                            val intent = Intent(applicationContext, LockOverlayActivity::class.java)
                            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            startActivity(intent)
                        }

                        if (commandType == "UNLOCK") {

                            AppMonitorService.deviceLocked = false

                            LockOverlayActivity.finishIfRunning()
                        }

                        markExecuted(commandId)
                    }

                } catch (e: Exception) {

                    e.printStackTrace()
                }
            }
        })
    }

    private fun markExecuted(commandId: Int) {

        val json = JSONObject()

        json.put("command_id", commandId)

        val body = json.toString()
            .toRequestBody("application/json".toMediaType())

        val request = Request.Builder()
            .url("$backend/commands/executed")
            .post(body)
            .build()

        client.newCall(request).enqueue(object : Callback {

            override fun onFailure(call: Call, e: IOException) {}

            override fun onResponse(call: Call, response: Response) {}

        })
    }

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }
}