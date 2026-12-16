package io.github.devileyes.opticaldemo

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Path
import android.content.res.ColorStateList
import android.view.Gravity
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.ScrollView
import io.github.devileyes.opticaldemo.game.Pool
import io.github.devileyes.opticaldemo.game.CastManaLedger
import io.github.devileyes.opticaldemo.game.Resources
import io.github.devileyes.opticaldemo.game.ActiveEffectStatus
import io.github.devileyes.opticaldemo.game.SpellCatalog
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
import io.github.devileyes.opticaldemo.game.VirtualSession
import io.github.devileyes.opticaldemo.game.ScenePhase
import io.github.devileyes.opticaldemo.game.ResourceCues
import io.github.devileyes.opticaldemo.game.ResourceCue
import io.github.devileyes.opticaldemo.game.SpellId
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
    private lateinit var entityBars: LinearLayout
    private lateinit var playerResourceBars: PlayerResourceBars
    private val playerAmounts = mutableListOf<TextView>()
    private lateinit var effectRows: LinearLayout
    private lateinit var effectScroll: ScrollView
    private var sessionAnchorMs: Long? = null
    private var feedbackEpoch = 0L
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

    private fun renderSceneArtwork() {
        val snapshot = session.scene
        val portrait = plasmaPortrait.renderScene(snapshot, rysminogScene, foreground && gameVisible)
        rysminogScene.renderScene(snapshot, portrait)
    }
    private fun syncAudioContext() {
        if (::audio.isInitialized) audio.context(AudioRules.context(gameVisible, session.scene.phase))
    }

    private fun emitAudioChanges(before: io.github.devileyes.opticaldemo.game.GameWorld) {
        if (::audio.isInitialized && gameVisible && foreground) {
            AudioRules.events(before, world).forEach(audio::event)
        }
    }

    private fun advanceSession(now: Long) {
        val anchor = sessionAnchorMs ?: return
        val before = world
        val previousEffects = before.selected?.activeEffects.orEmpty().map {
            it.spellId to ((it.remainingMillis + 999L) / 1000L)
        }
        val previousDamageEvents = session.playerDamageEvents
        val previousPhase = session.scene.phase
        session.advance((now - anchor).coerceAtLeast(0L), clock.active)
        sessionAnchorMs = now
        emitAudioChanges(before)
        if (gameVisible && foreground && before.selectedId != null && before.selectedId == world.selectedId) {
            val nextPhase = session.scene.phase
            if (previousPhase != ScenePhase.EXILED && nextPhase == ScenePhase.EXILED)
                audio.event("creature_despawned")
            else if (previousPhase == ScenePhase.EXILED && nextPhase == ScenePhase.SPAWN)
                audio.event("creature_spawned")
        }
        syncAudioContext()
        if (session.playerDamageEvents != previousDamageEvents) {
            acknowledgePlayerDamage()
            // Existing bounded edge tint, not a hardware flash.
            if (screenEffectEnabled)
                ResourceCues.forChange(before.player, world.player)?.let { resourceTint.showCue(it) }
        }
        if (session.playerDefeated) {
            completeDefeatedSession()
            return
        }
        renderSceneArtwork()
        val effects = world.selected?.activeEffects.orEmpty().map {
            it.spellId to ((it.remainingMillis + 999L) / 1000L)
        }
        if (before.player != world.player || before.selected?.resources != world.selected?.resources ||
            previousEffects != effects) renderHud()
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
            if (clock.finishIfDue(now)) {
                val spell = draft.resolve()
                formula.text = if (spell != null) getString(R.string.game_formula_found, spell.displayName, spell.manaCost) else getString(R.string.game_formula_unknown)
                setPlayerMana(castMana.settle(world.player.manaHalf, spell != null))
                if (spell != null) {
                    val beforeWorld = world
                    val before = world.player
                    session.apply(spell.id)
                    emitAudioChanges(beforeWorld)
                    audio.event(AudioRules.spellSound(spell.id, beforeWorld, world))
                    syncAudioContext()
                    acknowledge(InterfaceEvent.PUZZLE_COMPLETE)
                    if (screenEffectEnabled) {
                        val cue = ResourceCues.forChange(before, world.player,
                            spell.id == SpellId.FLOW || spell.id == SpellId.LEECH) ?: ResourceCue.PUZZLE_SUCCESS
                        resourceTint.showCue(cue)
                    }
                    renderSceneArtwork()
                } else audio.event("spell_interrupted")
                centralVfx.finishAttempt(spell != null, now)
                draft.clear()
                seal.clearTrace()
                updateCastRing()
                seal.resultColor = if (spell != null) 0xffe0c782.toInt() else 0xffa38c86.toInt()
                seal.refresh()
                renderHud()
            } else {
                updateCastRing()
                handler.postDelayed(this, 16L)
            }
        }
    }
    private lateinit var previewView: PreviewView
    private lateinit var rysminogScene: RysminogSceneView
    private lateinit var seal: SealHud
    private lateinit var castRing: CastRingView
    private lateinit var resourceTint: ResourceTintView
    private lateinit var centralVfx: CentralVfxView
    private lateinit var plasmaPortrait: PlasmaPortraitView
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
        castRing.render(clock.active, clock.progress(SystemClock.elapsedRealtime()), color)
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
            setPadding(dp(8), dp(3), dp(8), dp(3))
            setBackgroundColor(0xe01a222b.toInt())
        }
        top.addView(label().apply { text = "Сущность · Рысьминог"; textSize = 14f })
        entityBars = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        top.addView(entityBars)
        top.addView(label().apply { text = "Активные эффекты"; textSize = 12f })
        effectRows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        effectScroll = ScrollView(this).apply {
            addView(effectRows, FrameLayout.LayoutParams(-1, -2))
        }
        top.addView(effectScroll, LinearLayout.LayoutParams(-1, dp(24)))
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
                        renderPlayerHud()
                        accepted = true
                    }
                } else {
                    draft.add(element)
                }
                if (accepted) acknowledge(InterfaceEvent.ELEMENT_ACCEPTED)
                seal.refresh()
            }
            accepted
        })
        seal.canCenterTap = {
            gameVisible && foreground && session.canAbsorb
        }
        seal.onCenterTap = {
            advanceSession(SystemClock.elapsedRealtime())
            val absorbed = gameVisible && foreground && session.tryAbsorb()
            if (absorbed) {
                audio.event("plasma_absorption")
                syncAudioContext()
                acknowledge(InterfaceEvent.COLLECTION)
                renderSceneArtwork()
                renderHud()
            }
            absorbed
        }
        // Keep the seal and all its touch regions intact. The thin display-only
        // overlay is laid out within the existing free gap between right medallions.
        playerResourceBars = PlayerResourceBars(this)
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
        val before = world
        session.setPlayerMana(pool)
        emitAudioChanges(before)
    }

    private fun renderHud() {
        val selected = world.selected
        renderBars(entityBars, selected?.resources)
        renderPlayerHud()
        renderEffectRows(selected?.activeEffects.orEmpty())
    }

    private fun renderPlayerHud() {
        val values = world.player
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

    private fun renderBars(panel: LinearLayout, values: Resources?) {
        panel.removeAllViews()
        fun addBar(name: String, pool: Pool?, tint: Int, halfUnits: Boolean = false) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            fun textLabel(value: String) = TextView(this).apply {
                text = value
                textSize = 12f
                setTextColor(0xfff5e8c7.toInt())
                gravity = Gravity.CENTER_VERTICAL
                setSingleLine(true)
            }
            fun number(value: Int): String =
                if (!halfUnits) value.toString() else (value / 2).toString() + if (value % 2 == 0) "" else ",5"
            val caption = textLabel(name)
            row.addView(caption, LinearLayout.LayoutParams(dp(66), dp(22)))
            val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = (pool?.maximum ?: 0).coerceAtLeast(1)
                progress = pool?.current ?: 0
                progressTintList = ColorStateList.valueOf(tint)
                progressBackgroundTintList = ColorStateList.valueOf(0xff3d4149.toInt())
                contentDescription = name
            }
            row.addView(bar, LinearLayout.LayoutParams(0, dp(12), 1f))
            val amount = textLabel(pool?.let { number(it.current) + "/" + number(it.maximum) } ?: "—").apply {
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
            }
            row.addView(amount, LinearLayout.LayoutParams(dp(70), dp(22)))
            panel.addView(row)
        }
        addBar("Здоровье", values?.health, 0xffb83c3c.toInt())
        addBar("Щит", values?.shield, 0xffd6a74f.toInt())
        addBar("Прана", values?.manaHalf, 0xff70b9d2.toInt(), true)
    }

    private fun renderEffectRows(effects: List<ActiveEffectStatus>) {
        effectRows.removeAllViews()
        val active = effects.filter { it.remainingMillis > 0L }
        fun line(value: String) {
            effectRows.addView(TextView(this).apply {
                text = value
                textSize = 12f
                setTextColor(0xfff5e8c7.toInt())
                setPadding(dp(4), 0, dp(4), 0)
            }, LinearLayout.LayoutParams(-1, dp(22)))
        }
        if (active.isEmpty()) line("Нет активных эффектов")
        else active.forEach { effect ->
            val name = SpellCatalog.definitions.first { it.id == effect.spellId }.displayName
            val seconds = effect.remainingMillis / 1000L + if (effect.remainingMillis % 1000L == 0L) 0L else 1L
            line(name + " · " + seconds + " с")
        }
        effectScroll.layoutParams = effectScroll.layoutParams.apply {
            height = dp(active.size.coerceIn(1, 3) * 22)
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
