package io.github.playverse.mission.reward

import com.google.gson.JsonObject
import com.mojang.serialization.JsonOps
import io.github.playverse.mission.api.MissionOwner
import io.github.playverse.mission.api.Missions
import io.github.playverse.mission.api.Reward
import io.github.playverse.mission.api.RewardType
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import net.minecraft.util.GsonHelper
import net.minecraft.world.item.ItemStack

internal fun registerBuiltinRewards(register: (String, RewardType) -> Unit) {
    register("LEVEL") { json, _ ->
        val amount = amount(json)
        playerReward(Component.literal("레벨 $amount")) { it.giveExperienceLevels(amount) }
    }
    register("EXPERIENCE") { json, _ ->
        val amount = amount(json)
        playerReward(Component.literal("경험치 $amount")) { it.giveExperiencePoints(amount) }
    }
    register("ITEM") { json, registries ->
        val stack = ItemStack.CODEC.parse(registries.createSerializationContext(JsonOps.INSTANCE), json).getOrThrow(::IllegalArgumentException)
        playerReward(Component.empty().append(stack.hoverName).append(" ×${stack.count}")) { it.inventory.placeItemBackInInventory(stack.copy()) }
    }
    register("COMMAND") { json, _ ->
        val command = GsonHelper.getAsString(json, "command")
        val text = if (json.has("text")) Component.literal(GsonHelper.getAsString(json, "text")) else null
        playerReward(text) { player ->
            val source = player.createCommandSourceStack().withPermission(2).withSuppressedOutput()
            player.server.commands.performPrefixedCommand(source, command)
        }
    }
    register("POINT") { json, _ ->
        val amount = amount(json).toLong()
        object : Reward {
            override fun onComplete(owner: MissionOwner) = Missions.pointOwner(owner)?.let { Missions.addPoints(it, amount) } ?: Unit
            override fun describe() = Component.literal(if (Missions.hasPersonalPoints) "포인트 $amount" else "팀 포인트 $amount")
        }
    }
}

private fun amount(json: JsonObject): Int = GsonHelper.getAsInt(json, "amount").also { require(it > 0) { "amount must be positive" } }

private fun playerReward(text: Component?, action: (ServerPlayer) -> Unit) = object : Reward {
    override fun give(player: ServerPlayer) = action(player)
    override fun describe() = text
}
