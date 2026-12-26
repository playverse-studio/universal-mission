package io.github.playverse.mission.client

import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import icyllis.modernui.R
import icyllis.modernui.core.Context
import icyllis.modernui.fragment.Fragment
import icyllis.modernui.mc.MuiModApi
import icyllis.modernui.mc.ScreenCallback
import icyllis.modernui.text.TextUtils
import icyllis.modernui.util.DataSet
import icyllis.modernui.view.Gravity
import icyllis.modernui.view.KeyEvent
import icyllis.modernui.view.LayoutInflater
import icyllis.modernui.view.View
import icyllis.modernui.view.ViewGroup
import icyllis.modernui.view.ViewGroup.LayoutParams.MATCH_PARENT
import icyllis.modernui.view.ViewGroup.LayoutParams.WRAP_CONTENT
import icyllis.modernui.widget.FrameLayout
import icyllis.modernui.widget.LinearLayout
import icyllis.modernui.widget.ScrollView
import io.github.playverse.mission.network.EditResultPayload
import io.github.playverse.mission.network.EditorPayload
import io.github.playverse.mission.network.MissionSource
import io.github.playverse.mission.network.SuggestionsPayload
import net.minecraft.client.resources.language.I18n
import net.minecraft.resources.ResourceLocation

internal class MissionEditorFragment(private var editor: EditorPayload, private val onClosed: (MissionEditorFragment) -> Unit) : Fragment(), ScreenCallback {

    private var ui: Ui? = null

    @Volatile
    private var isDirty = false

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: DataSet?): View = Ui(requireContext()).also { ui = it }.root

    override fun onDestroyView() {
        super.onDestroyView()
        ui = null
        onClosed(this)
    }

    override fun isPauseScreen() = false

    // The inventory key must stay typeable.
    override fun isBackKey(keyCode: Int, event: KeyEvent) = keyCode == KeyEvent.KEY_ESCAPE

    override fun shouldClose(): Boolean {
        if (isDirty) MuiModApi.postToUiThread { ui?.askToDiscard { MissionEditor.close() } }
        return !isDirty
    }

    fun update(editor: EditorPayload) {
        this.editor = editor
        ui?.showList()
    }

    fun showResult(result: EditResultPayload) {
        ui?.showResult(result)
    }

    fun showSuggestions(payload: SuggestionsPayload) {
        ui?.form?.showSuggestions(payload.type, payload.query, payload.values)
    }

    private inner class Ui(private val context: Context) {

        val root = FrameLayout(context)
        var form: MissionForm? = null
            private set

        private val list = context.column()
        private val page = ScrollView(context)
        private val message = context.label(R.attr.textAppearanceBodyMedium, R.attr.colorOnSurfaceVariant)
        private val action = context.button(R.style.Widget_Material3_Button_TextButton, "") {}
        private val delete = context.button(R.style.Widget_Material3_Button_OutlinedButton, "") { askToDelete() }
        private val save = context.button(R.style.Widget_Material3_Button, text("save")) { save() }
        private var selected: ResourceLocation? = null

        init {
            val panel = Panel(context, root.dp(960))
            panel.fill(R.attr.colorSurface, 28)
            panel.setPadding(0, root.dp(20), 0, root.dp(16))
            val title = context.label(R.attr.textAppearanceHeadlineSmall, R.attr.colorOnSurface, text("title"))
            title.setPadding(root.dp(24), 0, root.dp(24), root.dp(12))
            panel.addView(title)

            val body = context.row()
            body.gravity = Gravity.TOP
            body.addView(sidebar(), LinearLayout.LayoutParams(root.dp(248), MATCH_PARENT))
            body.addView(page, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
            panel.addView(body, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

            val footer = context.row()
            footer.setPadding(root.dp(24), root.dp(12), root.dp(24), 0)
            message.maxLines = 2
            message.ellipsize = TextUtils.TruncateAt.END
            footer.addView(message, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            footer.addView(action)
            for (button in listOf(delete, save)) {
                val params = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
                params.marginStart = root.dp(8)
                footer.addView(button, params)
            }
            panel.addView(footer, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

            val params = FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT, Gravity.CENTER)
            params.setMargins(root.dp(16), root.dp(16), root.dp(16), root.dp(16))
            root.addView(panel, params)

            val first = editor.sources.firstOrNull()
            if (first == null) showForm(null, MissionForm.newMission()) else show(first)
        }

        private fun sidebar(): View {
            val sidebar = context.column()
            sidebar.setPadding(root.dp(16), 0, 0, 0)
            sidebar.addView(
                context.button(R.style.Widget_Material3_Button_TonalButton, text("new")) { unlessDirty { showForm(null, MissionForm.newMission()) } },
                LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
            )
            val scroll = ScrollView(context)
            scroll.addView(list, MATCH_PARENT, WRAP_CONTENT)
            val params = LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f)
            params.topMargin = root.dp(8)
            sidebar.addView(scroll, params)
            return sidebar
        }

        fun showList() {
            list.removeAllViews()
            for (source in editor.sources) {
                val isSelected = source.id == selected
                val row = context.column()
                if (isSelected) row.fill(R.attr.colorSecondaryContainer, 12)
                row.setPadding(row.dp(12), row.dp(8), row.dp(12), row.dp(8))
                val name = parse(source.json)?.get("name")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty().ifEmpty { source.id.path }
                row.addView(line(context.label(R.attr.textAppearanceBodyLarge, if (isSelected) R.attr.colorOnSecondaryContainer else R.attr.colorOnSurface, name)))
                val state = if (source.error != null) text("invalid") else source.id.toString()
                row.addView(line(context.label(R.attr.textAppearanceBodySmall, if (source.error != null) R.attr.colorError else R.attr.colorOnSurfaceVariant, state)))
                row.setOnClickListener { if (source.id != selected) unlessDirty { show(source) } }
                list.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            }
        }

        private fun line(view: icyllis.modernui.widget.TextView) = view.also {
            it.setSingleLine()
            it.ellipsize = TextUtils.TruncateAt.END
        }

        private fun show(source: MissionSource) {
            showForm(source, parse(source.json) ?: MissionForm.newMission())
            source.error?.let { showMessage(I18n.get("universal_mission.editor.error.load", it), true) }
        }

        private fun showForm(source: MissionSource?, json: JsonObject) {
            selected = source?.id
            val form = MissionForm(context, editor, source?.id, json) {
                isDirty = true
                showMessage("")
            }
            this.form = form
            isDirty = false
            page.removeAllViews()
            page.addView(form.view, MATCH_PARENT, WRAP_CONTENT)
            page.scrollTo(0, 0)
            delete.visibility = if (source?.isCustom == true) View.VISIBLE else View.GONE
            delete.text = text(if (source?.isInPack == true) "revert" else "delete")
            showMessage(if (source != null && !source.isCustom) text("from_pack") else "")
            showList()
        }

        private fun save() {
            val form = form ?: return
            try {
                val (id, json) = form.result()
                if (!MissionEditor.save(id, json.toString())) throw MissionForm.InvalidInput(text("error.too_long"))
                save.isEnabled = false
            } catch (e: MissionForm.InvalidInput) {
                showMessage(e.message.orEmpty(), true)
            }
        }

        fun showResult(result: EditResultPayload) {
            save.isEnabled = true
            if (result.error.isNotEmpty()) {
                showMessage(I18n.get("universal_mission.editor.error.save", result.error), true)
                return
            }
            val source = editor.sources.find { it.id == result.id } ?: editor.sources.firstOrNull()
            if (source == null) showForm(null, MissionForm.newMission()) else show(source)
            showMessage(text(if (result.isDeleted) "deleted" else "saved"))
        }

        private fun askToDelete() {
            val id = selected ?: return
            showMessage(text("confirm_delete"), true, delete.text.toString()) { MissionEditor.delete(id) }
        }

        fun askToDiscard(then: () -> Unit) = showMessage(text("unsaved"), true, text("discard")) {
            isDirty = false
            then()
        }

        private fun unlessDirty(then: () -> Unit) = if (isDirty) askToDiscard(then) else then()

        private fun showMessage(text: String, isWarning: Boolean = false, actionText: String? = null, onAction: () -> Unit = {}) {
            message.setTextColor(context.color(if (isWarning) R.attr.colorError else R.attr.colorOnSurfaceVariant))
            message.text = text
            action.visibility = if (actionText == null) View.GONE else View.VISIBLE
            action.text = actionText.orEmpty()
            action.setOnClickListener { onAction() }
        }
    }

    private companion object {
        fun text(key: String): String = I18n.get("universal_mission.editor.$key")

        fun parse(json: String): JsonObject? = try {
            JsonParser.parseString(json).takeIf { it.isJsonObject }?.asJsonObject
        } catch (_: JsonParseException) {
            null
        }
    }
}
