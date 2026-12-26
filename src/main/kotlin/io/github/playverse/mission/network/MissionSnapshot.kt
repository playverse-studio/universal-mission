package io.github.playverse.mission.network

import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.ComponentSerialization
import net.minecraft.network.codec.StreamCodec
import net.minecraft.resources.ResourceLocation

data class MissionSnapshot(
    val points: Long,
    val hasPersonalPoints: Boolean,
    val hasTeams: Boolean,
    val canEdit: Boolean,
    val team: Team?,
    val missions: List<Entry>,
    val playerRanking: List<Rank>,
    val teamRanking: List<Rank>
) {

    data class Team(val name: Component, val points: Long)

    data class Entry(
        val id: ResourceLocation,
        val name: String,
        val description: String,
        val isTeam: Boolean,
        val progress: Int,
        val count: Int,
        val finishedMembers: Int,
        val members: Int,
        val isRepeatable: Boolean,
        val isCompleted: Boolean,
        val rewards: List<Component>
    )

    data class Rank(val position: Int, val name: Component, val points: Long, val isSelf: Boolean)

    companion object {
        private val TEXT = ComponentSerialization.TRUSTED_STREAM_CODEC

        val CODEC: StreamCodec<RegistryFriendlyByteBuf, MissionSnapshot> = StreamCodec.of(::write, ::read)

        private fun write(buf: RegistryFriendlyByteBuf, value: MissionSnapshot) {
            buf.writeVarLong(value.points)
            buf.writeBoolean(value.hasPersonalPoints)
            buf.writeBoolean(value.hasTeams)
            buf.writeBoolean(value.canEdit)
            buf.writeBoolean(value.team != null)
            value.team?.let {
                TEXT.encode(buf, it.name)
                buf.writeVarLong(it.points)
            }
            buf.writeEach(value.missions) {
                buf.writeResourceLocation(it.id)
                buf.writeUtf(it.name)
                buf.writeUtf(it.description)
                buf.writeBoolean(it.isTeam)
                buf.writeVarInt(it.progress)
                buf.writeVarInt(it.count)
                buf.writeVarInt(it.finishedMembers)
                buf.writeVarInt(it.members)
                buf.writeBoolean(it.isRepeatable)
                buf.writeBoolean(it.isCompleted)
                buf.writeEach(it.rewards) { reward -> TEXT.encode(buf, reward) }
            }
            buf.writeRanking(value.playerRanking)
            buf.writeRanking(value.teamRanking)
        }

        private fun read(buf: RegistryFriendlyByteBuf) = MissionSnapshot(
            points = buf.readVarLong(),
            hasPersonalPoints = buf.readBoolean(),
            hasTeams = buf.readBoolean(),
            canEdit = buf.readBoolean(),
            team = if (buf.readBoolean()) Team(TEXT.decode(buf), buf.readVarLong()) else null,
            missions = buf.readEach {
                Entry(
                    buf.readResourceLocation(), buf.readUtf(), buf.readUtf(), buf.readBoolean(), buf.readVarInt(), buf.readVarInt(),
                    buf.readVarInt(), buf.readVarInt(),
                    buf.readBoolean(), buf.readBoolean(), buf.readEach { TEXT.decode(buf) }
                )
            },
            playerRanking = buf.readRanking(),
            teamRanking = buf.readRanking()
        )

        private fun RegistryFriendlyByteBuf.writeRanking(ranking: List<Rank>) = writeEach(ranking) {
            writeVarInt(it.position)
            TEXT.encode(this, it.name)
            writeVarLong(it.points)
            writeBoolean(it.isSelf)
        }

        private fun RegistryFriendlyByteBuf.readRanking(): List<Rank> =
            readEach { Rank(readVarInt(), TEXT.decode(this), readVarLong(), readBoolean()) }

        private fun <T> RegistryFriendlyByteBuf.writeEach(values: List<T>, write: (T) -> Unit) {
            writeVarInt(values.size)
            values.forEach(write)
        }

        private fun <T> RegistryFriendlyByteBuf.readEach(read: () -> T): List<T> = buildList { repeat(readVarInt()) { add(read()) } }
    }
}
