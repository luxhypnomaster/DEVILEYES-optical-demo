package io.github.devileyes.opticaldemo

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.activity.OnBackPressedCallback
import io.github.devileyes.opticaldemo.game.PuzzleClock
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import io.github.devileyes.opticaldemo.game.FormulaPreview
import io.github.devileyes.opticaldemo.game.GameWorld
import io.github.devileyes.opticaldemo.game.Principle

class MainActivity : ComponentActivity() {
    private val world = GameWorld().spawn("virtual-001")
    private val draft = FormulaPreview()
    private val clock = PuzzleClock()
    private val handler = Handler(Looper.getMainLooper())
    private var gameVisible = false
    private var sessionStarted = false
    private var permissionAsked = false
    private lateinit var gameLayout: LinearLayout
    private lateinit var menuLayout: FrameLayout
    private lateinit var artMenu: ArtMenuView
    private lateinit var grimoire: GrimoireView
    private lateinit var infoSection: LinearLayout
    private val tick = object : Runnable {
        override fun run() {
            if (!foreground || !gameVisible || !clock.active) return
            if (clock.finishIfDue(SystemClock.elapsedRealtime())) {
                val spell = draft.resolve()
                formula.text = if (spell != null) getString(R.string.game_formula_found, spell.displayName, spell.manaCost) else getString(R.string.game_formula_unknown)
                draft.clear()
                seal.endStroke()
                updateCastRing()
                seal.resultColor = if (spell != null) 0xffe0c782.toInt() else 0xffa38c86.toInt()
                seal.refresh()
            } else {
                updateCastRing()
                handler.postDelayed(this, 16L)
            }
        }
    }
    private lateinit var previewView: PreviewView
    private lateinit var seal: SealHud
    private lateinit var castRing: CastRingView
    private lateinit var resourceTint: ResourceTintView
    private lateinit var formula: TextView
    private lateinit var cameraStatus: TextView
    private lateinit var cameraButton: Button
    private lateinit var lampButton: Button
    private var provider: ProcessCameraProvider? = null
    private var preview: Preview? = null
    private var camera: Camera? = null
    private var foreground = false
    private var cameraWanted = false
    private var loading = false
    private var lampPending = false

    private val cameraPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        cameraWanted = granted && gameVisible
        cameraStatus.setText(if (granted) R.string.game_camera_starting else R.string.game_camera_denied)
        if (granted) connectPreview()
        renderDeviceControls()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
        renderGame()
        renderDeviceControls()
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (gameVisible || grimoire.visibility == View.VISIBLE || infoSection.visibility == View.VISIBLE) showMenu() else finish()
            }
        })
    }

    override fun onResume() {
        super.onResume()
        foreground = true
        if (gameVisible) {
            clock.resume(SystemClock.elapsedRealtime())
            handler.removeCallbacks(tick)
            handler.post(tick)
            connectPreview()
        }
        renderDeviceControls()
    }

    override fun onPause() {
        foreground = false
        pausePuzzle()
        releasePreview()
        cameraStatus.setText(R.string.game_camera_off)
        renderDeviceControls()
        super.onPause()
    }

    override fun onStop() {
        releasePreview()
        super.onStop()
    }

    private fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private fun togglePreview() {
        if (!foreground || !gameVisible) return
        if (cameraWanted) {
            cameraWanted = false
            releasePreview()
            cameraStatus.setText(R.string.game_camera_off)
        } else if (!hasPermission()) {
            permissionAsked = true
            cameraPermission.launch(Manifest.permission.CAMERA)
        } else {
            cameraWanted = true
            connectPreview()
        }
        renderDeviceControls()
    }

    private fun connectPreview() {
        if (!foreground || !gameVisible || !cameraWanted || !hasPermission() || camera != null) return
        val p = provider
        if (p == null) {
            if (loading) return
            loading = true
            cameraStatus.setText(R.string.game_camera_starting)
            val future = ProcessCameraProvider.getInstance(this)
            future.addListener({
                loading = false
                if (isDestroyed) return@addListener
                try {
                    provider = future.get()
                    connectPreview()
                } catch (_: Exception) {
                    failPreview()
                }
            }, ContextCompat.getMainExecutor(this))
            return
        }
        try {
            val selector = CameraSelector.DEFAULT_BACK_CAMERA
            if (!p.hasCamera(selector)) {
                failPreview()
                return
            }
            val newPreview = Preview.Builder().build()
            newPreview.setSurfaceProvider(previewView.surfaceProvider)
            preview = newPreview
            val bound = p.bindToLifecycle(this, selector, newPreview)
            camera = bound
            bound.cameraInfo.cameraState.observe(this) { state ->
                if (camera === bound && state.error != null) failPreview()
            }
            bound.cameraInfo.torchState.observe(this) { renderDeviceControls() }
            if (camera === bound) {
                previewView.visibility = View.VISIBLE
                cameraStatus.setText(R.string.game_camera_on)
            }
        } catch (_: Exception) {
            failPreview()
        }
        renderDeviceControls()
    }

    // Only the explicit, independent flashlight button invokes this method.
    private fun toggleLamp() {
        val bound = camera ?: return
        if (!foreground || !gameVisible || !bound.cameraInfo.hasFlashUnit() || lampPending) return
        val next = bound.cameraInfo.torchState.value != androidx.camera.core.TorchState.ON
        lampPending = true
        renderDeviceControls()
        try {
            val future = bound.cameraControl.enableTorch(next)
            future.addListener({
                if (camera !== bound) return@addListener
                lampPending = false
                try {
                    future.get()
                } catch (_: Exception) {
                    failPreview()
                }
                renderDeviceControls()
            }, ContextCompat.getMainExecutor(this))
        } catch (_: Exception) {
            failPreview()
        }
    }

    private fun releasePreview() {
        val bound = camera
        camera = null
        lampPending = false
        bound?.cameraInfo?.cameraState?.removeObservers(this)
        bound?.cameraInfo?.torchState?.removeObservers(this)
        try {
            if (bound?.cameraInfo?.hasFlashUnit() == true) bound.cameraControl.enableTorch(false)
        } catch (_: Exception) {
            // Unbinding below releases the camera even if a torch request fails.
        } finally {
            preview?.let { provider?.unbind(it) }
            preview = null
            previewView.visibility = View.INVISIBLE
        }
    }

    private fun failPreview() {
        cameraWanted = false
        releasePreview()
        cameraStatus.setText(R.string.game_camera_failed)
        renderDeviceControls()
    }

    private fun renderDeviceControls() {
        cameraButton.setText(if (cameraWanted) R.string.game_camera_disable else R.string.game_camera_enable)
        cameraButton.isEnabled = foreground && gameVisible
        val bound = camera
        lampButton.isEnabled = foreground && gameVisible && !lampPending && bound?.cameraInfo?.hasFlashUnit() == true
        lampButton.setText(if (bound?.cameraInfo?.torchState?.value == androidx.camera.core.TorchState.ON)
            R.string.game_lamp_disable else R.string.game_lamp_enable)
    }

    private fun pausePuzzle() {
        clock.pause(SystemClock.elapsedRealtime())
        handler.removeCallbacks(tick)
        seal.endStroke()
        resourceTint.stopEffects()
    }

    private fun showMenu() {
        gameVisible = false
        pausePuzzle()
        releasePreview()
        gameLayout.visibility = View.GONE
        menuLayout.visibility = View.VISIBLE
        artMenu.visibility = View.VISIBLE
        grimoire.visibility = View.GONE
        infoSection.visibility = View.GONE
        artMenu.updateSession(sessionStarted)
        renderDeviceControls()
    }

    private fun enterGame() {
        sessionStarted = true
        gameVisible = true
        menuLayout.visibility = View.GONE
        gameLayout.visibility = View.VISIBLE
        clock.resume(SystemClock.elapsedRealtime())
        handler.removeCallbacks(tick)
        handler.post(tick)
        if (hasPermission()) {
            cameraWanted = true
            connectPreview()
        } else if (!permissionAsked) {
            permissionAsked = true
            cameraPermission.launch(Manifest.permission.CAMERA)
        } else cameraStatus.setText(R.string.game_camera_denied)
        renderDeviceControls()
    }

    private fun updateCastRing() {
        val color = when (draft.principle) {
            Principle.DEATH -> Color.WHITE
            Principle.LIGHT -> 0xffffe39b.toInt()
            Principle.DARKNESS -> 0xff9a70e4.toInt()
            Principle.LIFE -> 0xff62cf82.toInt()
            null -> Color.TRANSPARENT
        }
        castRing.render(clock.active, clock.progress(SystemClock.elapsedRealtime()), color)
    }

    private fun renderGame() {
        updateCastRing()
        seal.refresh()
        formula.setText(if (clock.active) R.string.game_formula_drawing else R.string.game_formula_help)
    }

    private fun buildScreen() {
        val root = FrameLayout(this).apply { setBackgroundColor(Color.rgb(13, 20, 29)) }
        previewView = PreviewView(this).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
            visibility = View.INVISIBLE
            contentDescription = getString(R.string.game_camera_background)
        }
        root.addView(previewView, FrameLayout.LayoutParams(-1, -1))
        resourceTint = ResourceTintView(this)
        root.addView(resourceTint, FrameLayout.LayoutParams(-1, -1))
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        gameLayout = layout
        root.addView(layout, FrameLayout.LayoutParams(-1, -1))
        ViewCompat.setOnApplyWindowInsetsListener(layout) { view, windowInsets ->
            val insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars() or
                WindowInsetsCompat.Type.displayCutout())
            view.setPadding(insets.left, insets.top, insets.right, insets.bottom)
            windowInsets
        }
        fun label(): TextView = TextView(this).apply {
            setTextColor(Color.rgb(245, 232, 199))
            textSize = 14f
            setPadding(dp(8), dp(4), dp(8), dp(4))
            setBackgroundColor(0xe01a222b.toInt())
        }
        fun control(textRes: Int, action: () -> Unit): Button = Button(this).apply {
            setText(textRes)
            isAllCaps = false
            textSize = 12f
            setOnClickListener { action() }
        }
        val entity = world.selected
        val top = label().apply {
            text = getString(R.string.game_entity, entity?.resources?.health?.current ?: 0,
                entity?.resources?.shield?.current ?: 0)
        }
        layout.addView(top)
        // The entire seal is an on-screen puzzle, independent of the preview.
        seal = SealHud(this, draft, {
            if (!clock.active && gameVisible && foreground) {
                seal.clearTrace()
                draft.choose(it)
                clock.start(SystemClock.elapsedRealtime())
                renderGame()
                handler.removeCallbacks(tick)
                handler.post(tick)
            }
        }, {
            if (clock.active && gameVisible && foreground && clock.progress(SystemClock.elapsedRealtime()) < 1f) {
                draft.add(it)
            }
        })
        val sealLayers = FrameLayout(this)
        castRing = CastRingView(this)
        sealLayers.addView(ornamentalHud(this), FrameLayout.LayoutParams(-1, -1))
        sealLayers.addView(seal, FrameLayout.LayoutParams(-1, -1))
        sealLayers.addView(castRing, FrameLayout.LayoutParams(-1, -1))
        layout.addView(sealLayers, LinearLayout.LayoutParams(-1, 0, 1f))
        val player = world.player
        layout.addView(label().apply {
            text = getString(R.string.game_resources, player.health.current, player.health.maximum,
                player.manaHalf.current / 2, player.manaHalf.maximum / 2, player.shield.current)
        })
        formula = label()
        layout.addView(formula)
        val puzzleControls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        puzzleControls.addView(control(R.string.game_menu) { showMenu() },
            LinearLayout.LayoutParams(0, -2, 1f))
        puzzleControls.addView(control(R.string.game_clear_formula) { clock.clear(); handler.removeCallbacks(tick); draft.clear(); seal.clearTrace(); renderGame() },
            LinearLayout.LayoutParams(0, -2, 1f))
        layout.addView(puzzleControls)
        cameraStatus = label().apply { setText(R.string.game_camera_off) }
        layout.addView(cameraStatus)
        val deviceControls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        cameraButton = control(R.string.game_camera_enable) { togglePreview() }
        lampButton = control(R.string.game_lamp_enable) { toggleLamp() }
        deviceControls.addView(cameraButton, LinearLayout.LayoutParams(0, -2, 1f))
        deviceControls.addView(lampButton, LinearLayout.LayoutParams(0, -2, 1f))
        layout.addView(deviceControls)
        menuLayout = FrameLayout(this).apply { setBackgroundColor(Color.rgb(13,20,29)) }
        ViewCompat.setOnApplyWindowInsetsListener(menuLayout) { view, windowInsets ->
            val insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars() or
                WindowInsetsCompat.Type.displayCutout())
            view.setPadding(insets.left,insets.top,insets.right,insets.bottom)
            windowInsets
        }
        artMenu = ArtMenuView(this) { id ->
            when(id) {
                "start_or_resume" -> enterGame()
                "grimoire" -> {
                    artMenu.visibility = View.GONE
                    infoSection.visibility = View.GONE
                    grimoire.visibility = View.VISIBLE
                    grimoire.open()
                }
                "character", "bestiary", "settings" -> showInfoSection(id)
                "exit" -> finish()
            }
        }
        grimoire = GrimoireView(this) { showMenu() }.apply { visibility = View.GONE }
        infoSection = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER
            setPadding(dp(24),dp(24),dp(24),dp(24))
            visibility = View.GONE
        }
        menuLayout.addView(artMenu, FrameLayout.LayoutParams(-1,-1))
        menuLayout.addView(grimoire, FrameLayout.LayoutParams(-1,-1))
        menuLayout.addView(infoSection, FrameLayout.LayoutParams(-1,-1))
        root.addView(menuLayout, FrameLayout.LayoutParams(-1,-1))
        gameLayout.visibility = View.GONE
        setContentView(root)
    }

    private fun showInfoSection(id: String) {
        artMenu.visibility = View.GONE
        grimoire.visibility = View.GONE
        infoSection.removeAllViews()
        infoSection.visibility = View.VISIBLE
        val player = world.player
        val creature = world.selected?.resources
        val message = when(id) {
            "character" -> "Персонаж\n"+getString(R.string.game_resources,player.health.current,
                player.health.maximum,player.manaHalf.current/2,player.manaHalf.maximum/2,player.shield.current)
            "bestiary" -> "Бестиарий\nРысьминог — вымышленное игровое существо.\nHP: "+(creature?.health?.current ?: 20)+
                " · Щит: "+(creature?.shield?.current ?: 10)+" · Мана: "+((creature?.manaHalf?.current ?: 200)/2)
            else -> "Настройки MVP-01"
        }
        infoSection.addView(TextView(this).apply {
            text = message
            textSize = 18f
            setTextColor(0xffefd39b.toInt())
            gravity = android.view.Gravity.CENTER
        }, LinearLayout.LayoutParams(-1,-2))
        if (id == "settings") infoSection.addView(android.widget.Switch(this).apply {
            text = "Распознавание жестов (недоступно)"
            isEnabled = false
            isChecked = false
            setTextColor(0xffefd39b.toInt())
        }, LinearLayout.LayoutParams(-1,-2))
        infoSection.addView(Button(this).apply {
            text = "В меню"
            isAllCaps = false
            setOnClickListener { showMenu() }
        }, LinearLayout.LayoutParams(-1,-2))
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + .5f).toInt()
}
