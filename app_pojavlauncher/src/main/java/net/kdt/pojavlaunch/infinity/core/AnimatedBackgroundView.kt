package net.kdt.pojavlaunch.infinity.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ImageDecoder
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.SurfaceTexture
import android.graphics.drawable.AnimatedImageDrawable
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Build
import android.util.AttributeSet
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Lightweight, low-end-safe multi-layer launcher background view supporting:
 * 1. Built-in Minecraft Biome wallpapers & imported PNG/JPG/JPEG/WEBP images
 *    with brightness, blur (API 31+), scale mode, focal position (X/Y), and dark overlay scrim.
 * 2. Custom animated GIF / animated WebP via Android 9+ ImageDecoder + AnimatedImageDrawable.
 * 3. Custom looping MP4 video via TextureView + muted MediaPlayer with static fallback frame.
 * 4. 8 built-in Minecraft procedural Canvas particle effects capped at ~28 FPS.
 * Automatically pauses when the launcher is minimized or detached.
 */
class AnimatedBackgroundView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private val staticImage = ImageView(context).apply {
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        scaleType = ImageView.ScaleType.MATRIX
    }
    private val videoView = TextureView(context).apply {
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        visibility = GONE
    }
    private val particleCanvas = ParticleOverlayView(context).apply {
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        visibility = GONE
    }
    private val scrimView = View(context).apply {
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
    }

    private var currentBg = InfinityDesignStore.BackgroundConfig()
    private var currentAnim = InfinityDesignStore.AnimatedThemeConfig()
    private var currentSolidColor = 0xFF0A0E16.toInt()
    private var animationsMasterEnabled = true
    private var isPausedByLifecycle = false

    private var loadedStaticKey: String? = null
    private var loadedStaticBitmap: Bitmap? = null
    private var animatedDrawable: AnimatedImageDrawable? = null
    private var mediaPlayer: MediaPlayer? = null
    private var activeVideoPath: String? = null
    private var videoSurface: Surface? = null
    private var videoWidth = 0
    private var videoHeight = 0

    init {
        setBackgroundColor(currentSolidColor)
        addView(staticImage)
        addView(videoView)
        addView(particleCanvas)
        addView(scrimView)

        videoView.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                videoSurface?.release()
                videoSurface = Surface(st)
                if (activeVideoPath != null) {
                    startMediaPlayer(activeVideoPath!!)
                }
            }
            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                applyVideoTransform()
            }
            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                releaseMediaPlayer()
                videoSurface?.release()
                videoSurface = null
                return true
            }
            override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
        }
    }

    fun applyConfig(
        bg: InfinityDesignStore.BackgroundConfig,
        anim: InfinityDesignStore.AnimatedThemeConfig,
        solidColor: Int,
        masterAnimEnabled: Boolean = true,
        compactPreview: Boolean = false
    ) {
        currentBg = bg.copy()
        currentAnim = anim.copy()
        currentSolidColor = solidColor
        animationsMasterEnabled = masterAnimEnabled

        setBackgroundColor(solidColor)
        val overlay = Color.argb(
            bg.overlayAlpha.coerceIn(0, 235),
            Color.red(bg.overlayColor),
            Color.green(bg.overlayColor),
            Color.blue(bg.overlayColor)
        )
        scrimView.setBackgroundColor(overlay)

        val shouldUseCustomAnim = anim.useCustomAnim && anim.customAnimPath.isNotBlank() && File(anim.customAnimPath).isFile
        if (shouldUseCustomAnim) {
            when (anim.customAnimFormat.uppercase()) {
                "MP4" -> showMp4(anim.customAnimPath, compactPreview)
                "GIF", "WEBP" -> showAnimatedImage(anim.customAnimPath)
                else -> showStaticFallback(bg, compactPreview)
            }
        } else {
            stopCustomAnimations()
            showStaticLayer(bg, compactPreview)
        }

        // Brightness filter on static image
        val b = bg.brightness.coerceIn(0.2f, 1.5f)
        val cm = ColorMatrix(
            floatArrayOf(
                b, 0f, 0f, 0f, 0f,
                0f, b, 0f, 0f, 0f,
                0f, 0f, b, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        staticImage.colorFilter = ColorMatrixColorFilter(cm)

        // Blur (Android 12+ API 31 RenderEffect — hardware accelerated, zero CPU bitmap copy!)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val effect = if (bg.blurRadius >= 1f) {
                RenderEffect.createBlurEffect(bg.blurRadius, bg.blurRadius, Shader.TileMode.CLAMP)
            } else null
            staticImage.setRenderEffect(effect)
            videoView.setRenderEffect(effect)
        }

        // Built-in lightweight Canvas particle layer
        val builtin = InfinityDesignStore.BuiltinAnimEffect.fromId(anim.builtinEffect)
        if (!shouldUseCustomAnim && builtin != InfinityDesignStore.BuiltinAnimEffect.NONE && masterAnimEnabled) {
            particleCanvas.visibility = VISIBLE
            particleCanvas.configure(
                effect = builtin,
                density = anim.density,
                speed = anim.speed,
                playing = anim.playing && !isPausedByLifecycle,
                compact = compactPreview
            )
        } else {
            particleCanvas.configure(InfinityDesignStore.BuiltinAnimEffect.NONE, "LOW", 1f, false, compactPreview)
            particleCanvas.visibility = GONE
        }
    }

    private fun showStaticLayer(bg: InfinityDesignStore.BackgroundConfig, compact: Boolean) {
        videoView.visibility = GONE
        if (bg.mode == "SOLID") {
            staticImage.setImageDrawable(null)
            staticImage.visibility = GONE
            loadedStaticKey = "SOLID"
            return
        }
        staticImage.visibility = VISIBLE
        val maxDim = if (compact) 480 else 1280
        val key = if (bg.mode == "CUSTOM_IMAGE" && bg.customImagePath.isNotBlank() && File(bg.customImagePath).isFile) {
            "FILE:${bg.customImagePath}:$maxDim"
        } else {
            "BIOME:${bg.biomeId}:$maxDim"
        }
        if (key != loadedStaticKey || loadedStaticBitmap == null || loadedStaticBitmap!!.isRecycled) {
            val bmp = if (key.startsWith("FILE:")) {
                decodeSampledFile(bg.customImagePath, maxDim)
            } else {
                val resId = InfinityDesignStore.BiomeBg.fromId(bg.biomeId).drawableRes
                decodeSampledRes(resId, maxDim)
            }
            if (bmp != null) {
                loadedStaticBitmap = bmp
                loadedStaticKey = key
                staticImage.setImageBitmap(bmp)
            } else {
                staticImage.setImageResource(InfinityDesignStore.BiomeBg.MOUNTAINS.drawableRes)
            }
        }
        applyStaticImageMatrix()
    }

    private fun showStaticFallback(bg: InfinityDesignStore.BackgroundConfig, compact: Boolean) {
        stopCustomAnimations()
        showStaticLayer(bg, compact)
    }

    private fun showAnimatedImage(path: String) {
        releaseMediaPlayer()
        activeVideoPath = null
        videoView.visibility = GONE
        staticImage.visibility = VISIBLE

        val key = "ANIM:$path"
        if (key == loadedStaticKey && animatedDrawable != null) {
            updateAnimatedDrawableState()
            return
        }
        stopAnimatedDrawable()
        try {
            val src = ImageDecoder.createSource(File(path))
            val drawable = ImageDecoder.decodeDrawable(src) { decoder, info, _ ->
                // Cap decoded frame size for low-end memory safety
                val w = info.size.width
                val h = info.size.height
                if (w > 1280 || h > 720) {
                    val scale = min(1280f / w, 720f / h)
                    decoder.setTargetSize(max(1, (w * scale).toInt()), max(1, (h * scale).toInt()))
                }
            }
            staticImage.scaleType = when (currentBg.scaleMode) {
                "FIT" -> ImageView.ScaleType.FIT_CENTER
                "FILL" -> ImageView.ScaleType.FIT_XY
                "CENTER" -> ImageView.ScaleType.CENTER
                else -> ImageView.ScaleType.CENTER_CROP
            }
            staticImage.setImageDrawable(drawable)
            loadedStaticKey = key
            if (drawable is AnimatedImageDrawable) {
                animatedDrawable = drawable
                drawable.repeatCount = if (currentAnim.loop) AnimatedImageDrawable.REPEAT_INFINITE else 0
                updateAnimatedDrawableState()
            }
        } catch (_: Exception) {
            // Static fallback if format is corrupt/unsupported
            val bmp = decodeSampledFile(path, 1024)
            if (bmp != null) {
                staticImage.setImageBitmap(bmp)
                loadedStaticBitmap = bmp
                loadedStaticKey = "FALLBACK:$path"
                applyStaticImageMatrix()
            } else {
                showStaticLayer(currentBg, false)
            }
        }
    }

    private fun updateAnimatedDrawableState() {
        val d = animatedDrawable ?: return
        d.repeatCount = if (currentAnim.loop) AnimatedImageDrawable.REPEAT_INFINITE else 0
        val shouldPlay = animationsMasterEnabled && currentAnim.playing && !isPausedByLifecycle
        if (shouldPlay && !d.isRunning) d.start()
        else if (!shouldPlay && d.isRunning) d.stop()
    }

    private fun showMp4(path: String, compact: Boolean) {
        stopAnimatedDrawable()
        // Always load first frame as static fallback behind video!
        val thumbKey = "MP4THUMB:$path"
        if (loadedStaticKey != thumbKey) {
            val frame = extractVideoFirstFrame(path, if (compact) 480 else 1024)
            if (frame != null) {
                loadedStaticBitmap = frame
                loadedStaticKey = thumbKey
                staticImage.setImageBitmap(frame)
                staticImage.visibility = VISIBLE
                applyStaticImageMatrix()
            } else {
                showStaticLayer(currentBg, compact)
            }
        }
        if (!animationsMasterEnabled) {
            releaseMediaPlayer()
            videoView.visibility = GONE
            return
        }
        videoView.visibility = VISIBLE
        if (activeVideoPath != path) {
            activeVideoPath = path
            if (videoSurface != null) startMediaPlayer(path)
        } else {
            updateMediaPlayerState()
        }
    }

    private fun startMediaPlayer(path: String) {
        releaseMediaPlayer()
        val surf = videoSurface ?: return
        try {
            val mp = MediaPlayer()
            mp.setDataSource(path)
            mp.setSurface(surf)
            mp.setVolume(0f, 0f)
            mp.isLooping = currentAnim.loop
            mp.setOnVideoSizeChangedListener { _, w, h ->
                videoWidth = w
                videoHeight = h
                applyVideoTransform()
            }
            mp.setOnPreparedListener { player ->
                runCatching {
                    player.playbackParams = PlaybackParams().setSpeed(currentAnim.speed.coerceIn(0.25f, 2.5f))
                }
                if (currentAnim.playing && !isPausedByLifecycle && animationsMasterEnabled) {
                    player.start()
                } else {
                    player.seekTo(0)
                }
            }
            mp.setOnErrorListener { _, _, _ ->
                // Graceful fallback to static frame on unsupported codec
                videoView.visibility = GONE
                releaseMediaPlayer()
                true
            }
            mp.prepareAsync()
            mediaPlayer = mp
        } catch (_: Exception) {
            videoView.visibility = GONE
            releaseMediaPlayer()
        }
    }

    private fun updateMediaPlayerState() {
        val mp = mediaPlayer ?: return
        runCatching {
            mp.isLooping = currentAnim.loop
            val shouldPlay = animationsMasterEnabled && currentAnim.playing && !isPausedByLifecycle
            if (shouldPlay) {
                runCatching {
                    mp.playbackParams = PlaybackParams().setSpeed(currentAnim.speed.coerceIn(0.25f, 2.5f))
                }
                if (!mp.isPlaying) mp.start()
            } else if (mp.isPlaying) {
                mp.pause()
            }
        }
    }

    private fun stopAnimatedDrawable() {
        animatedDrawable?.stop()
        animatedDrawable = null
    }

    private fun releaseMediaPlayer() {
        mediaPlayer?.let {
            runCatching { it.stop() }
            runCatching { it.release() }
        }
        mediaPlayer = null
    }

    private fun stopCustomAnimations() {
        stopAnimatedDrawable()
        releaseMediaPlayer()
        activeVideoPath = null
        videoView.visibility = GONE
    }

    fun onHostPause() {
        if (!currentAnim.pauseOnMinimize) return
        isPausedByLifecycle = true
        animatedDrawable?.stop()
        runCatching { if (mediaPlayer?.isPlaying == true) mediaPlayer?.pause() }
        particleCanvas.setPlaying(false)
    }

    fun onHostResume() {
        isPausedByLifecycle = false
        updateAnimatedDrawableState()
        updateMediaPlayerState()
        val builtin = InfinityDesignStore.BuiltinAnimEffect.fromId(currentAnim.builtinEffect)
        if (!currentAnim.useCustomAnim && builtin != InfinityDesignStore.BuiltinAnimEffect.NONE && animationsMasterEnabled) {
            particleCanvas.setPlaying(currentAnim.playing)
        }
    }

    fun release() {
        stopCustomAnimations()
        particleCanvas.setPlaying(false)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        applyStaticImageMatrix()
        applyVideoTransform()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        release()
    }

    private fun applyStaticImageMatrix() {
        if (animatedDrawable != null) return
        val bmp = loadedStaticBitmap ?: return
        if (width <= 0 || height <= 0 || bmp.width <= 0 || bmp.height <= 0) return
        staticImage.scaleType = ImageView.ScaleType.MATRIX
        val vw = width.toFloat()
        val vh = height.toFloat()
        val bw = bmp.width.toFloat()
        val bh = bmp.height.toFloat()
        val m = Matrix()
        when (currentBg.scaleMode) {
            "FIT" -> {
                val s = min(vw / bw, vh / bh)
                val dx = (vw - bw * s) * currentBg.posX
                val dy = (vh - bh * s) * currentBg.posY
                m.setScale(s, s)
                m.postTranslate(dx, dy)
            }
            "FILL" -> {
                m.setScale(vw / bw, vh / bh)
            }
            "CENTER" -> {
                val dx = (vw - bw) * currentBg.posX
                val dy = (vh - bh) * currentBg.posY
                m.setTranslate(dx, dy)
            }
            else -> { // CROP
                val s = max(vw / bw, vh / bh)
                val dx = (vw - bw * s) * currentBg.posX
                val dy = (vh - bh * s) * currentBg.posY
                m.setScale(s, s)
                m.postTranslate(dx, dy)
            }
        }
        staticImage.imageMatrix = m
    }

    private fun applyVideoTransform() {
        if (width <= 0 || height <= 0 || videoWidth <= 0 || videoHeight <= 0) return
        val vw = width.toFloat()
        val vh = height.toFloat()
        val scaleX = videoWidth.toFloat() / vw
        val scaleY = videoHeight.toFloat() / vh
        val m = Matrix()
        val scale = if (currentBg.scaleMode == "FIT") max(scaleX, scaleY) else min(scaleX, scaleY)
        val sx = scaleX / scale
        val sy = scaleY / scale
        m.setScale(sx, sy, vw * currentBg.posX, vh * currentBg.posY)
        videoView.setTransform(m)
    }

    private fun decodeSampledFile(path: String, maxDim: Int): Bitmap? = runCatching {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, opts)
        if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
        var sample = 1
        while (opts.outWidth / sample > maxDim * 2 || opts.outHeight / sample > maxDim * 2) sample *= 2
        BitmapFactory.decodeFile(path, BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        })
    }.getOrNull()

    private fun decodeSampledRes(resId: Int, maxDim: Int): Bitmap? = runCatching {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeResource(resources, resId, opts)
        if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
        var sample = 1
        while (opts.outWidth / sample > maxDim * 2 || opts.outHeight / sample > maxDim * 2) sample *= 2
        BitmapFactory.decodeResource(resources, resId, BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        })
    }.getOrNull()

    private fun extractVideoFirstFrame(path: String, maxDim: Int): Bitmap? {
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(path)
            val raw = mmr.getFrameAtTime(0) ?: return null
            if (raw.width > maxDim || raw.height > maxDim) {
                val s = min(maxDim.toFloat() / raw.width, maxDim.toFloat() / raw.height)
                Bitmap.createScaledBitmap(raw, max(1, (raw.width * s).toInt()), max(1, (raw.height * s).toInt()), true)
            } else raw
        } catch (_: Exception) {
            null
        } finally {
            runCatching { mmr.release() }
        }
    }

    /** Ultra-lightweight Canvas particle engine capped at ~28 FPS for low-end devices. */
    private class ParticleOverlayView(context: Context) : View(context) {
        private data class Particle(
            var x: Float, var y: Float, var vx: Float, var vy: Float,
            var size: Float, var phase: Float, var alpha: Int, var tint: Int
        )

        private var effect = InfinityDesignStore.BuiltinAnimEffect.NONE
        private var speed = 1.0f
        private var playing = false
        private var time = 0f
        private val particles = ArrayList<Particle>()
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val auroraPath = Path()

        private val ticker = object : Runnable {
            override fun run() {
                if (!playing || effect == InfinityDesignStore.BuiltinAnimEffect.NONE || !isAttachedToWindow) return
                step()
                invalidate()
                postDelayed(this, 36L) // ~28 FPS gentle frame budget
            }
        }

        fun configure(
            effect: InfinityDesignStore.BuiltinAnimEffect,
            density: String,
            speed: Float,
            playing: Boolean,
            compact: Boolean
        ) {
            val count = when (density) {
                "HIGH" -> if (compact) 26 else 56
                "MEDIUM" -> if (compact) 18 else 36
                else -> if (compact) 10 else 20
            }
            val rebuild = this.effect != effect || particles.size != count
            this.effect = effect
            this.speed = speed.coerceIn(0.25f, 2.5f)
            if (rebuild) rebuildParticles(count)
            setPlaying(playing)
            invalidate()
        }

        fun setPlaying(play: Boolean) {
            playing = play
            removeCallbacks(ticker)
            if (playing && effect != InfinityDesignStore.BuiltinAnimEffect.NONE && isAttachedToWindow) {
                post(ticker)
            }
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            if (playing && effect != InfinityDesignStore.BuiltinAnimEffect.NONE) post(ticker)
        }

        override fun onDetachedFromWindow() {
            super.onDetachedFromWindow()
            removeCallbacks(ticker)
        }

        private fun rebuildParticles(count: Int) {
            particles.clear()
            if (effect == InfinityDesignStore.BuiltinAnimEffect.NONE || effect == InfinityDesignStore.BuiltinAnimEffect.AURORA) return
            val rng = Random(effect.ordinal * 997 + count)
            for (i in 0 until count) {
                val p = when (effect) {
                    InfinityDesignStore.BuiltinAnimEffect.FIREFLIES -> Particle(
                        rng.nextFloat(), rng.nextFloat(), (rng.nextFloat() - 0.5f) * 0.0018f,
                        (rng.nextFloat() - 0.5f) * 0.0015f, 2.5f + rng.nextFloat() * 3.5f,
                        rng.nextFloat() * 6.28f, 180, if (i % 2 == 0) 0xFFFDE047.toInt() else 0xFFBEF264.toInt()
                    )
                    InfinityDesignStore.BuiltinAnimEffect.CHERRY_PETALS -> Particle(
                        rng.nextFloat(), rng.nextFloat(), 0.0014f + rng.nextFloat() * 0.002f,
                        0.0016f + rng.nextFloat() * 0.0025f, 4f + rng.nextFloat() * 4.5f,
                        rng.nextFloat() * 6.28f, 195, if (i % 2 == 0) 0xFFF9A8D4.toInt() else 0xFFFBCFE8.toInt()
                    )
                    InfinityDesignStore.BuiltinAnimEffect.NETHER_EMBERS -> Particle(
                        rng.nextFloat(), rng.nextFloat(), (rng.nextFloat() - 0.5f) * 0.002f,
                        -(0.002f + rng.nextFloat() * 0.0038f), 2.2f + rng.nextFloat() * 3.2f,
                        rng.nextFloat() * 6.28f, 220, if (i % 3 == 0) 0xFFFDE047.toInt() else 0xFFF97316.toInt()
                    )
                    InfinityDesignStore.BuiltinAnimEffect.END_VOID -> Particle(
                        rng.nextFloat(), rng.nextFloat(), (rng.nextFloat() - 0.5f) * 0.0012f,
                        -(0.0008f + rng.nextFloat() * 0.0018f), 2.5f + rng.nextFloat() * 3.5f,
                        rng.nextFloat() * 6.28f, 185, if (i % 2 == 0) 0xFFC084FC.toInt() else 0xFFE879F9.toInt()
                    )
                    InfinityDesignStore.BuiltinAnimEffect.OCEAN_BUBBLES -> Particle(
                        rng.nextFloat(), rng.nextFloat(), (rng.nextFloat() - 0.5f) * 0.0009f,
                        -(0.0015f + rng.nextFloat() * 0.0025f), 3f + rng.nextFloat() * 5.5f,
                        rng.nextFloat() * 6.28f, 150, 0xFF67E8F9.toInt()
                    )
                    InfinityDesignStore.BuiltinAnimEffect.SNOWFALL -> Particle(
                        rng.nextFloat(), rng.nextFloat(), (rng.nextFloat() - 0.5f) * 0.0015f,
                        0.0018f + rng.nextFloat() * 0.0028f, 2f + rng.nextFloat() * 3.2f,
                        rng.nextFloat() * 6.28f, 195, Color.WHITE
                    )
                    else -> Particle( // STARFIELD
                        rng.nextFloat(), rng.nextFloat() * 0.72f, 0f, 0f,
                        1.5f + rng.nextFloat() * 2.2f, rng.nextFloat() * 6.28f, 200, 0xFFE0F2FE.toInt()
                    )
                }
                particles.add(p)
            }
        }

        private fun step() {
            time += 0.035f * speed
            for (p in particles) {
                p.phase += 0.06f * speed
                p.x += (p.vx + sin(p.phase) * 0.0004f) * speed
                p.y += p.vy * speed
                if (p.x < -0.04f) p.x = 1.04f
                if (p.x > 1.04f) p.x = -0.04f
                if (p.y < -0.04f) p.y = 1.04f
                if (p.y > 1.04f) p.y = -0.04f
            }
        }

        override fun onDraw(canvas: Canvas) {
            if (width <= 0 || height <= 0 || effect == InfinityDesignStore.BuiltinAnimEffect.NONE) return
            val w = width.toFloat()
            val h = height.toFloat()
            val dp = resources.displayMetrics.density

            if (effect == InfinityDesignStore.BuiltinAnimEffect.AURORA) {
                drawAurora(canvas, w, h)
                return
            }

            for (p in particles) {
                val px = p.x * w
                val py = p.y * h
                val twinkle = (0.45f + 0.55f * (0.5f + 0.5f * sin(p.phase)))
                val a = (p.alpha * twinkle).toInt().coerceIn(20, 240)
                when (effect) {
                    InfinityDesignStore.BuiltinAnimEffect.OCEAN_BUBBLES -> {
                        strokePaint.color = Color.argb(a, Color.red(p.tint), Color.green(p.tint), Color.blue(p.tint))
                        strokePaint.strokeWidth = 1.2f * dp
                        canvas.drawCircle(px, py, p.size * dp, strokePaint)
                    }
                    InfinityDesignStore.BuiltinAnimEffect.CHERRY_PETALS -> {
                        paint.color = Color.argb(a, Color.red(p.tint), Color.green(p.tint), Color.blue(p.tint))
                        val s = p.size * dp
                        canvas.save()
                        canvas.translate(px, py)
                        canvas.rotate((p.phase * 45f) % 360f)
                        canvas.drawRect(-s * 0.6f, -s * 0.35f, s * 0.6f, s * 0.35f, paint)
                        canvas.restore()
                    }
                    InfinityDesignStore.BuiltinAnimEffect.FIREFLIES,
                    InfinityDesignStore.BuiltinAnimEffect.NETHER_EMBERS -> {
                        paint.color = Color.argb(a / 3, Color.red(p.tint), Color.green(p.tint), Color.blue(p.tint))
                        canvas.drawCircle(px, py, p.size * dp * 2.2f, paint)
                        paint.color = Color.argb(a, Color.red(p.tint), Color.green(p.tint), Color.blue(p.tint))
                        canvas.drawRect(px - p.size * dp * 0.5f, py - p.size * dp * 0.5f, px + p.size * dp * 0.5f, py + p.size * dp * 0.5f, paint)
                    }
                    else -> {
                        paint.color = Color.argb(a, Color.red(p.tint), Color.green(p.tint), Color.blue(p.tint))
                        val r = p.size * dp * 0.55f
                        canvas.drawRect(px - r, py - r, px + r, py + r, paint)
                    }
                }
            }
        }

        private fun drawAurora(canvas: Canvas, w: Float, h: Float) {
            val bands = arrayOf(
                Triple(0.18f, 0x331E88FF, 1.0f),
                Triple(0.28f, 0x2E22D3EE, 1.4f),
                Triple(0.22f, 0x24A855F7, 0.8f)
            )
            for ((idx, b) in bands.withIndex()) {
                val (baseY, col, freq) = b
                auroraPath.reset()
                val steps = 16
                val bandH = h * 0.16f
                auroraPath.moveTo(0f, h * baseY)
                for (i in 0..steps) {
                    val t = i.toFloat() / steps
                    val y = h * baseY + sin((t * PI * 2 * freq + time * 0.6f + idx * 1.9f).toDouble()).toFloat() * h * 0.055f
                    auroraPath.lineTo(t * w, y)
                }
                for (i in steps downTo 0) {
                    val t = i.toFloat() / steps
                    val y = h * baseY + bandH + cos((t * PI * 2 * freq + time * 0.5f + idx).toDouble()).toFloat() * h * 0.04f
                    auroraPath.lineTo(t * w, y)
                }
                auroraPath.close()
                paint.shader = LinearGradient(0f, h * (baseY - 0.05f), 0f, h * (baseY + 0.24f), Color.TRANSPARENT, col, Shader.TileMode.CLAMP)
                canvas.drawPath(auroraPath, paint)
            }
            paint.shader = null
        }
    }
}
