package io.github.playverse.mission.type

import io.github.playverse.mission.api.DistinctMissionType
import io.github.playverse.mission.api.MissionType
import io.github.playverse.mission.api.Missions
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents
import net.minecraft.core.BlockPos
import net.minecraft.core.GlobalPos
import net.minecraft.core.Holder
import net.minecraft.core.Registry
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.core.registries.Registries
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceKey
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerPlayer
import net.minecraft.stats.Stat
import net.minecraft.stats.Stats
import net.minecraft.tags.TagKey
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.item.Item
import net.minecraft.world.level.biome.Biome
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.levelgen.structure.Structure
import java.util.function.Predicate

internal object EntityKill : DistinctMissionType<LivingEntity> {
    override fun matcher(target: String): Predicate<LivingEntity> {
        val matches = registryTarget(BuiltInRegistries.ENTITY_TYPE, target)
        return Predicate { matches(it.type.builtInRegistryHolder()) }
    }

    override fun describeTarget(target: String) = targetName(BuiltInRegistries.ENTITY_TYPE, target) { it.description }

    override fun suggestTargets() = registryTargets(BuiltInRegistries.ENTITY_TYPE)

    override fun distinctKey(subject: LivingEntity) = BuiltInRegistries.ENTITY_TYPE.getKey(subject.type).toString()

    override fun listen() {
        ServerLivingEntityEvents.AFTER_DEATH.register { entity, source ->
            val killer = source.entity
            if (killer is ServerPlayer && killer !== entity) Missions.progress(this, killer, entity)
        }
    }
}

internal object BlockBreak : DistinctMissionType<BlockState> {
    override fun matcher(target: String): Predicate<BlockState> {
        val matches = registryTarget(BuiltInRegistries.BLOCK, target)
        return Predicate { matches(it.blockHolder) }
    }

    override fun describeTarget(target: String) = targetName(BuiltInRegistries.BLOCK, target) { it.name }

    override fun suggestTargets() = registryTargets(BuiltInRegistries.BLOCK)

    override fun distinctKey(subject: BlockState) = BuiltInRegistries.BLOCK.getKey(subject.block).toString()

    override fun listen() {
        PlayerBlockBreakEvents.AFTER.register { _, player, _, state, _ ->
            if (player is ServerPlayer && !player.isCreative) Missions.progress(this, player, state)
        }
    }
}

internal object ItemCraft : DistinctMissionType<Item> {
    override fun matcher(target: String): Predicate<Item> {
        val matches = registryTarget(BuiltInRegistries.ITEM, target)
        return Predicate { matches(it.builtInRegistryHolder()) }
    }

    override fun describeTarget(target: String) = targetName(BuiltInRegistries.ITEM, target) { it.description }

    override fun suggestTargets() = registryTargets(BuiltInRegistries.ITEM)

    override fun distinctKey(subject: Item) = BuiltInRegistries.ITEM.getKey(subject).toString()
}

internal object StatIncrease : MissionType<ResourceLocation> {
    override fun matcher(target: String): Predicate<ResourceLocation> {
        val id = ResourceLocation.parse(target)
        require(BuiltInRegistries.CUSTOM_STAT.containsKey(id)) { "Unknown statistic: $target" }
        return Predicate { it == id }
    }

    override fun describeTarget(target: String): Component = Component.translatable("stat.${ResourceLocation.parse(target).toString().replace(':', '.')}")

    override fun suggestTargets() = BuiltInRegistries.CUSTOM_STAT.keySet().map { it.toString() }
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

internal object BiomeVisit : PlaceVisit<Biome>(Registries.BIOME) {
    override fun name(id: ResourceLocation) = Component.translatable(id.toLanguageKey("biome"))
}

internal object StructureVisit : PlaceVisit<Structure>(Registries.STRUCTURE) {
    override fun name(id: ResourceLocation) = Component.translatableWithFallback(id.toLanguageKey("structure"), id.path.replace('_', ' '))
}

internal abstract class PlaceVisit<P : Any>(private val key: ResourceKey<Registry<P>>) : DistinctMissionType<Holder<P>> {
    private val registry get() = Missions.registries.registryOrThrow(key)

    abstract fun name(id: ResourceLocation): Component

    override fun matcher(target: String): Predicate<Holder<P>> = Predicate(registryTarget(registry, target))

    override fun describeTarget(target: String) = targetName(registry, target) { name(ResourceLocation.parse(target)) }

    override fun suggestTargets() = registryTargets(registry)

    override fun distinctKey(subject: Holder<P>): String = subject.registeredName
}

internal object LocationVisit : MissionType<GlobalPos> {
    override fun matcher(target: String): Predicate<GlobalPos> {
        val parts = target.trim().split(' ')
        val numbers = parts.drop(1).mapNotNull { it.toIntOrNull() }
        require(parts.size == 5 && numbers.size == 4 && numbers[3] > 0) { "Expected \"<dimension> <x> <y> <z> <radius>\": $target" }
        val dimension = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(parts[0]))
        val center = BlockPos(numbers[0], numbers[1], numbers[2])
        return Predicate { it.dimension() == dimension && it.pos().closerThan(center, numbers[3].toDouble()) }
    }

    override fun describeTarget(target: String): Component = Component.literal(target.trim().split(' ').subList(1, 4).joinToString(", "))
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

private fun registryTargets(registry: Registry<*>): List<String> =
    registry.keySet().map { it.toString() } + registry.tagNames.map { "#${it.location()}" }.toList()

private fun <T : Any> targetName(registry: Registry<T>, target: String, name: (T) -> Component): Component {
    val id = ResourceLocation.parse(target.removePrefix("#"))
    if (!target.startsWith("#")) return name(registry.getOrThrow(ResourceKey.create(registry.key(), id)))
    val key = "tag.${registry.key().location().path}.${id.namespace}.${id.path.replace('/', '.')}"
    return Component.translatableWithFallback(key, id.path.replace('_', ' '))
}
