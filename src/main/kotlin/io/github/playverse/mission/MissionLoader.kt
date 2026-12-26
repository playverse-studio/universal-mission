package io.github.playverse.mission

import com.google.gson.JsonObject
import io.github.playverse.mission.api.Mission
import io.github.playverse.mission.api.MissionScope
import io.github.playverse.mission.api.MissionType
import io.github.playverse.mission.api.MissionTypes
import io.github.playverse.mission.api.Reward
import io.github.playverse.mission.api.RewardTypes
import net.minecraft.core.HolderLookup
import net.minecraft.resources.FileToIdConverter
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.util.GsonHelper

internal object MissionLoader {

    private val FILES = FileToIdConverter.json("mission")

    fun load(server: MinecraftServer): Map<ResourceLocation, Mission<*>> {
        val missions = linkedMapOf<ResourceLocation, Mission<*>>()
        var skippedTeamMissions = 0
        for ((file, resource) in FILES.listMatchingResources(server.resourceManager).toSortedMap()) {
            try {
                val id = FILES.fileToId(file)
                val mission = parse(id, resource.openAsReader().use(GsonHelper::parse), server.registryAccess())
                if (mission.scope == MissionScope.TEAM && !UniversalMission.hasTeams) skippedTeamMissions++
                else missions[id] = mission
            } catch (e: Exception) {
                UniversalMission.LOGGER.error("Skipping invalid mission {}: {}", file, e.message)
            }
        }
        if (skippedTeamMissions > 0) UniversalMission.LOGGER.info("Skipped {} team missions: Universal Team is not installed", skippedTeamMissions)
        UniversalMission.LOGGER.info("Loaded {} missions", missions.size)
        return missions
    }

    private fun parse(id: ResourceLocation, json: JsonObject, registries: HolderLookup.Provider): Mission<*> {
        val typeId = GsonHelper.getAsString(json, "type")
        val type = requireNotNull(MissionTypes.get(typeId)) { "Unknown mission type $typeId, expected one of ${MissionTypes.ids}" }
        val scopeName = GsonHelper.getAsString(json, "scope", MissionScope.PERSONAL.name)
        val scope = requireNotNull(MissionScope.entries.find { it.name == scopeName }) { "Unknown scope $scopeName" }
        return create(id, json, type, scope, rewards(json, registries))
    }

    private fun <T : Any> create(id: ResourceLocation, json: JsonObject, type: MissionType<T>, scope: MissionScope, rewards: List<Reward>): Mission<T> {
        val count = GsonHelper.getAsInt(json, "count", 1)
        require(count > 0) { "count must be positive" }
        val target = json.get("target")
        val targets = when {
            target == null -> emptyList()
            target.isJsonArray -> target.asJsonArray.map { it.asString }
            else -> listOf(target.asString)
        }
        require(target == null || targets.isNotEmpty()) { "target must not be empty" }
        require(type !== MissionTypes.STAT || targets.isNotEmpty()) { "STAT missions need a target" }
        return Mission(
            id, GsonHelper.getAsString(json, "name"), GsonHelper.getAsString(json, "description", "").orEmpty(), scope, type, count,
            GsonHelper.getAsBoolean(json, "repeatable", false), rewards, targets.map(type::matcher)
        )
    }

    private fun rewards(json: JsonObject, registries: HolderLookup.Provider): List<Reward> =
        GsonHelper.getAsJsonArray(json, "rewards").map {
            val reward = GsonHelper.convertToJsonObject(it, "reward")
            val typeId = GsonHelper.getAsString(reward, "type")
            requireNotNull(RewardTypes.get(typeId)) { "Unknown reward type $typeId, expected one of ${RewardTypes.ids}" }.parse(reward, registries)
        }
}
