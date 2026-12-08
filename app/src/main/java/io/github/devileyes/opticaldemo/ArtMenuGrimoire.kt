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
                if (!isEnabled) contentDescription = "Инвентарь — недоступен в MVP-01"
            }
            if (id == "start_or_resume") start = action
            canvas.place(action, hit)
        }
        addView(canvas, LayoutParams(-1,-1))
    }
    fun updateSession(started: Boolean) { start.text = MenuLabels.sessionLabel(started) }
}

/** All captions are read-only UI text, not an execution path for spells. */
private object BookContent {
    val titles = listOf("Искусство магии", "Свет", "Жизнь", "Тьма", "Смерть")
    val principles = listOf(Principle.LIGHT, Principle.LIFE, Principle.DARKNESS, Principle.DEATH)
    val descriptions = mapOf(
        SpellId.FLOW to "На 30 сек. повышает восстановление маны игрока на 1 в секунду. Повтор обновляет время.",
        SpellId.MIRROR to "Добавляет 5 щита игроку в пределах текущего максимума. Базовый предел 10. Щит защищает от проклятий.",
        SpellId.EXORCISM to "Изгоняет виртуального Рысьминога на 30 сек. Возврат: дистанция 100, полный щит и мана, прежнее HP.",
        SpellId.HEALING to "Мгновенно восстанавливает до 5 HP игрока в пределах максимума.",
        SpellId.AEGIS to "Повышает предел щита на 5, до 20. Текущий щит не увеличивается. Урон снижает повышенный предел до базовых 10.",
        SpellId.HERO to "Повышает предел HP на 5, до 30, без лечения. Урон HP уменьшает повышенный предел до базовых 20.",
        SpellId.EVIL_EYE to "Виртуальный урон: 5 щиту или 2 HP без щита. При остатке щита меньше 5 уничтожает его и наносит 1 HP.",
        SpellId.CURSE to "Без щита вдвое замедляет игровые атаки на 30 сек. При щите — только до 2 урона щиту.",
        SpellId.LEECH to "Без щита на 30 сек. вдвое замедляет восстановление маны монстра и передаёт эту прибавку игроку. При щите — только до 2 урона щиту. Повтор обновляет время.",
        SpellId.SCYTHE to "Виртуальный урон: 2 щиту или 5 HP без щита. При недостаточном щите уничтожает его и наносит 2 HP.",
        SpellId.CARRION_EATER to "На 60 сек. даёт +2 к суммарному урону атакующей игровой формулы: сначала оставшемуся щиту, остаток — HP. Повтор обновляет время.",
        SpellId.SACRIFICE to "10 урона HP без щита, либо 4 щиту. При щите меньше 4 уничтожает его; урон HP равен 10 − 3 × исходный щит. HP игрока не расходуется."
    )
}

/** Canonical elemental symbols are drawn from geometry, not baked QC reference text. */
private class ElementLegend(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val colors = intArrayOf(0xfff4f3ed.toInt(),0xff4598ed.toInt(),0xfff04438.toInt(),0xffb07a4d.toInt(),0xfff1d34e.toInt())
    private val names = listOf("Эфир","Вода","Огонь","Земля","Воздух")
    init { contentDescription = "Эфир: восьмиспицевое колесо; Вода: треугольник вниз; Огонь: вверх; Земля: вниз с чертой; Воздух: вверх с чертой." }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cell = width / 5f
        val r = min(cell * .24f, height * .21f)
        if (r <= 0f) return
        val y = height * .34f
        for (i in 0..4) {
            val x = cell * (i + .5f)
            paint.style = Paint.Style.FILL
            paint.color = 0xff4d3929.toInt()
            canvas.drawCircle(x,y,r*1.35f,paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = (r*.14f).coerceAtLeast(1f)
            paint.color = colors[i]
            if (i == 0) {
                canvas.drawCircle(x,y,r,paint)
                for (j in 0..7) {
                    val a=j*Math.PI/4
                    canvas.drawLine(x,y,x+r*cos(a).toFloat(),y+r*sin(a).toFloat(),paint)
                }
            } else {
                val d = if (i==1 || i==3) 1f else -1f
                val path = Path().apply {
                    moveTo(x,y+d*r); lineTo(x-r,y-d*r*.65f); lineTo(x+r,y-d*r*.65f); close()
                }
                canvas.drawPath(path,paint)
                if(i>=3) canvas.drawLine(x-r*.7f,y,x+r*.7f,y,paint)
            }
            paint.style = Paint.Style.FILL
            paint.color = 0xff382518.toInt()
            paint.textSize = min(cell*.23f, height*.18f)
            paint.textAlign = Paint.Align.CENTER
            canvas.drawText(names[i],x,height*.89f,paint)
        }
    }
}

class GrimoireView(context: Context, private val returnToMenu: () -> Unit) : FrameLayout(context) {
    private val nav = BookNavigation()
    private val pages = context.menuManifest().getJSONObject("grimoire").getJSONArray("pages")
    private val originalPages = listOf(
        "01_art_of_magic.png", "02_light.png", "03_life.png", "04_darkness.png", "05_death.png"
    )
    private val allOriginalPagesPresent: Boolean
        get() = context.assets.list("art09/grimoire/full").orEmpty().toSet().containsAll(originalPages)
    fun open() { nav.open(); renderPage() }
    private fun text(value: String, size: Float, bold: Boolean = false) = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(0xff36261a.toInt())
        typeface = Typeface.create("serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
        setPadding(context.dpArt(4), context.dpArt(3), context.dpArt(4), context.dpArt(3))
    }
    private fun button(label: String, enabled: Boolean = true, action: () -> Unit) = Button(context).apply {
        text = label
        isAllCaps = false
        textSize = 12f
        isEnabled = enabled
        setOnClickListener { if (isEnabled) action() }
    }
    private fun renderOriginalPage() {
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xff0d141d.toInt())
        }
        val picture = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            adjustViewBounds = false
            contentDescription = BookContent.titles[nav.page]
            context.assets.open("art09/grimoire/full/" + originalPages[nav.page]).use {
                setImageBitmap(requireNotNull(BitmapFactory.decodeStream(it)))
            }
            var startX = 0f
            var startY = 0f
            setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { startX = event.x; startY = event.y; true }
                    MotionEvent.ACTION_UP -> {
                        val dx = event.x - startX
                        val dy = event.y - startY
                        val threshold = context.dpArt(48)
                        view.performClick()
                        if (kotlin.math.abs(dx) >= threshold && kotlin.math.abs(dx) > kotlin.math.abs(dy)) {
                            if (dx < 0 && nav.next()) renderPage()
                            else if (dx > 0 && nav.previous()) renderPage()
                        }
                        true
                    }
                    else -> true
                }
            }
        }
        panel.addView(picture, LinearLayout.LayoutParams(-1, 0, 1f))
        val bar = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        bar.addView(button("‹ Назад", nav.hasPrevious) { if (nav.previous()) renderPage() },
            LinearLayout.LayoutParams(0, -2, 1f))
        bar.addView(TextView(context).apply {
            text = (nav.page + 1).toString() + " / 5"
            setTextColor(0xffefd39b.toInt())
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(0, -1, 1f))
        bar.addView(button("Далее ›", nav.hasNext) { if (nav.next()) renderPage() },
            LinearLayout.LayoutParams(0, -2, 1f))
        panel.addView(bar)
        panel.addView(button("В меню", true, returnToMenu), LinearLayout.LayoutParams(-1, -2))
        addView(panel, LayoutParams(-1, -1))
    }
    private fun renderPage() {
        removeAllViews()
        // Activate full-page presentation only when all five approved source files are installed.
        // Keep the existing review UI until the binary import is complete.
        if (allOriginalPagesPresent) { renderOriginalPage(); return }
        val index = nav.page
        val data = pages.getJSONObject(index)
        val size = data.getJSONArray("source_canvas_px")
        val w = size.getInt(0)
        val h = size.getInt(1)
        val art = ArtCanvas(context,w,h)
        // The frame has a transparent center; this color is a provisional parchment composition.
        val parchment = View(context).apply { setBackgroundColor(0xffe1c59a.toInt()) }
        art.place(parchment, data.getJSONArray("source_content_rect_px").rect())
        art.place(artImage(context,data.getString("frame")),Rect(0,0,w,h))
        val panel = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val title = text(BookContent.titles[index],23f,true).apply { gravity = Gravity.CENTER }
        panel.addView(title)
        val scroll = ScrollView(context).apply { isFillViewport = false }
        val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content,FrameLayout.LayoutParams(-1,-2))
        if (index == 0) {
            content.addView(text("Четыре принципа: Свет, Жизнь, Тьма и Смерть. Вымышленные формулы действуют только в игре.",16f))
            content.addView(ElementLegend(context), LinearLayout.LayoutParams(-1,context.dpArt(82)))
            content.addView(text("Начертание",18f,true))
            content.addView(text("Выберите один принцип. Соедините пять стихий по кругу (пятиугольник) или через одну (пентаграмма), затем вернитесь к первой вершине. Допустимо любое начало и оба направления.",16f))
            content.addView(text("Одна фигура — 7 маны. Пятиугольник, затем пентаграмма под тем же принципом — 12 маны.",16f))
            content.addView(text("Единый цикл каста — 5 секунд с выбора принципа. Результат определяется в конце цикла. Ошибка расходует половину фактической стоимости.",16f))
            content.addView(text("В книге описаны правила K-001. Реализация игровых эффектов проверяется отдельно.",14f))
        } else {
            val id=data.getString("id")
            val emblem=artImage(context,"grimoire/"+id+"/emblem.png").apply { scaleType=ImageView.ScaleType.FIT_CENTER }
            content.addView(emblem,LinearLayout.LayoutParams(-1,context.dpArt(66)))
            val spells=SpellCatalog.definitions.filter { it.principle == BookContent.principles[index-1] }
            val illustrations=data.getJSONArray("illustrations")
            spells.forEachIndexed { i, spell ->
                val row=LinearLayout(context).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.TOP; setPadding(0,context.dpArt(5),0,context.dpArt(5)) }
                val icon=artImage(context,illustrations.getString(i)).apply { scaleType=ImageView.ScaleType.FIT_CENTER }
                row.addView(icon,LinearLayout.LayoutParams(context.dpArt(70),context.dpArt(74)))
                val words=LinearLayout(context).apply { orientation=LinearLayout.VERTICAL }
                val shape=spell.figures.joinToString(" → ") { if(it==Figure.PENTAGON) "Пятиугольник" else "Пентаграмма" }
                words.addView(text(spell.displayName+" · "+spell.manaCost+" маны",17f,true))
                words.addView(text(shape,13f,true))
                words.addView(text(BookContent.descriptions.getValue(spell.id),14f))
                row.addView(words,LinearLayout.LayoutParams(0,-2,1f))
                content.addView(row)
            }
        }
        panel.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        val count=text((index+1).toString()+" / 5",14f,true).apply { gravity=Gravity.CENTER }
        panel.addView(count)
        val pagesBar=LinearLayout(context).apply { orientation=LinearLayout.HORIZONTAL }
        pagesBar.addView(button("‹ Назад",nav.hasPrevious){ if(nav.previous()) renderPage() },LinearLayout.LayoutParams(0,-2,1f))
        pagesBar.addView(button("Далее ›",nav.hasNext){ if(nav.next()) renderPage() },LinearLayout.LayoutParams(0,-2,1f))
        panel.addView(pagesBar)
        panel.addView(button("В меню",true,returnToMenu),LinearLayout.LayoutParams(-1,-2))
        art.place(panel,Rect(104,90,w-88,h-90))
        addView(art,LayoutParams(-1,-1))
    }
}

/** Decorative artwork only; it has no touch or device control. */
fun ornamentalHud(context: Context, selectedBounds: () -> RectF? = { null }): ImageView =
    object : ImageView(context) {
        private val halo = requireNotNull(BitmapFactory.decodeResource(resources, R.drawable.principle_active_halo))
        private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        override fun onDraw(canvas: Canvas) {
            selectedBounds()?.let { bounds ->
                // 07 QC: layer diameter 1.6x medallion width; shared center.
                val radius = bounds.width() * .8f
                val x = bounds.centerX()
                val y = bounds.centerY()
                canvas.drawBitmap(halo, null, RectF(x - radius, y - radius, x + radius, y + radius), haloPaint)
            }
            super.onDraw(canvas) // original medallions and frame remain above the glow
        }
    }.apply {
    val source=context.art("hud/ornamental_frame.png")
    // Verified alpha bounding box from the 09 candidate; no dynamic elements are baked in.
    val cropped=Bitmap.createBitmap(source,19,311,904,885)
    setImageBitmap(cropped)
    scaleType=ImageView.ScaleType.FIT_CENTER
    importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
    isClickable=false
    isFocusable=false
}
