package io.github.devileyes.opticaldemo

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Path
import android.view.Gravity
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.HorizontalScrollView
import io.github.devileyes.opticaldemo.game.Pool
import io.github.devileyes.opticaldemo.game.CastManaLedger
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.activity.OnBackPressedCallback
import io.github.devileyes.opticaldemo.game.PuzzleClock
import io.github.devileyes.opticaldemo.game.FormulaCompletion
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
import io.github.devileyes.opticaldemo.game.VirtualSession
import io.github.devileyes.opticaldemo.game.SceneSnapshot
import io.github.devileyes.opticaldemo.game.Principle
import io.github.devileyes.opticaldemo.game.CharacterProfile

class MainActivity : ComponentActivity() {
    private var session = VirtualSession()
    private lateinit var audio: GameAudio
    private val characterStore by lazy { CharacterProfileStore(this) }
    private var profileReadable = true
    private var profileSaved = true
    private val world get() = session.world

    private fun saveProfile(profile: CharacterProfile) {
        if (!profileReadable) return
        val wasSaved = profileSaved
        profileSaved = runCatching { characterStore.save(profile) }.getOrDefault(false)
        if (!profileSaved && wasSaved)
            android.widget.Toast.makeText(this, "Не удалось сохранить профиль", android.widget.Toast.LENGTH_LONG).show()
    }

    private fun profileMessage(): String? = when {
        !profileReadable -> "Профиль не прочитан. Исходные данные сохранены; запись заблокирована."
        !profileSaved -> "Профиль не сохранён. Повтор записи при уходе в фон."
        else -> null
    }
    private val castMana = CastManaLedger()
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
    private lateinit var entityCard: EntityPortraitCard
    private lateinit var playerResourceBars: PlayerResourceBars
    private val playerAmounts = mutableListOf<TextView>()
    private lateinit var entityMiniBars: EntityMiniBars
    private lateinit var entityEffects: HudEffectBadges
    private lateinit var playerEffects: HudEffectBadges
    private var sessionAnchorMs: Long? = null
    private var feedbackEpoch = 0L
    private var displayedHud: PresentationFrame.Hud? = null
    private val feedbackPreferences by lazy { getSharedPreferences("interface_feedback", MODE_PRIVATE) }
    private var hapticsEnabled: Boolean
        get() = feedbackPreferences.getBoolean("haptics", true)
        set(value) { feedbackPreferences.edit().putBoolean("haptics", value).apply() }
    private var screenEffectEnabled: Boolean
        get() = feedbackPreferences.getBoolean("screen_effect", true)
        set(value) { feedbackPreferences.edit().putBoolean("screen_effect", value).apply() }
    private fun acknowledge(event: InterfaceEvent) {
        InterfaceFeedback.emit(seal, event, hapticsEnabled, gameVisible && foreground)
    }
    private fun acknowledgePlayerDamage() {
        val epoch = feedbackEpoch
        acknowledge(InterfaceEvent.PLAYER_DAMAGE)
        // Standard UI feedback, subject to existing settings and visibility.
        // Never actuate an external device or continue feedback in a menu.
        handler.postDelayed({
            if (epoch == feedbackEpoch) acknowledge(InterfaceEvent.PLAYER_DAMAGE)
        }, 120L)
    }

    private fun completeDefeatedSession() {
        sessionAnchorMs = null
        sessionStarted = false
        feedbackEpoch++
        clock.clear()
        castMana.settle(world.player.manaHalf, true)
        draft.clear()
        seal.clearTrace()
        seal.refresh()
        centralVfx.resetSession()
        resourceTint.stopEffects()
        updateCastRing()
        if (gameVisible) showMenu()
        else artMenu.updateSession(false)
    }

    private fun capturePresentation(): PresentationFrame =
        PresentationFrame(world, session.scene, HudReadout.effects(session.playerEffects), session.playerDamageEvents)

    private fun renderSceneArtwork(snapshot: SceneSnapshot = session.scene) {
        val portrait = plasmaPortrait.renderScene(snapshot, rysminogScene, foreground && gameVisible)
        rysminogScene.renderScene(snapshot, portrait)
    }
    private fun syncAudioContext(snapshot: SceneSnapshot = session.scene) {
        if (::audio.isInitialized) audio.context(AudioRules.context(gameVisible, snapshot.phase))
    }

    /** One presentation dispatch for each committed transition, never from a redraw. */
    private fun publishPresentation(before: PresentationFrame,
                                    action: PresentationAction = PresentationAction.Update,
                                    afterPayment: PresentationFrame = before) {
        val after = capturePresentation()
        val visible = gameVisible && foreground
        val plan = PresentationSync.plan(before, after, action, afterPayment, visible)
        renderHud(after)
        syncAudioContext(after.scene)
        if (!session.playerDefeated) renderSceneArtwork(after.scene)
        if (visible) {
            plan.sounds.forEach(audio::event)
            if (plan.playerDamage) acknowledgePlayerDamage()
            plan.feedback?.let(::acknowledge)
            if (screenEffectEnabled) plan.cue?.let(resourceTint::showCue)
        }
    }

    private fun advanceSession(now: Long) {
        val anchor = sessionAnchorMs ?: return
        val before = capturePresentation()
        session.advance((now - anchor).coerceAtLeast(0L), clock.active)
        sessionAnchorMs = now
        publishPresentation(before)
        if (session.playerDefeated) completeDefeatedSession()
    }
    private val regenTick = object : Runnable {
        override fun run() {
            if (!foreground || !gameVisible) return
            advanceSession(SystemClock.elapsedRealtime())
            if (foreground && gameVisible && !session.playerDefeated)
                handler.postDelayed(this, 50L)
        }
    }
    private fun startManaRegen() {
        handler.removeCallbacks(regenTick)
        if (!foreground || !gameVisible) return
        val now = SystemClock.elapsedRealtime()
        session.resume()
        sessionAnchorMs = now
        resourceTint.resumeEffects(now)
        centralVfx.resumePlayback(now)
        renderSceneArtwork()
        handler.post(regenTick)
    }
    private val tick = object : Runnable {
        override fun run() {
            if (!foreground || !gameVisible || !clock.active) return
            val now = SystemClock.elapsedRealtime()
            advanceSession(now)
            if (!gameVisible || !clock.active || session.playerDefeated) return
            if (!finishFormula(now, early = false)) {
                updateCastRing()
                handler.postDelayed(this, 16L)
            }
        }
    }

    /** Both the existing deadline and the explicit screen button consume the same clock. */
    private fun finishFormula(now: Long, early: Boolean): Boolean {
        if (!gameVisible || !foreground || session.playerDefeated) return false
        val completion = FormulaCompletion.take(clock, draft, now, early) ?: return false
        handler.removeCallbacks(tick)
        val spell = completion.spell
        formula.text = if (spell != null) getString(R.string.game_formula_found, spell.displayName, spell.manaCost) else getString(R.string.game_formula_unknown)
        val before = capturePresentation()
        session.setPlayerMana(castMana.settle(world.player.manaHalf, spell != null))
        val afterPayment = capturePresentation()
        if (spell != null) session.apply(spell.id)
        publishPresentation(before, PresentationAction.Formula(spell?.id), afterPayment)
        centralVfx.finishAttempt(spell != null, now)
        draft.clear()
        seal.clearTrace()
        updateCastRing()
        seal.resultColor = if (spell != null) 0xffe0c782.toInt() else 0xffa38c86.toInt()
        seal.refresh()
        renderHud()
        // Diagnostic evidence only, after the one-shot transaction has completed.
        if ((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            val mode = if (early) "early" else "deadline"
            // Read the already rendered HUD synchronously; UIAutomator can wait
            // until a live countdown has expired before reporting idle.
            val hudEffects = playerEffects.contentDescription.toString()
            val active = session.playerEffects.joinToString(",") { "${it.spellId}:${it.remainingMillis}" }
            android.util.Log.d("DEVILEYES-Formula", "finish mode=$mode recognized=${spell != null}" +
                " spell=${spell?.id} active=$active hud=$hudEffects" +
                " enabled=${confirmFormulaButton.isEnabled} ledger=${castMana.spentHalf}" +
                " manaHalf=${world.player.manaHalf.current}")
        }
        return true
    }

    private fun updateFormulaConfirmation(now: Long = SystemClock.elapsedRealtime()) {
        val enabled = gameVisible && foreground && !session.playerDefeated &&
            FormulaCompletion.canConfirm(clock, draft, now)
        confirmFormulaButton.isEnabled = enabled
        confirmFormulaButton.alpha = if (enabled) 1f else .45f
    }

    private lateinit var previewView: PreviewView
    private lateinit var rysminogScene: RysminogSceneView
    private lateinit var seal: SealHud
    private lateinit var castRing: CastRingView
    private lateinit var resourceTint: ResourceTintView
    private lateinit var centralVfx: CentralVfxView
    private lateinit var plasmaPortrait: PlasmaPortraitView
    private lateinit var formula: TextView
    private lateinit var confirmFormulaButton: Button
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
        val profile = runCatching { characterStore.load() }.getOrElse {
            profileReadable = false
            profileSaved = false
            CharacterProfile()
        }
        session = VirtualSession(profile, ::saveProfile)
        audio = GameAudio(this, { if (::grimoire.isInitialized) grimoire.stopFeedback() })
        buildScreen()
        if (!profileReadable)
            android.widget.Toast.makeText(this, "Не удалось прочитать профиль", android.widget.Toast.LENGTH_LONG).show()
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
        audio.resume(AudioRules.context(gameVisible, session.scene.phase))
        if (gameVisible) {
            rysminogScene.resumePlayback()
            startManaRegen()
            clock.resume(SystemClock.elapsedRealtime())
            handler.removeCallbacks(tick)
            handler.post(tick)
            connectPreview()
        }
        renderDeviceControls()
    }

    override fun onPause() {
        if (::audio.isInitialized) audio.pause()
        if (::grimoire.isInitialized) grimoire.stopFeedback()
        rysminogScene.pausePlayback()
        foreground = false
        pausePuzzle()
        releasePreview()
        cameraStatus.setText(R.string.game_camera_off)
        renderDeviceControls()
        if (profileReadable && !profileSaved) saveProfile(session.profile)
        super.onPause()
    }

    override fun onDestroy() {
        if (::audio.isInitialized) audio.close()
        if (::grimoire.isInitialized) grimoire.dispose()
        rysminogScene.dispose()
        plasmaPortrait.dispose()
        super.onDestroy()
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
        feedbackEpoch++
        handler.removeCallbacks(regenTick)
        val now = SystemClock.elapsedRealtime()
        advanceSession(now)
        session.pause()
        sessionAnchorMs = null
        clock.pause(now)
        handler.removeCallbacks(tick)
        seal.endStroke()
        resourceTint.pauseEffects(now)
        centralVfx.pausePlayback(now)
        renderSceneArtwork()
        updateCastRing()
    }

    private fun showMenu() {
        if (::grimoire.isInitialized) grimoire.stopFeedback()
        rysminogScene.pausePlayback()
        gameVisible = false
        syncAudioContext()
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
        if (!sessionStarted) {
            feedbackEpoch++
            val nextProfile = session.profile.newSession()
            saveProfile(nextProfile)
            session = VirtualSession(nextProfile, ::saveProfile)
            clock.clear()
            castMana.settle(world.player.manaHalf, true)
            draft.clear()
            seal.clearTrace()
            centralVfx.resetSession()
            resourceTint.stopEffects()
            renderGame()
        }
        sessionStarted = true
        gameVisible = true
        syncAudioContext()
        menuLayout.visibility = View.GONE
        infoSection.removeAllViews()
        infoSection.visibility = View.GONE
        gameLayout.visibility = View.VISIBLE
        if (foreground) rysminogScene.resumePlayback()
        startManaRegen()
        renderHud()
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

    private fun beginCast(principle: Principle, now: Long) {
        centralVfx.beginAttempt()
        seal.clearTrace()
        draft.choose(principle)
        clock.clear()
        clock.start(now)
        acknowledge(InterfaceEvent.PRINCIPLE_ACCEPTED)
        renderGame()
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    private fun updateCastRing() {
        val color = when (draft.principle) {
            Principle.DEATH -> Color.WHITE
            Principle.LIGHT -> 0xffffe39b.toInt()
            Principle.DARKNESS -> 0xff9a70e4.toInt()
            Principle.LIFE -> 0xff62cf82.toInt()
            null -> Color.TRANSPARENT
        }
        val now = SystemClock.elapsedRealtime()
        castRing.render(clock.active, clock.progress(now), color)
        updateFormulaConfirmation(now)
    }

    private fun renderGame() {
        renderHud()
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
        // Independent, full viewport, presentation-only layer below the existing HUD.
        plasmaPortrait = PlasmaPortraitView(this)
        root.addView(plasmaPortrait, FrameLayout.LayoutParams(-1, -1))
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
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(2), dp(4), 0)
            setBackgroundColor(Color.TRANSPARENT)
        }
        entityCard = EntityPortraitCard(this, "Рысьминог", "portrait/rysminog.png", "Портрет Рысьминога")
        val portraits = EntityPortraitStrip(this)
        portraits.setCards(listOf(entityCard))
        top.addView(portraits, LinearLayout.LayoutParams(-1, -2))
        val statusRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), 0, dp(4), 0)
        }
        entityMiniBars = EntityMiniBars(this)
        statusRow.addView(entityMiniBars, LinearLayout.LayoutParams(dp(48), dp(18)))
        entityEffects = HudEffectBadges(this, "Эффекты существа", false)
        val effectScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(entityEffects, FrameLayout.LayoutParams(-2, -1))
        }
        statusRow.addView(effectScroll, LinearLayout.LayoutParams(0, dp(26), 1f).apply {
            leftMargin = dp(6)
        })
        top.addView(statusRow, LinearLayout.LayoutParams(-1, dp(26)))
        layout.addView(top)
        // The entire seal is an on-screen puzzle, independent of the preview.
        seal = SealHud(this, draft, { principle ->
            if (gameVisible && foreground) {
                val now = SystemClock.elapsedRealtime()
                advanceSession(now)
                if (gameVisible && !session.playerDefeated && !clock.active && castMana.canPay(world.player.manaHalf, 4)) {
                    setPlayerMana(castMana.pay(world.player.manaHalf, 4))
                    beginCast(principle, now)
                } else if (gameVisible && !session.playerDefeated && clock.active && clock.progress(now) < 1f && draft.principle != principle) {
                    if (!draft.hasActivatedElement) {
                        castMana.restartPrinciple(world.player.manaHalf)?.let {
                            setPlayerMana(it)
                            beginCast(principle, now)
                        }
                    } else {
                        // MVP-01 remains single-principle. No new billing rule for this invalid change.
                        draft.invalidateFormula()
                        seal.refresh()
                        updateFormulaConfirmation()
                    }
                }
            }
        }, elementInput@{ element ->
            val now = SystemClock.elapsedRealtime()
            var accepted = false
            if (clock.active && gameVisible && foreground && clock.progress(now) < 1f) {
                advanceSession(now)
                if (!gameVisible || session.playerDefeated || !clock.active) return@elementInput false
                if (draft.isClosure(element)) {
                    accepted = draft.add(element)
                } else if (draft.canAddPaidElement(element)) {
                    if (castMana.canPay(world.player.manaHalf, 2) && draft.add(element)) {
                        setPlayerMana(castMana.pay(world.player.manaHalf, 2))
                        accepted = true
                    }
                } else {
                    draft.add(element)
                }
                if (accepted) acknowledge(InterfaceEvent.ELEMENT_ACCEPTED)
                seal.refresh()
                updateFormulaConfirmation()
                if (accepted && (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
                    android.util.Log.d("DEVILEYES-Formula", "visit element=$element ready=${confirmFormulaButton.isEnabled}")
                }
            }
            accepted
        })
        seal.canCenterTap = {
            gameVisible && foreground && session.canAbsorb
        }
        seal.onCenterTap = {
            advanceSession(SystemClock.elapsedRealtime())
            val before = capturePresentation()
            val absorbed = gameVisible && foreground && session.tryAbsorb()
            if (absorbed) publishPresentation(before, PresentationAction.Collection)
            absorbed
        }
        // Keep the seal and all its touch regions intact. The thin display-only
        // overlay is laid out within the existing free gap between right medallions.
        playerResourceBars = PlayerResourceBars(this)
        playerEffects = HudEffectBadges(this, "Эффекты игрока", true)
        val sealLayers = object : FrameLayout(this) {
            override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
                super.onLayout(changed, l, t, r, b)
                val upper = seal.medallionBoundsAt(1)
                val lower = seal.medallionBoundsAt(3)
                if (upper != null && lower != null && width >= PlayerResourceBars.WIDTH_PX) {
                    val gapTop = kotlin.math.ceil(upper.bottom).toInt()
                    val gapBottom = kotlin.math.floor(lower.top).toInt()
                    val barHeight = minOf(dp(96), (gapBottom - gapTop).coerceAtLeast(0))
                    val barWidth = PlayerResourceBars.WIDTH_PX
                    val x = (maxOf(upper.right, lower.right).toInt() - barWidth)
                        .coerceIn(0, width - barWidth)
                    val y = gapTop + (gapBottom - gapTop - barHeight) / 2
                    playerResourceBars.measure(
                        View.MeasureSpec.makeMeasureSpec(barWidth, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(barHeight, View.MeasureSpec.EXACTLY))
                    playerResourceBars.layout(x, y, x + barWidth, y + barHeight)
                } else {
                    playerResourceBars.layout(0, 0, 0, 0)
                }
                // Mirror the display-only resource overlay on the left. Never resize the seal.
                val leftUpper = seal.medallionBoundsAt(0)
                val leftLower = seal.medallionBoundsAt(2)
                if (leftUpper != null && leftLower != null && width > 0) {
                    val gapTop = kotlin.math.ceil(leftUpper.bottom).toInt()
                    val gapBottom = kotlin.math.floor(leftLower.top).toInt()
                    val badgeWidth = minOf(dp(48), leftUpper.width().toInt(), width).coerceAtLeast(0)
                    val badgeHeight = minOf(dp(72), (gapBottom - gapTop).coerceAtLeast(0))
                    val x = minOf(leftUpper.left, leftLower.left).toInt().coerceIn(0, width - badgeWidth)
                    val y = gapTop + (gapBottom - gapTop - badgeHeight) / 2
                    playerEffects.measure(
                        View.MeasureSpec.makeMeasureSpec(badgeWidth, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(badgeHeight, View.MeasureSpec.EXACTLY))
                    playerEffects.layout(x, y, x + badgeWidth, y + badgeHeight)
                } else {
                    playerEffects.layout(0, 0, 0, 0)
                }
            }
        }
        rysminogScene = RysminogSceneView(this)
        sealLayers.addView(rysminogScene, FrameLayout.LayoutParams(-1, -1))
        centralVfx = CentralVfxView(this)
        sealLayers.addView(centralVfx, FrameLayout.LayoutParams(-1, -1))
        castRing = CastRingView(this)
        val ornament = ornamentalHud(this, { seal.medallionBoundsAt(it) }) { seal.selectedMedallionBounds() }
        val personalHalo = PersonalHaloView(this, { draft.principle }, { seal.selectedMedallionBounds() })
        seal.onPrincipleVisualChanged = {
            ornament.invalidate()
            personalHalo.invalidate()
        }
        sealLayers.addView(ornament, FrameLayout.LayoutParams(-1, -1))
        sealLayers.addView(seal, FrameLayout.LayoutParams(-1, -1))
        sealLayers.addView(castRing, FrameLayout.LayoutParams(-1, -1))
        // Owner: personal contour is the top decorative layer; blue remains unchanged.
        sealLayers.addView(personalHalo, FrameLayout.LayoutParams(-1, -1))
        sealLayers.addView(playerResourceBars, FrameLayout.LayoutParams(PlayerResourceBars.WIDTH_PX, 0))
        sealLayers.addView(playerEffects, FrameLayout.LayoutParams(0, 0))
        layout.addView(sealLayers, LinearLayout.LayoutParams(-1, 0, 1f))
        formula = label().apply {
            setBackgroundColor(Color.TRANSPARENT)
            setPadding(dp(4), 0, dp(4), 0)
            setShadowLayer(dp(1).toFloat(), 0f, 1f, Color.BLACK)
        }
        layout.addView(formula)
        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            setPadding(dp(4), 0, dp(4), 0)
            setBackgroundColor(Color.TRANSPARENT)
        }
        val numbers = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        listOf("health", "shield", "prana_rainbow").forEach { icon ->
            val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            row.addView(ImageView(this).apply {
                setImageBitmap(PlayerResourceBars.artwork(context, "icons/" + icon + ".png"))
                scaleType = ImageView.ScaleType.FIT_CENTER
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(dp(18), dp(18)))
            val amount = TextView(this).apply {
                textSize = 12f
                setTextColor(0xfff5e8c7.toInt())
                setShadowLayer(dp(1).toFloat(), 0f, 1f, Color.BLACK)
                setPadding(dp(4), 0, 0, 0)
                setSingleLine(true)
            }
            playerAmounts.add(amount)
            row.addView(amount, LinearLayout.LayoutParams(-2, -2))
            numbers.addView(row, LinearLayout.LayoutParams(-1, dp(18)))
        }
        bottom.addView(numbers, LinearLayout.LayoutParams(0, -2, 1f))
        confirmFormulaButton = Button(this).apply {
            setText(R.string.game_formula_confirm)
            contentDescription = getString(R.string.game_formula_confirm_description)
            isAllCaps = false
            textSize = 12f
            minWidth = 0
            minimumWidth = 0
            setPadding(dp(4), 0, dp(4), 0)
            setTextColor(0xfff5e8c7.toInt())
            setBackgroundColor(Color.TRANSPARENT)
            isEnabled = false
            alpha = .45f
            // No second default haptic pulse: completion uses the existing acknowledgement.
            isHapticFeedbackEnabled = false
            setOnClickListener {
                if (gameVisible && this@MainActivity.foreground && clock.active) {
                    val now = SystemClock.elapsedRealtime()
                    advanceSession(now)
                    finishFormula(now, early = true)
                    updateFormulaConfirmation()
                }
            }
        }
        bottom.addView(confirmFormulaButton, LinearLayout.LayoutParams(dp(112), dp(48)))
        val menuButton = ImageButton(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = getString(R.string.game_menu)
            setImageBitmap(PlayerResourceBars.artwork(context, "navigation/pentagram.png"))
            setPadding(0, 0, 0, 0)
            setOnClickListener { showMenu() }
        }
        bottom.addView(menuButton, LinearLayout.LayoutParams(dp(56), dp(56)))
        layout.addView(bottom)
        // The approved gameplay HUD has one menu button only. No new device actions.
        cameraStatus = label().apply { setText(R.string.game_camera_off) }
        cameraButton = control(R.string.game_camera_enable) { togglePreview() }
        lampButton = control(R.string.game_lamp_enable) { toggleLamp() }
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
        grimoire = GrimoireView(this, { pentagramArtwork() }, { hapticsEnabled },
            { foreground && !gameVisible }, { audio.pageGain() }) { showMenu() }.apply { visibility = View.GONE }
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

    private fun pentagramArtwork(): Bitmap {
        val source = assets.open("art09/hud/bottom_navigation_skin.png").use {
            requireNotNull(BitmapFactory.decodeStream(it))
        }
        // Isolate the existing central medallion; clip off the adjoining decorative rails.
        val result = Bitmap.createBitmap(140, 140, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        val circle = Path().apply { addCircle(70f, 70f, 70f, Path.Direction.CW) }
        canvas.clipPath(circle)
        canvas.drawBitmap(source, -400f, -1463f, null)
        return result
    }

    private fun setPlayerMana(pool: Pool) {
        val before = capturePresentation()
        session.setPlayerMana(pool)
        publishPresentation(before)
    }

    private fun renderHud(frame: PresentationFrame = capturePresentation()) {
        val hud = frame.hud
        if (displayedHud == hud) return
        displayedHud = hud
        entityCard.render(hud.entity)
        renderPlayerHud(hud.player)
        entityMiniBars.render(hud.entity)
        entityEffects.render(hud.entityEffects)
        playerEffects.render(hud.playerEffects)
    }

    private fun renderPlayerHud(values: io.github.devileyes.opticaldemo.game.Resources) {
        playerResourceBars.render(values)
        fun number(value: Int, halfUnits: Boolean): String =
            if (!halfUnits) value.toString() else (value / 2).toString() + if (value % 2 == 0) "" else ",5"
        val pools = listOf(values.health, values.shield, values.manaHalf)
        val names = listOf("Здоровье игрока", "Щит игрока", "Прана игрока")
        playerAmounts.forEachIndexed { index, view ->
            val pool = pools[index]
            val amount = number(pool.current, index == 2) + "/" + number(pool.maximum, index == 2)
            if (view.text.toString() != amount) {
                view.text = amount
                view.contentDescription = names[index] + ": " + amount
            }
        }
    }

    /** PK-042: immutable reference artwork, separate from runtime resource values. */
    private fun showBestiaryArtwork(): Boolean {
        val bitmap = runCatching {
            assets.open("art09/bestiary/rysminog_v02.png").use {
                requireNotNull(BitmapFactory.decodeStream(it))
            }.let {
                if (it.width == 936 && it.height == 1664) it
                else { it.recycle(); error("PK-042 artwork dimensions") }
            }
        }.onFailure { android.util.Log.e("Bestiary", "Use existing text fallback", it) }
            .getOrNull() ?: return false
        infoSection.setPadding(0, 0, 0, 0)
        // The artwork already includes the reference resource indicators.
        // Reserve only a compact navigation row; never overlay the original PNG.
        infoSection.addView(ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageBitmap(bitmap)
            contentDescription = "Рысьминог — страница бестиария"
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        }, LinearLayout.LayoutParams(-1, 0, 1f))
        infoSection.addView(ImageButton(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageBitmap(pentagramArtwork())
            contentDescription = "В главное меню"
            setPadding(0, 0, 0, 0)
            setOnClickListener { showMenu() }
        }, LinearLayout.LayoutParams(dp(48), dp(48)).apply {
            gravity = Gravity.END
        })
        return true
    }

    private fun showInfoSection(id: String) {
        artMenu.visibility = View.GONE
        grimoire.visibility = View.GONE
        infoSection.removeAllViews()
        infoSection.visibility = View.VISIBLE
        if (id == "character") {
            infoSection.setPadding(0, 0, 0, 0)
            val page = CharacterDevelopmentView(
                this, { session.profile },
                { if (sessionStarted) world.player else session.profile.initialResources() },
                { profileReadable && profileSaved },
                ::profileMessage,
                { direction -> !gameVisible && profileReadable && profileSaved && session.allocate(direction) },
                ::showMenu, ::enterGame, pentagramArtwork()
            )
            infoSection.addView(page, LinearLayout.LayoutParams(-1, -1))
            return
        }
        if (id == "bestiary" && showBestiaryArtwork()) return
        infoSection.setPadding(dp(24), dp(24), dp(24), dp(24))
        val creature = world.selected?.resources
        val message = when(id) {
            "bestiary" -> "Бестиарий\nРысьминог — вымышленное игровое существо.\nHP: "+(creature?.health?.current ?: 20)+
                " · Щит: "+(creature?.shield?.current ?: 10)+" · Прана: "+((creature?.manaHalf?.current ?: 200)/2)
            "audio" -> "Звук и вибрация"
            else -> "Настройки MVP-01"
        }
        infoSection.addView(TextView(this).apply {
            text = message
            textSize = 18f
            setTextColor(0xffefd39b.toInt())
            gravity = android.view.Gravity.CENTER
        }, LinearLayout.LayoutParams(-1,-2))
        if (id == "audio") {
            infoSection.addView(android.widget.Switch(this).apply {
                text = "Музыка"
                isChecked = audio.musicEnabled
                setTextColor(0xffefd39b.toInt())
                setOnCheckedChangeListener { _, checked -> audio.setMusicEnabled(checked) }
            }, LinearLayout.LayoutParams(-1,-2))
            fun volumeRow(name: String, initial: Int, systemDefault: Boolean = false, change: (Int) -> Unit) {
                val caption = TextView(this).apply {
                    text = if (systemDefault) "$name: системный уровень" else "$name: $initial%"
                    setTextColor(0xffefd39b.toInt())
                }
                infoSection.addView(caption, LinearLayout.LayoutParams(-1,-2))
                infoSection.addView(android.widget.SeekBar(this).apply {
                    max = 100
                    progress = initial
                    contentDescription = name
                    setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                        override fun onProgressChanged(bar: android.widget.SeekBar?, value: Int, fromUser: Boolean) {
                            if (fromUser) { change(value); caption.text = "$name: $value%" }
                        }
                        override fun onStartTrackingTouch(bar: android.widget.SeekBar?) = Unit
                        override fun onStopTrackingTouch(bar: android.widget.SeekBar?) = Unit
                    })
                }, LinearLayout.LayoutParams(-1, dp(48)))
            }
            volumeRow("Громкость музыки", audio.musicPercent, change = audio::setMusicPercent)
            volumeRow("Громкость эффектов", audio.sfxPercent, !audio.sfxChosen, audio::setSfxPercent)
            infoSection.addView(android.widget.Switch(this).apply {
                text = "Вибрация интерфейса"
                isChecked = hapticsEnabled
                setTextColor(0xffefd39b.toInt())
                setOnCheckedChangeListener { _, checked -> hapticsEnabled = checked }
            }, LinearLayout.LayoutParams(-1,-2))
            infoSection.addView(Button(this).apply {
                text = "В настройки"
                isAllCaps = false
                setOnClickListener { showInfoSection("settings") }
            }, LinearLayout.LayoutParams(-1,-2))
        }
        if (id == "settings") {
            infoSection.addView(Button(this).apply {
                text = "Звук и вибрация"
                isAllCaps = false
                setOnClickListener { showInfoSection("audio") }
            }, LinearLayout.LayoutParams(-1,-2))
            infoSection.addView(android.widget.Switch(this).apply {
                text = "Вибрация интерфейса"
                isChecked = hapticsEnabled
                setTextColor(0xffefd39b.toInt())
                setOnCheckedChangeListener { _, checked -> hapticsEnabled = checked }
            }, LinearLayout.LayoutParams(-1,-2))
            infoSection.addView(android.widget.Switch(this).apply {
                text = "Экранный световой эффект"
                isChecked = screenEffectEnabled
                setTextColor(0xffefd39b.toInt())
                setOnCheckedChangeListener { _, checked ->
                    screenEffectEnabled = checked
                    if (!checked) resourceTint.stopEffects()
                }
            }, LinearLayout.LayoutParams(-1,-2))
        }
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
