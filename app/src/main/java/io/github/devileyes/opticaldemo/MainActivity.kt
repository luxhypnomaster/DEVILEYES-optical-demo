package io.github.devileyes.opticaldemo

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle

/** Local game presentation only: no frame analysis or physical-object input. */
class MainActivity : ComponentActivity() {
    private val uiExecutor by lazy { ContextCompat.getMainExecutor(this) }
    private val torch = ManualTorchState()
    private lateinit var previewView: PreviewView
    private lateinit var status: TextView
    private lateinit var action: Button
    private lateinit var torchButton: Button

    private var provider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var preview: Preview? = null
    private var foreground = false
    private var loadingProvider = false
    private var streaming = false
    private var unavailable = false
    private var cameraError = false
    private var flashError = false
    private var askedForPermission = false

    private val requestCamera = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        askedForPermission = true
        getPreferences(MODE_PRIVATE).edit().putBoolean("askedForCamera", true).apply()
        if (granted) connectCamera()
        render()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(Color.BLACK)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        askedForPermission = getPreferences(MODE_PRIVATE).getBoolean("askedForCamera", false)
        createScreen()
        previewView.previewStreamState.observe(this) { state ->
            streaming = foreground && camera != null && state == PreviewView.StreamState.STREAMING
            if (!streaming && (torch.isOn || torch.pending)) {
                // Invalidate all pending commands before issuing OFF.
                torch.reset()
                requestOff(camera, reportFailure = true)
            }
            render()
        }
        render()
    }

    override fun onResume() {
        super.onResume()
        foreground = true
        unavailable = false
        cameraError = false
        flashError = false
        connectCamera()
        render()
    }

    override fun onPause() {
        foreground = false
        releaseCamera()
        super.onPause()
    }

    override fun onStop() {
        releaseCamera()
        super.onStop()
    }

    override fun onDestroy() {
        releaseCamera()
        super.onDestroy()
    }

    private fun connectCamera() {
        if (!foreground || !hasCameraPermission() || camera != null ||
            unavailable || cameraError
        ) return
        val cameraProvider = provider
        if (cameraProvider == null) {
            loadCameraProvider()
            return
        }
        try {
            val selector = CameraSelector.DEFAULT_BACK_CAMERA
            if (!cameraProvider.hasCamera(selector)) {
                unavailable = true
                render()
                return
            }
            val useCase = Preview.Builder().build().apply {
                setSurfaceProvider(previewView.surfaceProvider)
            }
            preview = useCase
            val bound = cameraProvider.bindToLifecycle(this, selector, useCase)
            camera = bound
            bound.cameraInfo.cameraState.observe(this) { state ->
                if (camera === bound && state.error != null) {
                    cameraError = true
                    releaseCamera()
                }
            }
        } catch (_: Exception) {
            cameraError = true
            releaseCamera()
        }
        render()
    }

    private fun loadCameraProvider() {
        if (loadingProvider) return
        loadingProvider = true
        val request = ProcessCameraProvider.getInstance(this)
        request.addListener({
            loadingProvider = false
            if (lifecycle.currentState == Lifecycle.State.DESTROYED) return@addListener
            try {
                provider = request.get()
                connectCamera()
            } catch (_: Exception) {
                cameraError = true
            }
            render()
        }, uiExecutor)
    }

    private fun releaseCamera() {
        torch.reset()
        val oldCamera = camera
        val oldPreview = preview
        camera = null
        preview = null
        streaming = false
        oldCamera?.cameraInfo?.cameraState?.removeObservers(this)
        requestOff(oldCamera, reportFailure = false)
        if (oldPreview != null) {
            // Unbinding is also the fail-closed path for a failed torch request.
            provider?.unbind(oldPreview)
        }
        render()
    }

    private fun requestOff(current: Camera?, reportFailure: Boolean) {
        if (current == null || !current.cameraInfo.hasFlashUnit()) return
        try {
            val request = current.cameraControl.enableTorch(false)
            if (reportFailure) request.addListener({
                if (camera !== current) return@addListener
                try {
                    request.get()
                } catch (_: Exception) {
                    flashError = true
                    cameraError = true
                    releaseCamera()
                }
            }, uiExecutor)
        } catch (_: Exception) {
            if (reportFailure && camera === current) {
                flashError = true
                cameraError = true
                releaseCamera()
            }
        }
    }

    private fun canUseTorch(): Boolean =
        foreground && streaming && !cameraError && !flashError &&
            hasCameraPermission() && camera?.cameraInfo?.hasFlashUnit() == true

    private fun toggleTorch() {
        val current = camera ?: return
        val command = torch.requestToggle(canUseTorch()) ?: return
        render()
        try {
            val request = current.cameraControl.enableTorch(command.enable)
            request.addListener({
                if (camera !== current || !torch.isCurrent(command)) return@addListener
                try {
                    request.get()
                    torch.complete(command, success = true)
                    render()
                } catch (_: Exception) {
                    failTorch(current, command)
                }
            }, uiExecutor)
        } catch (_: Exception) {
            failTorch(current, command)
        }
    }

    private fun failTorch(current: Camera, command: ManualTorchState.Command) {
        if (camera !== current || !torch.complete(command, success = false)) return
        flashError = true
        cameraError = true
        releaseCamera()
    }

    private fun onAction() {
        when {
            !hasCameraPermission() && permissionRequiresSettings() ->
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:$packageName")))
            !hasCameraPermission() -> requestCamera.launch(Manifest.permission.CAMERA)
            cameraError || unavailable -> {
                releaseCamera()
                cameraError = false
                unavailable = false
                flashError = false
                connectCamera()
                render()
            }
        }
    }

    private fun render() {
        if (!::status.isInitialized) return
        val permission = hasCameraPermission()
        status.setText(when {
            !permission && askedForPermission -> R.string.permission_denied
            !permission -> R.string.permission_needed
            flashError -> R.string.game_flash_error
            unavailable -> R.string.camera_unavailable
            cameraError -> R.string.camera_error
            !streaming -> R.string.camera_starting
            camera?.cameraInfo?.hasFlashUnit() == false -> R.string.game_no_flash
            else -> R.string.game_ready
        })
        action.setText(when {
            !permission && permissionRequiresSettings() -> R.string.open_settings
            !permission -> R.string.grant_camera
            else -> R.string.retry_camera
        })
        action.visibility = if (!permission || cameraError || unavailable) View.VISIBLE else View.GONE
        action.isEnabled = foreground
        torchButton.setText(when {
            torch.pending -> R.string.game_torch_pending
            torch.isOn -> R.string.game_torch_off
            else -> R.string.game_torch_on
        })
        torchButton.isEnabled = canUseTorch() && !torch.pending
    }

    private fun hasCameraPermission() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

    private fun permissionRequiresSettings() =
        askedForPermission && !shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)

    private fun createScreen() {
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        previewView = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            contentDescription = getString(R.string.game_preview_description)
        }
        root.addView(previewView, FrameLayout.LayoutParams(-1, -1))

        val ui = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(ui, FrameLayout.LayoutParams(-1, -1))
        ViewCompat.setOnApplyWindowInsetsListener(ui) { view, windowInsets ->
            val insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(insets.left, insets.top, insets.right, insets.bottom)
            windowInsets
        }
        ui.addView(panelText(R.string.game_title, 21f))
        ui.addView(panelText(R.string.game_scene_placeholder, 14f))
        ui.addView(HermeticHudView(this), LinearLayout.LayoutParams(-1, 0, 1f))
        ui.addView(panelText(R.string.game_health_placeholder, 14f))
        ui.addView(panelText(R.string.game_mana_placeholder, 14f))
        status = panelText(R.string.camera_starting, 14f).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        ui.addView(status)
        action = Button(this).apply {
            minHeight = dp(48)
            isAllCaps = false
            setOnClickListener { onAction() }
        }
        torchButton = Button(this).apply {
            minHeight = dp(48)
            isAllCaps = false
            setOnClickListener { toggleTorch() }
        }
        ui.addView(action, LinearLayout.LayoutParams(-1, -2))
        ui.addView(torchButton, LinearLayout.LayoutParams(-1, -2))
        setContentView(root)
    }

    private fun panelText(label: Int, size: Float) = TextView(this).apply {
        setText(label)
        setTextColor(Color.rgb(250, 231, 184))
        textSize = size
        gravity = Gravity.CENTER
        setBackgroundColor(0xB01B1812.toInt())
        setPadding(dp(8), dp(4), dp(8), dp(4))
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()
}
