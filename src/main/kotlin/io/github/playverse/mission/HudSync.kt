package io.github.playverse.mission

import io.github.playverse.mission.api.Mission
import io.github.playverse.mission.api.MissionScope
import io.github.playverse.mission.api.Missions
import io.github.playverse.mission.network.HudPayload
import io.github.playverse.mission.network.HudWatchPayload
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerPlayer
import java.util.UUID

/** Sends unfinished and just completed missions to clients that show the HUD, the most recently advanced first. */
internal object HudSync {

    private class Watcher {
        var views: Map<ResourceLocation, MissionView>? = null
        val advancedAt = hashMapOf<ResourceLocation, Int>()
        val completedAt = hashMapOf<ResourceLocation, Int>()
        var lastSent: List<HudPayload.Entry>? = null
    }

    private const val SIZE = 5
    private const val INTERVAL_TICKS = 10
    private const val COMPLETED_TICKS = 80

    private val watchers = hashMapOf<UUID, Watcher>()

    fun register() {
        PayloadTypeRegistry.playS2C().register(HudPayload.TYPE, HudPayload.CODEC)
        PayloadTypeRegistry.playC2S().register(HudWatchPayload.TYPE, HudWatchPayload.CODEC)

        ServerPlayNetworking.registerGlobalReceiver(HudWatchPayload.TYPE) { payload, context ->
            val uuid = context.player().uuid
            if (payload.watching) watchers.putIfAbsent(uuid, Watcher()) else watchers.remove(uuid)
        }
        ServerPlayConnectionEvents.DISCONNECT.register { handler, _ -> watchers.remove(handler.player.uuid) }
        ServerLifecycleEvents.SERVER_STOPPED.register { watchers.clear() }
        ServerTickEvents.END_SERVER_TICK.register { server ->
            if (server.tickCount % INTERVAL_TICKS != 0) return@register
            for ((uuid, watcher) in watchers) server.playerList.getPlayer(uuid)?.let { update(it, watcher) }
        }
    }

    private fun update(player: ServerPlayer, watcher: Watcher) {
        val now = player.server.tickCount
        val old = watcher.views
        val views = Missions.all.mapNotNull { mission -> MissionView.of(mission, player.uuid)?.let { mission to it } }
        for ((mission, view) in views) {
            val before = old?.get(mission.id)
            if (!view.isCompleted) watcher.completedAt.remove(mission.id)
            if (old == null || view == before) continue
            if (before == null && !mission.hidden) continue
            if (view.isCompleted) watcher.completedAt[mission.id] = now else watcher.advancedAt[mission.id] = now
        }
        watcher.views = views.associate { (mission, view) -> mission.id to view }

        val entries = views
            .filter { (mission, view) -> !view.isCompleted || now - (watcher.completedAt[mission.id] ?: return@filter false) < COMPLETED_TICKS }
            .sortedWith(
                compareByDescending<Pair<Mission<*>, MissionView>> { (mission, _) -> watcher.completedAt[mission.id] ?: watcher.advancedAt[mission.id] ?: 0 }
                    .thenByDescending { (mission, view) -> view.progress.toDouble() / mission.count }
            )
            .take(SIZE)
            .map { (mission, view) ->
                HudPayload.Entry(
                    mission.name, mission.objective, mission.description, mission.rewards.mapNotNull { it.describe() },
                    mission.scope != MissionScope.PERSONAL, view.progress, mission.count, view.finishedMembers, mission.members, view.isCompleted
                )
            }
        if (entries == watcher.lastSent || !ServerPlayNetworking.canSend(player, HudPayload.TYPE)) return
        watcher.lastSent = entries
        ServerPlayNetworking.send(player, HudPayload(entries))
    }
}
