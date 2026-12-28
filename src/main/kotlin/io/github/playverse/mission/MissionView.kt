package io.github.playverse.mission

import io.github.playverse.mission.api.Mission
import io.github.playverse.mission.api.MissionOwner
import io.github.playverse.mission.api.MissionScope
import io.github.playverse.mission.api.Missions
import java.util.UUID

/** How a mission looks to one player. In cooperative missions, [progress] is their own. */
internal data class MissionView(val progress: Int, val finishedMembers: Int, val isCompleted: Boolean) {

    companion object {
        /** Returns `null` if the player cannot work on the mission or must not know about it yet, or if it is off. */
        fun of(mission: Mission<*>, player: UUID): MissionView? {
            if (!Missions.isEnabled(mission)) return null
            val owner = Missions.ownerFor(mission, player) ?: return null
            val isCompleted = Missions.isCompleted(mission, owner)
            val view = if (mission.scope == MissionScope.COOP) {
                val progress = if (isCompleted) mission.count else Missions.memberProgress(mission, owner as MissionOwner.Team, player)
                MissionView(progress, Missions.getProgress(mission, owner), isCompleted)
            } else {
                MissionView(Missions.getProgress(mission, owner), 0, isCompleted)
            }
            return view.takeIf { !mission.hidden || isCompleted || it.progress > 0 || it.finishedMembers > 0 }
        }
    }
}
