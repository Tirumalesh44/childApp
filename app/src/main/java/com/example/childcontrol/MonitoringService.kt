package com.example.childcontrol

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.*
import android.provider.Settings
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL


class MonitoringService : Service() {

    companion object {
        const val CHANNEL_ID = "monitoring"
        const val NOTIF_ID = 1
    }

    private var mediaProjection: MediaProjection? = null
    private var handler: Handler? = null
    private var imageReader: ImageReader? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var captureRunnable: Runnable? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        Log.d("LEVEL6", "Service created")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {

        // 🚨 REQUIRED FOR SDK 34+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIF_ID,
                buildNotification(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIF_ID, buildNotification())
        }

        val resultCode = intent?.getIntExtra("resultCode", Activity.RESULT_CANCELED)
            ?: Activity.RESULT_CANCELED
        val data: Intent? = intent?.getParcelableExtra("data")

        if (resultCode != Activity.RESULT_OK || data == null) {
            Log.d("LEVEL6", "Projection data missing")
            stopSelf()
            return START_NOT_STICKY
        }

        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        mediaProjection = manager.getMediaProjection(resultCode, data)

        mediaProjection?.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                Log.d("LEVEL6", "User stopped projection")
                stopSelf()
            }
        }, Handler(Looper.getMainLooper()))

        setupCapture()

        return START_STICKY
    }

    private fun setupCapture() {

        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val metrics = DisplayMetrics()
        wm.defaultDisplay.getRealMetrics(metrics)

        imageReader = ImageReader.newInstance(
            metrics.widthPixels,
            metrics.heightPixels,
            PixelFormat.RGBA_8888,
            2
        )

        virtualDisplay = mediaProjection?.createVirtualDisplay(
            "screen_capture",
            metrics.widthPixels,
            metrics.heightPixels,
            metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader!!.surface,
            null,
            null
        )

        handler = Handler(Looper.getMainLooper())

        captureRunnable = object : Runnable {
            override fun run() {
                captureFrame()
                handler?.postDelayed(this, 1000)
            }
        }

        handler?.post(captureRunnable!!)

        Log.d("LEVEL6", "Capture loop started")
    }

    private fun captureFrame() {

        val image = imageReader?.acquireLatestImage() ?: return

        try {
            val plane = image.planes[0]
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = rowStride - pixelStride * image.width

            val bitmap = Bitmap.createBitmap(
                image.width + rowPadding / pixelStride,
                image.height,
                Bitmap.Config.ARGB_8888
            )

            bitmap.copyPixelsFromBuffer(buffer)

            val croppedBitmap = Bitmap.createBitmap(
                bitmap,
                0,
                0,
                image.width,
                image.height
            )

            Log.d("LEVEL6", "Frame captured")

            sendToBackend(croppedBitmap)

        } catch (e: Exception) {
            Log.e("LEVEL6", "Capture error", e)
        } finally {
            image.close()
        }
    }

    private fun sendToBackend(bitmap: Bitmap) {

        Thread {
            try {
                val deviceId = Settings.Secure.getString(
                    applicationContext.contentResolver,
                    Settings.Secure.ANDROID_ID
                )
                Log.d("DEVICE_ID", "Child Device ID: $deviceId")
                val stream = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, 70, stream)
                val bytes = stream.toByteArray()

                val boundary = "Boundary-" + System.currentTimeMillis()
                val lineEnd = "\r\n"
                val twoHyphens = "--"

                val url = URL("https://parental-nsfw-cloud.onrender.com/analyze-frame")
                val conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.doInput = true
                conn.useCaches = false

                conn.setRequestProperty(
                    "Content-Type",
                    "multipart/form-data; boundary=$boundary"
                )

                val outputStream = conn.outputStream

                // Device ID field
                outputStream.write((twoHyphens + boundary + lineEnd).toByteArray())
                outputStream.write(
                    ("Content-Disposition: form-data; name=\"device_id\"" + lineEnd + lineEnd)
                        .toByteArray()
                )
                outputStream.write(deviceId.toByteArray())
                outputStream.write(lineEnd.toByteArray())

                // File field
                outputStream.write((twoHyphens + boundary + lineEnd).toByteArray())
                outputStream.write(
                    ("Content-Disposition: form-data; name=\"file\"; filename=\"frame.jpg\"" + lineEnd)
                        .toByteArray()
                )
                outputStream.write(("Content-Type: image/jpeg" + lineEnd + lineEnd).toByteArray())
                outputStream.write(bytes)
                outputStream.write(lineEnd.toByteArray())

                // End boundary
                outputStream.write((twoHyphens + boundary + twoHyphens + lineEnd).toByteArray())

                outputStream.flush()
                outputStream.close()

                val responseCode = conn.responseCode
                Log.d("LEVEL6", "Response Code: $responseCode")

                val responseStream = if (responseCode in 200..299) {
                    conn.inputStream
                } else {
                    conn.errorStream
                }

                val response = responseStream.bufferedReader().readText()
                Log.d("LEVEL6", "Backend: $response")

                bitmap.recycle()

            } catch (e: Exception) {
                Log.e("LEVEL6", "Backend error", e)
            }
        }.start()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Monitoring",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Child Monitoring Active")
            .setContentText("Screen monitoring running")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setOngoing(true)
            .build()

    override fun onDestroy() {
        super.onDestroy()

        captureRunnable?.let { handler?.removeCallbacks(it) }

        virtualDisplay?.release()
        imageReader?.close()
        mediaProjection?.stop()

        Log.d("LEVEL6", "Service destroyed")
    }

    override fun onBind(intent: Intent?) = null
}