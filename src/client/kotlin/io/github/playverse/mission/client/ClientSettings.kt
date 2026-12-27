package io.github.playverse.mission.client

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import io.github.playverse.config.api.Config
import io.github.playverse.config.api.ConfigSide
import net.fabricmc.loader.api.FabricLoader
import org.slf4j.LoggerFactory
import kotlin.io.path.deleteExisting
import kotlin.io.path.exists
import kotlin.io.path.readText

internal object ClientSettings : Config("universal_mission", ConfigSide.CLIENT) {

    const val SIZE_STEP = 10
    private const val MIN_SIZE = 50
    private const val MAX_SIZE = 200

    var isHudEnabled by toggle("hud.enabled", true)

    /** Percent of the normal size. */
    private val hudSizeOption = number("hud.size", 100, MIN_SIZE, MAX_SIZE, SIZE_STEP)
    val personalColor by color("hud.personal_color", 0x7FE3A1)
    val teamColor by color("hud.team_color", 0x7CC4FF)

    /** Percent of the normal size. */
    private val screenSizeOption = number("window.size", 100, MIN_SIZE, MAX_SIZE, SIZE_STEP)

    var hudSize: Int
        get() = hudSizeOption.value
        set(value) {
            hudSizeOption.value = value.coerceIn(MIN_SIZE, MAX_SIZE)
        }

    var screenSize: Int
        get() = screenSizeOption.value
        set(value) {
            screenSizeOption.value = value.coerceIn(MIN_SIZE, MAX_SIZE)
        }

    init {
        importOldFile()
    }

    /** Version 1.0.0 had a file of its own. */
    private fun importOldFile() {
        val file = FabricLoader.getInstance().configDir.resolve("universal_mission-client.json")
        if (!file.exists()) return
        try {
            val old = JsonParser.parseString(file.readText()) as? JsonObject ?: return
            old.get("hud")?.let { isHudEnabled = it.asBoolean }
            old.get("hudSize")?.let { hudSize = it.asInt }
            old.get("screenSize")?.let { screenSize = it.asInt }
            file.deleteExisting()
        } catch (e: Exception) {
            LoggerFactory.getLogger("universal_mission").warn("Could not import {}", file, e)
        }
    }
}
