package com.android_package_installer

import android.annotation.TargetApi
import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import java.io.FileInputStream
import java.io.IOException
import android.util.Log
import java.io.File

private const val COMMITTED_SESSION_STALE_MS = 10 * 60 * 1000L
private const val UNCOMMITTED_SESSION_STALE_MS = 31 * 24 * 60 * 60 * 1000L

internal class Installer(private val context: Context, private var activity: Activity?) {
    private val packageManager: PackageManager
        get() = context.packageManager
    private val packageInstaller: PackageInstaller
        get() = packageManager.packageInstaller

    init {
        abortStaleSessions()
    }

    fun setActivity(activity: Activity?) {
        this.activity = activity
    }

    fun installPackage(apkPaths: Array<String>, gentleUpdateTimeoutMillis: Long?) {
        var openedSession: PackageInstaller.Session? = null
        var targetSessionId = -1
        var handedOff = false
        try {
            val created = createSession()
            targetSessionId = created.first
            val session = created.second
            openedSession = session
            for (apkPath in apkPaths) {
                loadAPKFile(apkPath, session)
            }
            try {
                val statusReceiver = createStatusReceiver(targetSessionId)
                if (gentleUpdateTimeoutMillis != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    commitWhenGentle(apkPaths, statusReceiver, gentleUpdateTimeoutMillis, targetSessionId)
                } else {
                    session.commit(statusReceiver)
                }
                handedOff = true
                session.close()
                Log.d("S1", "Session committed successfully.")
            } catch (e: Exception) {
                Log.e("E3", "Error committing session: ${e.message}")
                throw e
            }
        } catch (e: IOException) {
            if (!handedOff) abandonSession(openedSession, targetSessionId)
            throw RuntimeException("IO exception", e)
        } catch (e: Exception) {
            Log.e("E1", e.toString())
            if (!handedOff) abandonSession(openedSession, targetSessionId)
            throw e
        }
    }

    private fun createStatusReceiver(targetSessionId: Int): IntentSender {
        val currentActivity = activity
        val pendingIntent = if (currentActivity != null) {
            val intent = Intent(context, currentActivity.javaClass)
            intent.action = packageInstalledAction
            PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_MUTABLE
            )
        } else {
            val intent = Intent(context, InstallStatusReceiver::class.java)
            intent.action = packageInstalledAction
            PendingIntent.getBroadcast(
                context,
                targetSessionId,
                intent,
                PendingIntent.FLAG_MUTABLE
            )
        }
        return pendingIntent.intentSender
    }

    private fun abandonSession(session: PackageInstaller.Session?, targetSessionId: Int) {
        try {
            if (session != null) {
                session.abandon()
            } else if (targetSessionId != -1) {
                packageInstaller.abandonSession(targetSessionId)
            }
        } catch (e: Exception) {
            Log.e("E6", "Failed to abandon session $targetSessionId: ${e.message}")
            if (session != null && targetSessionId != -1) {
                try {
                    packageInstaller.abandonSession(targetSessionId)
                } catch (fallbackError: Exception) {
                    Log.e("E6", "Fallback abandon failed for session $targetSessionId: ${fallbackError.message}")
                }
            }
        }
    }

    @TargetApi(Build.VERSION_CODES.R)
    private fun abortStaleSessions() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        try {
            val now = System.currentTimeMillis()
            for (info in packageInstaller.mySessions) {
                val age = now - info.getCreatedMillis()
                val stale = if (info.isCommitted) {
                    age >= COMMITTED_SESSION_STALE_MS
                } else {
                    age >= UNCOMMITTED_SESSION_STALE_MS
                }
                if (stale) {
                    abandonOwnedSession(info.sessionId)
                }
            }
        } catch (e: Exception) {
            Log.e("E6", "Failed to inspect install sessions: ${e.message}")
        }
    }

    private fun abandonAllOwnedSessions() {
        try {
            for (info in packageInstaller.mySessions) {
                abandonOwnedSession(info.sessionId)
            }
        } catch (e: Exception) {
            Log.e("E6", "Failed to list install sessions: ${e.message}")
        }
    }

    private fun abandonOwnedSession(targetSessionId: Int) {
        try {
            packageInstaller.abandonSession(targetSessionId)
        } catch (e: Exception) {
            Log.e("E6", "Failed to abandon session $targetSessionId: ${e.message}")
        }
    }

    @TargetApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun commitWhenGentle(
        apkPaths: Array<String>,
        statusReceiver: IntentSender,
        timeoutMillis: Long,
        targetSessionId: Int
    ) {
        val packageName = apkPaths.firstNotNullOf { packageManager.getPackageArchiveInfo(it, 0)?.packageName }
        val callback = Intent(context, GentleUpdateReceiver::class.java)
            .putExtra(PackageInstaller.EXTRA_SESSION_ID, targetSessionId)
            .putExtra(Intent.EXTRA_INTENT, statusReceiver)
        val pendingIntent = PendingIntent.getBroadcast(context, targetSessionId, callback, PendingIntent.FLAG_MUTABLE)
        packageInstaller.waitForInstallConstraints(
            listOf(packageName),
            PackageInstaller.InstallConstraints.GENTLE_UPDATE,
            pendingIntent.intentSender,
            timeoutMillis
        )
    }

    private fun createSession(): Pair<Int, PackageInstaller.Session> {
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            params.setInstallReason(PackageManager.INSTALL_REASON_USER)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            params.setPackageSource(PackageInstaller.PACKAGE_SOURCE_STORE)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            params.setRequestUpdateOwnership(true)
        }
        val createdId = try {
            packageInstaller.createSession(params)
        } catch (e: Exception) {
            Log.e("E2", e.toString())
            if (e is IllegalStateException && e.message?.contains("Too many active sessions", ignoreCase = true) == true) {
                abandonAllOwnedSessions()
                packageInstaller.createSession(params)
            } else {
                throw e
            }
        }
        return try {
            createdId to packageInstaller.openSession(createdId)
        } catch (e: Exception) {
            Log.e("E2", e.toString())
            abandonOwnedSession(createdId)
            throw e
        }
    }

    @Throws(IOException::class)
    private fun loadAPKFile(apkPath: String, session: PackageInstaller.Session) {
        val fileName = File(apkPath).name
        session.openWrite(fileName, 0, -1).use { output ->
            FileInputStream(apkPath).use { input ->
                val buffer = ByteArray(16384)
                var bytesRead: Int
                while (input.read(buffer).also { bytesRead = it } != -1) {
                    output.write(buffer, 0, bytesRead)
                }
                output.flush()
            }
        }
    }
}
