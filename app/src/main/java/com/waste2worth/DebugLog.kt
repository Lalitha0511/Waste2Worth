package com.waste2worth

import android.util.Log

private val isDebugBuild: Boolean by lazy {
    try {
        val clazz = Class.forName("com.waste2worth.BuildConfig")
        clazz.getField("DEBUG").getBoolean(null)
    } catch (_: Exception) {
        false
    }
}

fun debugLog(tag: String, message: String) {
    if (isDebugBuild) Log.d(tag, message)
}
