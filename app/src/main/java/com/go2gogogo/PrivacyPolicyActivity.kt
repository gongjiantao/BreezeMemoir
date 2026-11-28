package com.go2gogogo

import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.text.HtmlCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

/** 应用内隐私政策：纯文字排版，简洁正式 */
class PrivacyPolicyActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_privacy_policy)

        WindowCompat.getInsetsController(window, window.decorView).apply {
            val night = (resources.configuration.uiMode and
                android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES
            isAppearanceLightStatusBars = !night
            isAppearanceLightNavigationBars = !night
        }

        val header = findViewById<View>(R.id.privacyHeader)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.privacyRoot)) { _, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            header.setPadding(
                header.paddingStart,
                systemBars.top + (20 * resources.displayMetrics.density).toInt(),
                header.paddingEnd,
                header.paddingBottom
            )
            insets
        }

        findViewById<TextView>(R.id.privacyBody).text = HtmlCompat.fromHtml(
            getString(R.string.privacy_policy_body),
            HtmlCompat.FROM_HTML_MODE_LEGACY
        )
    }
}
