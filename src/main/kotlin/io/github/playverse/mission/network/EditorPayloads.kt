package io.github.playverse.mission.network

import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.codec.ByteBufCodecs
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.ResourceLocation

private const val MAX_JSON_LENGTH = 262144
private val STRINGS = ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list())

private fun <T : CustomPacketPayload> type(path: String) =
    CustomPacketPayload.Type<T>(ResourceLocation.fromNamespaceAndPath("universal_mission", path))

/** The most UTF-8 bytes of JSON that fit in one packet from the client. */
const val MAX_EDIT_BYTES = 30000

/**
 * A mission file as shown in the editor.
 *
 * @property isCustom whether it is saved in the world folder and can be deleted
 * @property isInPack whether a data pack has a mission with this ID
 * @property folder the path of its folder, or an empty string
 * @property error why the mission was not loaded, or `null` if it is valid
 */
data class MissionSource(val id: ResourceLocation, val json: String, val isCustom: Boolean, val isInPack: Boolean, val error: String?, val folder: String, val isEnabled: Boolean)

data class EditorPayload(
    val open: Boolean, val hasTeams: Boolean, val missionTypes: List<String>, val rewardTypes: List<String>, val sources: List<MissionSource>
) : CustomPacketPayload {

    override fun type(): CustomPacketPayload.Type<EditorPayload> = TYPE

    companion object {
        val TYPE = type<EditorPayload>("editor")
        private val SOURCE: StreamCodec<RegistryFriendlyByteBuf, MissionSource> = StreamCodec.of({ buf, value ->
            buf.writeResourceLocation(value.id)
            buf.writeUtf(value.json, MAX_JSON_LENGTH)
            buf.writeBoolean(value.isCustom)
            buf.writeBoolean(value.isInPack)
            buf.writeNullable(value.error) { target, error -> target.writeUtf(error, MAX_JSON_LENGTH) }
            buf.writeUtf(value.folder)
            buf.writeBoolean(value.isEnabled)
        }, { buf ->
            MissionSource(
                buf.readResourceLocation(), buf.readUtf(MAX_JSON_LENGTH), buf.readBoolean(), buf.readBoolean(),
                buf.readNullable { it.readUtf(MAX_JSON_LENGTH) }, buf.readUtf(), buf.readBoolean()
            )
        })
        val CODEC: StreamCodec<RegistryFriendlyByteBuf, EditorPayload> = StreamCodec.composite(
            ByteBufCodecs.BOOL, EditorPayload::open,
            ByteBufCodecs.BOOL, EditorPayload::hasTeams,
            STRINGS, EditorPayload::missionTypes,
            STRINGS, EditorPayload::rewardTypes,
            SOURCE.apply(ByteBufCodecs.list()), EditorPayload::sources,
            ::EditorPayload
        )
    }
}

/** The answer to saving or deleting a mission. [error] is empty on success. */
data class EditResultPayload(val id: ResourceLocation, val isDeleted: Boolean, val error: String) : CustomPacketPayload {

    override fun type(): CustomPacketPayload.Type<EditResultPayload> = TYPE

    companion object {
        val TYPE = type<EditResultPayload>("edit_result")
        val CODEC: StreamCodec<RegistryFriendlyByteBuf, EditResultPayload> = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC, EditResultPayload::id,
            ByteBufCodecs.BOOL, EditResultPayload::isDeleted,
            ByteBufCodecs.stringUtf8(MAX_JSON_LENGTH), EditResultPayload::error,
            ::EditResultPayload
        )
    }
}

data class SuggestionsPayload(val type: String, val query: String, val values: List<String>) : CustomPacketPayload {

    override fun type(): CustomPacketPayload.Type<SuggestionsPayload> = TYPE

    companion object {
        val TYPE = type<SuggestionsPayload>("suggestions")
        val CODEC: StreamCodec<RegistryFriendlyByteBuf, SuggestionsPayload> = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, SuggestionsPayload::type,
            ByteBufCodecs.STRING_UTF8, SuggestionsPayload::query,
            STRINGS, SuggestionsPayload::values,
            ::SuggestionsPayload
        )
    }
}

data object OpenEditorPayload : CustomPacketPayload {
    val TYPE = type<OpenEditorPayload>("open_editor")
    val CODEC: StreamCodec<RegistryFriendlyByteBuf, OpenEditorPayload> = StreamCodec.unit(this)
    override fun type(): CustomPacketPayload.Type<OpenEditorPayload> = TYPE
}

data class SaveMissionPayload(val id: ResourceLocation, val json: String) : CustomPacketPayload {

    override fun type(): CustomPacketPayload.Type<SaveMissionPayload> = TYPE

    companion object {
        val TYPE = type<SaveMissionPayload>("save")
        val CODEC: StreamCodec<RegistryFriendlyByteBuf, SaveMissionPayload> = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC, SaveMissionPayload::id,
            ByteBufCodecs.STRING_UTF8, SaveMissionPayload::json,
            ::SaveMissionPayload
        )
    }
}

data class DeleteMissionPayload(val id: ResourceLocation) : CustomPacketPayload {

    override fun type(): CustomPacketPayload.Type<DeleteMissionPayload> = TYPE

    companion object {
        val TYPE = type<DeleteMissionPayload>("delete")
        val CODEC: StreamCodec<RegistryFriendlyByteBuf, DeleteMissionPayload> =
            StreamCodec.composite(ResourceLocation.STREAM_CODEC, DeleteMissionPayload::id, ::DeleteMissionPayload)
    }
}

/** Turns a mission on or off, or everything in a folder if [mission] is `null`. */
data class SwitchPayload(val mission: ResourceLocation?, val folder: String, val isEnabled: Boolean) : CustomPacketPayload {

    override fun type(): CustomPacketPayload.Type<SwitchPayload> = TYPE

    companion object {
        val TYPE = type<SwitchPayload>("switch")
        val CODEC: StreamCodec<RegistryFriendlyByteBuf, SwitchPayload> = StreamCodec.of({ buf, value ->
            buf.writeNullable(value.mission) { target, id -> target.writeResourceLocation(id) }
            buf.writeUtf(value.folder)
            buf.writeBoolean(value.isEnabled)
        }, { buf -> SwitchPayload(buf.readNullable { it.readResourceLocation() }, buf.readUtf(), buf.readBoolean()) })
    }
}

data class SuggestPayload(val type: String, val query: String) : CustomPacketPayload {

    override fun type(): CustomPacketPayload.Type<SuggestPayload> = TYPE

    companion object {
        val TYPE = type<SuggestPayload>("suggest")
        val CODEC: StreamCodec<RegistryFriendlyByteBuf, SuggestPayload> = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, SuggestPayload::type,
            ByteBufCodecs.STRING_UTF8, SuggestPayload::query,
            ::SuggestPayload
        )
    }
}

/** Returns the values that best match what the user typed. */
fun bestMatches(values: Iterable<String>, query: String): List<String> {
    val text = query.trim().lowercase()
    if (text.isEmpty()) return emptyList()
    return values.filter { text in it.lowercase() }
        .sortedWith(compareBy({ !it.substringAfter(':').startsWith(text) && !it.startsWith(text) }, { it.length }, { it }))
        .take(8)
}
