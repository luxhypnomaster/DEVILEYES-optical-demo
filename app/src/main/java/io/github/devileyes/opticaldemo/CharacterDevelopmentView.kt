package io.github.devileyes.opticaldemo

import android.app.AlertDialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.TextView
import io.github.devileyes.opticaldemo.game.CharacterProfile
import io.github.devileyes.opticaldemo.game.DevelopmentDirection
import io.github.devileyes.opticaldemo.game.Pool
import io.github.devileyes.opticaldemo.game.Resources
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.io.SequenceInputStream
import java.util.Enumeration
import java.util.zip.ZipInputStream
import kotlin.math.min
import kotlin.math.roundToInt

/** Preserve the functional page as an accessibility/error fallback. */
class CharacterDevelopmentView(
    context: Context,
    profile: () -> CharacterProfile,
    currentResources: () -> Resources,
    canSpend: () -> Boolean,
    storageMessage: () -> String?,
    onSpend: (DevelopmentDirection) -> Boolean,
    onMenu: () -> Unit,
    onGame: () -> Unit,
    star: Bitmap
) : FrameLayout(context) {
    private val fallback = CharacterDevelopmentFallbackView(
        context, profile, currentResources, canSpend, storageMessage, onSpend, onMenu, onGame, star)
    private val skin: CharacterArtworkPage? = runCatching {
        CharacterArtworkPage(context, profile, currentResources, canSpend, storageMessage,
            onSpend, onMenu, onGame, CharacterArtwork.load(context))
    }.onFailure { Log.e("CharacterArtwork", "Use functional fallback", it) }.getOrNull()

    init {
        addView(fallback, LayoutParams(-1, -1))
        skin?.let { addView(it, LayoutParams(-1, -1)); it.visibility = GONE }
        setBackgroundColor(0xff171619.toInt())
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val scale = min(MeasureSpec.getSize(widthMeasureSpec) / 936f,
            MeasureSpec.getSize(heightMeasureSpec) / 1664f)
        // Adjacent row centers are 128 source pixels apart. Never overlap
        // independently clickable targets to force the compact artwork to fit.
        val compact = skin != null && scale * 128f >= 48f * resources.displayMetrics.density &&
            resources.configuration.fontScale <= 1.15f
        val wasCompact = skin?.visibility == VISIBLE
        if (compact != wasCompact) {
            if (compact) skin?.refresh() else fallback.refresh()
        }
        skin?.visibility = if (compact) VISIBLE else GONE
        fallback.visibility = if (compact) GONE else VISIBLE
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}

private data class CharacterArtwork(val images: Map<String, Bitmap>, val layout: JSONObject) {
    companion object {
        private val expected = setOf("back_to_menu", "background", "plus_active", "plus_disabled",
            "return_to_game", "row", "status_panel", "top_emblem", "xp_fill", "xp_frame")
            .map { "assets/" + it + ".png" }.toSet() +
            listOf("air","blood","darkness","death","earth","ether","fire","health","life",
                "light","prana","prana_regen","shield","water").map { "assets/icons/" + it + ".png" }

        fun load(context: Context): CharacterArtwork {
            val images = linkedMapOf<String, Bitmap>()
            var contract: JSONObject? = null
            try {
                val parts = object : Enumeration<InputStream> {
                    private var next = 0
                    override fun hasMoreElements() = next < 3
                    override fun nextElement(): InputStream {
                        if (!hasMoreElements()) throw NoSuchElementException()
                        return context.assets.open("art09/character/v02/part" + next++ + ".bin")
                    }
                }
                ZipInputStream(SequenceInputStream(parts)).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        when {
                            entry.name in expected -> {
                                require(entry.name !in images)
                                val bytes = zip.readBytes()
                                val bitmap = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
                                require(bitmap.hasAlpha() && bitmap.width > 0 && bitmap.height > 0)
                                images[entry.name] = bitmap
                            }
                            entry.name == "layout/layout_contract.json" ->
                                contract = JSONObject(zip.readBytes().toString(Charsets.UTF_8))
                        }
                        zip.closeEntry()
                    }
                }
                require(images.keys == expected)
                // Recolor only two development-page icons, retaining alpha,
                // original silhouette, shading, and all archived artwork bytes.
                for (id in listOf("prana", "ether")) {
                    val key = "assets/icons/$id.png"
                    val original = images.getValue(key)
                    val pixels = IntArray(original.width * original.height)
                    original.getPixels(pixels, 0, original.width, 0, 0, original.width, original.height)
                    for (i in pixels.indices) {
                        pixels[i] = DevelopmentIconPalette.recolor(id, pixels[i],
                            i % original.width, i / original.width, original.width, original.height)
                    }
                    images[key] = Bitmap.createBitmap(pixels, original.width, original.height, Bitmap.Config.ARGB_8888)
                    original.recycle()
                }
                val result = requireNotNull(contract)
                val canvas = result.getJSONArray("canvas_px")
                require(canvas.getInt(0) == 936 && canvas.getInt(1) == 1664)
                val background = images.getValue("assets/background.png")
                require(background.width == 936 && background.height == 1664)
                return CharacterArtwork(images, result)
            } catch (e: Exception) {
                images.values.forEach { it.recycle() }
                throw e
            }
        }
    }
}

/** Source-coordinate artwork and native accessible dynamic text/buttons.
 * Only reads the local profile; spending and navigation use existing callbacks.
 */
private class CharacterArtworkPage(
    context: Context,
    private val profile: () -> CharacterProfile,
    private val currentResources: () -> Resources,
    private val canSpend: () -> Boolean,
    private val storageMessage: () -> String?,
    private val onSpend: (DevelopmentDirection) -> Boolean,
    onMenu: () -> Unit,
    onGame: () -> Unit,
    private val art: CharacterArtwork
) : FrameLayout(context) {
    private data class Placed(val view: View, val box: RectF, val size: Float, val target: Boolean)
    private data class Row(val direction: DevelopmentDirection, val spec: JSONObject,
        val value: TextView?, val rank: TextView, val plus: Button, val detail: TextView)

    private val placed = mutableListOf<Placed>()
    private val rows = mutableListOf<Row>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val gold = 0xffefd39b.toInt()
    private val muted = 0xffafa399.toInt()
    private val statics = art.layout.getJSONObject("static")
    private val texts = art.layout.getJSONObject("texts")
    private val groups = art.layout.getJSONArray("groups")
    private val level: TextView
    private val points: TextView
    private val xp: TextView
    private val notice: TextView
    private var fraction = 0f
    private var scale = 1f
    private var offsetX = 0f
    private var offsetY = 0f

    init {
        setWillNotDraw(false)
        addText("Развитие персонажа", box(texts.getJSONObject("title").getJSONArray("box")), 44f, true)
        level = addText("", box(texts.getJSONObject("level").getJSONArray("box")), 32f, true)
        points = addText("", box(texts.getJSONObject("points").getJSONArray("box")), 30f, true)
        xp = addText("", box(texts.getJSONObject("xp").getJSONArray("box")), 28f)
        notice = addText("", RectF(64f, 1400f, 872f, 1470f), 25f, color = 0xffffb69b.toInt(), lines = 2)
        for (i in 0 until groups.length()) {
            val group = groups.getJSONObject(i)
            addText(group.getString("label"), box(group.getJSONArray("header_box")), 36f, true)
        }
        val directions = DevelopmentDirection.values().toList()
        val specs = art.layout.getJSONArray("rows")
        val ids = listOf("health","shield","prana","prana_regen","light","darkness","life","death",
            "fire","water","earth","air","ether","blood")
        require(specs.length() == directions.size)
        for (i in directions.indices) {
            val d = directions[i]
            val spec = specs.getJSONObject(i)
            require(spec.getString("id") == ids[i])
            require(spec.getBoolean("upgrade_enabled_in_current_apk") == d.enabled)
            val label = addText(spec.getString("label"), box(spec.getJSONArray("label_box")),
                29f, color = if (d.enabled) gold else muted, alignment = Gravity.START)
            val rank = addText("", box(spec.getJSONArray("rank_box")), 22f, color = muted)
            val value = if (d.enabled) {
                val original = box(spec.getJSONArray("value_box"))
                original.right = min(original.right, box(spec.getJSONArray("rank_box")).left - 4f)
                addText("", original, 32f, true, alignment = Gravity.START)
            } else null
            val hit = box(spec.getJSONArray("plus_hit_box"))
            // Put the approved short increment in the strip above the
            // existing plus image, within its reserved hit area. No new
            // touch target, no changes to source images or row positions.
            d.incrementLabel?.let { increment ->
                // The immutable v0.2 artwork contract retains the historical
                // regeneration label; runtime profile rules own dynamic values.
                val sourceIncrement = spec.getString("value_increment")
                require(sourceIncrement == increment ||
                    (d == DevelopmentDirection.REGEN && sourceIncrement == "+0,5/с"))
                val icon = box(spec.getJSONArray("plus_box"))
                addText(increment, RectF(hit.left + 5f, hit.top + 1f,
                    hit.right - 5f, icon.top), 23f, true).apply {
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }
            }
            val plus = addButton(hit, "Повысить: " + d.label)
            plus.setOnClickListener {
                if (d.enabled && canSpend() && profile().points > 0L && onSpend(d)) refresh()
            }
            // Compact reference keeps the row values and rank in their approved
            // boxes. Full current/effective values and next increment remain readable
            // through the label, and are also exposed to accessibility services.
            label.isClickable = d.enabled
            label.isFocusable = d.enabled
            if (d.enabled) label.setOnClickListener {
                AlertDialog.Builder(context).setTitle(d.label)
                    .setMessage(details(d, profile(), currentResources()))
                    .setPositiveButton("Закрыть", null).show()
            }
            rows.add(Row(d, spec, value, rank, plus, label))
        }
        addButton(box(statics.getJSONObject("back").getJSONArray("hit_box")), "В главное меню")
            .setOnClickListener { onMenu() }
        addButton(box(statics.getJSONObject("return").getJSONArray("hit_box")), "Вернуться в игру")
            .setOnClickListener { onGame() }
        refresh()
    }

    private fun box(a: JSONArray): RectF {
        val x = a.getDouble(0).toFloat(); val y = a.getDouble(1).toFloat()
        return RectF(x, y, x + a.getDouble(2).toFloat(), y + a.getDouble(3).toFloat())
    }

    private fun addText(text: String, rect: RectF, font: Float, bold: Boolean = false,
                        color: Int = gold, lines: Int = 1, alignment: Int = Gravity.CENTER_HORIZONTAL): TextView =
        TextView(context).apply {
            this.text = text
            setTextColor(color)
            gravity = Gravity.CENTER_VERTICAL or alignment
            typeface = Typeface.create("serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
            includeFontPadding = false
            maxLines = lines
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, 0, 0, 0)
            this@CharacterArtworkPage.addView(this, LayoutParams(0, 0))
            placed.add(Placed(this, rect, font, false))
        }

    private fun addButton(rect: RectF, description: String): Button = Button(context).apply {
        text = ""
        contentDescription = description
        minWidth = 0
        minHeight = 0
        minimumWidth = 0
        minimumHeight = 0
        setPadding(0, 0, 0, 0)
        val attr = TypedValue()
        if (context.theme.resolveAttribute(android.R.attr.selectableItemBackground, attr, true))
            setBackgroundResource(attr.resourceId)
        else setBackgroundColor(Color.TRANSPARENT)
        this@CharacterArtworkPage.addView(this, LayoutParams(0, 0))
        placed.add(Placed(this, rect, 0f, true))
    }

    private fun half(value: Int) = (value / 2).toString() + if (value % 2 == 0) "" else ",5"

    private fun details(d: DevelopmentDirection, p: CharacterProfile, r: Resources): String {
        fun pool(pool: Pool, base: Int, halfUnits: Boolean): String {
            fun number(n: Int) = if (halfUnits) half(n) else n.toString()
            return "Постоянный максимум: " + number(base) +
                "\nВременная прибавка: +" + number((pool.maximum - base).coerceAtLeast(0)) +
                "\nТекущий ресурс: " + number(pool.current) + "/" + number(pool.maximum)
        }
        val value = when(d) {
            DevelopmentDirection.HEALTH -> pool(r.health, p.healthBase, false)
            DevelopmentDirection.SHIELD -> pool(r.shield, p.shieldBase, false)
            DevelopmentDirection.MANA -> pool(r.manaHalf, p.manaBaseHalf, true)
            DevelopmentDirection.REGEN -> "Естественное восстановление: " + p.regenLabel + "/с"
            else -> "Будущее развитие. Расход очков недоступен."
        }
        val next = if (!d.enabled) "" else
            "\nСледующий ранг: " + d.incrementLabel + "\nЦена: 1 очко"
        return "Ранг " + p.rank(d) + "\n" + value + next
    }

    fun refresh() {
        val p = profile()
        val r = currentResources()
        val threshold = CharacterProfile.threshold(p.level)
        level.text = "Уровень " + p.level
        points.text = "Очки развития " + p.points
        xp.text = "Опыт " + p.xp + " / " + threshold
        fraction = (p.xp.toDouble() / threshold.toDouble()).toFloat().coerceIn(0f, 1f)
        notice.text = storageMessage().orEmpty()
        for (row in rows) {
            val d = row.direction
            row.rank.text = "Р. " + p.rank(d)
            row.value?.text = when(d) {
                DevelopmentDirection.HEALTH -> p.healthBase.toString()
                DevelopmentDirection.SHIELD -> p.shieldBase.toString()
                DevelopmentDirection.MANA -> half(p.manaBaseHalf)
                DevelopmentDirection.REGEN -> p.regenLabel + "/с"
                else -> ""
            }
            row.detail.contentDescription = d.label + ". " + details(d, p, r)
            row.plus.isEnabled = d.enabled && p.points > 0L && canSpend()
            row.plus.contentDescription = if (d.enabled)
                "Повысить: " + d.label + ", " + d.incrementLabel + ", 1 очко" else d.label + ": недоступно"
        }
        requestLayout()
        invalidate()
    }

    private fun placement(p: Placed): RectF {
        val b = RectF(offsetX + p.box.left * scale, offsetY + p.box.top * scale,
            offsetX + p.box.right * scale, offsetY + p.box.bottom * scale)
        if (p.target) {
            val minimum = 48f * resources.displayMetrics.density
            val extraX = ((minimum - b.width()) / 2f).coerceAtLeast(0f)
            val extraY = ((minimum - b.height()) / 2f).coerceAtLeast(0f)
            b.inset(-extraX, -extraY)
        }
        return b
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        scale = min(w / 936f, h / 1664f).coerceAtLeast(.001f)
        offsetX = (w - 936f * scale) / 2f
        offsetY = (h - 1664f * scale) / 2f
        setMeasuredDimension(w, h)
        for (p in placed) {
            val b = placement(p)
            if (p.size > 0f && p.view is TextView) {
                val maxPx = p.size * scale
                p.view.setTextSize(TypedValue.COMPLEX_UNIT_PX, maxPx)
                if (p.view.maxLines == 1) {
                    val measured = p.view.paint.measureText(p.view.text.toString())
                    if (measured > b.width() && measured > 0f)
                        p.view.setTextSize(TypedValue.COMPLEX_UNIT_PX,
                            (maxPx * b.width() / measured).coerceAtLeast(maxPx * .72f))
                }
            }
            p.view.measure(MeasureSpec.makeMeasureSpec(b.width().roundToInt().coerceAtLeast(1), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(b.height().roundToInt().coerceAtLeast(1), MeasureSpec.EXACTLY))
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        for (p in placed) {
            val b = placement(p)
            val x = b.left.roundToInt(); val y = b.top.roundToInt()
            p.view.layout(x, y, x + p.view.measuredWidth, y + p.view.measuredHeight)
        }
    }

    private fun image(canvas: Canvas, name: String, rect: RectF) =
        canvas.drawBitmap(art.images.getValue(name), null, rect, paint)

    private fun staticImage(canvas: Canvas, id: String) {
        val item = statics.getJSONObject(id)
        image(canvas, item.getString("file"), box(item.getJSONArray("box")))
    }

    private fun drawXpFrame(canvas: Canvas) {
        val item = statics.getJSONObject("xp_frame")
        val target = box(item.getJSONArray("box"))
        val bitmap = art.images.getValue(item.getString("file"))
        // Three horizontal pieces retain the source endcaps (the vertical
        // scale is identical for all pieces); only the middle is stretched.
        val cap = min(26, bitmap.width / 3)
        val dst = cap * target.height() / bitmap.height
        canvas.drawBitmap(bitmap, Rect(0, 0, cap, bitmap.height),
            RectF(target.left, target.top, target.left + dst, target.bottom), paint)
        canvas.drawBitmap(bitmap, Rect(cap, 0, bitmap.width - cap, bitmap.height),
            RectF(target.left + dst, target.top, target.right - dst, target.bottom), paint)
        canvas.drawBitmap(bitmap, Rect(bitmap.width - cap, 0, bitmap.width, bitmap.height),
            RectF(target.right - dst, target.top, target.right, target.bottom), paint)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.save()
        canvas.translate(offsetX, offsetY)
        canvas.scale(scale, scale)
        canvas.clipRect(0f, 0f, 936f, 1664f)
        image(canvas, art.layout.getString("background"), RectF(0f, 0f, 936f, 1664f))
        staticImage(canvas, "top_emblem")
        staticImage(canvas, "back")
        staticImage(canvas, "return")
        val panels = statics.getJSONArray("status_panels")
        for (i in 0 until panels.length()) image(canvas, "assets/status_panel.png", box(panels.getJSONArray(i)))
        drawXpFrame(canvas)
        if (fraction > 0f) {
            val fill = statics.getJSONObject("xp_fill")
            val b = box(fill.getJSONArray("box"))
            canvas.save()
            canvas.clipRect(b.left, b.top, b.left + b.width() * fraction, b.bottom)
            image(canvas, fill.getString("file"), b)
            canvas.restore()
        }
        for (row in rows) {
            val spec = row.spec
            image(canvas, spec.getString("skin"), box(spec.getJSONArray("box")))
            image(canvas, spec.getString("icon"), box(spec.getJSONArray("icon_box")))
            image(canvas, if (row.plus.isEnabled) "assets/plus_active.png" else "assets/plus_disabled.png",
                box(spec.getJSONArray("plus_box")))
        }
        canvas.restore()
    }
}
