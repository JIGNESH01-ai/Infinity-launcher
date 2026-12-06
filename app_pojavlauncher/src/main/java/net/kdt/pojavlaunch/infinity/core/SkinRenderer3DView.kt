package net.kdt.pojavlaunch.infinity.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import kotlin.math.cos
import kotlin.math.sin

/**
 * Interactive, lightweight 3D Minecraft character renderer view using software perspective
 * projection + depth-sorted nearest-neighbor Canvas.drawBitmapMesh.
 * Supports yaw/pitch touch rotation, pinch zoom, Steve (classic 4px) & Alex (slim 3px) arms,
 * outer overlay layer (hat/jacket/sleeves/pants), optional cape preview, and walk pose animation.
 */
class SkinRenderer3DView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var skinBitmap: Bitmap? = null
    private var capeBitmap: Bitmap? = null
    private var isSlimModel: Boolean = false
    private var showOverlays: Boolean = true
    private var showCape: Boolean = false
    private var animateWalk: Boolean = true
    private var animStyle: String = "IDLE_WALK" // IDLE_WALK, SLOW_SPIN, BREATHE, STATIC
    private var animSpeed: Float = 1.0f
    private var glowColor: Int = Color.rgb(30, 136, 255)
    private var showPedestal: Boolean = true
    private var touchInteractive: Boolean = true
    private var pausedByLifecycle: Boolean = false

    private var yawDeg: Float = -24f
    private var pitchDeg: Float = 10f
    private var zoom: Float = 1.0f
    private var lastTouchX: Float = 0f
    private var lastTouchY: Float = 0f
    private var isDragging: Boolean = false
    private var animPhase: Float = 0f

    private val faceBitmaps = HashMap<Long, Bitmap>()
    private val meshPaint = Paint().apply {
        isFilterBitmap = false
        isAntiAlias = false
        isDither = false
    }
    private val gridPaint = Paint().apply {
        color = Color.argb(38, 56, 189, 248)
        strokeWidth = 1.5f
        style = Paint.Style.STROKE
        isAntiAlias = true
    }
    private val glowPaint = Paint().apply { isAntiAlias = true }
    private val meshVerts = FloatArray(8)

    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            zoom = (zoom * detector.scaleFactor).coerceIn(0.6f, 2.2f)
            invalidate()
            return true
        }
    })

    private data class Vec3(val x: Float, val y: Float, val z: Float)
    private data class Quad(
        val p0: Vec3, val p1: Vec3, val p2: Vec3, val p3: Vec3,
        val bitmap: Bitmap,
        val shade: Float,
        val depth: Float
    )

    private val animRunnable = object : Runnable {
        override fun run() {
            if (animateWalk && !pausedByLifecycle && animStyle != "STATIC" && isAttachedToWindow && visibility == VISIBLE) {
                animPhase += 0.055f * animSpeed
                if (!isDragging) {
                    when (animStyle) {
                        "SLOW_SPIN" -> yawDeg = (yawDeg + 0.55f * animSpeed) % 360f
                        "IDLE_WALK" -> yawDeg = (yawDeg + 0.28f * animSpeed) % 360f
                        "BREATHE" -> yawDeg = -18f + sin((animPhase * 0.4f).toDouble()).toFloat() * 14f
                    }
                }
                invalidate()
                postDelayed(this, 33L)
            }
        }
    }

    fun setAnimationStyle(style: String, speed: Float = 1.0f) {
        animStyle = style
        animSpeed = speed.coerceIn(0.25f, 2.5f)
        animateWalk = style != "STATIC"
        removeCallbacks(animRunnable)
        if (animateWalk && !pausedByLifecycle && isAttachedToWindow) post(animRunnable)
        invalidate()
    }

    fun setGlowColor(color: Int) {
        glowColor = color
        gridPaint.color = Color.argb(56, Color.red(color), Color.green(color), Color.blue(color))
        invalidate()
    }

    fun setShowPedestal(show: Boolean) {
        showPedestal = show
        invalidate()
    }

    fun setTouchInteractive(enabled: Boolean) {
        touchInteractive = enabled
    }

    fun setPaused(paused: Boolean) {
        pausedByLifecycle = paused
        removeCallbacks(animRunnable)
        if (!paused && animateWalk && animStyle != "STATIC" && isAttachedToWindow) post(animRunnable)
    }

    fun setZoom(value: Float) {
        zoom = value.coerceIn(0.6f, 2.2f)
        invalidate()
    }

    fun setSkin(bitmap: Bitmap?, slim: Boolean = isSlimModel) {
        clearFaceCache()
        skinBitmap = bitmap
        isSlimModel = slim
        invalidate()
    }

    fun setSlimModel(slim: Boolean) {
        if (isSlimModel != slim) {
            isSlimModel = slim
            clearFaceCache()
            invalidate()
        }
    }

    fun setShowOverlays(show: Boolean) {
        showOverlays = show
        invalidate()
    }

    fun setCape(bitmap: Bitmap?, visible: Boolean) {
        capeBitmap = bitmap
        showCape = visible
        clearFaceCache()
        invalidate()
    }

    fun setShowCape(visible: Boolean) {
        showCape = visible
        invalidate()
    }

    fun setAnimateWalk(enabled: Boolean) {
        animateWalk = enabled
        removeCallbacks(animRunnable)
        if (enabled && isAttachedToWindow) post(animRunnable)
        invalidate()
    }

    fun adjustZoom(delta: Float) {
        zoom = (zoom + delta).coerceIn(0.6f, 2.2f)
        invalidate()
    }

    fun resetCamera() {
        yawDeg = -24f
        pitchDeg = 10f
        zoom = 1.0f
        animPhase = 0f
        invalidate()
    }

    fun rotateBy(deltaYaw: Float) {
        yawDeg = (yawDeg + deltaYaw) % 360f
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (animateWalk) post(animRunnable)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        removeCallbacks(animRunnable)
        clearFaceCache()
    }

    private fun clearFaceCache() {
        for (b in faceBitmaps.values) {
            if (!b.isRecycled) b.recycle()
        }
        faceBitmaps.clear()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!touchInteractive) return false
        scaleDetector.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastTouchX = event.x
                lastTouchY = event.y
                isDragging = true
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                if (!scaleDetector.isInProgress && isDragging) {
                    val dx = event.x - lastTouchX
                    val dy = event.y - lastTouchY
                    yawDeg = (yawDeg + dx * 0.65f) % 360f
                    pitchDeg = (pitchDeg + dy * 0.45f).coerceIn(-65f, 65f)
                    lastTouchX = event.x
                    lastTouchY = event.y
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                isDragging = false
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // Subtle themed stage glow underneath character
        val cx = w * 0.5f
        val cy = h * 0.5f
        if (showPedestal) {
            glowPaint.shader = RadialGradient(
                cx, h * 0.80f, (minOf(w, h) * 0.45f).coerceAtLeast(10f),
                Color.argb(72, Color.red(glowColor), Color.green(glowColor), Color.blue(glowColor)),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, h * 0.80f, minOf(w, h) * 0.45f, glowPaint)

            // Subtle pedestal ellipse
            val rx = minOf(w, h) * 0.28f * zoom
            val ry = rx * 0.26f
            canvas.drawOval(cx - rx, h * 0.83f - ry, cx + rx, h * 0.83f + ry, gridPaint)
        } else {
            // Soft ground shadow only so character floats naturally inside Minecraft biome background
            glowPaint.shader = RadialGradient(
                cx, h * 0.84f, (minOf(w, h) * 0.34f).coerceAtLeast(10f),
                Color.argb(115, 0, 0, 0),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
            canvas.save()
            canvas.scale(1f, 0.34f, cx, h * 0.84f)
            canvas.drawCircle(cx, h * 0.84f, minOf(w, h) * 0.34f, glowPaint)
            canvas.restore()
        }

        val skin = skinBitmap ?: return
        if (skin.isRecycled) return
        val isLegacy = skin.height == skin.width / 2

        val armW = if (isSlimModel) 3f else 4f
        val swing = when {
            !animateWalk || animStyle == "STATIC" -> 0f
            animStyle == "BREATHE" -> sin(animPhase.toDouble()).toFloat() * 0.08f
            else -> sin(animPhase.toDouble()).toFloat() * 0.32f
        }

        val quads = ArrayList<Quad>(96)

        // Coordinate system: origin at character center (torso mid), +Y is down, +Z is forward (front of player), +X is player's left
        // Head: 8x8x8, centered at (0, -10, 0)
        addBox(quads, skin, 8f, 8f, 8f, 0, 0, 0f, -10f, 0f, 0f, 0f, 0f, false)
        if (showOverlays) {
            addBox(quads, skin, 8.9f, 8.9f, 8.9f, 32, 0, 0f, -10f, 0f, 0f, 0f, 0f, true)
        }

        // Torso: 8x12x4, centered at (0, 0, 0)
        addBox(quads, skin, 8f, 12f, 4f, 16, 16, 0f, 0f, 0f, 0f, 0f, 0f, false)
        if (showOverlays && !isLegacy) {
            addBox(quads, skin, 8.5f, 12.5f, 4.5f, 16, 32, 0f, 0f, 0f, 0f, 0f, 0f, true)
        }

        // Right arm (viewer left when looking at front, X = -(4 + armW/2))
        val armX = 4f + armW / 2f
        addBox(quads, skin, armW, 12f, 4f, 40, 16, -armX, 0f, 0f, -armX, -4f, swing, false, texW = armW.toInt())
        if (showOverlays && !isLegacy) {
            addBox(quads, skin, armW + 0.5f, 12.5f, 4.5f, 40, 32, -armX, 0f, 0f, -armX, -4f, swing, true, texW = armW.toInt())
        }

        // Left arm
        val lArmU = if (isLegacy) 40 else 32
        val lArmV = if (isLegacy) 16 else 48
        addBox(quads, skin, armW, 12f, 4f, lArmU, lArmV, armX, 0f, 0f, armX, -4f, -swing, false, texW = armW.toInt())
        if (showOverlays && !isLegacy) {
            addBox(quads, skin, armW + 0.5f, 12.5f, 4.5f, 48, 48, armX, 0f, 0f, armX, -4f, -swing, true, texW = armW.toInt())
        }

        // Right leg
        addBox(quads, skin, 4f, 12f, 4f, 0, 16, -2f, 12f, 0f, -2f, 6f, -swing * 0.85f, false)
        if (showOverlays && !isLegacy) {
            addBox(quads, skin, 4.5f, 12.5f, 4.5f, 0, 32, -2f, 12f, 0f, -2f, 6f, -swing * 0.85f, true)
        }

        // Left leg
        val lLegU = if (isLegacy) 0 else 16
        val lLegV = if (isLegacy) 16 else 48
        addBox(quads, skin, 4f, 12f, 4f, lLegU, lLegV, 2f, 12f, 0f, 2f, 6f, swing * 0.85f, false)
        if (showOverlays && !isLegacy) {
            addBox(quads, skin, 4.5f, 12.5f, 4.5f, 0, 48, 2f, 12f, 0f, 2f, 6f, swing * 0.85f, true)
        }

        // Optional back cape (10x16x1)
        val cape = capeBitmap
        if (showCape && cape != null && !cape.isRecycled) {
            val capeTilt = 0.16f + (if (animateWalk) kotlin.math.abs(swing) * 0.35f else 0f)
            addBox(quads, cape, 10f, 16f, 1f, 0, 0, 0f, 2f, -2.9f, 0f, -6f, capeTilt, false, isCape = true)
        }

        // Sort back-to-front (painter's algorithm)
        quads.sortByDescending { it.depth }

        val scale = (minOf(w, h) / 42f) * zoom
        val camDist = 68f
        val offsetY = h * 0.45f

        for (q in quads) {
            project(q.p0, cx, offsetY, scale, camDist, 0)
            project(q.p1, cx, offsetY, scale, camDist, 2)
            project(q.p3, cx, offsetY, scale, camDist, 4) // bottom-left for 1x1 mesh
            project(q.p2, cx, offsetY, scale, camDist, 6) // bottom-right for 1x1 mesh

            if (q.shade < 0.99f) {
                val cm = ColorMatrix().apply { setScale(q.shade, q.shade, q.shade, 1f) }
                meshPaint.colorFilter = ColorMatrixColorFilter(cm)
            } else {
                meshPaint.colorFilter = null
            }
            canvas.drawBitmapMesh(q.bitmap, 1, 1, meshVerts, 0, null, 0, meshPaint)
        }
        meshPaint.colorFilter = null
    }

    private fun project(v: Vec3, cx: Float, cy: Float, scale: Float, camDist: Float, idx: Int) {
        val f = camDist / (camDist + v.z).coerceAtLeast(8f)
        meshVerts[idx] = cx + v.x * scale * f
        meshVerts[idx + 1] = cy + v.y * scale * f
    }

    private fun rotateWorld(x: Float, y: Float, z: Float): Vec3 {
        val yr = Math.toRadians(yawDeg.toDouble())
        val pr = Math.toRadians(pitchDeg.toDouble())
        val cy = cos(yr).toFloat()
        val sy = sin(yr).toFloat()
        val cp = cos(pr).toFloat()
        val sp = sin(pr).toFloat()

        // Rotate around Y (yaw)
        val x1 = x * cy + z * sy
        val z1 = -x * sy + z * cy
        // Rotate around X (pitch)
        val y2 = y * cp - z1 * sp
        val z2 = y * sp + z1 * cp
        return Vec3(x1, y2, z2)
    }

    private fun rotateLocalX(x: Float, y: Float, z: Float, px: Float, py: Float, angleRad: Float): Vec3 {
        if (angleRad == 0f) return Vec3(x, y, z)
        val dy = y - py
        val c = cos(angleRad.toDouble()).toFloat()
        val s = sin(angleRad.toDouble()).toFloat()
        return Vec3(x, py + dy * c - z * s, dy * s + z * c)
    }

    private fun subBitmap(src: Bitmap, u: Int, v: Int, w: Int, h: Int, isCape: Boolean): Bitmap? {
        val scale = (src.width / 64).coerceAtLeast(1)
        val su = (u * scale).coerceIn(0, src.width - 1)
        val sv = (v * scale).coerceIn(0, src.height - 1)
        val sw = (w * scale).coerceAtLeast(1).coerceAtMost(src.width - su)
        val sh = (h * scale).coerceAtLeast(1).coerceAtMost(src.height - sv)
        val key = ((if (isCape) 1L else 0L) shl 48) or
            (su.toLong() shl 36) or (sv.toLong() shl 24) or (sw.toLong() shl 12) or sh.toLong()
        faceBitmaps[key]?.let { if (!it.isRecycled) return it }
        return try {
            val sub = Bitmap.createBitmap(src, su, sv, sw, sh)
            faceBitmaps[key] = sub
            sub
        } catch (_: Exception) {
            null
        }
    }

    private fun addBox(
        out: MutableList<Quad>,
        tex: Bitmap,
        bw: Float, bh: Float, bd: Float,
        u: Int, v: Int,
        cx: Float, cy: Float, cz: Float,
        pivotX: Float, pivotY: Float,
        swingXRad: Float,
        isOverlay: Boolean,
        texW: Int = bw.toInt(),
        texH: Int = bh.toInt(),
        texD: Int = bd.toInt(),
        isCape: Boolean = false
    ) {
        val hw = bw / 2f
        val hh = bh / 2f
        val hd = bd / 2f

        fun pt(lx: Float, ly: Float, lz: Float): Vec3 {
            val l = rotateLocalX(cx + lx, cy + ly, cz + lz, pivotX, pivotY, swingXRad)
            return rotateWorld(l.x, l.y, l.z)
        }

        val v000 = pt(-hw, -hh, -hd)
        val v100 = pt(hw, -hh, -hd)
        val v110 = pt(hw, hh, -hd)
        val v010 = pt(-hw, hh, -hd)
        val v001 = pt(-hw, -hh, hd)
        val v101 = pt(hw, -hh, hd)
        val v111 = pt(hw, hh, hd)
        val v011 = pt(-hw, hh, hd)

        fun pushFace(a: Vec3, b: Vec3, c: Vec3, d: Vec3, fu: Int, fv: Int, fw: Int, fh: Int, shade: Float) {
            // Back-face culling in camera space (camera looks toward +Z? Actually +Z points away from viewer when f = d/(d+z), so front has negative z cross)
            val ux = b.x - a.x
            val uy = b.y - a.y
            val vx = c.x - a.x
            val vy = c.y - a.y
            val crossZ = ux * vy - uy * vx
            if (!isOverlay && crossZ < 0f) return
            val bmp = subBitmap(tex, fu, fv, fw, fh, isCape) ?: return
            val depth = (a.z + b.z + c.z + d.z) * 0.25f - (if (isOverlay) 0.08f else 0f)
            out.add(Quad(a, b, c, d, bmp, shade, depth))
        }

        // Standard Minecraft box UV unfolding
        val td = texD
        val tw = texW
        val th = texH
        // Front (+Z facing viewer when yaw=0 -> actually -Z is closer to camera in camDist/(camDist+z), let's make front at -Z? Rotate 180 or set front at -Z)
        // With f = camDist / (camDist + z), smaller z is CLOSER to viewer. So front face is at -hd:
        pushFace(v000, v100, v110, v010, u + td, v + td, tw, th, 1.0f)                 // Front
        pushFace(v101, v001, v011, v111, u + td + tw + td, v + td, tw, th, 0.84f)      // Back
        pushFace(v001, v000, v010, v011, u, v + td, td, th, 0.88f)                     // Right side
        pushFace(v100, v101, v111, v110, u + td + tw, v + td, td, th, 0.88f)           // Left side
        pushFace(v001, v101, v100, v000, u + td, v, tw, td, 0.96f)                     // Top
        pushFace(v010, v110, v111, v011, u + td + tw, v, tw, td, 0.72f)                // Bottom
    }
}
