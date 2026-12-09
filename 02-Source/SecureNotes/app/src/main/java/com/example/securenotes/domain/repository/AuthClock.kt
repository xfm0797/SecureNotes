package com.example.securenotes.domain.repository

/** 时间源端口：领域层获取「当前时间」的唯一入口，便于测试锁定退避与倒计时。 */
fun interface AuthClock {
    fun now(): Long
}
