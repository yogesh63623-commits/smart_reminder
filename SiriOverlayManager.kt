package com.buddy.reminder.overlay

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

enum class OverlayState { ACKNOWLEDGED, LISTENING, PROCESSING, SPEAKING }

/**
 * Siri-style floating card drawn with WindowManager (TYPE_APPLICATION_OVERLAY).
 * Plain Views only (no Compose) so it works from a Service without lifecycle owners.
 * Call every method on the main thread.
 */
class SiriOverlayManager(
    context: Context,
    private val onCloseClicked: () -> Unit
) {
    private companion object {
        val SLATE_900 = Color.parseColor("#0F172A")
        val SLATE_800 = Color.parseColor("#1E293B")
        val CYAN = Color.parseColor("#38BDF8")
        val TEXT_PRIMARY = Color.parseColor("#F1F5F9")
        val TEXT_SECONDARY = Color.parseColor("#94A3B8")
    }

    private val appCtx = context.applicationContext
    private val wm = appCtx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val density = appCtx.resources.displayMetrics.density

    private var root: FrameLayout? = null
    private var orb: PulseOrbView? = null
    private var statusText: TextView? = null
    private var transcriptText: TextView? = null
    private var replyText: TextView? = null

    /** Bumped on every show/dismiss so a stale dismiss animation can't remove a re-shown card. */
    private var generation = 0

    var isShowing: Boolean = false
        private set

    private fun dp(v: Int): Int = (v * density).toInt()

    /** Returns false if the overlay permission is missing or the window could not be added. */
    fun show(state: OverlayState): Boolean {
        if (!Settings.canDrawOverlays(appCtx)) return false
        generation++
        if (isShowing) {
            root?.animate()?.cancel()
            root?.alpha = 1f
            root?.translationY = 0f
        } else {
            build()
            val view = root ?: return false
            view.alpha = 0f
            view.translationY = dp(160).toFloat()
            try {
                wm.addView(view, layoutParams())
            } catch (e: Exception) {
                root = null
                return false
            }
            isShowing = true
            view.animate().alpha(1f).translationY(0f).setDuration(240)
                .setInterpolator(DecelerateInterpolator()).start()
        }
        setState(state)
        return true
    }

    fun setState(state: OverlayState) {
        if (!isShowing) return
        when (state) {
            OverlayState.ACKNOWLEDGED -> {
                statusText?.text = "HEY JARVIS"
                orb?.mode = PulseOrbView.Mode.ACTIVE
            }
            OverlayState.LISTENING -> {
                statusText?.text = "LISTENING"
                orb?.mode = PulseOrbView.Mode.ACTIVE
            }
            OverlayState.PROCESSING -> {
                statusText?.text = "PROCESSING…"
                orb?.mode = PulseOrbView.Mode.PROCESSING
            }
            OverlayState.SPEAKING -> {
                statusText?.text = "JARVIS"
                orb?.mode = PulseOrbView.Mode.ACTIVE
            }
        }
    }

    /** Live captions of what the user is saying. */
    fun setTranscript(text: String) {
        if (!isShowing) return
        transcriptText?.text = text
    }

    /** Jarvis's reply text; blank hides the reply line. */
    fun setReply(text: String) {
        if (!isShowing) return
        replyText?.apply {
            this.text = text
            visibility = if (text.isBlank()) View.GONE else View.VISIBLE
        }
    }

    /** Microphone level from RecognitionListener.onRmsChanged (roughly -2..10 dB). */
    fun setLevel(rmsDb: Float) {
        orb?.level = ((rmsDb + 2f) / 12f).coerceIn(0f, 1f)
    }

    fun dismiss(animated: Boolean = true) {
        val view = root ?: return
        val g = ++generation
        if (!animated) {
            removeNow()
            return
        }
        view.animate().alpha(0f).translationY(dp(120).toFloat()).setDuration(220)
            .setInterpolator(AccelerateInterpolator())
            .withEndAction { if (g == generation) removeNow() }
            .start()
    }

    private fun removeNow() {
        orb?.stop()
        root?.let {
            try { wm.removeView(it) } catch (_: Exception) { }
        }
        root = null
        orb = null
        statusText = null
        transcriptText = null
        replyText = null
        isShowing = false
    }

    // ------------------------------------------------------------------

    private fun layoutParams() = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
    }

    private fun build() {
        val ctx = appCtx

        val orbView = PulseOrbView(ctx)
        val status = TextView(ctx).apply {
            setTextColor(CYAN)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            letterSpacing = 0.12f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            text = "LISTENING"
        }
        val close = TextView(ctx).apply {
            text = "✕"
            setTextColor(TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(10), dp(14), dp(10))
            contentDescription = "Close Jarvis"
            setOnClickListener { onCloseClicked() }
        }

        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(orbView, LinearLayout.LayoutParams(dp(64), dp(64)))
            addView(
                status,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { leftMargin = dp(12) }
            )
            addView(close, LinearLayout.LayoutParams(dp(48), dp(48)))
        }

        val transcript = TextView(ctx).apply {
            setTextColor(TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            maxLines = 4
            hint = "Listening…"
            setHintTextColor(TEXT_SECONDARY)
        }
        val reply = TextView(ctx).apply {
            setTextColor(CYAN)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            maxLines = 6
            visibility = View.GONE
        }

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(14), dp(12), dp(20))
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(SLATE_800, SLATE_900)
            ).apply {
                cornerRadius = dp(28).toFloat()
                setStroke(dp(1), Color.parseColor("#6638BDF8"))
            }
            elevation = dp(12).toFloat()
            addView(header)
            addView(
                transcript,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(8); rightMargin = dp(8) }
            )
            addView(
                reply,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(12); rightMargin = dp(8) }
            )
        }

        root = FrameLayout(ctx).apply {
            setPadding(dp(12), 0, dp(12), dp(16))
            addView(
                card,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }
        orb = orbView
        statusText = status
        transcriptText = transcript
        replyText = reply
    }
}

/** Glowing cyan orb: pulse rings react to mic level; spinner arc while processing. */
class PulseOrbView(context: Context) : View(context) {

    enum class Mode { ACTIVE, PROCESSING }

    var mode: Mode = Mode.ACTIVE
    var level: Float = 0f

    private val cyan = Color.parseColor("#38BDF8")
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = cyan
    }
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#E0F2FE")
    }
    private val arcRect = RectF()

    private var phase = 0f
    private var smooth = 0f

    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1600
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            phase = it.animatedValue as Float
            smooth += (level - smooth) * 0.25f
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!animator.isStarted) animator.start()
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }

    fun stop() = animator.cancel()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val base = minOf(w, h) / 2f
        corePaint.shader = RadialGradient(
            w / 2f, h / 2f, base * 0.62f,
            intArrayOf(Color.parseColor("#BAE6FD"), cyan, Color.parseColor("#0038BDF8")),
            floatArrayOf(0f, 0.6f, 1f),
            Shader.TileMode.CLAMP
        )
        ringPaint.strokeWidth = base * 0.05f
        arcPaint.strokeWidth = base * 0.09f
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val base = minOf(width, height) / 2f
        val coreR = base * 0.62f

        // Expanding pulse rings (amplitude follows mic level).
        for (i in 0 until 3) {
            val p = (phase + i / 3f) % 1f
            val r = coreR + (base - coreR) * p * (0.7f + 0.3f * smooth)
            ringPaint.alpha = ((1f - p) * (90f + 120f * smooth)).toInt().coerceIn(0, 255)
            canvas.drawCircle(cx, cy, r, ringPaint)
        }

        // Glowing core.
        val scale = 0.85f + 0.2f * smooth
        canvas.save()
        canvas.scale(scale, scale, cx, cy)
        canvas.drawCircle(cx, cy, coreR, corePaint)
        canvas.restore()

        if (mode == Mode.PROCESSING) {
            val r = coreR * 0.95f
            arcRect.set(cx - r, cy - r, cx + r, cy + r)
            canvas.drawArc(arcRect, phase * 360f, 100f, false, arcPaint)
        }
    }
}
