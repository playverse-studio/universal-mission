package io.github.playverse.mission.type

import io.github.playverse.mission.api.MissionType
import io.github.playverse.mission.api.Missions
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents
import net.minecraft.core.Holder
import net.minecraft.core.Registry
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerPlayer
import net.minecraft.stats.Stat
import net.minecraft.stats.Stats
import net.minecraft.tags.TagKey
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.item.Item
import net.minecraft.world.level.block.state.BlockState
import java.util.function.Predicate

internal object EntityKill : MissionType<LivingEntity> {
    override fun matcher(target: String): Predicate<LivingEntity> {
        val matches = registryTarget(BuiltInRegistries.ENTITY_TYPE, target)
        return Predicate { matches(it.type.builtInRegistryHolder()) }
    }

    override fun listen() {
        ServerLivingEntityEvents.AFTER_DEATH.register { entity, source ->
            val killer = source.entity
            if (killer is ServerPlayer && killer !== entity) Missions.progress(this, killer, entity)
        }
    }
}

internal object BlockBreak : MissionType<BlockState> {
    override fun matcher(target: String): Predicate<BlockState> {
        val matches = registryTarget(BuiltInRegistries.BLOCK, target)
        return Predicate { matches(it.blockHolder) }
    }

    override fun listen() {
        PlayerBlockBreakEvents.AFTER.register { _, player, _, state, _ ->
            if (player is ServerPlayer && !player.isCreative) Missions.progress(this, player, state)
        }
    }
}

internal object ItemCraft : MissionType<Item> {
    override fun matcher(target: String): Predicate<Item> {
        val matches = registryTarget(BuiltInRegistries.ITEM, target)
        return Predicate { matches(it.builtInRegistryHolder()) }
    }
}

internal object StatIncrease : MissionType<ResourceLocation> {
    override fun matcher(target: String): Predicate<ResourceLocation> {
        val id = ResourceLocation.parse(target)
        require(BuiltInRegistries.CUSTOM_STAT.containsKey(id)) { "Unknown statistic: $target" }
        return Predicate { it == id }
    }
}

internal object StatHooks {
    @JvmStatic
    fun onStat(player: ServerPlayer, stat: Stat<*>, amount: Int) {
        when (stat.type) {
            Stats.ITEM_CRAFTED -> Missions.progress(ItemCraft, player, stat.value as Item, amount)
            Stats.CUSTOM -> Missions.progress(StatIncrease, player, stat.value as ResourceLocation, amount)
        }
    }
}

private fun <T : Any> registryTarget(registry: Registry<T>, target: String): (Holder<T>) -> Boolean {
    if (target.startsWith("#")) {
        val tag = TagKey.create(registry.key(), ResourceLocation.parse(target.substring(1)))
        require(registry.getTag(tag).isPresent) { "Unknown tag: $target" }
        return { it.`is`(tag) }
    }
    val id = ResourceLocation.parse(target)
    require(registry.containsKey(id)) { "Unknown ${registry.key().location().path}: $target" }
    return { it.`is`(id) }
}
