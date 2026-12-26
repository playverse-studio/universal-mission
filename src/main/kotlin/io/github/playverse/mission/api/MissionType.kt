package io.github.playverse.mission.api

import java.util.function.Predicate

/**
 * A kind of objective, such as breaking blocks or catching Pokémon.
 *
 * Implement this and pass it to [MissionTypes.register]. Report what players do with [Missions.progress].
 *
 * ```
 * object PokemonCatch : MissionType<Pokemon> {
 *     override fun matcher(target: String): Predicate<Pokemon> = Predicate(PokemonProperties.parse(target)::matches)
 *
 *     override fun listen() {
 *         CobblemonEvents.POKEMON_CAPTURED.subscribe { Missions.progress(this, it.player, it.pokemon) }
 *     }
 * }
 * ```
 *
 * @param T what the player acts on, such as a block state or a Pokémon
 */
interface MissionType<T : Any> {

    /**
     * Compiles a target written in a mission file. Not called for missions without a target, which accept everything.
     *
     * Called after all data packs, including registries and tags, have loaded.
     *
     * @throws IllegalArgumentException if the target is invalid. The mission is then skipped and the error logged
     */
    fun matcher(target: String): Predicate<T>

    /** Called once when the type is registered. Subscribe to game events here. */
    fun listen() {}
}
