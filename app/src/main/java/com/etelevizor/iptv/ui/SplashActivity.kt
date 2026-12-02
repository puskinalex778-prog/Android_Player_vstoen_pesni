package com.etelevizor.iptv.ui

import android.content.Intent
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.etelevizor.iptv.ETelevizorApp
import com.etelevizor.iptv.R
import com.etelevizor.iptv.databinding.ActivitySplashBinding
import com.etelevizor.iptv.util.DeviceModeHelper
import kotlinx.coroutines.launch

/**
 * 6-second 1990s retro TV/VHS splash screen with the user's custom audio intro.
 * While the 6-second animation plays, preloads playlists & EPG into RAM so MainActivity
 * opens immediately with all folders and channels visible!
 */
class SplashActivity : BaseActivity() {

    override val isPlayerTheme: Boolean = true

    private val app get() = ETelevizorApp.instance
    private val prefs get() = app.prefs

    private lateinit var binding: ActivitySplashBinding
    private var mediaPlayer: MediaPlayer? = null
    private val handler = Handler(Looper.getMainLooper())
    private var hasNavigated: Boolean = false

    private val finishRunnable = Runnable { proceedToApp() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // If user disabled the retro splash in Settings, jump straight to app!
        if (!prefs.showRetroSplash) {
            proceedToApp()
            return
        }

        DeviceModeHelper.applyOrientation(this, prefs, isPlayer = false)
        binding = ActivitySplashBinding.inflate(layoutInflater)
        setContentView(binding.root)
        hideSystemBars()

        // Tap anywhere on phone to skip if desired
        binding.splashRoot.setOnClickListener { proceedToApp() }

        // Preload cached channels + EPG snapshot in background during the 6-second intro!
        // Ensures MainActivity opens with 100% of folders & channels already warm in RAM!
        lifecycleScope.launch {
            try {
                app.repository.loadAllChannels()
                app.repository.preloadLiveEpgSnapshot()
            } catch (_: Exception) {
            }
        }

        // Start 6-second 90s retro CRT/VHS animation + audio intro
        binding.retroSplashView.startAnimation()
        startIntroAudio()
        handler.postDelayed(finishRunnable, 6_000L)
    }

    private fun startIntroAudio() {
        try {
            val mp = MediaPlayer.create(this, R.raw.intro_televizor)
            mediaPlayer = mp
            mp?.setOnCompletionListener {
                // Keep visual running until the full 6 seconds complete
            }
            mp?.start()
        } catch (_: Throwable) {
            // Never fail splash if audio device is busy
        }
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, binding.root)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_BACK,
            KeyEvent.KEYCODE_ESCAPE -> {
                proceedToApp()
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun proceedToApp() {
        if (hasNavigated) return
        hasNavigated = true
        handler.removeCallbacks(finishRunnable)
        releaseResources()

        val nextClass = if (!prefs.setupCompleted) {
            SetupWizardActivity::class.java
        } else {
            MainActivity::class.java
        }
        startActivity(Intent(this, nextClass))
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        finish()
    }

    private fun releaseResources() {
        if (::binding.isInitialized) {
            binding.retroSplashView.stopAnimation()
        }
        mediaPlayer?.let { mp ->
            try {
                if (mp.isPlaying) mp.stop()
            } catch (_: Throwable) {
            }
            try {
                mp.release()
            } catch (_: Throwable) {
            }
        }
        mediaPlayer = null
    }

    override fun onPause() {
        super.onPause()
        mediaPlayer?.let { mp ->
            try {
                if (mp.isPlaying) mp.pause()
            } catch (_: Throwable) {
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        releaseResources()
    }
}
