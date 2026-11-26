package com.panclone.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import com.panclone.app.ui.AppRoot
import com.panclone.app.ui.theme.AppTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val session = (application as App).session

        // 诊断：启动即把登录态与一次取链测试结果写进日志（供 adb 读取）
        if (intent?.getBooleanExtra("diag", false) == true) {
            com.panclone.app.data.net.Diag.run(this)
        }

        setContent {
            var themeMode by remember { mutableStateOf(session.themeMode) }
            // 夜间模式：系统状态栏/导航栏图标用浅色（否则深底上看不清）
            androidx.compose.runtime.LaunchedEffect(themeMode) {
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                controller.isAppearanceLightStatusBars = themeMode != com.panclone.app.data.model.ThemeMode.DARK
                controller.isAppearanceLightNavigationBars = themeMode != com.panclone.app.data.model.ThemeMode.DARK
            }
            AppTheme(themeMode = themeMode) {
                AppRoot(
                    themeMode = themeMode,
                    onThemeModeChange = { session.themeMode = it; themeMode = it },
                )
            }
        }
    }

}
