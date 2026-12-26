package io.github.playverse.mission.client

import com.google.gson.GsonBuilder
import com.google.gson.JsonParseException
import net.fabricmc.loader.api.FabricLoader
import org.slf4j.LoggerFactory
import java.io.IOException
import kotlin.io.path.createParentDirectories
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText

internal object ClientSettings {

    const val MIN_SIZE = 50
    const val MAX_SIZE = 200
    const val SIZE_STEP = 10

    private class Data(@Volatile var hud: Boolean = true, @Volatile var hudSize: Int = 100, @Volatile var screenSize: Int = 100)

    private val LOGGER = LoggerFactory.getLogger("universal_mission")
    private val GSON = GsonBuilder().setPrettyPrinting().create()
    private val file = FabricLoader.getInstance().configDir.resolve("universal_mission-client.json")
    private val data = load()

    var isHudEnabled: Boolean
        get() = data.hud
        set(value) {
            data.hud = value
            save()
        }

    /** Percent of the normal size. */
    var hudSize: Int
        get() = data.hudSize.coerceIn(MIN_SIZE, MAX_SIZE)
        set(value) {
            data.hudSize = value.coerceIn(MIN_SIZE, MAX_SIZE)
            save()
        }

    /** Percent of the normal size. */
    var screenSize: Int
        get() = data.screenSize.coerceIn(MIN_SIZE, MAX_SIZE)
        set(value) {
            data.screenSize = value.coerceIn(MIN_SIZE, MAX_SIZE)
            save()
        }

    private fun load(): Data = try {
        if (file.exists()) GSON.fromJson(file.readText(), Data::class.java) ?: Data() else Data()
    } catch (e: IOException) {
        LOGGER.warn("Could not read {}", file, e)
        Data()
    } catch (e: JsonParseException) {
        LOGGER.warn("Could not read {}", file, e)
        Data()
    }

    @Synchronized
    private fun save() = try {
        file.createParentDirectories()
        file.writeText(GSON.toJson(data))
    } catch (e: IOException) {
        LOGGER.warn("Could not save {}", file, e)
    }
}
