package com.go2gogogo

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate

/** 冷启动时先应用保存的深浅色模式，避免首屏闪烁 */
class MemoApp : Application() {

    override fun onCreate() {
        super.onCreate()
        val mode = getSharedPreferences("app_prefs", MODE_PRIVATE)
            .getInt("night_mode_v2", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        AppCompatDelegate.setDefaultNightMode(mode)
    }
}
