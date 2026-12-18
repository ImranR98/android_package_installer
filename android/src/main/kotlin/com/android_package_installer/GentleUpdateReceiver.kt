package com.android_package_installer

import android.annotation.TargetApi
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageInstaller
import android.content.pm.PackageInstaller.InstallConstraintsResult
import android.os.Build
import android.util.Log

@TargetApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
class GentleUpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val sessionId = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
        val result = intent.getParcelableExtra(PackageInstaller.EXTRA_INSTALL_CONSTRAINTS_RESULT, InstallConstraintsResult::class.java)
        try {
            context.packageManager.packageInstaller.openSession(sessionId).use { session ->
                if (result?.areAllConstraintsSatisfied() == true) {
                    session.commit(intent.getParcelableExtra(Intent.EXTRA_INTENT, IntentSender::class.java)!!)
                } else {
                    session.abandon()
                }
            }
        } catch (e: Exception) {
            Log.e("E4", "Gentle update of session $sessionId failed: ${e.message}")
            if (sessionId != -1) {
                try {
                    context.packageManager.packageInstaller.abandonSession(sessionId)
                } catch (abandonError: Exception) {
                    Log.e("E4", "Failed to abandon session $sessionId: ${abandonError.message}")
                }
            }
        }
    }
}
