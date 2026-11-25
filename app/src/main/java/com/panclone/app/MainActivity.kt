package com.panclone.app

import android.content.Intent
import android.net.Uri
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
import com.panclone.app.ui.screen.files.PendingPicker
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
            AppTheme(themeMode = themeMode) {
                AppRoot(
                    themeMode = themeMode,
                    onThemeModeChange = { session.themeMode = it; themeMode = it },
                )
            }
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_PICK && resultCode == RESULT_OK) {
            val uris = mutableListOf<Uri>()
            data?.clipData?.let { clip ->
                for (i in 0 until clip.itemCount) uris.add(clip.getItemAt(i).uri)
            }
            data?.data?.let { uris.add(it) }
            PendingPicker.deliver(uris)
        }
    }

    companion object {
        const val REQUEST_PICK = 1001
    }
}
