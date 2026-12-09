package com.example.securenotes.data.util

import android.util.Log

/**
 * 日志出口：日志写入失败不应影响主流程（也不应在纯 JVM 单测中因 android.util.Log
 * 未 mock 而中断被测逻辑）。用 runCatching 隔离平台调用。
 */
object AppLogger {
    fun w(tag: String, message: String, throwable: Throwable? = null) {
        runCatching {
            if (throwable != null) Log.w(tag, message, throwable) else Log.w(tag, message)
        }
    }
}
