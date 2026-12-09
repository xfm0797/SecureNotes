package com.example.securenotes

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.example.securenotes.data.preferences.SecurityPreferences
import com.example.securenotes.domain.session.SessionManager
import com.example.securenotes.ui.navigation.AppNavigation
import com.example.securenotes.ui.theme.SecureNotesTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject lateinit var session: SessionManager
    @Inject lateinit var prefs: SecurityPreferences

    private var backgroundAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        // 私密笔记：禁止系统截屏与「最近任务」卡片预览，防止锁屏状态下的明文泄露。
        // 注意：这同时禁用了用户主动截屏，属于安全优先的刻意取舍。
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)

        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStop(owner: LifecycleOwner) {
                backgroundAt = System.currentTimeMillis()
            }

            override fun onStart(owner: LifecycleOwner) {
                val timeout = prefs.autoLockSeconds
                if (timeout > 0L && backgroundAt > 0L &&
                    System.currentTimeMillis() - backgroundAt >= timeout * 1000L
                ) {
                    session.lock()
                }
                backgroundAt = 0L
            }
        })

        setContent {
            SecureNotesTheme {
                AppNavigation(session = session)
            }
        }
    }
}
