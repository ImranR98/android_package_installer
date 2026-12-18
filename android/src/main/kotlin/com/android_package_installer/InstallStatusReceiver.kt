package com.android_package_installer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.util.Log

class InstallStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val sessionId = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
            if (sessionId != -1) {
                try {
                    context.packageManager.packageInstaller.abandonSession(sessionId)
                } catch (e: Exception) {
                    Log.e("E5", "Failed to abandon background session $sessionId: ${e.message}")
                }
            }
            MethodCallHandler.resultSuccess(PackageInstaller.STATUS_FAILURE_ABORTED)
            return
        }
        MethodCallHandler.resultSuccess(status)
    }
}
