package io.github.playverse.mission.client;

import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;

final class Platform {
    static boolean isLoaded(String id) {
        return ModList.get().isLoaded(id);
    }

    static java.nio.file.Path configDir() {
        return FMLPaths.CONFIGDIR.get();
    }
}
