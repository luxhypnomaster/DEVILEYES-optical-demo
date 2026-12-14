package io.github.devileyes.opticaldemo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import io.github.devileyes.opticaldemo.game.BookNavigation
import io.github.devileyes.opticaldemo.game.BookSwipe
import io.github.devileyes.opticaldemo.game.Figure
import io.github.devileyes.opticaldemo.game.MenuLabels
import io.github.devileyes.opticaldemo.game.Principle
import io.github.devileyes.opticaldemo.game.SpellCatalog
import io.github.devileyes.opticaldemo.game.SpellId
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.min
import kotlin.math.roundToInt

private const val ART = "art09/"
private fun Context.art(path: String): Bitmap =
    assets.open(ART + path.removePrefix("android_candidate/")).use {
        requireNotNull(BitmapFactory.decodeStream(it)) { "Invalid art: " + path }
    }
private fun Context.menuManifest(): JSONObject =
    assets.open(ART + "menu_grimoire_manifest.json").bufferedReader(Charsets.UTF_8).use {
        JSONObject(it.readText())
    }
private fun JSONArray.rect() = Rect(getInt(0), getInt(1), getInt(2), getInt(3))
private fun Context.dpArt(value: Int): Int = (resources.displayMetrics.density * value + .5f).toInt()
private fun artImage(context: Context, path: String): ImageView = ImageView(context).apply {
    setImageBitmap(context.art(path))
    scaleType = ImageView.ScaleType.FIT_XY
    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    isClickable = false
    isFocusable = false
}

/** Fits the logical source canvas uniformly inside the measured safe area. */
private class ArtCanvas(context: Context, private val logicalW: Int,
                        private val logicalH: Int) : ViewGroup(context) {
    private val placements = mutableListOf<Rect>()
    private var scale = 1f
    private var offsetX = 0
    private var offsetY = 0
    fun place(view: View, rect: Rect) {
        placements.add(Rect(rect))
        addView(view, LayoutParams(0, 0))
    }
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, h)
        scale = min(w.toFloat() / logicalW, h.toFloat() / logicalH)
        offsetX = ((w - logicalW * scale) / 2f).roundToInt()
        offsetY = ((h - logicalH * scale) / 2f).roundToInt()
        for (i in 0 until childCount) {
            val r = placements[i]
            getChildAt(i).measure(
                MeasureSpec.makeMeasureSpec((r.width() * scale).roundToInt().coerceAtLeast(0), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec((r.height() * scale).roundToInt().coerceAtLeast(0), MeasureSpec.EXACTLY))
        }
    }
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (i in 0 until childCount) {
            val rect = placements[i]
            val x = offsetX + (rect.left * scale).roundToInt()
            val y = offsetY + (rect.top * scale).roundToInt()
            val child = getChildAt(i)
            child.layout(x, y, x + child.measuredWidth, y + child.measuredHeight)
        }
    }
}

/** Full hit rectangle remains clickable; only the label is positioned inside it. */
private class MenuLabel(context: Context, private val hit: Rect,
                        private val label: Rect) : TextView(context) {
    init {
        gravity = Gravity.CENTER
        setTextColor(0xffefd39b.toInt())
        typeface = Typeface.create("serif", Typeface.BOLD)
        maxLines = 2
        includeFontPadding = false
        isFocusable = true
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        setShadowLayer(2f, 0f, 1f, Color.BLACK)
    }
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        val sx = w.toFloat() / hit.width()
        val sy = h.toFloat() / hit.height()
        setPadding(((label.left-hit.left)*sx).roundToInt().coerceAtLeast(0),
            ((label.top-hit.top)*sy).roundToInt().coerceAtLeast(0),
            ((hit.right-label.right)*sx).roundToInt().coerceAtLeast(0),
            ((hit.bottom-label.bottom)*sy).roundToInt().coerceAtLeast(0))
        setTextSize(TypedValue.COMPLEX_UNIT_PX, min(w * .055f, h * .35f).coerceAtLeast(1f))
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}

class ArtMenuView(context: Context, private val select: (String) -> Unit) : FrameLayout(context) {
    private lateinit var start: TextView
    init {
        val m = context.menuManifest().getJSONObject("menu")
        val size = m.getJSONArray("canvas_px")
        val canvas = ArtCanvas(context, size.getInt(0), size.getInt(1))
        canvas.place(artImage(context, "menu/background_slots.png"), Rect(0,0,size.getInt(0),size.getInt(1)))
        val controls = m.getJSONArray("controls")
        for (i in 0 until controls.length()) {
            val c = controls.getJSONObject(i)
            val id = c.getString("id")
            val hit = c.getJSONArray("hit_rect_px").rect()
            val label = c.getJSONArray("label_rect_px").rect()
            canvas.place(artImage(context, c.getString("skin")), hit)
            val action = MenuLabel(context, hit, label).apply {
                text = if (id == "start_or_resume") MenuLabels.sessionLabel(false)
                    else c.getString("label_reference")
                isEnabled = id != "inventory"
                alpha = if (isEnabled) 1f else .45f
                if (isEnabled) setOnClickListener { select(id) }
                contentDescription = if (isEnabled) text else "Инвентарь — недоступен в MVP-01"
            }
            if (id == "start_or_resume") start = action
            canvas.place(action, hit)
        }
        addView(canvas, LayoutParams(-1,-1))
    }
    fun updateSession(started: Boolean) {
        start.text = MenuLabels.sessionLabel(started)
        start.contentDescription = start.text
    }
}

/** Original full pages only. Missing originals block the book, never substitute generated content. */
class GrimoireView(context: Context, private val menuArtwork: () -> Bitmap,
                   private val hapticsEnabled: () -> Boolean,
                   private val feedbackActive: () -> Boolean,
                   private val pageGain: () -> Float,
                   private val returnToMenu: () -> Unit) : FrameLayout(context) {
    private val nav = BookNavigation()
    private val pageFeedback = PageTurnFeedback(context)

    fun stopFeedback() = pageFeedback.stop()
    fun dispose() = pageFeedback.dispose()

    private fun turnPage(direction: BookSwipe.Direction) {
        if (!isShown || !allOriginalPagesPresent) return
        val changed = when (direction) {
            BookSwipe.Direction.NEXT -> nav.next()
            BookSwipe.Direction.PREVIOUS -> nav.previous()
        }
        if (changed && renderPage() && feedbackActive()) {
            pageFeedback.play(pageGain())
            InterfaceFeedback.emit(this, InterfaceEvent.PAGE_TURN,
                hapticsEnabled(), true)
        }
    }

    /** Only the page picture receives swipes; the bottom controls remain separate. */
    private fun installSwipe(view: ImageView) {
        var pointer = -1
        var startX = 0f
        var startY = 0f
        view.isSoundEffectsEnabled = false
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    pointer = event.getPointerId(0)
                    startX = event.x
                    startY = event.y
                }
                MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP,
                MotionEvent.ACTION_CANCEL -> pointer = -1
                MotionEvent.ACTION_UP -> {
                    val index = event.findPointerIndex(pointer)
                    pointer = -1
                    if (index >= 0) {
                        val dx = event.getX(index) - startX
                        val dy = event.getY(index) - startY
                        val threshold = maxOf(context.dpArt(48).toFloat(), v.width * .12f)
                        val direction = BookSwipe.classify(dx, dy, threshold)
                        if (direction != null) turnPage(direction)
                        else v.performClick()
                    }
                }
            }
            true
        }
    }
    private val originalPages = listOf(
        "01_art_of_magic.png", "02_light.png", "03_life.png", "04_darkness.png", "05_death.png"
    )
    private val titles = listOf("Искусство магии", "Свет", "Жизнь", "Тьма", "Смерть")
    private val allOriginalPagesPresent: Boolean
        get() = context.assets.list("art09/grimoire/full").orEmpty().toSet().containsAll(originalPages)
    fun open() { nav.open(); renderPage() }
    private fun arrow(symbol: String, description: String, enabled: Boolean, action: () -> Unit) =
        TextView(context).apply {
            text = symbol
            contentDescription = description
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            gravity = Gravity.CENTER
            textSize = 26f
            setTextColor(0xffefd39b.toInt())
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(0xff29231e.toInt())
                setStroke(context.dpArt(1), 0xffc6a575.toInt())
            }
            isEnabled = enabled
            isFocusable = enabled
            isClickable = enabled
            isSoundEffectsEnabled = false
            alpha = if (enabled) 1f else .35f
            if (enabled) setOnClickListener { action() }
        }

    private fun renderPage(): Boolean {
        removeAllViews()
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xff0d141d.toInt())
        }
        val bitmap = if (allOriginalPagesPresent) runCatching {
            context.assets.open("art09/grimoire/full/" + originalPages[nav.page]).use {
                requireNotNull(BitmapFactory.decodeStream(it))
            }
        }.getOrNull() else null
        if (bitmap != null) {
            panel.addView(ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                adjustViewBounds = false
                contentDescription = titles[nav.page] + ", " + (nav.page + 1) + " из 5"
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                setImageBitmap(bitmap)
                installSwipe(this)
            }, LinearLayout.LayoutParams(-1, 0, 1f))
        } else {
            // Diagnostic only; a release with missing originals is rejected by Gradle.
            panel.addView(TextView(context).apply {
                gravity = Gravity.CENTER
                setTextColor(0xffefd39b.toInt())
                text = "Книга недоступна: отсутствуют оригинальные страницы."
            }, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        val bar = FrameLayout(context)
        val buttonSize = context.dpArt(48)
        val margin = context.dpArt(12)
        fun position(gravityValue: Int) = FrameLayout.LayoutParams(buttonSize, buttonSize, gravityValue).apply {
            setMargins(margin, 0, margin, 0)
        }
        bar.addView(arrow("‹", "Предыдущая страница", bitmap != null && nav.hasPrevious) {
            turnPage(BookSwipe.Direction.PREVIOUS)
        }, position(Gravity.START or Gravity.CENTER_VERTICAL))
        bar.addView(android.widget.ImageButton(context).apply {
            setImageBitmap(menuArtwork())
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.TRANSPARENT)
            setPadding(0, 0, 0, 0)
            contentDescription = "В главное меню"
            setOnClickListener { returnToMenu() }
        }, FrameLayout.LayoutParams(context.dpArt(64), context.dpArt(64), Gravity.CENTER))
        bar.addView(arrow("›", "Следующая страница", bitmap != null && nav.hasNext) {
            turnPage(BookSwipe.Direction.NEXT)
        }, position(Gravity.END or Gravity.CENTER_VERTICAL))
        panel.addView(bar, LinearLayout.LayoutParams(-1, context.dpArt(72)))
        addView(panel, LayoutParams(-1, -1))
        return bitmap != null
    }
}

/** Approved 66.10 contour artwork; existing button bounds and active halo remain unchanged. */
fun ornamentalHud(context: Context, medallionBounds: (Int) -> RectF?,
                  selectedBounds: () -> RectF? = { null }): View =
    object : View(context) {
        private val names = listOf("death.png", "light.png", "darkness.png", "life.png")
        private val labels = listOf("Смерть", "Свет", "Тьма", "Жизнь")
        private val halo = requireNotNull(BitmapFactory.decodeResource(resources, R.drawable.principle_active_halo))
        private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(215, 204, 175, 111)
            textAlign = Paint.Align.CENTER
        }
        private val medallions = mutableMapOf<String, Bitmap>().apply {
            context.assets.open("art09/hud/contour_principles.zip").use { raw ->
                java.util.zip.ZipInputStream(raw).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        val name = entry.name.removePrefix("principles/")
                        if (entry.name == "principles/" + name && name in names) {
                            val bytes = zip.readBytes()
                            val bitmap = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
                            require(bitmap.width == 192 && bitmap.height == 192 && bitmap.hasAlpha())
                            put(name, bitmap)
                        }
                        zip.closeEntry()
                    }
                }
            }
            require(keys == names.toSet())
        }
        init {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            isClickable = false
            isFocusable = false
        }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            // Preserve the established glow size, z-order and shared center.
            selectedBounds()?.let { bounds ->
                val radius = bounds.width() * .8f
                val x = bounds.centerX()
                val y = bounds.centerY()
                canvas.drawBitmap(halo, null, RectF(x - radius, y - radius, x + radius, y + radius), bitmapPaint)
            }
            names.forEachIndexed { index, name ->
                val bounds = medallionBounds(index) ?: return@forEachIndexed
                val x = bounds.centerX()
                val y = bounds.centerY()
                // Retain the previous artwork rectangle and label position, including the source transparent padding.
                val radius = min(bounds.width(), bounds.height()) / 3f
                canvas.drawBitmap(medallions.getValue(name), null,
                    RectF(x-radius, y-radius, x+radius, y+radius), bitmapPaint)
                labelPaint.textSize = radius * .25f
                canvas.drawText(labels[index], x, y + radius + labelPaint.textSize * 1.15f, labelPaint)
            }
        }
    }
