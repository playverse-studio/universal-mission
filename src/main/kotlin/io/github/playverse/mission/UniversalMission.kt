package io.github.playverse.mission

import io.github.playverse.mission.api.MissionTypes
import io.github.playverse.mission.api.Missions
import io.github.playverse.mission.api.RewardTypes
import net.fabricmc.api.ModInitializer
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback
import net.fabricmc.loader.api.FabricLoader
import org.slf4j.Logger
import org.slf4j.LoggerFactory

internal object UniversalMission : ModInitializer {

    const val MOD_ID = "universal_mission"
    val LOGGER: Logger = LoggerFactory.getLogger(MOD_ID)
    val hasTeams = FabricLoader.getInstance().isModLoaded("universal_team")

    override fun onInitialize() {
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
