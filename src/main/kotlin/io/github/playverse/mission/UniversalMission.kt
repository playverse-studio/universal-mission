package io.github.playverse.mission

import io.github.playverse.mission.api.MissionTypes
import io.github.playverse.mission.api.Missions
import io.github.playverse.mission.api.RewardTypes
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback
import org.slf4j.Logger
import org.slf4j.LoggerFactory

internal object UniversalMission {

    const val MOD_ID = "universal_mission"
    val LOGGER: Logger = LoggerFactory.getLogger(MOD_ID)
    val hasTeams = Platform.isLoaded("universal_team")

    fun onInitialize() {
        MissionConfig
        MissionTypes
        RewardTypes
        Missions.register()
        MissionSync.register()
        HudSync.register()
        Exploration.register()
        MissionEditing.register()
        if (hasTeams) TeamSupport.register()
        CommandRegistrationCallback.EVENT.register { dispatcher, _, _ -> MissionCommand.register(dispatcher) }
    }
}
