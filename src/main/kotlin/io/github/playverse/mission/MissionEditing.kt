package io.github.playverse.mission

import io.github.playverse.mission.api.MissionTypes
import io.github.playverse.mission.api.Missions
import io.github.playverse.mission.api.RewardTypes
import io.github.playverse.mission.network.DeleteMissionPayload
import io.github.playverse.mission.network.EditResultPayload
import io.github.playverse.mission.network.EditorPayload
import io.github.playverse.mission.network.OpenEditorPayload
import io.github.playverse.mission.network.SaveMissionPayload
import io.github.playverse.mission.network.SuggestPayload
import io.github.playverse.mission.network.SuggestionsPayload
import io.github.playverse.mission.network.SwitchPayload
import io.github.playverse.mission.network.bestMatches
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerPlayer
import net.minecraft.util.GsonHelper

/** Handles the mission editor of administrators. */
internal object MissionEditing {

    fun register() {
        PayloadTypeRegistry.playS2C().register(EditorPayload.TYPE, EditorPayload.CODEC)
        PayloadTypeRegistry.playS2C().register(EditResultPayload.TYPE, EditResultPayload.CODEC)
        PayloadTypeRegistry.playS2C().register(SuggestionsPayload.TYPE, SuggestionsPayload.CODEC)
        PayloadTypeRegistry.playC2S().register(OpenEditorPayload.TYPE, OpenEditorPayload.CODEC)
        PayloadTypeRegistry.playC2S().register(SaveMissionPayload.TYPE, SaveMissionPayload.CODEC)
        PayloadTypeRegistry.playC2S().register(DeleteMissionPayload.TYPE, DeleteMissionPayload.CODEC)
        PayloadTypeRegistry.playC2S().register(SuggestPayload.TYPE, SuggestPayload.CODEC)
        PayloadTypeRegistry.playC2S().register(SwitchPayload.TYPE, SwitchPayload.CODEC)

        receive(OpenEditorPayload.TYPE) { player, _ -> open(player) }
        receive(SaveMissionPayload.TYPE) { player, payload ->
            edit(player, payload.id, false) { MissionLoader.save(player.server, payload.id, GsonHelper.parse(payload.json)) }
        }
        receive(DeleteMissionPayload.TYPE) { player, payload ->
            edit(player, payload.id, true) { MissionLoader.delete(player.server, payload.id) }
        }
        receive(SwitchPayload.TYPE) { player, payload ->
            val mission = payload.mission
            if (mission != null) Missions.setEnabled(mission, payload.isEnabled)
            else if (':' !in payload.folder) Missions.setFolderEnabled(payload.folder, payload.isEnabled)
            UniversalMission.LOGGER.info("{} turned {} {}", player.scoreboardName, mission ?: "folder '${payload.folder}'", if (payload.isEnabled) "on" else "off")
            sendSources(player, false)
        }
        receive(SuggestPayload.TYPE) { player, payload ->
            val targets = MissionTypes.get(payload.type)?.suggestTargets() ?: emptyList()
            ServerPlayNetworking.send(player, SuggestionsPayload(payload.type, payload.query, bestMatches(targets, payload.query)))
        }
    }

    fun canEdit(player: ServerPlayer): Boolean = player.hasPermissions(2)

    /** Opens the editor, or returns `false` if the player's client does not have it. */
    fun open(player: ServerPlayer): Boolean {
        if (!ServerPlayNetworking.canSend(player, EditorPayload.TYPE)) return false
        sendSources(player, true)
        return true
    }

    private fun edit(player: ServerPlayer, id: ResourceLocation, isDeleted: Boolean, action: () -> Unit) {
        val error = runCatching(action).exceptionOrNull()
        if (error == null) {
            UniversalMission.LOGGER.info("{} {} mission {}", player.scoreboardName, if (isDeleted) "deleted" else "saved", id)
            Missions.load(player.server)
            sendSources(player, false)
        }
        ServerPlayNetworking.send(player, EditResultPayload(id, isDeleted, error?.let { it.message ?: it.toString() }.orEmpty()))
    }

    private fun sendSources(player: ServerPlayer, open: Boolean) {
        val sources = MissionLoader.read(player.server).map { it.source }
        ServerPlayNetworking.send(player, EditorPayload(open, UniversalMission.hasTeams, MissionTypes.ids.toList(), RewardTypes.ids.toList(), sources))
    }

    private fun <T : CustomPacketPayload> receive(type: CustomPacketPayload.Type<T>, handler: (ServerPlayer, T) -> Unit) {
        ServerPlayNetworking.registerGlobalReceiver(type) { payload, context ->
            if (canEdit(context.player())) handler(context.player(), payload)
        }
    }
}
