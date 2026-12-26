package io.github.playverse.mission.api

import io.github.playverse.mission.reward.registerBuiltinRewards

/**
 * The reward types that mission files can use. `LEVEL`, `EXPERIENCE`, `ITEM`, `POINT` and `COMMAND` are built in.
 *
 * Register types from a mod initializer. Mod load order does not matter.
 */
object RewardTypes {

    private val ID_PATTERN = Regex("[A-Z0-9_]+")
    private val types = linkedMapOf<String, RewardType>()

    init {
        registerBuiltinRewards(::register)
    }

    /** The IDs of all registered types. */
    @JvmStatic
    val ids: Set<String>
        get() = types.keys.toSet()

    /**
     * Registers a reward type.
     *
     * @param id the unique ID used in mission files, in `UPPER_SNAKE_CASE`
     * @throws IllegalArgumentException if the ID is invalid or taken
     */
    @JvmStatic
    fun register(id: String, type: RewardType) {
        require(ID_PATTERN.matches(id)) { "Invalid reward type ID: $id" }
        require(types.putIfAbsent(id, type) == null) { "Reward type is already registered: $id" }
    }

    /** Returns the type with the given ID, or `null` if there is none. */
    @JvmStatic
    fun get(id: String): RewardType? = types[id]
}
