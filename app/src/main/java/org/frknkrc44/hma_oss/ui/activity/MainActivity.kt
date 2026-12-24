package org.frknkrc44.hma_oss.ui.activity

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.os.Bundle
import android.view.Surface
import android.view.TextureView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.drawable.toDrawable
import androidx.navigation.findNavController
import com.google.android.material.color.DynamicColors
import com.google.android.material.color.DynamicColorsOptions
import icu.nullptr.hidemyapplist.MyApp.Companion.hmaApp
import icu.nullptr.hidemyapplist.service.PrefManager
import icu.nullptr.hidemyapplist.service.ServiceClient
import icu.nullptr.hidemyapplist.ui.util.ThemeUtils
import icu.nullptr.hidemyapplist.util.ConfigUtils
import org.frknkrc44.hma_oss.BuildConfig
import org.frknkrc44.hma_oss.R
import org.frknkrc44.hma_oss.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {
    var readyToKill: Boolean = true
    var currentConfiguration: Configuration? = null
    private var bgMediaPlayer: MediaPlayer? = null
    private var bgSurface: Surface? = null
    private var bgVideoView: TextureView? = null
    private var bgScrimView: android.view.View? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge()

        // I add this manually because the E2E code is not working like I want
        // They should give us a separate method to set it for enableEdgeToEdge
        // Source: https://github.com/androidx/androidx/blob/c0f9aabcf6f32029249ac7647711744b68e2a003/activity/activity/src/main/java/androidx/activity/EdgeToEdge.kt#L299
        window.isNavigationBarContrastEnforced = !PrefManager.systemWallpaper

        if (DynamicColors.isDynamicColorAvailable()) {
            DynamicColors.applyToActivityIfAvailable(
                this,
                DynamicColorsOptions.Builder().also {
                    if (!ThemeUtils.isSystemAccent)
                        it.setThemeOverlay(ThemeUtils.getColorThemeStyleRes(this))
                }.build()
            )
        } else {
            theme.applyStyle(ThemeUtils.getColorThemeStyleRes(this), true)
        }

        currentConfiguration = resources.configuration

        val binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        bgVideoView = binding.bgVideoView
        bgScrimView = binding.bgVideoScrim
        updateVideoScrim()
        setupBackgroundVideo(binding.bgVideoView)
    }

    private fun updateVideoScrim() {
        val scrimColor = if (PrefManager.systemWallpaper) {
            0x33000000
        } else if (ThemeUtils.isNightMode(this)) {
            0x99040712.toInt()
        } else {
            0xC8F0F4F8.toInt()
        }
        bgScrimView?.setBackgroundColor(scrimColor)
    }

    private fun setupBackgroundVideo(textureView: TextureView) {
        textureView.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
                startBackgroundVideo(surfaceTexture, width, height)
            }

            override fun onSurfaceTextureSizeChanged(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
                val mp = bgMediaPlayer ?: return
                applyCenterCropTransform(textureView, width, height, mp.videoWidth, mp.videoHeight)
            }

            override fun onSurfaceTextureDestroyed(surfaceTexture: SurfaceTexture): Boolean {
                releaseBackgroundVideo()
                return true
            }

            override fun onSurfaceTextureUpdated(surfaceTexture: SurfaceTexture) = Unit
        }
    }

    private fun startBackgroundVideo(surfaceTexture: SurfaceTexture, viewWidth: Int, viewHeight: Int) {
        releaseBackgroundVideo()
        runCatching {
            val surface = Surface(surfaceTexture)
            bgSurface = surface
            val mp = MediaPlayer()
            val afd = resources.openRawResourceFd(R.raw.bgm)
            mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            afd.close()
            mp.setSurface(surface)
            mp.isLooping = true
            mp.setVolume(0f, 0f)
            mp.setOnVideoSizeChangedListener { _, vw, vh ->
                bgVideoView?.let { tv ->
                    applyCenterCropTransform(tv, tv.width.takeIf { it > 0 } ?: viewWidth, tv.height.takeIf { it > 0 } ?: viewHeight, vw, vh)
                }
            }
            mp.setOnPreparedListener { player ->
                bgVideoView?.let { tv ->
                    applyCenterCropTransform(tv, tv.width.takeIf { it > 0 } ?: viewWidth, tv.height.takeIf { it > 0 } ?: viewHeight, player.videoWidth, player.videoHeight)
                }
                player.start()
            }
            mp.prepareAsync()
            bgMediaPlayer = mp
        }
    }

    private fun applyCenterCropTransform(
        textureView: TextureView,
        viewWidth: Int,
        viewHeight: Int,
        videoWidth: Int,
        videoHeight: Int,
    ) {
        if (viewWidth <= 0 || viewHeight <= 0 || videoWidth <= 0 || videoHeight <= 0) return
        val scaleX = viewWidth.toFloat() / videoWidth.toFloat()
        val scaleY = viewHeight.toFloat() / videoHeight.toFloat()
        val maxScale = maxOf(scaleX, scaleY)
        val matrix = Matrix()
        matrix.setScale(
            maxScale / scaleX,
            maxScale / scaleY,
            viewWidth / 2f,
            viewHeight / 2f,
        )
        textureView.setTransform(matrix)
    }

    private fun releaseBackgroundVideo() {
        runCatching { bgMediaPlayer?.stop() }
        runCatching { bgMediaPlayer?.release() }
        bgMediaPlayer = null
        runCatching { bgSurface?.release() }
        bgSurface = null
    }

    override fun onResume() {
        super.onResume()
        runCatching {
            bgMediaPlayer?.let { if (!it.isPlaying) it.start() }
        }
    }

    override fun onPause() {
        runCatching {
            bgMediaPlayer?.let { if (it.isPlaying) it.pause() }
        }
        super.onPause()
    }

    override fun onApplyThemeResource(theme: Resources.Theme, resid: Int, first: Boolean) {
        super.onApplyThemeResource(theme, resid, first)

        theme.applyStyle(ThemeUtils.getOverlayThemeStyleRes(this), true)

        applyWallpaperBackgroundColor()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)

        if (isNightModeEnabled(currentConfiguration) != isNightModeEnabled(newConfig)) {
            readyToKill = false
            recreate()
        }

        currentConfiguration = newConfig
    }

    override fun onSupportNavigateUp(): Boolean {
        val navController = this.findNavController(R.id.nav_host_fragment)
        return navController.navigateUp() || super.onSupportNavigateUp()
    }

    override fun attachBaseContext(newBase: Context?) {
        super.attachBaseContext(getLocaleAppliedContext(newBase))
    }

    override fun onDestroy() {
        releaseBackgroundVideo()
        if (readyToKill) {
            ServiceClient.forceStop(BuildConfig.APPLICATION_ID)
        } else {
            readyToKill = true
        }

        super.onDestroy()
    }

    fun applyWallpaperBackgroundColor(value: Int = PrefManager.systemWallpaperAlpha) {
        if (PrefManager.systemWallpaper) {
            val color = (value shl 24) + if (ThemeUtils.isNightMode(this)) {
                0x00000000
            } else {
                0x00FFFFFF
            }

            window.setBackgroundDrawable(color.toDrawable())
        }
    }

    private fun getLocaleAppliedContext(context: Context?): Context? {
        val config = hmaApp.resources.configuration
        config.setLocale(ConfigUtils.getLocale())

        return context?.createConfigurationContext(config)
    }

    private fun isNightModeEnabled(config: Configuration?) = config?.uiMode?.and(Configuration.UI_MODE_NIGHT_MASK)
}
