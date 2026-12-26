package com.example.util

import android.util.Log
import com.example.BuildConfig

object Logger {
    private const val PREFIX = "NearTalk"

    fun d(tag: String, message: String) {
        if (BuildConfig.DEBUG) {
            Log.d("$PREFIX/$tag", message)
        }
    }

    fun i(tag: String, message: String) {
        Log.i("$PREFIX/$tag", message)
    }

    fun w(tag: String, message: String, throwable: Throwable? = null) {
        if (throwable != null) {
            Log.w("$PREFIX/$tag", message, throwable)
        } else {
            Log.w("$PREFIX/$tag", message)
        }
    }

    fun e(tag: String, message: String, throwable: Throwable? = null) {
        if (throwable != null) {
            Log.e("$PREFIX/$tag", message, throwable)
        } else {
            Log.e("$PREFIX/$tag", message)
        }
    }
}
