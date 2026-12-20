package com.gurkhafury.app.ui.team

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.gurkhafury.app.R
import com.gurkhafury.app.call.Overlay
import kotlin.math.abs

/** A small draggable bubble drawn over other apps (the Chrome tab). Tap it to show or hide the roster card: player / role / hero or gun. */
object RosterOverlay {
  private var wm: WindowManager? = null
  private var bubble: View? = null
  private var card: View? = null

  fun canShow(ctx: Context) = Settings.canDrawOverlays(ctx)

  fun show(ctx: Context, title: String, rows: List<Triple<String, String, String>>) {
    val app = ctx.applicationContext
    if (!canShow(app)) return
    hide()
    val w = app.getSystemService(Context.WINDOW_SERVICE) as WindowManager; wm = w
    val dm = app.resources.displayMetrics
    fun dp(v: Int) = Overlay.dp(app, v)
    fun params(wd: Int) = WindowManager.LayoutParams(wd, WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT)

    // ---- roster card ----
    fun line(a: String, b: String, c: String, head: Boolean) = LinearLayout(app).apply {
      orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(5), 0, dp(5))
      listOf(a to 1.2f, b to 1f, c to 1f).forEach { (t, wt) ->
        addView(TextView(app).apply { text = t; textSize = 13f; setTextColor(if (head) 0xFFFF4655.toInt() else Color.WHITE); maxLines = 2; if (head) setTypeface(typeface, android.graphics.Typeface.BOLD) },
          LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, wt))
      }
    }
    val c = LinearLayout(app).apply {
      orientation = LinearLayout.VERTICAL; visibility = View.GONE
      background = Overlay.card(app, radiusDp = 16); setPadding(dp(14), dp(10), dp(14), dp(10))
      val h = title.split(" / ").let { Triple(it.getOrElse(0) { "Player" }, it.getOrElse(1) { "Role" }, it.getOrElse(2) { "" }) }
      addView(line(h.first, h.second, h.third, true))
      if (rows.isEmpty()) addView(TextView(app).apply { text = "Nobody yet"; setTextColor(0xFFB0B6C3.toInt()) })
      rows.forEach { addView(line(it.first, it.second, it.third, false)) }
      setOnClickListener { visibility = View.GONE }
    }
    val cp = params(dm.widthPixels - dp(24)).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = dp(96) }
    w.addView(c, cp); card = c

    // ---- draggable bubble ----
    val b = ImageView(app).apply {
      setImageResource(R.drawable.ic_roster); setColorFilter(Color.WHITE)
      background = Overlay.circle(0xF2141A2C.toInt(), 0x55FFFFFF, dp(1)); val p = dp(10); setPadding(p, p, p, p)
    }
    val bp = params(dp(44)).apply { height = dp(44); gravity = Gravity.TOP or Gravity.START; x = dm.widthPixels - dp(52); y = dp(220) }
    var sx = 0f; var sy = 0f; var ox = 0; var oy = 0; var moved = false
    b.setOnTouchListener { v, e ->
      when (e.action) {
        MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; ox = bp.x; oy = bp.y; moved = false; true }
        MotionEvent.ACTION_MOVE -> {
          val dx = e.rawX - sx; val dy = e.rawY - sy
          if (abs(dx) > dp(6) || abs(dy) > dp(6)) moved = true
          if (moved) { bp.x = (ox + dx).toInt().coerceIn(0, dm.widthPixels - dp(44)); bp.y = (oy + dy).toInt().coerceIn(0, dm.heightPixels - dp(120)); w.updateViewLayout(v, bp) }
          true
        }
        MotionEvent.ACTION_UP -> { if (!moved) c.visibility = if (c.visibility == View.VISIBLE) View.GONE else View.VISIBLE; true }
        else -> false
      }
    }
    w.addView(b, bp); bubble = b
  }

  fun hide() {
    val w = wm
    listOf(bubble, card).forEach { v -> if (v != null) runCatching { w?.removeView(v) } }
    bubble = null; card = null
  }
}
