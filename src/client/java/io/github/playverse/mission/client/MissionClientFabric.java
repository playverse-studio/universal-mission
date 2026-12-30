package io.github.playverse.mission.client;

import net.fabricmc.api.ClientModInitializer;

public final class MissionClientFabric implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        MissionClient.INSTANCE.onInitializeClient();
    }
}
