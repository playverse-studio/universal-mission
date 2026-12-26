package io.github.playverse.mission

import io.github.playverse.mission.api.MissionTypes
import io.github.playverse.mission.api.Missions
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents
import net.minecraft.core.GlobalPos
import net.minecraft.core.Holder
import net.minecraft.core.registries.Registries
import net.minecraft.server.level.ServerPlayer
import java.util.UUID

/** Reports the biomes, structures and places that players enter. */
internal object Exploration {

    private const val INTERVAL_TICKS = 20

    private val inside = hashMapOf<UUID, Set<Holder<*>>>()

    fun register() {
        ServerPlayConnectionEvents.DISCONNECT.register { handler, _ -> inside.remove(handler.player.uuid) }
        ServerTickEvents.END_SERVER_TICK.register { server ->
            if (server.tickCount % INTERVAL_TICKS == 0) server.playerList.players.filter { !it.isSpectator }.forEach(::check)
        }
    }

    /** Lets players who are already inside a place count as entering it. */
    fun forget() = inside.clear()

    private fun check(player: ServerPlayer) {
        val level = player.serverLevel()
        val pos = player.blockPosition()
        if (Missions.isUsed(MissionTypes.LOCATION_VISIT)) Missions.progress(MissionTypes.LOCATION_VISIT, player, GlobalPos.of(level.dimension(), pos))

        val biomes = if (Missions.isUsed(MissionTypes.BIOME_VISIT)) listOf(level.getBiome(pos)) else emptyList()
        val structures = if (Missions.isUsed(MissionTypes.STRUCTURE_VISIT)) {
            val registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE)
            val manager = level.structureManager()
            manager.getAllStructuresAt(pos).keys.filter { manager.getStructureAt(pos, it).isValid }.map(registry::wrapAsHolder)
        } else emptyList()

        val before = inside.put(player.uuid, (biomes + structures).toSet()).orEmpty()
        for (biome in biomes) if (biome !in before) Missions.progress(MissionTypes.BIOME_VISIT, player, biome)
        for (structure in structures) if (structure !in before) Missions.progress(MissionTypes.STRUCTURE_VISIT, player, structure)
    }
}
