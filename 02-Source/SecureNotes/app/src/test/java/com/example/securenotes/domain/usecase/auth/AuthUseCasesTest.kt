package com.example.securenotes.domain.usecase.auth

import com.example.securenotes.domain.repository.AuthClock
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** 可控时钟：测试内手动推进，精准验证锁定与退避。 */
class TestClock(var current: Long = 10_000L) : AuthClock {
    override fun now(): Long = current
    fun advance(delta: Long) { current += delta }
}

class AuthUseCasesTest {

    private lateinit var hasher: FakePasswordHasher
    private lateinit var store: FakeCredentialStore
    private lateinit var clock: TestClock
    private lateinit var setup: SetupPasswordUseCase
    private lateinit var verify: VerifyPasswordUseCase
    private lateinit var lockoutState: LockoutStateUseCase

    @Before
    fun setUp() {
        hasher = FakePasswordHasher()
        store = FakeCredentialStore()
        clock = TestClock()
        setup = SetupPasswordUseCase(hasher, store)
        verify = VerifyPasswordUseCase(hasher, store, clock)
        lockoutState = LockoutStateUseCase(store, clock)
        setup("Abc123".toCharArray()).getOrThrow() // 6 位字母数字
    }

    // ── 密码策略 ──────────────────────────────────────────────

    @Test fun `密码策略 6-12 位字母数字`() {
        assertFalse(PasswordPolicy.isValidPassword("Abc12"))     // 5 位太短
        assertTrue(PasswordPolicy.isValidPassword("Abc123"))     // 6 位
        assertTrue(PasswordPolicy.isValidPassword("Abcdefghijkl"))// 12 位
        assertFalse(PasswordPolicy.isValidPassword("Abcdefghijklm")) // 13 位太长
        assertFalse(PasswordPolicy.isValidPassword("Abc@12"))     // 含特殊字符
        assertTrue(PasswordPolicy.isValidPassword("123456"))      // 纯数字仍允许
    }

    @Test fun `设置密码拒绝非法强度`() {
        assertTrue(setup("abc".toCharArray()).isFailure)
        assertTrue(setup("Abc@12".toCharArray()).isFailure)
    }

    @Test fun `设置密码后密码数组被擦除`() {
        val pw = "Newpass1".toCharArray()
        setup(pw).getOrThrow()
        assertArrayEquals(charArrayOf('\u0000', '\u0000', '\u0000', '\u0000', '\u0000', '\u0000', '\u0000', '\u0000'), pw)
    }

    // ── 校验与失败计数 ────────────────────────────────────────

    @Test fun `正确密码解锁并清零退避`() {
        store.failedAttempts = 3
        store.lockoutLevel = 2
        assertEquals(PasswordResult.Success, verify("Abc123".toCharArray()))
        assertEquals(0, store.failedAttempts)
        assertEquals(0, store.lockoutLevel)
    }

    @Test fun `错误密码递减剩余次数`() {
        assertEquals(PasswordResult.Failure(4), verify("wrong1".toCharArray()))
        assertEquals(PasswordResult.Failure(3), verify("wrong1".toCharArray()))
        assertEquals(2, store.failedAttempts)
    }

    // ── 指数退避 30s → 60s → 300s ────────────────────────────

    @Test fun `第5次失败锁定30秒`() {
        repeat(5) { verify("wrong1".toCharArray()) }
        val result = verify("wrong1".toCharArray())
        assertTrue(result is PasswordResult.Locked)
        // 锁定已触发，剩余时间不超过 30s
        assertTrue((result as PasswordResult.Locked).remainingMillis <= 30_000L)
        assertEquals(1, store.lockoutLevel)
        assertTrue(store.lockoutUntil > clock.now())
    }

    @Test fun `锁定期内直接拒绝且时间不变`() {
        repeat(5) { verify("wrong1".toCharArray()) }
        val until = store.lockoutUntil
        val result = verify("Abc123".toCharArray()) // 即使密码正确也拒绝
        assertTrue(result is PasswordResult.Locked)
        assertEquals(until, store.lockoutUntil)
    }

    @Test fun `退避逐级升级到60秒与300秒并封顶`() {
        // 第 1 轮锁定：30s
        repeat(5) { verify("wrong1".toCharArray()) }
        assertEquals(1, store.lockoutLevel)
        advancePastLock()

        // 第 2 轮锁定：60s
        repeat(5) { verify("wrong1".toCharArray()) }
        assertEquals(2, store.lockoutLevel)
        advancePastLock()

        // 第 3 轮锁定：300s
        repeat(5) { verify("wrong1".toCharArray()) }
        assertEquals(2, store.lockoutLevel) // 已封顶
        val until = store.lockoutUntil
        assertTrue(until - clock.now() <= 300_000L)
        assertTrue(until - clock.now() > 60_000L)
    }

    @Test fun `锁定时间自然结束后可重试`() {
        repeat(5) { verify("wrong1".toCharArray()) }
        advancePastLock()
        assertEquals(0, lockoutState()) // 时间已过，返回 0
        assertEquals(PasswordResult.Failure(4), verify("wrong1".toCharArray()))
    }

    @Test fun `成功解锁重置退避等级`() {
        repeat(5) { verify("wrong1".toCharArray()) }
        advancePastLock()
        assertEquals(PasswordResult.Success, verify("Abc123".toCharArray()))
        assertEquals(0, store.lockoutLevel)
    }

    private fun advancePastLock() {
        clock.advance(store.lockoutUntil - clock.now() + 1)
    }
}
