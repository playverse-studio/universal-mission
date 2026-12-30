package io.github.playverse.mission;

import net.fabricmc.api.ModInitializer;

public final class UniversalMissionFabric implements ModInitializer {
    @Override
    public void onInitialize() {
        UniversalMission.INSTANCE.onInitialize();
    }
}
