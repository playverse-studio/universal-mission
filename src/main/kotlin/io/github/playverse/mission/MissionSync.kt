package io.github.playverse.mission

import io.github.playverse.mission.api.MissionOwner
import io.github.playverse.mission.api.MissionScope
import io.github.playverse.mission.api.Missions
import io.github.playverse.mission.network.MissionSnapshot
import io.github.playverse.mission.network.MissionSnapshotPayload
import io.github.playverse.mission.network.MissionWatchPayload
import io.github.playverse.nickname.api.Nicknames
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking
import net.minecraft.server.level.ServerPlayer
import java.util.UUID

/** Keeps clients that have the mission screen open up to date. */
internal object MissionSync {

    private const val RANKING_SIZE = 10
    private const val INTERVAL_TICKS = 10

    private val lastSent = hashMapOf<UUID, MissionSnapshot>()

    fun register() {
        PayloadTypeRegistry.playS2C().register(MissionSnapshotPayload.TYPE, MissionSnapshotPayload.CODEC)
        PayloadTypeRegistry.playC2S().register(MissionWatchPayload.TYPE, MissionWatchPayload.CODEC)

        ServerPlayNetworking.registerGlobalReceiver(MissionWatchPayload.TYPE) { payload, context ->
            val player = context.player()
            if (!payload.watching) lastSent.remove(player.uuid)
            else if (player.uuid !in lastSent) send(player, false)
        }
        ServerPlayConnectionEvents.DISCONNECT.register { handler, _ -> lastSent.remove(handler.player.uuid) }
        ServerLifecycleEvents.SERVER_STOPPED.register { lastSent.clear() }
        ServerTickEvents.END_SERVER_TICK.register { server ->
            if (lastSent.isEmpty() || server.tickCount % INTERVAL_TICKS != 0) return@register
            for (uuid in lastSent.keys.toList()) {
                val player = server.playerList.getPlayer(uuid) ?: continue
                if (snapshot(player) != lastSent[uuid]) send(player, false)
            }
        }
    }

    /** Opens the mission screen, or returns `false` if the player's client does not have it. */
    fun open(player: ServerPlayer): Boolean {
        if (!ServerPlayNetworking.canSend(player, MissionSnapshotPayload.TYPE)) return false
        send(player, true)
        return true
    }

    private fun send(player: ServerPlayer, open: Boolean) {
        if (!ServerPlayNetworking.canSend(player, MissionSnapshotPayload.TYPE)) return
        val snapshot = snapshot(player)
        lastSent[player.uuid] = snapshot
        ServerPlayNetworking.send(player, MissionSnapshotPayload(open, snapshot))
    }

    private fun snapshot(player: ServerPlayer): MissionSnapshot {
        val self = MissionOwner.Player(player.uuid)
        val team = Missions.teamOf(player.uuid)
        return MissionSnapshot(
            points = Missions.getPoints(self),
            hasPersonalPoints = Missions.hasPersonalPoints,
            hasTeams = UniversalMission.hasTeams,
            canEdit = MissionEditing.canEdit(player),
            team = team?.let { MissionSnapshot.Team(TeamSupport.displayName(it.name), Missions.getPoints(it)) },
            missions = Missions.all.mapNotNull { mission ->
                val view = MissionView.of(mission, player.uuid) ?: return@mapNotNull null
                MissionSnapshot.Entry(
                    mission.id, mission.name, mission.description, mission.scope != MissionScope.PERSONAL, view.progress, mission.count,
                    view.finishedMembers, mission.members, mission.repeatable, view.isCompleted, mission.rewards.mapNotNull { it.describe() }
                )
            },
            playerRanking = if (Missions.hasPersonalPoints) ranking(MissionScope.PERSONAL, self) else emptyList(),
            teamRanking = if (UniversalMission.hasTeams) ranking(MissionScope.TEAM, team) else emptyList()
        )
    }

    private fun ranking(scope: MissionScope, self: MissionOwner?): List<MissionSnapshot.Rank> = Missions.getRanking(scope)
        .mapIndexedNotNull { index, owner ->
            if (index >= RANKING_SIZE && owner != self) null
            else MissionSnapshot.Rank(index + 1, displayName(owner), Missions.getPoints(owner), owner == self)
        }

    fun displayName(owner: MissionOwner) = when (owner) {
        is MissionOwner.Player -> Nicknames.displayNameOf(owner.uuid, Missions.accountName(owner.uuid))
        is MissionOwner.Team -> TeamSupport.displayName(owner.name)
    }
}
