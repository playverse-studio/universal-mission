package io.github.playverse.mission

import io.github.playverse.config.api.Config
import io.github.playverse.config.api.ConfigSide

internal enum class CelebrationStyle { FIREWORKS, PARTICLES, NONE }

internal object MissionConfig : Config(UniversalMission.MOD_ID, ConfigSide.SERVER) {

    val celebration by choice("missions.celebration", CelebrationStyle.FIREWORKS)
    val hudEntries by number("hud.entries", 5, 1, 10)
}
