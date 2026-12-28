package io.github.playverse.mission.client

import com.google.gson.JsonObject
import icyllis.modernui.R
import icyllis.modernui.text.TextUtils
import icyllis.modernui.view.View
import icyllis.modernui.view.ViewGroup.LayoutParams.MATCH_PARENT
import icyllis.modernui.view.ViewGroup.LayoutParams.WRAP_CONTENT
import icyllis.modernui.widget.LinearLayout
import icyllis.modernui.widget.ScrollView
import icyllis.modernui.widget.Switch
import icyllis.modernui.widget.TextView
import io.github.playverse.mission.network.EditorPayload
import io.github.playverse.mission.network.MissionSource
import io.github.playverse.window.api.Element
import io.github.playverse.window.api.Widget
import net.minecraft.resources.ResourceLocation

/** @property onSwitch called with a mission, or a folder and `null` */
internal class SourceList(
    val sources: List<MissionSource>, val selected: ResourceLocation?, val onClick: (MissionSource) -> Unit, val onSwitch: (MissionSource?, String, Boolean) -> Unit
)

/** The missions to choose from in the editor, as a tree of folders. */
internal class SourceListWidget(element: Element) : Widget(element.context.column()) {

    private val context = element.context
    private val list = view as LinearLayout
    private val closed = hashSetOf<String>()

    override fun setValue(value: Any) = show(value as SourceList)

    private fun show(value: SourceList) {
        list.removeAllViews()
        showFolder(value, "", 0)
    }

    private fun showFolder(value: SourceList, folder: String, depth: Int) {
        val prefix = if (folder.isEmpty()) "" else "$folder/"
        val children = value.sources.map { it.folder }.filter { it.startsWith(prefix) && it != folder }.map { prefix + it.removePrefix(prefix).substringBefore('/') }
        for (child in children.distinct().sorted()) {
            addFolder(value, child, depth)
            if (child !in closed) showFolder(value, child, depth + 1)
        }
        value.sources.filter { it.folder == folder }.forEach { addMission(value, it, depth) }
    }

    private fun addFolder(value: SourceList, folder: String, depth: Int) {
        val inside = value.sources.filter { it.folder == folder || it.folder.startsWith("$folder/") }
        val enabled = inside.count { it.isEnabled }
        val name = context.label(R.attr.textAppearanceTitleSmall, R.attr.colorPrimary, "${if (folder in closed) "▶" else "▼"}  ${folder.substringAfterLast('/')}")
        val count = context.label(R.attr.textAppearanceBodySmall, R.attr.colorOnSurfaceVariant, "$enabled/${inside.size}")
        addRow(depth, line(name), count, enabled == inside.size, { value.onSwitch(null, folder, it) }).setOnClickListener {
            if (!closed.remove(folder)) closed += folder
            show(value)
        }
    }

    private fun addMission(value: SourceList, source: MissionSource, depth: Int) {
        val isSelected = source.id == value.selected
        val name = MissionEditor.parse(source.json)?.get("name")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty().ifEmpty { source.id.path }
        val color = if (isSelected) R.attr.colorOnSecondaryContainer else if (source.isEnabled) R.attr.colorOnSurface else R.attr.colorOnSurfaceVariant
        val texts = context.column()
        texts.addView(line(context.label(R.attr.textAppearanceBodyLarge, color, name)))
        val state = if (source.error != null) MissionEditor.text("invalid") else source.id.toString()
        texts.addView(line(context.label(R.attr.textAppearanceBodySmall, if (source.error != null) R.attr.colorError else R.attr.colorOnSurfaceVariant, state)))
        val row = addRow(depth, texts, null, source.isEnabled) { value.onSwitch(source, source.folder, it) }
        if (isSelected) {
            row.fill(R.attr.colorSecondaryContainer, 4)
            row.pad(depth)
        }
        row.setOnClickListener { value.onClick(source) }
    }

    private fun addRow(depth: Int, content: View, count: View?, isEnabled: Boolean, onSwitch: (Boolean) -> Unit): LinearLayout {
        val row = context.row()
        row.pad(depth)
        row.addView(content, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        if (count != null) row.addView(count, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).also { it.marginStart = row.dp(8) })
        val switch = Switch(context)
        switch.isChecked = isEnabled
        switch.setOnCheckedChangeListener { _, checked -> onSwitch(checked) }
        row.addView(switch, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).also { it.marginStart = row.dp(8) })
        list.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        return row
    }

    private fun View.pad(depth: Int) = setPadding(dp(8 + depth * 14), dp(6), dp(8), dp(6))

    private fun line(view: TextView) = view.also {
        it.setSingleLine()
        it.ellipsize = TextUtils.TruncateAt.END
    }
}

/**
 * A mission being edited. Outlives the form, which is created again when the window is.
 *
 * @property id the ID of an existing mission, or `null` for a new one
 * @property folder the folder it is in, or the one to create it in
 * @property onEdit called on the UI thread
 */
internal class MissionDraft(val editor: EditorPayload, val id: ResourceLocation?, val json: JsonObject, val folder: String, val onEdit: (MissionDraft) -> Unit) {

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
