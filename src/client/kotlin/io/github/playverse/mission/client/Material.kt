package io.github.playverse.mission.client

import icyllis.modernui.R
import icyllis.modernui.ModernUI
import icyllis.modernui.core.Context
import icyllis.modernui.graphics.drawable.ShapeDrawable
import icyllis.modernui.graphics.text.FontFamily
import icyllis.modernui.resources.AssetManager
import icyllis.modernui.resources.ResourceId
import icyllis.modernui.resources.Resources
import icyllis.modernui.resources.TypedValue
import icyllis.modernui.text.Typeface
import icyllis.modernui.util.DisplayMetrics
import icyllis.modernui.view.ContextThemeWrapper
import icyllis.modernui.view.Gravity
import icyllis.modernui.view.View
import icyllis.modernui.view.MeasureSpec
import icyllis.modernui.view.ViewGroup
import icyllis.modernui.widget.LinearLayout
import icyllis.modernui.widget.TextView
import kotlin.math.max
import kotlin.math.min

internal fun View.dp(value: Int): Int = dp(value.toFloat())

/** Returns this context with every dp and sp at [percent] of its size. Scaling a view instead would break touches inside it. */
internal fun Context.resized(percent: Int): Context {
    if (percent == 100) return this
    val metrics = DisplayMetrics()
    metrics.setTo(resources.displayMetrics)
    metrics.density *= percent / 100f
    metrics.scaledDensity *= percent / 100f
    metrics.densityDpi = (metrics.density * DisplayMetrics.DENSITY_DEFAULT).toInt()
    val resized = Resources(AssetManager.getSystem(), metrics, resources.configuration).newTheme()
    resized.setTo(theme)
    return ContextThemeWrapper(this, resized)
}

internal fun Context.color(attribute: String): Int {
    val value = TypedValue()
    theme.resolveAttribute(R.ns, attribute, value, true)
    return value.data
}

internal fun View.fill(attribute: String, radius: Int) {
    background = ShapeDrawable().apply {
        setColor(context.color(attribute))
        setCornerRadius(dp(radius).toFloat())
    }
}

internal fun View.outline(radius: Int) {
    background = ShapeDrawable().apply {
        setStroke(dp(1), context.color(R.attr.colorOutline))
        setCornerRadius(dp(radius).toFloat())
    }
}

internal fun Context.label(style: ResourceId, color: String, text: CharSequence = "") = TextView(this).also {
    it.setTextAppearance(style)
    it.setTextColor(color(color))
    it.typeface = SANS_SERIF
    it.text = text
}

internal fun Context.pill(background: String, foreground: String, text: CharSequence) =
    label(R.attr.textAppearanceLabelLarge, foreground, text).also {
        it.fill(background, 16)
        it.setPadding(it.dp(12), it.dp(6), it.dp(12), it.dp(6))
    }

internal fun Context.column() = LinearLayout(this).also { it.orientation = LinearLayout.VERTICAL }

internal fun Context.row() = LinearLayout(this).also {
    it.orientation = LinearLayout.HORIZONTAL
    it.gravity = Gravity.CENTER_VERTICAL
}

// The default typeface may fall back to a serif font for Korean.
private val SANS_SERIF: Typeface by lazy {
    val families = ModernUI.getSelectedTypeface().families
    val korean = listOf("Pretendard", "Noto Sans KR", "Noto Sans CJK KR", "Malgun Gothic", "Apple SD Gothic Neo")
        .firstNotNullOfOrNull(FontFamily::getSystemFontWithAlias)
    Typeface.createTypeface(*(families.take(1) + listOfNotNull(korean) + families.drop(1)).toTypedArray())
}

internal fun View.useSansSerif() {
    if (this is TextView) typeface = SANS_SERIF
    if (this is ViewGroup) for (i in 0 until childCount) getChildAt(i).useSansSerif()
}

/** A column that never gets wider than [maxWidth]. */
internal class Panel(context: Context, private val maxWidth: Int) : LinearLayout(context) {

    init {
        orientation = VERTICAL
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = min(MeasureSpec.getSize(widthMeasureSpec), maxWidth)
        super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), heightMeasureSpec)
    }
}

/** Lays out children in rows, wrapping when a row is full. */
internal class FlowLayout(context: Context, private val gap: Int) : ViewGroup(context) {

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val childSpec = MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST)
        for (i in 0 until childCount) getChildAt(i).measure(childSpec, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        setMeasuredDimension(width, arrange(width) { _, _, _ -> })
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        arrange(right - left) { child, x, y -> child.layout(x, y, x + child.measuredWidth, y + child.measuredHeight) }
    }

    private inline fun arrange(width: Int, place: (View, Int, Int) -> Unit): Int {
        var x = 0
        var y = 0
        var rowHeight = 0
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (x > 0 && x + child.measuredWidth > width) {
                x = 0
                y += rowHeight + gap
                rowHeight = 0
            }
            place(child, x, y)
            x += child.measuredWidth + gap
            rowHeight = max(rowHeight, child.measuredHeight)
        }
        return y + rowHeight
    }
}
