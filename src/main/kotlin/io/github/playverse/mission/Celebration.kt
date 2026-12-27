package io.github.playverse.mission

import io.github.playverse.mission.api.Mission
import io.github.playverse.mission.api.MissionScope
import it.unimi.dsi.fastutil.ints.IntList
import net.minecraft.core.component.DataComponents
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityEvent
import net.minecraft.world.entity.projectile.FireworkRocketEntity
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.FireworkExplosion
import net.minecraft.world.item.component.Fireworks
import net.minecraft.world.level.Level
import net.minecraft.world.phys.BlockHitResult
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal object Celebration {

    private const val ROCKETS = 3
    private const val RING_PARTICLES = 24
    private val PERSONAL_COLORS = IntList.of(0x7FE3A1, 0xFFD479)
    private val TEAM_COLORS = IntList.of(0x7CC4FF, 0xFFFFFF)

    /** Repeatable missions can complete many times in a row, so they do not launch fireworks. */
    fun play(mission: Mission<*>, player: ServerPlayer) {
        if (MissionConfig.celebration == CelebrationStyle.NONE) return
        val level = player.serverLevel()
        level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, player.x, player.y + 1, player.z, 60, 0.4, 0.8, 0.4, 0.35)
        around(RING_PARTICLES) { x, z ->
            level.sendParticles(ParticleTypes.END_ROD, player.x + x, player.y + 0.1, player.z + z, 0, x * 0.1, 0.12, z * 0.1, 1.0)
        }
        level.playSound(null, player.x, player.y, player.z, SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8F, 1.2F)
        if (mission.repeatable || MissionConfig.celebration != CelebrationStyle.FIREWORKS) return

        val colors = if (mission.scope == MissionScope.PERSONAL) PERSONAL_COLORS else TEAM_COLORS
        val shapes = listOf(FireworkExplosion.Shape.LARGE_BALL, FireworkExplosion.Shape.STAR, FireworkExplosion.Shape.BURST)
        var index = 0
        around(ROCKETS) { x, z ->
            val explosion = FireworkExplosion(shapes[index++], colors, IntList.of(0xFFFFFF), true, true)
            val item = ItemStack(Items.FIREWORK_ROCKET)
            item.set(DataComponents.FIREWORKS, Fireworks(1, listOf(explosion)))
            level.addFreshEntity(HarmlessRocket(level, player.x + x * 1.5, player.y + 0.5, player.z + z * 1.5, item))
        }
    }

    private inline fun around(count: Int, action: (Double, Double) -> Unit) = repeat(count) {
        val angle = 2 * PI * it / count
        action(cos(angle), sin(angle))
    }

    /** Vanilla rockets with stars hurt everything near the explosion. This one bursts before vanilla would detonate it. */
    private class HarmlessRocket(level: Level, x: Double, y: Double, z: Double, item: ItemStack) : FireworkRocketEntity(level, x, y, z, item) {

        override fun tick() {
            if (tickCount >= FLIGHT_TICKS) burst() else super.tick()
        }

        override fun canHitEntity(target: Entity) = false

        override fun onHitBlock(result: BlockHitResult) = burst()

        override fun shouldBeSaved() = false

        private fun burst() {
            if (isRemoved) return
            level().broadcastEntityEvent(this, EntityEvent.FIREWORKS_EXPLODE)
            discard()
        }
    }

    private const val FLIGHT_TICKS = 18
}
