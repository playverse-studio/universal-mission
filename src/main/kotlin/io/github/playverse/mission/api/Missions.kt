package io.github.playverse.mission.api

import io.github.playverse.mission.MissionLoader
import io.github.playverse.mission.MissionStorage
import io.github.playverse.mission.TeamSupport
import io.github.playverse.mission.UniversalMission
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import java.util.UUID

/**
 * Loaded missions, and the progress and points of players and teams.
 *
 * Progress and points are saved together with the world. Except for [progress], all members must be used on the server
 * thread while a server is running.
 */
object Missions {

    private var missions: Map<ResourceLocation, Mission<*>> = emptyMap()
    private var missionsByType: Map<MissionType<*>, List<Mission<*>>> = emptyMap()
    private var server: MinecraftServer? = null
    private var storage: MissionStorage? = null

    private val data: MissionStorage.Data
        get() = checkNotNull(storage) { "Missions can only be used while a server is running" }.data

    /** All loaded missions. */
    @JvmStatic
    val all: Collection<Mission<*>>
        get() = missions.values

    /** Returns the mission with the given ID, or `null` if there is none. */
    @JvmStatic
    fun get(id: ResourceLocation): Mission<*>? = missions[id]

    /**
     * Advances every matching mission of the given type for a player and their team. Can be called from any thread.
     *
     * @param type the type whose objective was met
     * @param player the player who met it
     * @param subject what the player acted on
     * @param amount how many times the objective was met
     */
    @JvmStatic
    @JvmOverloads
    fun <T : Any> progress(type: MissionType<T>, player: ServerPlayer, subject: T, amount: Int = 1) {
        if (!player.server.isSameThread) {
            player.server.execute { progress(type, player, subject, amount) }
            return
        }
        if (amount <= 0 || storage == null) return
        for (mission in missionsByType[type].orEmpty()) {
            @Suppress("UNCHECKED_CAST")
            if ((mission as Mission<T>).matches(subject)) ownerFor(mission, player.uuid)?.let { advance(mission, it, amount) }
        }
    }

    /** Returns how far [owner] is towards [Mission.count], which is reached once a non-repeatable mission is completed. */
    @JvmStatic
    fun getProgress(mission: Mission<*>, owner: MissionOwner): Int =
        if (isCompleted(mission, owner)) mission.count else data.progress[owner.key]?.get(mission.id.toString()) ?: 0

    /** Returns whether [owner] has completed the mission. Always `false` for repeatable missions. */
    @JvmStatic
    fun isCompleted(mission: Mission<*>, owner: MissionOwner): Boolean =
        !mission.repeatable && mission.id.toString() in data.completed[owner.key].orEmpty()

    /** Clears the progress and completion of one mission for everyone. Rewards already earned are kept. */
    @JvmStatic
    fun reset(mission: Mission<*>) {
        val id = mission.id.toString()
        data.progress.values.forEach { it.remove(id) }
        data.completed.values.forEach { it.remove(id) }
    }

    /** Clears the progress, completions and points of everyone. Rewards waiting for offline players are kept. */
    @JvmStatic
    fun resetAll() {
        data.progress.clear()
        data.completed.clear()
        data.points.clear()
    }

    /** Returns the points of a player or team. */
    @JvmStatic
    fun getPoints(owner: MissionOwner): Long = data.points[owner.key] ?: 0

    /** Adds points to a player or team. A negative [amount] takes points away, down to zero. */
    @JvmStatic
    fun addPoints(owner: MissionOwner, amount: Long) {
        data.points[owner.key] = (getPoints(owner) + amount).coerceAtLeast(0)
    }

    /** Returns the owners of the given scope who have points, highest first. */
    @JvmStatic
    fun getRanking(scope: MissionScope): List<MissionOwner> = data.points.entries
        .filter { it.value > 0 && it.key.startsWith(scope.keyPrefix) }
        .sortedByDescending { it.value }
        .map { (key, _) ->
            val id = key.removePrefix(scope.keyPrefix)
            if (scope == MissionScope.TEAM) MissionOwner.Team(id) else MissionOwner.Player(UUID.fromString(id))
        }

    internal fun register() {
        ServerLifecycleEvents.SERVER_STARTING.register { server ->
            this.server = server
            storage = MissionStorage(server)
            load(server)
        }
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register { server, _, success -> if (success) load(server) }
        ServerLifecycleEvents.AFTER_SAVE.register { _, _, _ -> storage?.save() }
        ServerLifecycleEvents.SERVER_STOPPED.register {
            storage?.save()
            storage = null
            server = null
            missions = emptyMap()
            missionsByType = emptyMap()
        }
        ServerPlayConnectionEvents.JOIN.register { handler, _, server ->
            server.execute { if (!handler.player.hasDisconnected()) welcome(handler.player) }
        }
    }

    internal fun forget(team: MissionOwner.Team) {
        data.progress.remove(team.key)
        data.completed.remove(team.key)
        data.points.remove(team.key)
    }

    internal fun ownerFor(mission: Mission<*>, player: UUID): MissionOwner? = when (mission.scope) {
        MissionScope.PERSONAL -> MissionOwner.Player(player)
        MissionScope.TEAM -> if (UniversalMission.hasTeams) TeamSupport.teamOf(player) else null
    }

    internal fun accountName(player: UUID): String = data.names[player] ?: player.toString()

    private val MissionScope.keyPrefix: String
        get() = "${name.lowercase()}:"

    private val MissionOwner.key: String
        get() = when (this) {
            is MissionOwner.Player -> MissionScope.PERSONAL.keyPrefix + uuid
            is MissionOwner.Team -> MissionScope.TEAM.keyPrefix + name
        }

    private fun load(server: MinecraftServer) {
        missions = MissionLoader.load(server)
        missionsByType = missions.values.groupBy { it.type }
    }

    private fun advance(mission: Mission<*>, owner: MissionOwner, amount: Int) {
        if (isCompleted(mission, owner)) return
        val id = mission.id.toString()
        val progress = data.progress.getOrPut(owner.key) { linkedMapOf() }
        val total = (progress[id] ?: 0) + amount.toLong()
        if (total < mission.count) {
            progress[id] = total.toInt()
            return
        }
        if (mission.repeatable) {
            progress[id] = (total % mission.count).toInt()
            repeat((total / mission.count).toInt()) { complete(mission, owner) }
        } else {
            progress.remove(id)
            data.completed.getOrPut(owner.key) { linkedSetOf() }.add(id)
            complete(mission, owner)
        }
    }

    private fun complete(mission: Mission<*>, owner: MissionOwner) {
        val players = when (owner) {
            is MissionOwner.Player -> listOf(owner.uuid)
            is MissionOwner.Team -> TeamSupport.members(owner.name)
        }
        for (reward in mission.rewards) safely(mission) { reward.onComplete(owner) }
        for (uuid in players) {
            val player = server?.playerList?.getPlayer(uuid)
            if (player == null) data.pending.getOrPut(uuid) { mutableListOf() }.add(mission.id.toString())
            else giveRewards(mission, player)
        }
        MissionEvents.COMPLETED.invoker().onCompleted(mission, owner)
    }

    private fun welcome(player: ServerPlayer) {
        data.names[player.uuid] = player.gameProfile.name
        val pending = data.pending.remove(player.uuid) ?: return
        val (known, unknown) = pending.partition { get(ResourceLocation.parse(it)) != null }
        if (unknown.isNotEmpty()) data.pending[player.uuid] = unknown.toMutableList()
        known.forEach { giveRewards(get(ResourceLocation.parse(it))!!, player) }
    }

    private fun giveRewards(mission: Mission<*>, player: ServerPlayer) {
        val label = if (mission.scope == MissionScope.TEAM) "[팀 미션]" else "[미션]"
        player.sendSystemMessage(
            Component.literal("$label ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal(mission.name).withStyle(ChatFormatting.YELLOW))
                .append(Component.literal(" 완료!").withStyle(ChatFormatting.GREEN))
        )
        for (reward in mission.rewards) safely(mission) { reward.give(player) }
    }

    private inline fun safely(mission: Mission<*>, action: () -> Unit) {
        try {
            action()
        } catch (e: Exception) {
            UniversalMission.LOGGER.error("Failed to give a reward of mission {}", mission.id, e)
        }
    }
}
