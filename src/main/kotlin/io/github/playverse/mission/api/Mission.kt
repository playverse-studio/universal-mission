package io.github.playverse.mission.api

import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import java.util.UUID
import java.util.function.Predicate

/**
 * A mission loaded from `data/<namespace>/mission/<path>.json` or made in the mission editor.
 *
 * @property id the ID taken from the file's location
 * @property folder the path of the folder, such as `Part 1/Catching`, or an empty string for the root. See [Missions.setFolderEnabled]
 * @property name the name shown to players
 * @property description a longer explanation shown to players, or an empty string
 * @property scope who works on the mission
 * @property type the kind of objective
 * @property objective what players have to do, such as "Break Oak Log". Made from the type and its targets
 * @property count how many times the objective must be met
 * @property members how many members of a team must each reach [count] in a [MissionScope.COOP] mission, otherwise 0
 * @property distinct whether the same thing counts only once, such as catching the same species twice
 * @property hidden whether players see the mission only after making progress
 * @property repeatable whether the mission starts over after being completed
 * @property rewards what completing the mission gives
 */
class Mission<T : Any> internal constructor(
    val id: ResourceLocation,
    val folder: String,
    val name: String,
    val description: String,
    val scope: MissionScope,
    val type: MissionType<T>,
    val objective: Component,
    val count: Int,
    val members: Int,
    val distinct: Boolean,
    val hidden: Boolean,
    val repeatable: Boolean,
    val rewards: List<Reward>,
    private val matchers: List<Predicate<T>>
) {

    /** Returns whether acting on [subject] advances this mission. */
    fun matches(subject: T): Boolean = matchers.isEmpty() || matchers.any { it.test(subject) }
}

/** Who works on a mission. */
enum class MissionScope {
    /** Every player has their own progress. */
    PERSONAL,

    /** Members of a team share progress. Only available with the Universal Team mod. */
    TEAM,

    /**
     * Members work alone, and the team completes the mission once enough of them have finished. What a member has done
     * stays with the team they did it for. Only available with the Universal Team mod.
     */
    COOP
}

/** The player or team that holds progress and points. */
sealed interface MissionOwner {

    /** A single player. */
    data class Player(val uuid: UUID) : MissionOwner

    /** A team, identified by its unique name. */
    data class Team(val name: String) : MissionOwner
}
