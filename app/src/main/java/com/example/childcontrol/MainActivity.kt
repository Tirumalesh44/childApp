package com.example.childcontrol
import android.widget.Toast
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import android.app.AppOpsManager
import android.content.Context
import android.os.Process
class MainActivity : ComponentActivity() {

    private lateinit var projectionManager: MediaProjectionManager

    private val notificationLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            if (granted) {
                requestScreenCapture()
            }
        }

    private val screenCaptureLauncher =
        registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { result ->

            if (result.resultCode == RESULT_OK && result.data != null) {

                val intent = Intent(this, MonitoringService::class.java)
                intent.putExtra("resultCode", result.resultCode)
                intent.putExtra("data", result.data)

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(intent)
                } else {
                    startService(intent)
                }

                // 🔥 Start App Monitor Service
                startService(Intent(this, AppMonitorService::class.java))
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startService(Intent(this, CommandPollingService::class.java))
        startService(Intent(this, AppMonitorService::class.java))
        startService(Intent(this, AppUsageService::class.java))
        openAccessibilitySettings()


        projectionManager =
            getSystemService(MediaProjectionManager::class.java)

        val deviceId = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ANDROID_ID
        )

        val layout = LinearLayout(this)
        layout.orientation = LinearLayout.VERTICAL
        layout.setPadding(40, 200, 40, 40)

        val title = TextView(this)
        title.textSize = 22f
        title.text = "Child Monitoring App"

        val idView = TextView(this)
        idView.textSize = 18f
        idView.text = "\nDevice ID:\n$deviceId"

        layout.addView(title)
        layout.addView(idView)

        setContentView(layout)

        requestNotificationPermission()
        if (!hasUsageAccess()) {
            openUsageAccessSettings()
        }
    }
    fun hasUsageAccess(): Boolean {

        val appOps = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager

        val mode = appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            packageName
        )

        return mode == AppOpsManager.MODE_ALLOWED
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {

            if (ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            ) {
                requestScreenCapture()
            } else {
                notificationLauncher.launch(
                    Manifest.permission.POST_NOTIFICATIONS
                )
            }

        } else {
            requestScreenCapture()
        }
    }
    fun openUsageAccessSettings() {

        val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
        startActivity(intent)

    }
    private fun openAccessibilitySettings() {

        Toast.makeText(
            this,
            "Enable ChildControl in Accessibility to start protection",
            Toast.LENGTH_LONG
        ).show()

        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        startActivity(intent)

    }
    private fun requestScreenCapture() {
        val intent = projectionManager.createScreenCaptureIntent()
        screenCaptureLauncher.launch(intent)
    }
}