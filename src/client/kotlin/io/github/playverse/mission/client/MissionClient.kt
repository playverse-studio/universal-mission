package io.github.playverse.mission.client

import net.fabricmc.api.ClientModInitializer
import net.fabricmc.loader.api.FabricLoader

internal object MissionClient : ClientModInitializer {

    override fun onInitializeClient() {
        ClientSettings
        MissionHud.register()
        if (!FabricLoader.getInstance().isModLoaded("universal_window")) return
        MissionScreen.register()
        MissionEditor.register()
    }
}
