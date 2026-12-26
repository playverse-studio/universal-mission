package io.github.playverse.mission.client

import net.fabricmc.api.ClientModInitializer
import net.fabricmc.loader.api.FabricLoader

internal object MissionClient : ClientModInitializer {

    override fun onInitializeClient() {
        if (FabricLoader.getInstance().isModLoaded("modernui")) MissionScreen.register()
    }
}
