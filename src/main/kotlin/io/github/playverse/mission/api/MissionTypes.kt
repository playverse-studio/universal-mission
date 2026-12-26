package io.github.playverse.mission.api

import io.github.playverse.mission.type.BlockBreak
import io.github.playverse.mission.type.EntityKill
import io.github.playverse.mission.type.ItemCraft
import io.github.playverse.mission.type.StatIncrease
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.item.Item
import net.minecraft.world.level.block.state.BlockState

/**
 * The mission types that mission files can use.
 *
 * Register types from a mod initializer. Mission files are read when the server starts, so mod load order does not matter.
 */
object MissionTypes {

    private val ID_PATTERN = Regex("[A-Z0-9_]+")
    private val types = linkedMapOf<String, MissionType<*>>()

    /** Killing an entity. Targets are entity type IDs or `#tags`. */
    @JvmField
    val ENTITY_KILL: MissionType<LivingEntity> = register("ENTITY_KILL", EntityKill)

    /** Breaking a block outside creative mode. Targets are block IDs or `#tags`. */
    @JvmField
    val BLOCK_BREAK: MissionType<BlockState> = register("BLOCK_BREAK", BlockBreak)

    /** Crafting items, counted per item. Targets are item IDs or `#tags`. */
    @JvmField
    val ITEM_CRAFT: MissionType<Item> = register("ITEM_CRAFT", ItemCraft)

    /** Increasing a vanilla custom statistic, such as `minecraft:fish_caught` or `minecraft:walk_one_cm`. */
    @JvmField
    val STAT: MissionType<ResourceLocation> = register("STAT", StatIncrease)

    /** The IDs of all registered types. */
    @JvmStatic
    val ids: Set<String>
        get() = types.keys.toSet()

    /**
     * Registers a mission type and calls its [MissionType.listen].
     *
     * @param id the unique ID used in mission files, in `UPPER_SNAKE_CASE`
     * @return [type]
     * @throws IllegalArgumentException if the ID is invalid or taken
     */
    @JvmStatic
    fun <T : MissionType<*>> register(id: String, type: T): T {
        require(ID_PATTERN.matches(id)) { "Invalid mission type ID: $id" }
        require(types.putIfAbsent(id, type) == null) { "Mission type is already registered: $id" }
        type.listen()
        return type
    }

    /** Returns the type with the given ID, or `null` if there is none. */
    @JvmStatic
    fun get(id: String): MissionType<*>? = types[id]
}
