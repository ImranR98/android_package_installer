package com.android_package_installer

import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import android.util.Log

internal class MethodCallHandler(private val installer: Installer) : MethodChannel.MethodCallHandler {
    companion object {
        lateinit var callResult: MethodChannel.Result
        fun resultSuccess(data: Any) {
            if (!::callResult.isInitialized) return
            try {
                callResult.success(data)
            } catch (_: IllegalStateException) {
                // Reply already submitted from a previous session commit intent
            }
        }

        fun nothing() {
            callResult.notImplemented()
        }

        /*
        fun resultError(s0: String, s1: String, o: Any) {
            callResult.error(s0, s1, o)
        }
        */
    }

    override fun onMethodCall(call: MethodCall, result: MethodChannel.Result) {
        callResult = result
        when (call.method) {
            "installApk" -> {
                try {
                    val apkFilePaths = call.argument<String>("apkFilePath")!!.split(",").map { it.trim() }.toTypedArray()
                    installer.installPackage(apkFilePaths, call.argument<Number>("gentleUpdateTimeoutMillis")?.toLong())
                } catch (e: Exception) {
                    Log.e("E0", e.toString())
                    resultSuccess(installStatusUnknown)
                }
            }
            else -> {
                nothing()
            }
        }
    }
}
