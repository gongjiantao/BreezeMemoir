package com.go2gogogo

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

/** 关于页面：版本信息、开发者与联系方式 */
class AboutActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_about)

        WindowCompat.getInsetsController(window, window.decorView).apply {
            val night = (resources.configuration.uiMode and
                android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES
            isAppearanceLightStatusBars = !night
            isAppearanceLightNavigationBars = !night
        }

        val header = findViewById<View>(R.id.aboutHeader)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.aboutRoot)) { _, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            header.setPadding(
                header.paddingStart,
                systemBars.top + (20 * resources.displayMetrics.density).toInt(),
                header.paddingEnd,
                header.paddingBottom
            )
            insets
        }

        val version = runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName
        }.getOrNull().orEmpty()
        findViewById<TextView>(R.id.aboutVersion).text =
            getString(R.string.about_version, version)

        findViewById<View>(R.id.rowEmail).setOnClickListener {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(
                ClipData.newPlainText("email", getString(R.string.about_email_value))
            )
            Toast.makeText(this, R.string.about_email_copied, Toast.LENGTH_SHORT).show()
        }

        findViewById<View>(R.id.rowGithub).setOnClickListener {
            val result = runCatching {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(getString(R.string.about_github_url))))
            }
            if (result.isFailure) {
                Toast.makeText(this, R.string.about_link_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }
}
