package com.example.childcontrol

import android.app.Activity
import android.os.Bundle
import android.view.WindowManager

class LockOverlayActivity : Activity() {

    companion object {
        private var instance: LockOverlayActivity? = null

        fun finishIfRunning(){
            instance?.finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        instance = this

        window.addFlags(
            WindowManager.LayoutParams.FLAG_FULLSCREEN or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        )

        setContentView(R.layout.activity_lock)
    }

    override fun onBackPressed() {
        // disable
    }
}