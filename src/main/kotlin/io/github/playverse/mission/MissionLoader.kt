package io.github.playverse.mission

import com.google.gson.JsonObject
import io.github.playverse.mission.api.DistinctMissionType
import io.github.playverse.mission.api.Mission
import io.github.playverse.mission.api.MissionScope
import io.github.playverse.mission.api.MissionType
import io.github.playverse.mission.api.MissionTypes
import io.github.playverse.mission.api.Missions
import io.github.playverse.mission.api.Reward
import io.github.playverse.mission.api.RewardTypes
import io.github.playverse.mission.network.MissionSource
import net.minecraft.core.HolderLookup
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.ComponentUtils
import net.minecraft.resources.FileToIdConverter
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.util.GsonHelper
import net.minecraft.world.level.storage.LevelResource
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteIfExists
import kotlin.io.path.exists
import kotlin.io.path.extension
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.isRegularFile
import kotlin.io.path.readText
import kotlin.io.path.writeText

/** Reads missions from data packs and from the world folder, where the editor saves. The world folder wins. */
internal object MissionLoader {

    class Loaded(val source: MissionSource, val mission: Mission<*>?)

    private val FILES = FileToIdConverter.json("mission")

    fun load(server: MinecraftServer): Map<ResourceLocation, Mission<*>> {
        val loaded = read(server)
        for (entry in loaded) entry.source.error?.let { UniversalMission.LOGGER.error("Skipping invalid mission {}: {}", entry.source.id, it) }
        val (available, skipped) = loaded.mapNotNull { it.mission }.partition { it.scope == MissionScope.PERSONAL || UniversalMission.hasTeams }
        if (skipped.isNotEmpty()) UniversalMission.LOGGER.info("Skipped {} team missions: Universal Team is not installed", skipped.size)
        UniversalMission.LOGGER.info("Loaded {} missions", available.size)
        return available.associateBy { it.id }
    }

    fun read(server: MinecraftServer): List<Loaded> {
        val packs = FILES.listMatchingResources(server.resourceManager).entries.associate { (file, resource) ->
            FILES.fileToId(file) to runCatching { resource.openAsReader().use { it.readText() } }
        }
        val custom = customFiles(server).mapValues { (_, file) -> runCatching { file.readText() } }
        return (packs + custom).toSortedMap().map { (id, text) ->
            val mission = text.mapCatching { parse(id, GsonHelper.parse(it), server.registryAccess()) }
            val folder = text.mapCatching { folder(id, GsonHelper.parse(it)) }.getOrDefault(MissionFolders.defaultFor(id))
            val error = mission.exceptionOrNull()?.let { it.message ?: it.toString() }
            Loaded(MissionSource(id, text.getOrDefault(""), id in custom, id in packs, error, folder, Missions.isEnabled(id, folder)), mission.getOrNull())
        }
    }

    fun save(server: MinecraftServer, id: ResourceLocation, json: JsonObject) {
        parse(id, json, server.registryAccess())
        val file = customFile(server, id)
        file.parent.createDirectories()
        val temp = file.resolveSibling("${file.fileName}.tmp")
        temp.writeText(MissionStorage.GSON.toJson(json))
        Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING)
    }

    fun delete(server: MinecraftServer, id: ResourceLocation): Boolean = customFile(server, id).deleteIfExists()

    private fun customRoot(server: MinecraftServer): Path =
        server.getWorldPath(LevelResource.ROOT).resolve(UniversalMission.MOD_ID).resolve("missions").toAbsolutePath().normalize()

    // Resource locations may contain "..", so make sure the file stays inside its namespace folder.
    private fun customFile(server: MinecraftServer, id: ResourceLocation): Path {
        val root = customRoot(server)
        val namespace = root.resolve(id.namespace).normalize()
        val file = namespace.resolve("${id.path}.json").normalize()
        require(namespace.parent == root && file.startsWith(namespace) && id.path.isNotEmpty()) { "Invalid mission ID: $id" }
        require(namespace.relativize(file).invariantSeparatorsPathString == "${id.path}.json") { "Invalid mission ID: $id" }
        return file
    }

    private fun customFiles(server: MinecraftServer): Map<ResourceLocation, Path> {
        val root = customRoot(server)
        if (!root.exists()) return emptyMap()
        val files = Files.walk(root).use { paths -> paths.filter { it.isRegularFile() && it.extension == "json" }.toList() }
        return files.mapNotNull { file ->
            val path = root.relativize(file).invariantSeparatorsPathString.removeSuffix(".json")
            val id = ResourceLocation.tryBuild(path.substringBefore('/'), path.substringAfter('/', ""))
            if (id == null || id.path.isEmpty()) {
                UniversalMission.LOGGER.warn("Ignoring mission file with an invalid name: {}", file)
                null
            } else id to file
        }.toMap()
    }

    private fun parse(id: ResourceLocation, json: JsonObject, registries: HolderLookup.Provider): Mission<*> {
        val typeId = GsonHelper.getAsString(json, "type")
        val type = requireNotNull(MissionTypes.get(typeId)) { "Unknown mission type $typeId, expected one of ${MissionTypes.ids}" }
        val scopeName = GsonHelper.getAsString(json, "scope", MissionScope.PERSONAL.name)
        val scope = requireNotNull(MissionScope.entries.find { it.name == scopeName }) { "Unknown scope $scopeName" }
        return create(id, json, typeId, type, scope, rewards(json, registries))
    }

    private fun <T : Any> create(id: ResourceLocation, json: JsonObject, typeId: String, type: MissionType<T>, scope: MissionScope, rewards: List<Reward>): Mission<T> {
        val count = GsonHelper.getAsInt(json, "count", 1)
        require(count > 0) { "count must be positive" }
        val distinct = GsonHelper.getAsBoolean(json, "distinct", false)
        val repeatable = GsonHelper.getAsBoolean(json, "repeatable", false)
        val members = if (scope == MissionScope.COOP) GsonHelper.getAsInt(json, "members") else 0
        require(!distinct || type is DistinctMissionType<*>) { "$typeId does not support distinct" }
        require(!distinct || !repeatable) { "distinct missions cannot be repeatable" }
        require(scope != MissionScope.COOP || !repeatable) { "COOP missions cannot be repeatable" }
        require(scope != MissionScope.COOP || members > 0) { "members must be positive" }
        val target = json.get("target")
        val targets = when {
            target == null -> emptyList()
            target.isJsonArray -> target.asJsonArray.map { it.asString }
            else -> listOf(target.asString)
        }
        require(target == null || targets.isNotEmpty()) { "target must not be empty" }
        require(type !== MissionTypes.STAT || targets.isNotEmpty()) { "STAT missions need a target" }
        val matchers = targets.map(type::matcher)
        return Mission(
            id, folder(id, json), GsonHelper.getAsString(json, "name"), GsonHelper.getAsString(json, "description", "").orEmpty(), scope, type,
            objective(typeId, targets.map(type::describeTarget), distinct, members), count, members, distinct,
            GsonHelper.getAsBoolean(json, "hidden", false), repeatable, rewards, matchers
        )
    }

    private fun folder(id: ResourceLocation, json: JsonObject) =
        if (json.has("folder")) MissionFolders.normalize(GsonHelper.getAsString(json, "folder")) else MissionFolders.defaultFor(id)

    private fun objective(typeId: String, targets: List<Component>, distinct: Boolean, members: Int): Component {
        var text = action(typeId, targets)
        if (distinct) text = Component.translatable("universal_mission.objective.distinct", text)
        return if (members == 0) text else Component.translatable("universal_mission.objective.coop", text, members)
    }

    private fun action(typeId: String, targets: List<Component>): Component {
        if (targets.isEmpty()) return Component.translatableWithFallback("universal_mission.type.$typeId", typeId)
        val names = ComponentUtils.formatList(targets.take(2), Component.literal(", "))
        val all = if (targets.size <= 2) names else Component.translatable("universal_mission.objective.more", names, targets.size - 2)
        return Component.translatableWithFallback("universal_mission.objective.$typeId", "$typeId: %s", all)
    }

    private fun rewards(json: JsonObject, registries: HolderLookup.Provider): List<Reward> =
        GsonHelper.getAsJsonArray(json, "rewards").map {
            val reward = GsonHelper.convertToJsonObject(it, "reward")
            val typeId = GsonHelper.getAsString(reward, "type")
            requireNotNull(RewardTypes.get(typeId)) { "Unknown reward type $typeId, expected one of ${RewardTypes.ids}" }.parse(reward, registries)
        }
}
