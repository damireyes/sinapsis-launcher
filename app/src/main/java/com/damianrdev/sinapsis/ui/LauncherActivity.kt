package com.damianrdev.sinapsis.ui

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import com.damianrdev.sinapsis.data.Prefs
import com.damianrdev.sinapsis.gl.SceneView
import com.damianrdev.sinapsis.system.Actions
import com.damianrdev.sinapsis.system.ReturnToIcon
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.util.function.Consumer

class LauncherActivity : ComponentActivity(), WallpaperManager.OnColorsChangedListener {
    private val uiScope = CoroutineScope(AndroidUiDispatcher.Main + SupervisorJob())
    lateinit var state: LauncherState; private set
    lateinit var widgets: Widgets; private set
    private lateinit var scene: SceneView
    private var away = false
    private val onBlur = Consumer<Boolean> { state.blurReady = it }
    val isResumedNow get() = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)

    private val homeRole = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { state.labelTick++ }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        super.onCreate(savedInstanceState)
        scene = SceneView(this) { b -> state.onBackdrop(b) }
        widgets = Widgets(this)
        state = LauncherState(this, scene, uiScope)
        if (!SceneView.BLUR_REGIONS) { state.blurReady = windowManager.isCrossWindowBlurEnabled; windowManager.addCrossWindowBlurEnabledListener(onBlur); scene.onBlurLost = { state.blurReady = false } }
        if (!Prefs.onboarded) state.showSheet(Sheet.WELCOME, animate = false)
        val root = FrameLayout(this)
        root.addView(scene, FrameLayout.LayoutParams(-1, -1))
        val compose = ComposeView(this)
        root.addView(compose, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        state.view = compose
        compose.setContent { PixelTheme { LauncherRoot(state) } }
        WallpaperManager.getInstance(this).addOnColorsChangedListener(this, Handler(Looper.getMainLooper()))
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { state.back() }
        })
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        state.wallpaperMotion.reset()
    }

    override fun onStart() {
        super.onStart()
        Anim.reduceMotion = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        // Desde acá y no desde onResume: el inicio ya se ve detrás de la app que se está yendo.
        scene.resume()
        widgets.start()
        if (away) { away = false; state.onReturn() }
        state.labelTick++
    }

    override fun onResume() {
        super.onResume()
        state.tilt.strength = Prefs.tilt
        state.tilt.start()
    }

    override fun onPause() {
        state.tilt.stop()
        super.onPause()
    }

    override fun onStop() {
        super.onStop()
        away = true
        state.onLeave()
        scene.pause()
        widgets.stop()
    }

    override fun onDestroy() {
        WallpaperManager.getInstance(this).removeOnColorsChangedListener(this)
        if (!SceneView.BLUR_REGIONS) windowManager.removeCrossWindowBlurEnabledListener(onBlur)
        scene.release()
        uiScope.cancel()
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasExtra("glance")) { if (intent.getBooleanExtra("glance", false)) widgets.useGoogleGlance() else widgets.dropGoogleGlance(); return }
        ReturnToIcon.from(intent)?.let { state.land(it); return }
        if (intent.action == Intent.ACTION_MAIN && !away) state.home()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        state.refreshColors()
    }

    override fun onColorsChanged(colors: WallpaperColors?, which: Int) {
        if (which and WallpaperManager.FLAG_SYSTEM == 0) return
        state.refreshColors(colors)
    }

    fun requestHomeRole() = homeRole.launch(Actions.requestHome(this))

    @Deprecated("El host de widgets sólo ofrece startActivityForResult para la configuración")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(requestCode, resultCode, data)
        widgets.onResult(requestCode, resultCode)
    }
}
