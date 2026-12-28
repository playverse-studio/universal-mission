package io.github.playverse.mission.client

import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import icyllis.modernui.mc.MuiModApi
import io.github.playverse.mission.network.DeleteMissionPayload
import io.github.playverse.mission.network.EditResultPayload
import io.github.playverse.mission.network.EditorPayload
import io.github.playverse.mission.network.MAX_EDIT_BYTES
import io.github.playverse.mission.network.MissionSource
import io.github.playverse.mission.network.OpenEditorPayload
import io.github.playverse.mission.network.SaveMissionPayload
import io.github.playverse.mission.network.SuggestPayload
import io.github.playverse.mission.network.SuggestionsPayload
import io.github.playverse.mission.network.SwitchPayload
import io.github.playverse.window.api.Dialogs
import io.github.playverse.window.api.WidgetTypes
import io.github.playverse.window.api.Window
import io.github.playverse.window.api.Windows
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking
import net.minecraft.client.Minecraft
import net.minecraft.client.resources.language.I18n
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.ResourceLocation

/** Runs on the client thread, apart from [suggest]. Only touch this class when Universal Window is installed. */
internal object MissionEditor {

    private val WINDOW = ResourceLocation.fromNamespaceAndPath("universal_mission", "editor")
    private var window: Window? = null
    private var editor = EditorPayload(true, false, emptyList(), emptyList(), emptyList())
    private var draft: MissionDraft? = null
    private var isDirty = false

    fun register() {
        WidgetTypes.register("universal_mission:sources", ::SourceListWidget)
        WidgetTypes.register("universal_mission:form", ::MissionFormWidget)
        Windows.register(WINDOW, ::setUp)
        ClientPlayNetworking.registerGlobalReceiver(EditorPayload.TYPE) { payload, _ ->
            editor = payload
            if (payload.open) Windows.open(WINDOW)
            if (payload.open && draft == null) show(payload.sources.firstOrNull()) else showSources()
        }
        ClientPlayNetworking.registerGlobalReceiver(EditResultPayload.TYPE) { payload, _ -> if (window != null) showResult(payload) }
        ClientPlayNetworking.registerGlobalReceiver(SuggestionsPayload.TYPE) { payload, _ ->
            val draft = draft ?: return@registerGlobalReceiver
            MuiModApi.postToUiThread { draft.form?.showSuggestions(payload.type, payload.query, payload.values) }
        }
    }

    fun request() = send(OpenEditorPayload)

    fun suggest(type: String, query: String) = Minecraft.getInstance().execute { send(SuggestPayload(type, query)) }

    private fun setUp(window: Window) {
        this.window = window
        window.onClick("new") { unlessDirty { show(null) } }
        window.onClick("save", ::save)
        window.onClick("delete", ::askToDelete)
        window.onClosing {
            if (isDirty) unlessDirty(window::close)
            !isDirty
        }
        window.onClose {
            this.window = null
            draft = null
            isDirty = false
        }
    }

    private fun send(payload: CustomPacketPayload) {
        if (ClientPlayNetworking.canSend(payload.type())) ClientPlayNetworking.send(payload)
    }

    private fun showSources() {
        window?.set("sources", SourceList(editor.sources, draft?.id, { source ->
            Minecraft.getInstance().execute { if (source.id != draft?.id) unlessDirty { show(source) } }
        }, { source, folder, isEnabled ->
            Minecraft.getInstance().execute { send(SwitchPayload(source?.id, folder, isEnabled)) }
        }))
    }

    /** Shows the form for [source], or for a new mission. */
    private fun show(source: MissionSource?) {
        val window = window ?: return
        val folder = source?.folder ?: editor.sources.find { it.id == this.draft?.id }?.folder.orEmpty()
        val draft = MissionDraft(editor, source?.id, source?.let { parse(it.json) } ?: MissionForm.newMission(folder), folder, ::onEdit)
        this.draft = draft
        isDirty = false
        window["form"] = draft
        window.setVisible("delete", source?.isCustom == true)
        window.setText("delete", text(if (source?.isInPack == true) "revert" else "delete"))
        if (source?.error != null) showMessage(I18n.get("universal_mission.editor.error.load", source.error), true)
        else showMessage(if (source != null && !source.isCustom) text("from_pack") else "")
        showSources()
    }

    private fun onEdit(edited: MissionDraft) = Minecraft.getInstance().execute {
        if (edited !== draft) return@execute
        isDirty = true
        showMessage("")
    }

    private fun save() {
        val draft = draft ?: return
        MuiModApi.postToUiThread {
            val form = draft.form ?: return@postToUiThread
            val result = runCatching { form.result().let { (id, json) -> SaveMissionPayload(id, json.toString()) } }
            Minecraft.getInstance().execute {
                val payload = result.getOrElse {
                    if (it !is MissionForm.InvalidInput) throw it
                    return@execute showMessage(it.message.orEmpty(), true)
                }
                if (payload.json.toByteArray().size > MAX_EDIT_BYTES) return@execute showMessage(text("error.too_long"), true)
                window?.setEnabled("save", false)
                send(payload)
            }
        }
    }

    private fun showResult(result: EditResultPayload) {
        window?.setEnabled("save", true)
        if (result.error.isNotEmpty()) return showMessage(I18n.get("universal_mission.editor.error.save", result.error), true)
        show(editor.sources.find { it.id == result.id } ?: editor.sources.firstOrNull())
        showMessage(text(if (result.isDeleted) "deleted" else "saved"))
    }

    private fun askToDelete() {
        val id = draft?.id ?: return
        Dialogs.confirm(text("title"), text("confirm_delete")) { if (it) send(DeleteMissionPayload(id)) }
    }

    private fun unlessDirty(then: () -> Unit) {
        if (!isDirty) return then()
        Dialogs.confirm(text("title"), text("unsaved")) {
            if (!it || window == null) return@confirm
            isDirty = false
            then()
        }
    }

    private fun showMessage(text: String, isError: Boolean = false) {
        val window = window ?: return
        window.setText("message", if (isError) "" else text)
        window.setText("error", if (isError) text else "")
        window.setVisible("message", !isError)
        window.setVisible("error", isError)
    }

    fun text(key: String): String = I18n.get("universal_mission.editor.$key")

    fun parse(json: String): JsonObject? = try {
        JsonParser.parseString(json).takeIf { it.isJsonObject }?.asJsonObject
    } catch (_: JsonParseException) {
        null
    }
}
