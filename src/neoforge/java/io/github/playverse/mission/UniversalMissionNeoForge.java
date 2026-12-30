package io.github.playverse.mission;

import net.neoforged.fml.common.Mod;

@Mod("universal_mission")
public final class UniversalMissionNeoForge {
    public UniversalMissionNeoForge(net.neoforged.bus.api.IEventBus bus) {
        io.github.playverse.mission.neoforge.Network.bind(bus);
        UniversalMission.INSTANCE.onInitialize();
    }
}
