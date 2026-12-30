package io.github.playverse.mission.client;

import net.neoforged.fml.common.Mod;

@Mod(value = "universal_mission", dist = net.neoforged.api.distmarker.Dist.CLIENT)
public final class MissionClientNeoForge {
    public MissionClientNeoForge(net.neoforged.bus.api.IEventBus bus) {
        io.github.playverse.mission.neoforge.ClientHooks.INSTANCE.setBus(bus);
        MissionClient.INSTANCE.onInitializeClient();
    }
}
