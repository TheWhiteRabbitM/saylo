package io.paritytech.polkadotapp.app.crash

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** SayLo test aid: shows the stack trace of a crash (runs in its own process) with a copy button. */
class CrashActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val trace = intent.getStringExtra(EXTRA_TRACE).orEmpty()
        val button = Button(this).apply {
            text = "Copia errore (già copiato)"
            setOnClickListener {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("SayLo crash", trace))
                Toast.makeText(context, "Copiato", Toast.LENGTH_SHORT).show()
            }
        }
        val text = TextView(this).apply {
            this.text = trace
            textSize = 12f
            setTextColor(android.graphics.Color.BLACK)
            setTextIsSelectable(true)
            setPadding(24, 24, 24, 24)
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 96, 0, 0)
            setBackgroundColor(android.graphics.Color.WHITE)
            addView(button, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(ScrollView(context).apply { addView(text) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        setContentView(root)
        runCatching {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("SayLo crash", trace))
        }
    }

    companion object {
        const val EXTRA_TRACE = "trace"
    }
}
