package io.github.playverse.mission.network

import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.ComponentSerialization
import net.minecraft.network.codec.ByteBufCodecs
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.ResourceLocation

data class HudPayload(val entries: List<Entry>) : CustomPacketPayload {

    data class Entry(
        val name: String,
        val objective: Component,
        val description: String,
        val rewards: List<Component>,
        val isTeam: Boolean,
        val progress: Int,
        val count: Int,
        val finishedMembers: Int,
        val members: Int,
        val isCompleted: Boolean
    )

    override fun type(): CustomPacketPayload.Type<HudPayload> = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<HudPayload>(ResourceLocation.fromNamespaceAndPath("universal_mission", "hud"))
        private val TEXT = ComponentSerialization.TRUSTED_STREAM_CODEC
        private val TEXTS = TEXT.apply(ByteBufCodecs.list())
        private val ENTRY: StreamCodec<RegistryFriendlyByteBuf, Entry> = StreamCodec.of({ buf, value ->
            buf.writeUtf(value.name)
            TEXT.encode(buf, value.objective)
            buf.writeUtf(value.description)
            TEXTS.encode(buf, value.rewards)
            buf.writeBoolean(value.isTeam)
            buf.writeVarInt(value.progress)
            buf.writeVarInt(value.count)
            buf.writeVarInt(value.finishedMembers)
            buf.writeVarInt(value.members)
            buf.writeBoolean(value.isCompleted)
        }, { buf ->
            Entry(
                buf.readUtf(), TEXT.decode(buf), buf.readUtf(), TEXTS.decode(buf), buf.readBoolean(), buf.readVarInt(), buf.readVarInt(),
                buf.readVarInt(), buf.readVarInt(), buf.readBoolean()
            )
        })
        val CODEC: StreamCodec<RegistryFriendlyByteBuf, HudPayload> =
            StreamCodec.composite(ENTRY.apply(ByteBufCodecs.list()), HudPayload::entries, ::HudPayload)
    }
}

data class HudWatchPayload(val watching: Boolean) : CustomPacketPayload {

    override fun type(): CustomPacketPayload.Type<HudWatchPayload> = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<HudWatchPayload>(ResourceLocation.fromNamespaceAndPath("universal_mission", "hud_watch"))
        val CODEC: StreamCodec<RegistryFriendlyByteBuf, HudWatchPayload> =
            StreamCodec.composite(ByteBufCodecs.BOOL, HudWatchPayload::watching, ::HudWatchPayload)
    }
}
