package com.classicfoo.lumines

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var gameView: LuminesView
    private lateinit var updateManager: AppUpdateManager

    companion object {
        private const val INSTALL_PERMISSION_REQUEST = 4107
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        updateManager = AppUpdateManager(this, ::onUpdateState)
        gameView = LuminesView(this, ::checkForUpdates)
        val root = FrameLayout(this)
        root.setBackgroundResource(R.drawable.game_background)
        root.addView(
            gameView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        setContentView(root)
        hideSystemBars()
    }

    override fun onResume() {
        super.onResume()
        hideSystemBars()
        if (::gameView.isInitialized) gameView.resumeFromLifecycle()
    }

    override fun onPause() {
        if (::gameView.isInitialized) gameView.pauseForLifecycle()
        super.onPause()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == INSTALL_PERMISSION_REQUEST) {
            updateManager.onInstallPermissionFlowReturned()
        }
    }

    override fun onDestroy() {
        if (::updateManager.isInitialized) updateManager.close()
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    @Suppress("DEPRECATION")
    private fun hideSystemBars() {
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            )
    }

    private fun checkForUpdates() {
        updateManager.checkForUpdates()
    }

    private fun onUpdateState(state: AppUpdateManager.State) {
        if (isFinishing || isDestroyed) return
        when (state) {
            AppUpdateManager.State.Checking -> gameView.setUpdateButtonLabel("CHECKING…")
            AppUpdateManager.State.Downloading -> gameView.setUpdateButtonLabel("DOWNLOADING…")
            AppUpdateManager.State.Idle -> gameView.setUpdateButtonLabel("CHECK FOR UPDATES")
            AppUpdateManager.State.UpToDate -> {
                gameView.setUpdateButtonLabel("CHECK FOR UPDATES")
                Toast.makeText(this, "Lumines is up to date.", Toast.LENGTH_SHORT).show()
            }
            is AppUpdateManager.State.UpdateAvailable -> {
                gameView.setUpdateButtonLabel("CHECK FOR UPDATES")
                AlertDialog.Builder(this)
                    .setTitle("Update available")
                    .setMessage("Lumines ${state.release.versionName} is available. Install it now?")
                    .setPositiveButton("INSTALL") { _, _ -> updateManager.downloadAndInstall(state.release) }
                    .setNegativeButton("NOT NOW", null)
                    .show()
            }
            AppUpdateManager.State.InstallPermissionRequired -> {
                gameView.setUpdateButtonLabel("CHECK FOR UPDATES")
                AlertDialog.Builder(this)
                    .setTitle("Allow updates")
                    .setMessage("Android needs permission to install updates downloaded by Lumines. Continue to the system setting?")
                    .setPositiveButton("OPEN SETTINGS") { _, _ ->
                        val intent = Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:$packageName"),
                        )
                        startActivityForResult(intent, INSTALL_PERMISSION_REQUEST)
                    }
                    .setNegativeButton("CANCEL") { _, _ -> updateManager.cancelPendingInstall() }
                    .setOnCancelListener { updateManager.cancelPendingInstall() }
                    .show()
            }
            AppUpdateManager.State.InstallStarted -> {
                gameView.setUpdateButtonLabel("CHECK FOR UPDATES")
                Toast.makeText(this, "Continue in Android's installer to finish the update.", Toast.LENGTH_LONG).show()
            }
            is AppUpdateManager.State.Failed -> {
                gameView.setUpdateButtonLabel("CHECK FOR UPDATES")
                Toast.makeText(this, state.message, Toast.LENGTH_LONG).show()
            }
        }
    }
}
