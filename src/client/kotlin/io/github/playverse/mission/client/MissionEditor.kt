package io.github.playverse.mission.client

import icyllis.modernui.mc.MuiModApi
import io.github.playverse.mission.network.DeleteMissionPayload
import io.github.playverse.mission.network.EditResultPayload
import io.github.playverse.mission.network.EditorPayload
import io.github.playverse.mission.network.MAX_EDIT_BYTES
import io.github.playverse.mission.network.OpenEditorPayload
import io.github.playverse.mission.network.SaveMissionPayload
import io.github.playverse.mission.network.SuggestPayload
import io.github.playverse.mission.network.SuggestionsPayload
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking
import net.minecraft.client.Minecraft
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.ResourceLocation

// Only touch this class when Modern UI is installed.
internal object MissionEditor {

    @Volatile
    private var fragment: MissionEditorFragment? = null

    fun register() {
        ClientPlayNetworking.registerGlobalReceiver(EditorPayload.TYPE) { payload, _ ->
            if (payload.open) open(payload) else onUiThread { it.update(payload) }
        }
        ClientPlayNetworking.registerGlobalReceiver(EditResultPayload.TYPE) { payload, _ -> onUiThread { it.showResult(payload) } }
        ClientPlayNetworking.registerGlobalReceiver(SuggestionsPayload.TYPE) { payload, _ -> onUiThread { it.showSuggestions(payload) } }
    }

    fun open(payload: EditorPayload) {
        val fragment = MissionEditorFragment(payload) { closed -> if (fragment === closed) fragment = null }
        this.fragment = fragment
        MuiModApi.openScreen(fragment)
    }

    fun close() = Minecraft.getInstance().execute { Minecraft.getInstance().setScreen(null) }

    fun request() = send(OpenEditorPayload)

    /** Returns `false` if the mission is too long to send. */
    fun save(id: ResourceLocation, json: String): Boolean {
        if (json.toByteArray().size > MAX_EDIT_BYTES) return false
        send(SaveMissionPayload(id, json))
        return true
    }

    fun delete(id: ResourceLocation) = send(DeleteMissionPayload(id))

    fun suggest(type: String, query: String) = send(SuggestPayload(type, query))

    private fun send(payload: CustomPacketPayload) = Minecraft.getInstance().execute {
        if (ClientPlayNetworking.canSend(payload.type())) ClientPlayNetworking.send(payload)
    }

    private fun onUiThread(action: (MissionEditorFragment) -> Unit) {
        val fragment = fragment ?: return
        MuiModApi.postToUiThread { action(fragment) }
    }
}
