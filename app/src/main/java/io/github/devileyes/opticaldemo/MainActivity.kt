package io.github.devileyes.opticaldemo

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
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
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    private val analysisExecutor = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private val mainExecutor by lazy { ContextCompat.getMainExecutor(this) }

    private lateinit var previewView: PreviewView
    private lateinit var overlay: ButtonOverlay
    private lateinit var status: TextView
    private lateinit var flashStatus: TextView
    private lateinit var action: Button

    private var provider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var preview: Preview? = null
    private var analysis: ImageAnalysis? = null
    private var foreground = false
    private var streaming = false
    private var unavailable = false
    private var cameraError = false
    private var flashError: Int? = null
    private var askedForPermission = false
    private var active = false
    private var calibrated = false
    private var confirmed = false
    private var session = 0

    private val finishPulse = Runnable {
        confirmed = false
        turnOffTorch(reportFailure = true)
        render()
    }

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
        val bars = SystemBarStyle.dark(Color.rgb(14, 20, 24))
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        askedForPermission = getPreferences(MODE_PRIVATE).getBoolean("askedForCamera", false)
        createScreen()
        previewView.previewStreamState.observe(this) { state ->
            streaming = camera != null && state == PreviewView.StreamState.STREAMING
            if (streaming) cameraError = false
            if (!streaming && active) stopDemo()
            render()
        }
        previewView.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> connectCamera() }
        render()
    }

    override fun onResume() {
        super.onResume()
        foreground = true
        connectCamera()
        render()
    }

    override fun onPause() {
        foreground = false
        stopDemo()
        super.onPause()
    }

    override fun onStop() {
        releaseCamera()
        super.onStop()
    }

    override fun onDestroy() {
        analysisExecutor.shutdown()
        super.onDestroy()
    }

    private fun connectCamera() {
        if (!foreground || !hasCameraPermission() || camera != null ||
            unavailable || cameraError
        ) return
        val viewPort = previewView.viewPort ?: return
        val cameraProvider = provider
        if (cameraProvider == null) {
            loadCameraProvider()
            return
        }

        val selector = CameraSelector.DEFAULT_BACK_CAMERA
        try {
            if (!cameraProvider.hasCamera(selector)) {
                unavailable = true
                render()
                return
            }
            val preview = Preview.Builder().build().apply {
                setSurfaceProvider(previewView.surfaceProvider)
            }
            val imageAnalysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            val useCases = UseCaseGroup.Builder()
                .setViewPort(viewPort)
                .addUseCase(preview)
                .addUseCase(imageAnalysis)
                .build()
            this.preview = preview
            analysis = imageAnalysis
            val boundCamera = cameraProvider.bindToLifecycle(this, selector, useCases)
            camera = boundCamera
            boundCamera.cameraInfo.cameraState.observe(this) { state ->
                if (camera === boundCamera && state.error != null) {
                    cameraError = true
                    streaming = false
                    stopDemo()
                }
            }
        } catch (_: Exception) {
            cameraError = true
            releaseCamera()
        }
        render()
    }

    private var loadingProvider = false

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
        }, mainExecutor)
    }

    private fun releaseCamera() {
        stopDemo(reportTorchFailure = false)
        camera?.cameraInfo?.cameraState?.removeObservers(this)
        camera = null
        streaming = false
        provider?.unbind(*listOfNotNull(preview, analysis).toTypedArray())
        preview = null
        analysis = null
        render()
    }

    private fun onAction() {
        when {
            !hasCameraPermission() && permissionRequiresSettings() -> {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            }
            !hasCameraPermission() -> requestCamera.launch(Manifest.permission.CAMERA)
            cameraError -> {
                releaseCamera()
                cameraError = false
                flashError = null
                connectCamera()
            }
            active -> stopDemo()
            streaming -> startDemo()
        }
    }

    private fun startDemo() {
        val imageAnalysis = analysis ?: return
        if (!foreground) return
        active = true
        calibrated = false
        val currentSession = ++session
        imageAnalysis.setAnalyzer(analysisExecutor, LuminanceAnalyzer { result ->
            runOnUiThread {
                if (active && foreground && session == currentSession) {
                    calibrated = true
                    if (result == OpticalButtonDetector.Result.ACTIVATED) activateButton()
                    render()
                }
            }
        })
        render()
    }

    private fun stopDemo(reportTorchFailure: Boolean = true) {
        ++session
        active = false
        confirmed = false
        analysis?.clearAnalyzer()
        handler.removeCallbacks(finishPulse)
        turnOffTorch(reportTorchFailure)
        render()
    }

    private var torchRequested = false

    private fun activateButton() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastPulseAt < MIN_PULSE_INTERVAL_MS) return
        lastPulseAt = now
        confirmed = true
        handler.postDelayed(finishPulse, PULSE_MS)
        val currentCamera = camera ?: return
        if (!currentCamera.cameraInfo.hasFlashUnit() || flashError != null) return

        torchRequested = true
        val request = currentCamera.cameraControl.enableTorch(true)
        val currentSession = session
        request.addListener({
            if (currentSession != session || camera !== currentCamera || !torchRequested) return@addListener
            try {
                request.get()
            } catch (_: Exception) {
                flashError = R.string.flash_error
                turnOffTorch(reportFailure = true)
                render()
            }
        }, mainExecutor)
    }

    private fun turnOffTorch(reportFailure: Boolean) {
        if (!torchRequested) return
        torchRequested = false
        val currentCamera = camera ?: return
        val request = currentCamera.cameraControl.enableTorch(false)
        if (!reportFailure) return
        request.addListener({
            if (camera !== currentCamera || torchRequested) return@addListener
            try {
                request.get()
            } catch (_: Exception) {
                // Release the camera if its torch no longer accepts requests.
                releaseCamera()
                flashError = R.string.flash_off_error
                cameraError = true
                render()
            }
        }, mainExecutor)
    }

    private fun render() {
        val permission = hasCameraPermission()
        status.setText(when {
            !permission && askedForPermission -> R.string.permission_denied
            !permission -> R.string.permission_needed
            unavailable -> R.string.camera_unavailable
            cameraError -> R.string.camera_error
            !streaming -> R.string.camera_starting
            confirmed -> R.string.activated
            active && !calibrated -> R.string.calibrating
            active -> R.string.active
            else -> R.string.ready
        })

        val flashMessage = flashError ?: camera?.let {
            if (it.cameraInfo.hasFlashUnit()) null else R.string.active_without_flash
        }
        flashStatus.visibility = if (flashMessage == null) View.INVISIBLE else View.VISIBLE
        flashStatus.setText(flashMessage ?: R.string.active_without_flash)

        action.setText(when {
            !permission && permissionRequiresSettings() -> R.string.open_settings
            !permission -> R.string.grant_camera
            cameraError -> R.string.retry_camera
            active -> R.string.stop_demo
            else -> R.string.start_demo
        })
        action.isEnabled = foreground && (!permission || cameraError || streaming || active)
        overlay.active = active
        overlay.confirmed = confirmed
    }

    private fun hasCameraPermission() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

    private fun permissionRequiresSettings() =
        askedForPermission && !shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)

    private fun createScreen() {
        val background = Color.rgb(14, 20, 24)
        val text = Color.rgb(240, 246, 245)
        val secondary = Color.rgb(169, 189, 188)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(background)
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, windowInsets ->
            val insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(insets.left, insets.top, insets.right, insets.bottom)
            windowInsets
        }

        val title = TextView(this).apply {
            setText(R.string.screen_title)
            setTextColor(text)
            textSize = 23f
            setPadding(dp(20), dp(10), dp(20), dp(12))
        }
        root.addView(title)

        val viewfinder = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
        }
        previewView = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            contentDescription = getString(R.string.viewfinder_description)
        }
        overlay = ButtonOverlay(this)
        viewfinder.addView(previewView, FrameLayout.LayoutParams(-1, -1))
        viewfinder.addView(overlay, FrameLayout.LayoutParams(-1, -1))
        root.addView(viewfinder, LinearLayout.LayoutParams(-1, 0, 1f))

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(10))
        }
        status = TextView(this).apply {
            setTextColor(text)
            textSize = 16f
            minLines = 3
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        flashStatus = TextView(this).apply {
            setTextColor(secondary)
            textSize = 14f
            minLines = 2
            setPadding(0, dp(4), 0, 0)
        }
        action = Button(this).apply {
            minHeight = dp(48)
            isAllCaps = false
            setOnClickListener { onAction() }
        }
        controls.addView(status)
        controls.addView(flashStatus)
        controls.addView(action, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(6)
        })
        root.addView(controls)
        setContentView(root)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()

    private companion object {
        const val PULSE_MS = 300L
        const val MIN_PULSE_INTERVAL_MS = 2500L
        var lastPulseAt = -MIN_PULSE_INTERVAL_MS
    }
}
