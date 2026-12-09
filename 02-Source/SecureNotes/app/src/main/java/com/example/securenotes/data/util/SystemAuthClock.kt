package com.example.securenotes.data.util

import com.example.securenotes.domain.repository.AuthClock
import javax.inject.Inject
import javax.inject.Singleton

/** 生产环境时间源：系统墙钟。 */
@Singleton
class SystemAuthClock @Inject constructor() : AuthClock {
    override fun now(): Long = System.currentTimeMillis()
}
