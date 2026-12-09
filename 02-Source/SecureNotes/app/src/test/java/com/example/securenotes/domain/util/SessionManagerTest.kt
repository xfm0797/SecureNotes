package com.example.securenotes.domain.util

import com.example.securenotes.domain.session.SessionManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionManagerTest {
    @Test fun `初始为锁定态`() {
        assertFalse(SessionManager().isUnlocked.value)
    }

    @Test fun `unlock与lock切换状态`() {
        val session = SessionManager()
        session.unlock()
        assertTrue(session.isUnlocked.value)
        session.lock()
        assertFalse(session.isUnlocked.value)
    }
}
