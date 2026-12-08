package io.github.devileyes.opticaldemo

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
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

class MainActivity : ComponentActivity() {
    private val world = GameWorld().spawn("virtual-001")
    private val draft = FormulaPreview()
    private lateinit var previewView: PreviewView
    private lateinit var seal: SealHud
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
        cameraWanted = granted
        cameraStatus.setText(if (granted) R.string.game_camera_starting else R.string.game_camera_denied)
        if (granted) connectPreview()
        renderDeviceControls()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
        renderGame()
        renderDeviceControls()
    }

    override fun onResume() {
        super.onResume()
        foreground = true
        connectPreview()
        renderDeviceControls()
    }

    override fun onPause() {
        foreground = false
        cameraWanted = false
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
        if (!foreground) return
        if (cameraWanted) {
            cameraWanted = false
            releasePreview()
            cameraStatus.setText(R.string.game_camera_off)
        } else if (!hasPermission()) {
            cameraPermission.launch(Manifest.permission.CAMERA)
        } else {
            cameraWanted = true
            connectPreview()
        }
        renderDeviceControls()
    }

    private fun connectPreview() {
        if (!foreground || !cameraWanted || !hasPermission() || camera != null) return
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
        if (!foreground || !bound.cameraInfo.hasFlashUnit() || lampPending) return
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
        cameraButton.isEnabled = foreground
        val bound = camera
        lampButton.isEnabled = foreground && !lampPending && bound?.cameraInfo?.hasFlashUnit() == true
        lampButton.setText(if (bound?.cameraInfo?.torchState?.value == androidx.camera.core.TorchState.ON)
            R.string.game_lamp_disable else R.string.game_lamp_enable)
    }

    private fun renderGame() {
        seal.refresh()
        val spell = draft.resolve()
        formula.text = when {
            spell != null -> getString(R.string.game_formula_found, spell.displayName, spell.manaCost)
            draft.complete -> getString(R.string.game_formula_unknown)
            else -> getString(R.string.game_formula_help)
        }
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
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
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
        seal = SealHud(this, draft, { draft.choose(it); renderGame() },
            { draft.add(it); renderGame() })
        layout.addView(seal, LinearLayout.LayoutParams(-1, 0, 1f))
        val player = world.player
        layout.addView(label().apply {
            text = getString(R.string.game_resources, player.health.current, player.health.maximum,
                player.manaHalf.current / 2, player.manaHalf.maximum / 2, player.shield.current)
        })
        formula = label()
        layout.addView(formula)
        val puzzleControls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        puzzleControls.addView(control(R.string.game_close_figure) { draft.close(); renderGame() },
            LinearLayout.LayoutParams(0, -2, 1f))
        puzzleControls.addView(control(R.string.game_clear_formula) { draft.clear(); renderGame() },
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
        setContentView(root)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + .5f).toInt()
}
