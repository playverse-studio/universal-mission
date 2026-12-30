package io.github.playverse.mission.client

import net.fabricmc.loader.api.FabricLoader

internal object Platform {
    fun isLoaded(id: String) = FabricLoader.getInstance().isModLoaded(id)
    fun configDir() = FabricLoader.getInstance().configDir
}
