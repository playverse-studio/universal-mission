package io.github.playverse.mission

import io.github.playverse.mission.api.MissionOwner
import io.github.playverse.mission.api.Missions
import io.github.playverse.team.api.TeamEvents
import io.github.playverse.team.api.Teams
import net.minecraft.network.chat.Component
import java.util.UUID

// Only touch this class when UniversalMission.hasTeams is true.
internal object TeamSupport {

    fun register() {
        TeamEvents.DELETED.register { Missions.forget(MissionOwner.Team(it.name)) }
    }

    fun teamOf(player: UUID): MissionOwner.Team? = Teams.of(player)?.let { MissionOwner.Team(it.name) }

    fun names(): List<String> = Teams.all.map { it.name }

    fun members(team: String): List<UUID> = Teams.get(team)?.members?.map { it.uuid }.orEmpty()

    fun displayName(team: String): Component = Teams.get(team)?.coloredName() ?: Component.literal(team)
}
