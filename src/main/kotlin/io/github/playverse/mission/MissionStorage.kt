package io.github.playverse.mission

import com.google.gson.GsonBuilder
import com.google.gson.JsonParseException
import net.minecraft.server.MinecraftServer
import net.minecraft.world.level.storage.LevelResource
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.UUID
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText

internal class MissionStorage(server: MinecraftServer) {

    class Data(
        val points: MutableMap<String, Long> = linkedMapOf(),
        val progress: MutableMap<String, MutableMap<String, Int>> = linkedMapOf(),
        val seen: MutableMap<String, MutableMap<String, MutableSet<String>>> = linkedMapOf(),
        /** How much each player did for a team mission that is not completed yet. */
        val shares: MutableMap<String, MutableMap<String, MutableMap<UUID, Int>>> = linkedMapOf(),
        val switches: MutableMap<String, Boolean> = linkedMapOf(),
        val completed: MutableMap<String, MutableSet<String>> = linkedMapOf(),
        val pending: MutableMap<UUID, MutableList<String>> = linkedMapOf(),
        val names: MutableMap<UUID, String> = linkedMapOf()
    )

    private val file: Path = server.getWorldPath(LevelResource.ROOT).resolve(UniversalMission.MOD_ID).resolve("data.json")
    private var writable = true

    val data: Data = load()

    private fun load(): Data {
        if (!file.exists()) return Data()
        return try {
            GSON.fromJson(file.readText(), Data::class.java) ?: Data()
        } catch (e: IOException) {
            failed(e)
        } catch (e: JsonParseException) {
            failed(e)
        }
    }

    private fun failed(e: Exception): Data {
        writable = false
        UniversalMission.LOGGER.error("Failed to load {}. Mission progress will not be saved until it is fixed.", file, e)
        return Data()
    }

    fun save() {
        if (!writable) return
        try {
            file.parent.createDirectories()
            val temp = file.resolveSibling("data.json.tmp")
            temp.writeText(GSON.toJson(data))
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING)
        } catch (e: IOException) {
            UniversalMission.LOGGER.error("Failed to save {}", file, e)
        }
    }

    companion object {
        val GSON = GsonBuilder().setPrettyPrinting().create()
    }
}
