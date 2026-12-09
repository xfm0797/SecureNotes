package com.example.securenotes.domain.session

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** 进程内解锁状态。进程被杀后自动回到锁定态，符合"启动密码"语义。 */
@Singleton
class SessionManager @Inject constructor() {
    private val _isUnlocked = MutableStateFlow(false)
    val isUnlocked: StateFlow<Boolean> = _isUnlocked.asStateFlow()

    fun unlock() { _isUnlocked.value = true }
    fun lock() { _isUnlocked.value = false }
}
