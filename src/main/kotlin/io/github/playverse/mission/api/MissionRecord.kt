package io.github.playverse.mission.api

import net.minecraft.resources.ResourceLocation
import java.time.Instant
import java.util.UUID

/** Why a [MissionRecord] was written. */
enum class RecordKind {

    /** Players completed a mission. */
    COMPLETED,

    /** A mission was completed by [Missions.complete], such as by an administrator. */
    FORCED,

    /** Points were changed without a mission. */
    ADJUSTED
}

/**
 * An entry of the mission log, which keeps every completion and every change of points.
 *
 * @property number counts up from 1
 * @property mission the mission, or `null` if points were changed without one
 * @property title the name of the mission at that time, or the reason for the change
 * @property owner the player or team that completed the mission or whose points changed
 * @property pointOwner who got the points, which is the team for personal missions without [personal points][Missions.hasPersonalPoints].
 * `null` if nobody could get them
 * @property points how many points were gained, or lost if negative
 * @property contributions how the points are divided between the players who did the work. Empty if nobody did
 * @property actor the name of who forced or changed it, or an empty string
 * @property isCancelled whether it was taken back with [Missions.cancel]
 */
data class MissionRecord(
    val number: Int,
    val time: Instant,
    val kind: RecordKind,
    val mission: ResourceLocation?,
    val title: String,
    val owner: MissionOwner,
    val pointOwner: MissionOwner?,
    val points: Long,
    val contributions: Map<UUID, Long>,
    val actor: String,
    val isCancelled: Boolean
)
