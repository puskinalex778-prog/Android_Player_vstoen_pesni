package com.etelevizor.iptv.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * 6-second nostalgic 1990s CRT TV / VHS / Dendy splash screen animation.
 * 100% procedural Canvas drawing (zero large bitmaps -> ultra-low RAM even on 1GB TV boxes!).
 *
 * Timeline (6000 ms):
 *  0.00 - 0.65s : CRT TV tube warm-up flash + TV static snow ("снежок")
 *  0.65 - 1.85s : Classic 90s SMPTE / УЭИТ color test bars ("настроечная таблица")
 *  1.85 - 3.60s : Retro CRT TV with "рога" antenna + spinning VHS reels + «Е-ТЕЛЕВИЗЁР ПРЕДСТАВЛЯЕТ»
 *  3.60 - 6.00s : Classic 90s VHS yellow subtitle «Глянем, чё там по ящику показывают сегодня!»,
 *                 VHS tracking line, 90s Easter egg strip & phosphor-green CRT loading bar.
 */
class Retro90sSplashView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var startTimeMs: Long = 0L
    private var running: Boolean = false
    private val totalDurationMs: Long = 6000L
    private val rng = Random(1996)

    private val barColors = intArrayOf(
        Color.parseColor("#E6E6E6"), // White
        Color.parseColor("#E6E600"), // Yellow
        Color.parseColor("#00D8D8"), // Cyan
        Color.parseColor("#00C800"), // Green
        Color.parseColor("#C800C8"), // Magenta
        Color.parseColor("#D80000"), // Red
        Color.parseColor("#0022D8")  // Blue
    )

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }
    private val monoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.MONOSPACE
    }
    private val rect = RectF()
    private var cachedBgW = 0
    private var cachedBgH = 0
    private var bgShader: Shader? = null
    private var vignetteShader: Shader? = null

    fun startAnimation() {
        startTimeMs = System.currentTimeMillis()
        running = true
        invalidate()
    }

    fun stopAnimation() {
        running = false
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        if (cachedBgW != width || cachedBgH != height) {
            cachedBgW = width
            cachedBgH = height
            bgShader = LinearGradient(
                0f, 0f, 0f, h,
                intArrayOf(
                    Color.parseColor("#080D24"),
                    Color.parseColor("#111A44"),
                    Color.parseColor("#090C1C")
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
            vignetteShader = RadialGradient(
                w * 0.5f, h * 0.5f, maxOf(w, h) * 0.68f,
                intArrayOf(Color.TRANSPARENT, Color.argb(60, 0, 0, 0), Color.argb(185, 0, 0, 0)),
                floatArrayOf(0.55f, 0.82f, 1f),
                Shader.TileMode.CLAMP
            )
        }

        val elapsed = if (startTimeMs > 0L) (System.currentTimeMillis() - startTimeMs).coerceAtLeast(0L) else 0L
        val tSec = elapsed / 1000f
        val progress = (elapsed.toFloat() / totalDurationMs.toFloat()).coerceIn(0f, 1f)
        val minDim = minOf(w, h)

        // Base deep black CRT screen
        canvas.drawColor(Color.BLACK)

        // Phase 1: CRT Tube Power-On (0.00 - 0.65s)
        if (tSec < 0.65f) {
            drawCrtPowerOn(canvas, w, h, tSec / 0.65f)
            if (running) postInvalidateOnAnimation()
            return
        }

        // Phase 2+: Deep Retro CRT Background
        paint.shader = bgShader
        paint.alpha = 255
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = null

        // Subtle 90s retro perspective grid at bottom (synth/VHS vibe)
        drawRetroGrid(canvas, w, h, tSec)

        // Phase 2: Iconic 90s TV Test Card ("УЭИТ / SMPTE") fading smoothly from 0.65s to 2.15s
        if (tSec < 2.2f) {
            val alpha = when {
                tSec < 0.95f -> ((tSec - 0.65f) / 0.30f).coerceIn(0f, 1f)
                tSec < 1.55f -> 1f
                else -> (1f - (tSec - 1.55f) / 0.65f).coerceIn(0f, 1f)
            }
            if (alpha > 0.01f) {
                drawTestCardBars(canvas, w, h, alpha)
            }
        }

        // Phase 3 & 4: Retro CRT TV + VHS Reels + «Е-ТЕЛЕВИЗЁР ПРЕДСТАВЛЯЕТ» (1.45s -> 6.0s)
        if (tSec >= 1.45f) {
            val identAlpha = ((tSec - 1.45f) / 0.55f).coerceIn(0f, 1f)
            draw90sIdentCenter(canvas, w, h, minDim, tSec, identAlpha)
        }

        // Phase 4: 90s VHS Yellow Translator Subtitle (3.15s -> 6.0s, synced with "Глянем, чё там по ящику...")
        if (tSec >= 3.15f) {
            val subAlpha = ((tSec - 3.15f) / 0.35f).coerceIn(0f, 1f)
            drawVhsSubtitle(canvas, w, h, minDim, subAlpha)
        }

        // Light TV snow grain + VHS horizontal tracking glitch band
        drawVhsArtifacts(canvas, w, h, tSec)

        // Classic green CRT / VHS corner OSD overlays (PLAY ▶ SP, CH 03 AV-1, 03.12.1996)
        drawVhsCornerOsd(canvas, w, h, minDim, tSec)

        // Bottom 90s Easter egg strip + CRT phosphor-green progress bar
        drawBottomBar(canvas, w, h, minDim, progress, tSec)

        // Authentic CRT horizontal scanlines + curved screen vignette
        drawScanlinesAndVignette(canvas, w, h)

        if (running && elapsed < totalDurationMs + 250L) {
            postInvalidateOnAnimation()
        }
    }

    private fun drawCrtPowerOn(canvas: Canvas, w: Float, h: Float, p: Float) {
        val cy = h * 0.5f
        if (p < 0.45f) {
            // Horizontal white phosphor beam expanding from center
            val k = p / 0.45f
            val halfW = (w * 0.5f) * k
            val halfH = (h * 0.012f) + (h * 0.008f * (1f - k))
            paint.color = Color.WHITE
            canvas.drawRect(w * 0.5f - halfW, cy - halfH, w * 0.5f + halfW, cy + halfH, paint)
            // Bright core glow
            paint.color = Color.argb(140, 120, 235, 255)
            canvas.drawCircle(w * 0.5f, cy, (minOf(w, h) * 0.08f) * (1f - k * 0.5f), paint)
        } else {
            // Vertical unfold + brief TV "снежок" static noise
            val k = ((p - 0.45f) / 0.55f).coerceIn(0f, 1f)
            val halfH = (h * 0.5f) * k
            val top = cy - halfH
            val bot = cy + halfH
            paint.color = Color.parseColor("#182028")
            canvas.drawRect(0f, top, w, bot, paint)
            // Static snow speckles
            val snowCount = 220
            for (i in 0 until snowCount) {
                val sx = rng.nextFloat() * w
                val sy = top + rng.nextFloat() * (bot - top).coerceAtLeast(1f)
                val shade = rng.nextInt(130, 255)
                paint.color = Color.argb(180, shade, shade, shade)
                canvas.drawRect(sx, sy, sx + 5f, sy + 3f, paint)
            }
            // Bright scan flash fading out
            paint.color = Color.argb(((1f - k) * 160).toInt(), 255, 255, 255)
            canvas.drawRect(0f, top, w, bot, paint)
        }
    }

    private fun drawTestCardBars(canvas: Canvas, w: Float, h: Float, alpha: Float) {
        val a = (alpha * 235).toInt().coerceIn(0, 255)
        val barW = w / barColors.size
        val mainH = h * 0.78f
        for (i in barColors.indices) {
            paint.color = barColors[i]
            paint.alpha = a
            canvas.drawRect(i * barW, 0f, (i + 1) * barW + 1f, mainH, paint)
        }
        // Bottom SMPTE mini-bars
        val subColors = intArrayOf(
            Color.parseColor("#001A4D"),
            Color.WHITE,
            Color.parseColor("#320066"),
            Color.parseColor("#121212"),
            Color.parseColor("#242424"),
            Color.parseColor("#121212")
        )
        val subW = w / subColors.size
        for (i in subColors.indices) {
            paint.color = subColors[i]
            paint.alpha = a
            canvas.drawRect(i * subW, mainH, (i + 1) * subW + 1f, h, paint)
        }

        // Classic Soviet/90s УЭИТ central calibration circle & crosshair
        val cx = w * 0.5f
        val cy = h * 0.45f
        val radius = minOf(w, h) * 0.25f
        strokePaint.color = Color.WHITE
        strokePaint.alpha = a
        strokePaint.strokeWidth = 3f
        canvas.drawCircle(cx, cy, radius, strokePaint)
        canvas.drawCircle(cx, cy, radius * 0.55f, strokePaint)
        canvas.drawLine(cx - radius * 1.3f, cy, cx + radius * 1.3f, cy, strokePaint)
        canvas.drawLine(cx, cy - radius * 1.2f, cx, cy + radius * 1.2f, strokePaint)

        // Central label plate inside test card
        rect.set(cx - radius * 0.9f, cy - 28f, cx + radius * 0.9f, cy + 28f)
        paint.color = Color.BLACK
        paint.alpha = (alpha * 220).toInt()
        canvas.drawRoundRect(rect, 6f, 6f, paint)
        textPaint.color = Color.WHITE
        textPaint.alpha = a
        textPaint.typeface = Typeface.MONOSPACE
        textPaint.textSize = minOf(w, h) * 0.045f
        canvas.drawText("Е-ТЕЛЕВИЗЁР • 1996", cx, cy + textPaint.textSize * 0.35f, textPaint)
    }

    private fun drawRetroGrid(canvas: Canvas, w: Float, h: Float, tSec: Float) {
        val horizon = h * 0.62f
        strokePaint.color = Color.argb(42, 0, 212, 255)
        strokePaint.strokeWidth = 1.5f
        // Horizontal moving perspective lines
        val rows = 8
        val scroll = (tSec * 0.8f) % 1f
        for (i in 0..rows) {
            val frac = ((i + scroll) / rows).coerceIn(0f, 1f)
            val y = horizon + (h - horizon) * (frac * frac)
            canvas.drawLine(0f, y, w, y, strokePaint)
        }
        // Radiating perspective verticals
        val cx = w * 0.5f
        for (i in -6..6) {
            val botX = cx + i * (w * 0.16f)
            canvas.drawLine(cx + i * (w * 0.025f), horizon, botX, h, strokePaint)
        }
    }

    private fun draw90sIdentCenter(
        canvas: Canvas,
        w: Float,
        h: Float,
        minDim: Float,
        tSec: Float,
        alpha: Float
    ) {
        val cx = w * 0.5f
        val a = (alpha * 255).toInt().coerceIn(0, 255)

        // 8-bit pixel stars twinkling in background (Dendy / 90s TV ident nod)
        val starCoords = arrayOf(
            0.14f to 0.25f, 0.86f to 0.24f, 0.20f to 0.52f, 0.82f to 0.50f,
            0.30f to 0.19f, 0.72f to 0.20f, 0.12f to 0.64f, 0.88f to 0.62f
        )
        for ((idx, pos) in starCoords.withIndex()) {
            val twinkle = (0.45f + 0.55f * sin(tSec * 5f + idx * 1.4f)).coerceIn(0f, 1f)
            val sx = w * pos.first
            val sy = h * pos.second
            val sz = (minDim * 0.012f) * (0.7f + 0.5f * twinkle)
            paint.color = if (idx % 2 == 0) Color.parseColor("#FFD166") else Color.parseColor("#00E5FF")
            paint.alpha = (a * twinkle).toInt()
            // 8-bit plus-shaped star
            canvas.drawRect(sx - sz, sy - sz * 0.3f, sx + sz, sy + sz * 0.3f, paint)
            canvas.drawRect(sx - sz * 0.3f, sy - sz, sx + sz * 0.3f, sy + sz, paint)
        }

        // Spinning VHS cassette reels on left & right (classic 90s video rental!)
        val reelR = minDim * 0.075f
        val reelY = h * 0.31f
        val reelOffset = minDim * 0.27f
        drawVhsReel(canvas, cx - reelOffset, reelY, reelR, tSec * 2.2f, a)
        drawVhsReel(canvas, cx + reelOffset, reelY, reelR, tSec * 2.2f + 0.8f, a)

        // Classic 90s CRT TV with "рога" (rabbit-ear antenna) in upper center
        val tvW = minDim * 0.22f
        val tvH = minDim * 0.16f
        val tvCy = h * 0.30f
        // Rabbit ears antenna
        strokePaint.color = Color.parseColor("#B8C6DB")
        strokePaint.alpha = a
        strokePaint.strokeWidth = minDim * 0.006f
        canvas.drawLine(cx - tvW * 0.12f, tvCy - tvH * 0.5f, cx - tvW * 0.36f, tvCy - tvH * 0.92f, strokePaint)
        canvas.drawLine(cx + tvW * 0.12f, tvCy - tvH * 0.5f, cx + tvW * 0.36f, tvCy - tvH * 0.92f, strokePaint)
        paint.color = Color.parseColor("#FFD166")
        paint.alpha = a
        canvas.drawCircle(cx - tvW * 0.36f, tvCy - tvH * 0.92f, minDim * 0.009f, paint)
        canvas.drawCircle(cx + tvW * 0.36f, tvCy - tvH * 0.92f, minDim * 0.009f, paint)

        // TV wooden/dark-plastic body
        rect.set(cx - tvW * 0.5f, tvCy - tvH * 0.5f, cx + tvW * 0.5f, tvCy + tvH * 0.5f)
        paint.color = Color.parseColor("#2A355E")
        paint.alpha = a
        canvas.drawRoundRect(rect, minDim * 0.025f, minDim * 0.025f, paint)
        strokePaint.color = Color.parseColor("#00E5FF")
        strokePaint.alpha = a
        strokePaint.strokeWidth = minDim * 0.005f
        canvas.drawRoundRect(rect, minDim * 0.025f, minDim * 0.025f, strokePaint)

        // Glowing CRT inner tube with "E▶"
        rect.set(cx - tvW * 0.42f, tvCy - tvH * 0.38f, cx + tvW * 0.26f, tvCy + tvH * 0.38f)
        paint.color = Color.parseColor("#0D1838")
        paint.alpha = a
        canvas.drawRoundRect(rect, minDim * 0.018f, minDim * 0.018f, paint)
        textPaint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        textPaint.textSize = tvH * 0.52f
        textPaint.color = Color.parseColor("#00E5FF")
        textPaint.alpha = a
        canvas.drawText("E▶", rect.centerX(), rect.centerY() + textPaint.textSize * 0.34f, textPaint)

        // Rotary tuning dials on right side of CRT TV!
        paint.color = Color.parseColor("#FFD166")
        paint.alpha = a
        canvas.drawCircle(cx + tvW * 0.37f, tvCy - tvH * 0.16f, minDim * 0.013f, paint)
        canvas.drawCircle(cx + tvW * 0.37f, tvCy + tvH * 0.10f, minDim * 0.013f, paint)
        // Blinking power LED
        paint.color = if (((tSec * 4).toInt() % 2) == 0) Color.parseColor("#22FF66") else Color.parseColor("#117733")
        paint.alpha = a
        canvas.drawCircle(cx + tvW * 0.37f, tvCy + tvH * 0.30f, minDim * 0.007f, paint)

        // Main 90s Chrome/Gold Title: «Е-ТЕЛЕВИЗЁР»
        val titleSize = (minDim * 0.105f).coerceIn(32f, 110f)
        textPaint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC)
        textPaint.textSize = titleSize
        val titleY = h * 0.53f

        // Chromatic VHS red/cyan 3D offset shadow
        textPaint.color = Color.argb((a * 0.7f).toInt(), 255, 45, 115)
        canvas.drawText("Е-ТЕЛЕВИЗЁР", cx - 4f, titleY + 3f, textPaint)
        textPaint.color = Color.argb((a * 0.7f).toInt(), 0, 229, 255)
        canvas.drawText("Е-ТЕЛЕВИЗЁР", cx + 4f, titleY - 2f, textPaint)
        // Bright golden-white foreground
        textPaint.color = Color.parseColor("#FFF4D2")
        textPaint.alpha = a
        canvas.drawText("Е-ТЕЛЕВИЗЁР", cx, titleY, textPaint)

        // Animated 90s TV broadcast flare line under title
        val flareW = (w * 0.48f) * alpha
        val shimmer = (sin(tSec * 4.5f) * 0.5f + 0.5f)
        paint.color = Color.argb(a, 255, 209, 102)
        canvas.drawRect(cx - flareW * 0.5f, titleY + minDim * 0.024f, cx + flareW * 0.5f, titleY + minDim * 0.030f, paint)
        paint.color = Color.argb((a * shimmer).toInt(), 255, 255, 255)
        val dotX = cx - flareW * 0.45f + flareW * 0.9f * ((tSec * 0.7f) % 1f)
        canvas.drawCircle(dotX, titleY + minDim * 0.027f, minDim * 0.011f, paint)

        // «★ ПРЕДСТАВЛЯЕТ ★» subtitle (synced with "Телевизер представляет")
        textPaint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textPaint.textSize = (minDim * 0.044f).coerceIn(18f, 46f)
        textPaint.color = Color.parseColor("#00E5FF")
        textPaint.alpha = a
        canvas.drawText("★  ПРЕДСТАВЛЯЕТ  ★", cx, titleY + minDim * 0.095f, textPaint)
    }

    private fun drawVhsReel(canvas: Canvas, cx: Float, cy: Float, r: Float, angleRad: Float, alpha: Int) {
        strokePaint.color = Color.argb((alpha * 0.55f).toInt(), 232, 180, 116)
        strokePaint.strokeWidth = r * 0.10f
        canvas.drawCircle(cx, cy, r, strokePaint)
        canvas.drawCircle(cx, cy, r * 0.42f, strokePaint)
        // 3 rotating VHS hub spokes
        for (i in 0 until 3) {
            val a = angleRad + i * (2.0 * PI / 3.0)
            val x1 = cx + (r * 0.42f * cos(a)).toFloat()
            val y1 = cy + (r * 0.42f * sin(a)).toFloat()
            val x2 = cx + (r * 0.94f * cos(a)).toFloat()
            val y2 = cy + (r * 0.94f * sin(a)).toFloat()
            canvas.drawLine(x1, y1, x2, y2, strokePaint)
        }
    }

    private fun drawVhsSubtitle(canvas: Canvas, w: Float, h: Float, minDim: Float, alpha: Float) {
        val a = (alpha * 255).toInt().coerceIn(0, 255)
        val cx = w * 0.5f
        val y = h * 0.755f
        val msg = "«Глянем, чё там по ящику показывают сегодня!»"

        textPaint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        textPaint.textSize = (minDim * 0.046f).coerceIn(17f, 44f)
        // Ensure it fits nicely on narrow phones too
        val maxW = w * 0.90f
        val measured = textPaint.measureText(msg)
        if (measured > maxW && measured > 0f) {
            textPaint.textSize = textPaint.textSize * (maxW / measured)
        }

        // Classic 90s VHS black outline + warm yellow subtitle fill
        textPaint.style = Paint.Style.STROKE
        textPaint.strokeWidth = 6f
        textPaint.color = Color.argb(a, 0, 0, 0)
        canvas.drawText(msg, cx, y, textPaint)

        textPaint.style = Paint.Style.FILL
        textPaint.color = Color.argb(a, 255, 232, 85)
        canvas.drawText(msg, cx, y, textPaint)
    }

    private fun drawVhsArtifacts(canvas: Canvas, w: Float, h: Float, tSec: Float) {
        // Subtle VHS tracking wave line moving down screen
        val trackY = ((tSec * 170f) % (h + 80f)) - 40f
        paint.color = Color.argb(24, 255, 255, 255)
        canvas.drawRect(0f, trackY, w, trackY + 6f, paint)
        paint.color = Color.argb(14, 0, 229, 255)
        canvas.drawRect(0f, trackY + 8f, w, trackY + 12f, paint)

        // Occasional subtle snow flecks
        paint.color = Color.argb(45, 255, 255, 255)
        for (i in 0 until 22) {
            val sx = rng.nextFloat() * w
            val sy = rng.nextFloat() * h
            canvas.drawRect(sx, sy, sx + 4f, sy + 2f, paint)
        }
    }

    private fun drawVhsCornerOsd(canvas: Canvas, w: Float, h: Float, minDim: Float, tSec: Float) {
        val pad = minDim * 0.048f
        val osdSize = (minDim * 0.036f).coerceIn(14f, 34f)
        monoPaint.textSize = osdSize
        monoPaint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)

        // Top-Left: classic green VHS "PLAY ▶   SP" + "AV-1 / CH 03"
        monoPaint.textAlign = Paint.Align.LEFT
        monoPaint.color = Color.parseColor("#39FF6A")
        val playBlink = if (((tSec * 2.2f).toInt() % 2) == 0) "PLAY ▶  SP" else "PLAY    SP"
        canvas.drawText(playBlink, pad, pad + osdSize, monoPaint)
        monoPaint.color = Color.argb(200, 140, 255, 175)
        monoPaint.textSize = osdSize * 0.78f
        canvas.drawText("AV-1 • CH 03 • PAL/SECAM", pad, pad + osdSize * 1.95f, monoPaint)

        // Top-Right: nostalgic 90s date & blinking HI-FI STEREO
        monoPaint.textAlign = Paint.Align.RIGHT
        monoPaint.textSize = osdSize
        monoPaint.color = Color.parseColor("#39FF6A")
        val secInt = tSec.toInt().coerceIn(0, 6)
        canvas.drawText(String.format("00:00:0%d", secInt), w - pad, pad + osdSize, monoPaint)
        monoPaint.textSize = osdSize * 0.76f
        monoPaint.color = Color.parseColor("#FFD166")
        canvas.drawText("03.12.1996 • HI-FI STEREO", w - pad, pad + osdSize * 1.95f, monoPaint)
    }

    private fun drawBottomBar(
        canvas: Canvas,
        w: Float,
        h: Float,
        minDim: Float,
        progress: Float,
        tSec: Float
    ) {
        val cx = w * 0.5f
        val pad = minDim * 0.048f

        // 90s Nostalgia Easter Egg Ticker
        val tickerText = "📼 VHS E-180  •  📺 РУБИН / ЭЛЕКТРОН  •  🕹 DENDY 8-BIT  •  📻 КАССЕТА 90 МИН  •  📡 ДМВ"
        monoPaint.textAlign = Paint.Align.CENTER
        monoPaint.textSize = (minDim * 0.027f).coerceIn(11f, 24f)
        val tw = monoPaint.measureText(tickerText)
        if (tw > w * 0.92f && tw > 0f) {
            monoPaint.textSize = monoPaint.textSize * ((w * 0.92f) / tw)
        }
        monoPaint.color = Color.argb(185, 195, 215, 255)
        canvas.drawText(tickerText, cx, h - pad * 1.95f, monoPaint)

        // Segmented CRT phosphor-green progress bar
        val barW = w * 0.58f
        val barH = (minDim * 0.022f).coerceIn(8f, 18f)
        val barLeft = cx - barW * 0.5f
        val barTop = h - pad * 1.35f
        strokePaint.color = Color.parseColor("#39FF6A")
        strokePaint.alpha = 200
        strokePaint.strokeWidth = 2.5f
        rect.set(barLeft, barTop, barLeft + barW, barTop + barH)
        canvas.drawRect(rect, strokePaint)

        val segments = 24
        val filled = (progress * segments).toInt().coerceIn(0, segments)
        val segW = (barW - 8f) / segments
        paint.color = Color.parseColor("#39FF6A")
        paint.alpha = 230
        for (i in 0 until filled) {
            val sx = barLeft + 4f + i * segW
            canvas.drawRect(sx + 1f, barTop + 3f, sx + segW - 2f, barTop + barH - 3f, paint)
        }

        // Skip hint in bottom-right
        if (tSec > 0.8f) {
            monoPaint.textAlign = Paint.Align.RIGHT
            monoPaint.textSize = (minDim * 0.024f).coerceIn(10f, 20f)
            monoPaint.color = Color.argb(130, 220, 225, 240)
            canvas.drawText("OK — пропустить", w - pad, h - pad * 0.42f, monoPaint)
        }
    }

    private fun drawScanlinesAndVignette(canvas: Canvas, w: Float, h: Float) {
        // Light CRT scanlines
        paint.color = Color.argb(28, 0, 0, 0)
        var y = 0f
        while (y < h) {
            canvas.drawRect(0f, y, w, y + 2f, paint)
            y += 6f
        }
        // CRT curved tube vignette
        vignetteShader?.let {
            paint.shader = it
            paint.alpha = 255
            canvas.drawRect(0f, 0f, w, h, paint)
            paint.shader = null
        }
    }
}
