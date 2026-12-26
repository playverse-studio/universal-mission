package io.github.playverse.mission.api

import com.google.gson.JsonObject
import net.minecraft.core.HolderLookup
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer

/** Reads a kind of reward from mission files. Register it with [RewardTypes.register]. */
fun interface RewardType {

    /**
     * Creates a reward from its entry in a mission file.
     *
     * @throws IllegalArgumentException if the entry is invalid. The mission is then skipped and the error logged
     */
    fun parse(json: JsonObject, registries: HolderLookup.Provider): Reward
}

/** Something given for completing a mission. Override [onComplete], [give] or both. */
interface Reward {

    /** Called once per completion, for rewards that belong to the owner as a whole, such as team points. */
    fun onComplete(owner: MissionOwner) {}

    /**
     * Called once per completion for the player, or for every member of the team that completed the mission.
     * Members who are offline are called when they next join.
     */
    fun give(player: ServerPlayer) {}

    /** Returns a short text for the mission screen, such as an item name and count, or `null` to hide the reward. */
    fun describe(): Component? = null
}
