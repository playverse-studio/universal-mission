package io.github.playverse.mission.api

import io.github.playverse.mission.Celebration
import io.github.playverse.mission.Exploration
import io.github.playverse.mission.MissionLoader
import io.github.playverse.mission.MissionStorage
import io.github.playverse.mission.TeamSupport
import io.github.playverse.mission.UniversalMission
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents
import net.minecraft.ChatFormatting
import net.minecraft.core.RegistryAccess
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

    /**
     * Whether players have points of their own. If `false`, points from personal missions go to the player's team, and
     * personal points and rankings are hidden. Set this from a mod initializer. Has no effect without Universal Team.
     */
    @JvmStatic
    var hasPersonalPoints: Boolean = true
        get() = field || !UniversalMission.hasTeams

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
            if ((mission as Mission<T>).matches(subject)) advance(mission, player, subject, amount)
        }
    }

    /**
     * Returns how far [owner] is towards [Mission.count], which is reached once a non-repeatable mission is completed.
     *
     * For [MissionScope.COOP] missions and a team, returns how many members have finished, towards [Mission.members].
     */
    @JvmStatic
    fun getProgress(mission: Mission<*>, owner: MissionOwner): Int {
        val goal = if (mission.scope == MissionScope.COOP) mission.members else mission.count
        if (isCompleted(mission, owner)) return goal
        val progress = if (mission.scope == MissionScope.COOP && owner is MissionOwner.Team) finishedMembers(mission, owner) else recorded(mission, owner.key)
        return progress.coerceAtMost(goal)
    }

    /** Returns whether [owner] has completed the mission. Always `false` for repeatable missions. */
    @JvmStatic
    fun isCompleted(mission: Mission<*>, owner: MissionOwner): Boolean = !mission.repeatable && isRecorded(mission, owner.key)

    /**
     * Remembers [key] for a player or team, and returns `true` if it was not known yet. Forgotten by [resetAll].
     *
     * Use this for objectives that depend on what an owner has done before any mission existed.
     *
     * @param set separates keys with different meanings
     */
    @JvmStatic
    fun remember(owner: MissionOwner, set: ResourceLocation, key: String): Boolean =
        data.seen.getOrPut(owner.key) { linkedMapOf() }.getOrPut("$set") { linkedSetOf() }.add(key)

    /** Clears the progress and completion of one mission for everyone. Rewards already earned are kept. */
    @JvmStatic
    fun reset(mission: Mission<*>) {
        val id = mission.id.toString()
        data.progress.values.forEach { it.remove(id) }
        data.seen.values.forEach { it.remove(id) }
        data.completed.values.forEach { it.remove(id) }
        Exploration.forget()
    }

    /** Clears the progress, completions and points of everyone. Rewards waiting for offline players are kept. */
    @JvmStatic
    fun resetAll() {
        data.progress.clear()
        data.seen.clear()
        Exploration.forget()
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
        for (saved in listOf(data.progress, data.seen, data.completed)) {
            saved.keys.removeIf { it == team.key || it.startsWith(memberPrefix(team)) }
        }
        data.points.remove(team.key)
    }

    internal fun ownerFor(mission: Mission<*>, player: UUID): MissionOwner? = when (mission.scope) {
        MissionScope.PERSONAL -> MissionOwner.Player(player)
        MissionScope.TEAM, MissionScope.COOP -> teamOf(player)
    }

    internal fun teamOf(player: UUID): MissionOwner.Team? = if (UniversalMission.hasTeams) TeamSupport.teamOf(player) else null

    internal fun pointOwner(owner: MissionOwner): MissionOwner? =
        if (owner is MissionOwner.Player && !hasPersonalPoints) teamOf(owner.uuid) else owner

    internal fun isUsed(type: MissionType<*>): Boolean = type in missionsByType

    internal val registries: RegistryAccess
        get() = checkNotNull(server) { "Missions can only be used while a server is running" }.registryAccess()

    internal fun memberProgress(mission: Mission<*>, team: MissionOwner.Team, player: UUID): Int {
        val key = memberKey(team, player)
        return if (isRecorded(mission, key)) mission.count else recorded(mission, key).coerceAtMost(mission.count)
    }

    internal fun accountName(player: UUID): String = data.names[player] ?: player.toString()

    private val MissionScope.keyPrefix: String
        get() = "${name.lowercase()}:"

    private val MissionOwner.key: String
        get() = when (this) {
            is MissionOwner.Player -> MissionScope.PERSONAL.keyPrefix + uuid
            is MissionOwner.Team -> MissionScope.TEAM.keyPrefix + name
        }

    internal fun load(server: MinecraftServer) {
        missions = MissionLoader.load(server)
        missionsByType = missions.values.groupBy { it.type }
        Exploration.forget()
    }

    private fun <T : Any> advance(mission: Mission<T>, player: ServerPlayer, subject: T, amount: Int) {
        val owner = ownerFor(mission, player.uuid) ?: return
        if (isCompleted(mission, owner)) return
        val key = if (mission.scope == MissionScope.COOP) memberKey(owner as MissionOwner.Team, player.uuid) else owner.key
        if (mission.scope == MissionScope.COOP && isRecorded(mission, key)) return

        val id = mission.id.toString()
        val total = record(mission, key, subject, amount) ?: return
        if (total < mission.count) return
        if (mission.repeatable) {
            data.progress.getValue(key)[id] = (total % mission.count).toInt()
            repeat((total / mission.count).toInt()) { complete(mission, owner) }
        } else {
            data.progress[key]?.remove(id)
            data.seen[key]?.remove(id)
            data.completed.getOrPut(key) { linkedSetOf() }.add(id)
            if (mission.scope == MissionScope.COOP) {
                val finished = finishedMembers(mission, owner as MissionOwner.Team)
                announceMember(mission, owner, player, finished)
                if (finished < mission.members) return
                data.completed.getOrPut(owner.key) { linkedSetOf() }.add(id)
            }
            complete(mission, owner)
        }
        playersOf(owner).mapNotNull { server?.playerList?.getPlayer(it) }.forEach { Celebration.play(mission, it) }
    }

    /** Returns the new progress, or `null` if [subject] had already been counted. */
    private fun <T : Any> record(mission: Mission<T>, key: String, subject: T, amount: Int): Long? {
        val id = mission.id.toString()
        if (mission.distinct) {
            val seen = data.seen.getOrPut(key) { linkedMapOf() }.getOrPut(id) { linkedSetOf() }
            return if (seen.add((mission.type as DistinctMissionType<T>).distinctKey(subject))) seen.size.toLong() else null
        }
        val progress = data.progress.getOrPut(key) { linkedMapOf() }
        val total = (progress[id] ?: 0) + amount.toLong()
        progress[id] = total.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        return total
    }

    private fun recorded(mission: Mission<*>, key: String): Int {
        val id = mission.id.toString()
        return if (mission.distinct) data.seen[key]?.get(id)?.size ?: 0 else data.progress[key]?.get(id) ?: 0
    }

    private fun isRecorded(mission: Mission<*>, key: String) = mission.id.toString() in data.completed[key].orEmpty()

    private fun memberPrefix(team: MissionOwner.Team) = "coop:${team.name}/"

    private fun memberKey(team: MissionOwner.Team, player: UUID) = memberPrefix(team) + player

    private fun finishedMembers(mission: Mission<*>, team: MissionOwner.Team): Int {
        val prefix = memberPrefix(team)
        val id = mission.id.toString()
        return data.completed.count { (key, completed) -> key.startsWith(prefix) && id in completed }
    }

    private fun announceMember(mission: Mission<*>, team: MissionOwner.Team, player: ServerPlayer, finished: Int) {
        val message = Component.literal("[협력 미션] ").withStyle(ChatFormatting.AQUA)
            .append(Component.literal("${mission.name} ").withStyle(ChatFormatting.YELLOW))
            .append(Component.empty().withStyle(ChatFormatting.WHITE).append(player.displayName ?: player.name).append(" 달성 ($finished/${mission.members}명)"))
        for (uuid in playersOf(team)) server?.playerList?.getPlayer(uuid)?.sendSystemMessage(message)
    }

    private fun playersOf(owner: MissionOwner): Collection<UUID> = when (owner) {
        is MissionOwner.Player -> listOf(owner.uuid)
        is MissionOwner.Team -> TeamSupport.members(owner.name)
    }

    private fun complete(mission: Mission<*>, owner: MissionOwner) {
        for (reward in mission.rewards) safely(mission) { reward.onComplete(owner) }
        for (uuid in playersOf(owner)) {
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
        val label = when (mission.scope) {
            MissionScope.PERSONAL -> "[미션]"
            MissionScope.TEAM -> "[팀 미션]"
            MissionScope.COOP -> "[협력 미션]"
        }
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
