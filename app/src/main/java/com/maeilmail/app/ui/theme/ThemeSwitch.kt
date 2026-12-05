package com.maeilmail.app.ui.theme

import android.app.UiModeManager
import android.content.Context
import android.os.Build
import com.maeilmail.app.data.Settings

/**
 * 화면 테마(시스템 설정 / 라이트 / 다크)를 바꾼다. 앱 화면(Compose)은 Settings.theme을 보고 곧바로 색을 바꾸고,
 * 창 배경·상태 표시줄 아이콘 색은 MainActivity가 따라 바꾼다.
 * 안드로이드 12 이상은 앱별 다크 모드(UiModeManager.setApplicationNightMode)도 바꾼다. 시스템이 이 값을 기억해,
 * 다음에 앱을 열 때 시작 화면처럼 리소스(values-night)를 쓰는 곳도 고른 테마로 뜬다.
 * 이때 앱 화면을 다시 만들지는 않는다 (AndroidManifest의 configChanges="uiMode"): 다시 만들면 그사이 화면 전체가 검게 반짝였다.
 */
object ThemeSwitch {
    fun set(context: Context, theme: Settings.Theme) {
        Settings.get(context).setTheme(theme)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(UiModeManager::class.java).setApplicationNightMode(
                when (theme) {
                    Settings.Theme.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
                    Settings.Theme.LIGHT -> UiModeManager.MODE_NIGHT_NO
                    Settings.Theme.DARK -> UiModeManager.MODE_NIGHT_YES
                },
            )
        }
    }
}
