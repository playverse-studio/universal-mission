package io.github.playverse.mission.api

import net.minecraft.resources.ResourceLocation
import java.util.UUID
import java.util.function.Predicate

/**
 * A mission loaded from `data/<namespace>/mission/<path>.json`.
 *
 * @property id the ID taken from the file's location
 * @property name the name shown to players
 * @property description a longer explanation shown to players, or an empty string
 * @property scope who works on the mission
 * @property type the kind of objective
 * @property count how many times the objective must be met
 * @property repeatable whether the mission starts over after being completed
 * @property rewards what completing the mission gives
 */
class Mission<T : Any> internal constructor(
    val id: ResourceLocation,
    val name: String,
    val description: String,
    val scope: MissionScope,
    val type: MissionType<T>,
    val count: Int,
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
    TEAM
}

/** The player or team that holds progress and points. */
sealed interface MissionOwner {

    /** A single player. */
    data class Player(val uuid: UUID) : MissionOwner

    /** A team, identified by its unique name. */
    data class Team(val name: String) : MissionOwner
}
