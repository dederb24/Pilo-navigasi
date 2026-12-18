package id.pilo.app

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

/** Layar alarm penuh hijau lime. Tampil di atas layar kunci. */
class AlarmActivity : Activity() {

    private var stage = 2
    private lateinit var tvTitle: TextView
    private lateinit var tvSub: TextView
    private lateinit var tvDist: TextView
    private lateinit var btn: android.widget.Button
    private val h = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            refresh()
            h.postDelayed(this, 1000)
        }
    }

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.statusBarColor = Ui.LIME

        stage = intent.getIntExtra("stage", 2)

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(Ui.LIME)
            setPadding(Ui.dp(this@AlarmActivity, 28), Ui.dp(this@AlarmActivity, 64), Ui.dp(this@AlarmActivity, 28), Ui.dp(this@AlarmActivity, 40))
        }
        col.addView(Ui.text(this, "pilo", 22f, Ui.BLACK, true))

        tvTitle = Ui.text(this, "", 46f, Ui.BLACK, true).apply {
            gravity = Gravity.CENTER
            setLineSpacing(0f, 0.95f)
        }
        col.addView(
            tvTitle,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        tvSub = Ui.text(this, "", 22f, Ui.BLACK, true).apply { gravity = Gravity.CENTER }
        col.addView(tvSub, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        tvDist = Ui.text(this, "", 56f, Ui.BLACK, true).apply {
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }
        col.addView(
            tvDist,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Ui.dp(this@AlarmActivity, 12)
                bottomMargin = Ui.dp(this@AlarmActivity, 28)
            }
        )

        btn = Ui.button(this, "", Ui.BLACK, Ui.LIME).apply {
            textSize = 20f
            setOnClickListener { dismissAlarm() }
        }
        col.addView(
            btn,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 72))
        )

        setContentView(col)
        refresh()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        stage = intent.getIntExtra("stage", stage)
        refresh()
    }

    override fun onResume() {
        super.onResume()
        h.post(tick)
    }

    override fun onPause() {
        h.removeCallbacks(tick)
        super.onPause()
    }

    private fun refresh() {
        val dest = if (TripState.destName.isNotBlank()) TripState.destName else "tujuan"
        if (stage >= 2) {
            tvTitle.text = "SIAP-SIAP\nTURUN!"
            tvSub.text = "$dest sudah dekat"
            btn.text = "SUDAH TURUN"
        } else {
            tvTitle.text = "BANGUN!\nSEBENTAR LAGI\nSAMPAI"
            tvSub.text = "Menuju $dest"
            btn.text = "SAYA SUDAH BANGUN"
        }
        val d = TripState.distanceM
        tvDist.text = if (d >= 0) Geo.fmtDistance(d) else ""
    }

    private fun dismissAlarm() {
        startService(
            Intent(this, TripService::class.java)
                .setAction(TripService.ACTION_DISMISS)
                .putExtra("stage", stage)
        )
        finish()
    }
}
