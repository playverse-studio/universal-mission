package io.github.playverse.mission.network

import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.codec.ByteBufCodecs
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.ResourceLocation

data class MissionSnapshotPayload(val open: Boolean, val snapshot: MissionSnapshot) : CustomPacketPayload {

    override fun type(): CustomPacketPayload.Type<MissionSnapshotPayload> = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<MissionSnapshotPayload>(ResourceLocation.fromNamespaceAndPath("universal_mission", "snapshot"))
        val CODEC: StreamCodec<RegistryFriendlyByteBuf, MissionSnapshotPayload> = StreamCodec.composite(
            ByteBufCodecs.BOOL, MissionSnapshotPayload::open,
            MissionSnapshot.CODEC, MissionSnapshotPayload::snapshot,
            ::MissionSnapshotPayload
        )
    }
}

data class MissionWatchPayload(val watching: Boolean) : CustomPacketPayload {

    override fun type(): CustomPacketPayload.Type<MissionWatchPayload> = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<MissionWatchPayload>(ResourceLocation.fromNamespaceAndPath("universal_mission", "watch"))
        val CODEC: StreamCodec<RegistryFriendlyByteBuf, MissionWatchPayload> =
            StreamCodec.composite(ByteBufCodecs.BOOL, MissionWatchPayload::watching, ::MissionWatchPayload)
    }
}
