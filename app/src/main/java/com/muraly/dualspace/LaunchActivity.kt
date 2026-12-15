package com.muraly.dualspace

import android.app.Activity
import android.os.Bundle
import android.widget.Toast

/** Invisible activity behind home-screen shortcuts: starts the clone and closes. */
class LaunchActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pkg = intent.getStringExtra(EXTRA_PKG)
        if (pkg.isNullOrEmpty() || !Engine.launch(pkg)) {
            Toast.makeText(this, R.string.launch_failed, Toast.LENGTH_LONG).show()
        }
        finish()
    }

    companion object {
        const val EXTRA_PKG = "pkg"
    }
}
