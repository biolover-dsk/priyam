package com.priyam.assistant

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Wake appearance — "Priyam" bolte hi Priyam screen par stylish tareeke se aati hai,
 * dusri app ke upar bhi (overlay permission ho to). Permission na ho to kuch crash
 * nahi hota: in-app orb + notification hi dikhta hai, user ko permission checklist
 * me guide kiya jaata hai.
 */
object PriyamOverlay {
    private var view: OrbView? = null
    private var wm: WindowManager? = null
    private val handler = Handler(Looper.getMainLooper())
    private var hideRunnable: Runnable? = null

    fun canShow(ctx: Context): Boolean = Settings.canDrawOverlays(ctx)

    /** Priyam ko screen par dikhao. title="Ji sir", subtitle=status text. */
    fun show(ctx: Context, title: String, subtitle: String, autoHideMs: Long = 6000) {
        handler.post {
            try {
                if (!canShow(ctx)) return@post // graceful fallback, koi crash nahi
                val appCtx = ctx.applicationContext
                if (view == null) {
                    val v = OrbView(appCtx)
                    val manager = appCtx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
                    val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
                    val density = appCtx.resources.displayMetrics.density
                    val params = WindowManager.LayoutParams(
                        (300 * density).toInt(), (340 * density).toInt(), type,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                        PixelFormat.TRANSLUCENT
                    ).apply {
                        gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                        y = (70 * density).toInt()
                    }
                    manager.addView(v, params)
                    wm = manager
                    view = v
                    v.startEntrance()
                }
                view?.setTexts(title, subtitle)
                hideRunnable?.let { handler.removeCallbacks(it) }
                val r = Runnable { hide() }
                hideRunnable = r
                handler.postDelayed(r, autoHideMs)
            } catch (e: Exception) {
                // Overlay fail ho to bhi voice kaam chalta rahega
                view = null; wm = null
            }
        }
    }

    fun update(title: String, subtitle: String) {
        handler.post { try { view?.setTexts(title, subtitle) } catch (e: Exception) {} }
    }

    fun hide() {
        handler.post {
            try {
                view?.stopAnim()
                view?.let { wm?.removeView(it) }
            } catch (e: Exception) {}
            view = null; wm = null
        }
    }

    /** Code-drawn animated orb — gradient, rings, sparkles, waveform, Ji sir text. */
    private class OrbView(ctx: Context) : View(ctx) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#C7D2FE"); textAlign = Paint.Align.CENTER
        }
        private var title = "Ji sir"
        private var subtitle = "Sun rahi hoon..."
        private var startMs = System.currentTimeMillis()
        private var entrance = 0f
        @Volatile private var running = true
        private val density = ctx.resources.displayMetrics.density

        fun setTexts(t: String, s: String) { title = t; subtitle = s; invalidate() }
        fun startEntrance() { startMs = System.currentTimeMillis(); running = true; invalidate() }
        fun stopAnim() { running = false }

        override fun onDetachedFromWindow() { running = false; super.onDetachedFromWindow() }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val now = System.currentTimeMillis()
            val t = (now - startMs) / 1000f
            entrance = minOf(1f, (now - startMs) / 450f)
            val ease = 1f - (1f - entrance) * (1f - entrance) * (1f - entrance)
            val w = width.toFloat(); val h = height.toFloat()
            val cx = w / 2f
            val floatY = sin(t * 1.6).toFloat() * 6f * density
            val cy = h * 0.38f + floatY + (1f - ease) * 60f * density
            val alpha = (ease * 255).toInt().coerceIn(0, 255)

            // Soft dark card peeche (professional glass feel)
            paint.shader = LinearGradient(0f, 0f, w, h,
                Color.parseColor("#1B1140"), Color.parseColor("#0B1A2E"), Shader.TileMode.CLAMP)
            paint.alpha = (alpha * 0.88f).toInt()
            val card = RectF(6f * density, 6f * density, w - 6f * density, h - 6f * density)
            canvas.drawRoundRect(card, 28f * density, 28f * density, paint)
            paint.shader = null
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.2f * density
            paint.color = Color.parseColor("#8B5CF6"); paint.alpha = (alpha * 0.7f).toInt()
            canvas.drawRoundRect(card, 28f * density, 28f * density, paint)
            paint.style = Paint.Style.FILL

            val breathe = 0.94f + 0.06f * sin(t * 3.2).toFloat()
            val baseR = w * 0.20f * breathe * (0.7f + 0.3f * ease)

            // Glow rings
            paint.style = Paint.Style.STROKE
            for (i in 0..2) {
                paint.color = Color.parseColor("#22D3EE")
                paint.alpha = ((0.30f - i * 0.08f) * alpha).toInt().coerceAtLeast(0)
                paint.strokeWidth = 1.4f * density
                canvas.drawCircle(cx, cy, baseR * (1.30f + i * 0.24f), paint)
            }
            // Rotating arc ring
            paint.color = Color.parseColor("#EC4899")
            paint.alpha = (alpha * 0.85f).toInt()
            paint.strokeWidth = 3f * density
            paint.strokeCap = Paint.Cap.ROUND
            val ringR = baseR * 1.45f
            val oval = RectF(cx - ringR, cy - ringR, cx + ringR, cy + ringR)
            val rot = (t * 55f) % 360f
            for (i in 0 until 12) {
                canvas.drawArc(oval, rot + i * 30f, 16f, false, paint)
            }
            paint.style = Paint.Style.FILL

            // Gradient orb
            paint.shader = RadialGradient(
                cx - baseR * 0.35f, cy - baseR * 0.4f, baseR * 1.55f,
                intArrayOf(Color.WHITE, Color.parseColor("#8B5CF6"), Color.parseColor("#EC4899")),
                floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
            paint.alpha = alpha
            canvas.drawCircle(cx, cy, baseR, paint)
            paint.shader = null

            // Inner ring
            paint.style = Paint.Style.STROKE
            paint.color = Color.WHITE; paint.alpha = (alpha * 0.55f).toInt()
            paint.strokeWidth = 1.2f * density
            canvas.drawCircle(cx, cy, baseR * 0.72f, paint)
            paint.style = Paint.Style.FILL

            // Orbiting sparkles
            for (i in 0 until 6) {
                val dir = if (i % 2 == 0) 1.0 else -0.7
                val ang = Math.toRadians(t * 55.0 * dir + i * 60.0)
                val orbitR = baseR * (1.62f + (i % 3) * 0.15f)
                paint.color = if (i % 2 == 0) Color.parseColor("#22D3EE") else Color.WHITE
                paint.alpha = alpha
                canvas.drawCircle(cx + (cos(ang) * orbitR).toFloat(),
                    cy + (sin(ang) * orbitR).toFloat(),
                    (2.2f + (i % 3) * 1.1f) * density, paint)
            }

            // Waveform bars
            val bars = 9
            val barW = 4.5f * density
            val gap = barW * 1.7f
            val totalW = bars * gap
            paint.color = Color.WHITE; paint.alpha = alpha
            for (i in 0 until bars) {
                val amp = 0.35f + 0.65f * abs(sin(t * 5.5 + i * 0.7).toFloat())
                val bh = baseR * 0.9f * amp
                val x = cx - totalW / 2 + i * gap
                canvas.drawRoundRect(RectF(x, cy - bh / 2, x + barW, cy + bh / 2),
                    barW / 2, barW / 2, paint)
            }

            // Texts — fade/slide ke saath
            textPaint.alpha = alpha
            textPaint.textSize = 30f * density
            canvas.drawText(title, cx, h * 0.78f + (1f - ease) * 18f * density, textPaint)
            subPaint.alpha = alpha
            subPaint.textSize = 15f * density
            canvas.drawText(subtitle, cx, h * 0.78f + 26f * density + (1f - ease) * 18f * density, subPaint)
            // Priyam AI wordmark chhota sa
            subPaint.textSize = 12f * density
            subPaint.color = Color.parseColor("#A5B4D4")
            canvas.drawText("PRIYAM AI", cx, h * 0.78f + 50f * density, subPaint)
            subPaint.color = Color.parseColor("#C7D2FE")

            if (running) postInvalidateDelayed(33) // ~30fps, battery friendly
        }
    }
}
