package io.github.playverse.mission.client

import com.google.gson.JsonObject
import icyllis.modernui.R
import icyllis.modernui.text.TextUtils
import icyllis.modernui.view.ViewGroup.LayoutParams.MATCH_PARENT
import icyllis.modernui.view.ViewGroup.LayoutParams.WRAP_CONTENT
import icyllis.modernui.widget.LinearLayout
import icyllis.modernui.widget.ScrollView
import icyllis.modernui.widget.TextView
import io.github.playverse.mission.network.EditorPayload
import io.github.playverse.mission.network.MissionSource
import io.github.playverse.window.api.Element
import io.github.playverse.window.api.Widget
import net.minecraft.resources.ResourceLocation

internal class SourceList(val sources: List<MissionSource>, val selected: ResourceLocation?, val onClick: (MissionSource) -> Unit)

/** The missions to choose from in the editor. */
internal class SourceListWidget(element: Element) : Widget(element.context.column()) {

    private val context = element.context
    private val list = view as LinearLayout

    override fun setValue(value: Any) {
        value as SourceList
        list.removeAllViews()
        for (source in value.sources) {
            val isSelected = source.id == value.selected
            val row = context.column()
            if (isSelected) row.fill(R.attr.colorSecondaryContainer, 12)
            row.setPadding(row.dp(12), row.dp(8), row.dp(12), row.dp(8))
            val name = MissionEditor.parse(source.json)?.get("name")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty().ifEmpty { source.id.path }
            row.addView(line(context.label(R.attr.textAppearanceBodyLarge, if (isSelected) R.attr.colorOnSecondaryContainer else R.attr.colorOnSurface, name)))
            val state = if (source.error != null) MissionEditor.text("invalid") else source.id.toString()
            row.addView(line(context.label(R.attr.textAppearanceBodySmall, if (source.error != null) R.attr.colorError else R.attr.colorOnSurfaceVariant, state)))
            row.setOnClickListener { value.onClick(source) }
            list.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
    }

    private fun line(view: TextView) = view.also {
        it.setSingleLine()
        it.ellipsize = TextUtils.TruncateAt.END
    }
}

/**
 * A mission being edited. Outlives the form, which is created again when the window is.
 *
 * @property id the ID of an existing mission, or `null` for a new one
 * @property onEdit called on the UI thread
 */
internal class MissionDraft(val editor: EditorPayload, val id: ResourceLocation?, val json: JsonObject, val onEdit: (MissionDraft) -> Unit) {

    var idText = id?.toString() ?: generateSequence(1) { it + 1 }.map { "custom:mission_$it" }.first { id -> editor.sources.none { it.id.toString() == id } }

    /** Only touched on the UI thread. */
    var form: MissionForm? = null
}

/** Edits a [MissionDraft]. */
internal class MissionFormWidget(private val element: Element) : Widget(ScrollView(element.context)) {

    override fun setValue(value: Any) {
        value as MissionDraft
        val form = MissionForm(element.context, value)
        value.form = form
        val scroll = view as ScrollView
        scroll.removeAllViews()
        scroll.addView(form.view, MATCH_PARENT, WRAP_CONTENT)
        scroll.scrollTo(0, 0)
    }
}
