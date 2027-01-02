package com.osudroid.android

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.osudroid.app.R

/**
 * Shows the crash of the game's last start ([StartupCrash]), to copy it or share it. The only screen of the game made
 * with Android's views, as the engine may be what crashes, in a process the game's crashes don't end.
 */
class StartupCrashActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val report = intent.getStringExtra(EXTRA_REPORT).orEmpty()
        val padding = (16 * resources.displayMetrics.density).toInt()

        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true

            addView(TextView(context).apply {
                setText(R.string.startup_crash_title)
                textSize = 20f
                setPadding(padding, padding, padding, 0)
            })
            addView(TextView(context).apply {
                setText(R.string.startup_crash_message)
                setPadding(padding, padding / 2, padding, padding / 2)
            })
            addView(ScrollView(context).apply {
                addView(TextView(context).apply {
                    text = report
                    textSize = 11f
                    typeface = Typeface.MONOSPACE
                    setTextIsSelectable(true)
                    setPadding(padding, 0, padding, padding)
                })
            }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

            addView(LinearLayout(context).apply {
                gravity = Gravity.END
                setPadding(padding, 0, padding, 0)

                fun button(text: Int, onClick: () -> Unit) = addView(Button(context, null, android.R.attr.borderlessButtonStyle).apply {
                    setText(text)
                    setOnClickListener { onClick() }
                })
                button(R.string.startup_crash_copy) { copy(report) }
                button(R.string.startup_crash_share) { share(report) }
                button(R.string.startup_crash_close) { finish() }
            }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        })
    }

    private fun copy(report: String) {
        getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(title, report))
    }

    private fun share(report: String) {
        val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, title).putExtra(Intent.EXTRA_TEXT, report)
        startActivity(Intent.createChooser(intent, null))
    }


    companion object {

        private const val EXTRA_REPORT = "report"

        fun show(context: Context, report: String) = context.startActivity(
            Intent(context, StartupCrashActivity::class.java)
                .putExtra(EXTRA_REPORT, report)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
    }
}
