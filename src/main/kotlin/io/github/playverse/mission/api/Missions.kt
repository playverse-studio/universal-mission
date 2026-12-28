package io.github.playverse.mission.api

import io.github.playverse.mission.Celebration
import io.github.playverse.mission.Exploration
import io.github.playverse.mission.MissionFolders
import io.github.playverse.mission.MissionLoader
import io.github.playverse.mission.MissionLog
import io.github.playverse.mission.MissionStorage
import io.github.playverse.mission.TeamSupport
import io.github.playverse.mission.UniversalMission
import io.github.playverse.mission.divide
import io.github.playverse.mission.key
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents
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
 * Progress is saved every few seconds, and completions and points almost at once, so that a crash does not lose them. Except for [progress], all members must be used on the server
 * thread while a server is running.
 */
object Missions {

    private var missions: Map<ResourceLocation, Mission<*>> = emptyMap()
    private var missionsByType: Map<MissionType<*>, List<Mission<*>>> = emptyMap()
    private var server: MinecraftServer? = null
    private var storage: MissionStorage? = null
    private var log: MissionLog? = null
    private var isChanged = false
    private var isUrgent = false
    private var isCompleting = false

    private const val URGENT_SAVE_TICKS = 20
    private const val SAVE_TICKS = 600

    private val data: MissionStorage.Data
        get() = checkNotNull(storage) { "Missions can only be used while a server is running" }.data

    /**
     * Whether players have points of their own. If `false`, points from personal missions go to the player's team, and
     * personal points and rankings are hidden. Set this from a mod initializer. Has no effect without Universal Team.
     */
    @JvmStatic
    var hasPersonalPoints: Boolean = true
        get() = field || !UniversalMission.hasTeams

    /** All loaded missions, including those that are off. */
    @JvmStatic
    val all: Collection<Mission<*>>
        get() = missions.values

    /** Returns the mission with the given ID, or `null` if there is none. */
    @JvmStatic
    fun get(id: ResourceLocation): Mission<*>? = missions[id]

    /** The folders of all missions and their parents, sorted by path and without the root. */
    @JvmStatic
    val folders: List<String>
        get() = missions.values.flatMap { MissionFolders.withParents(it.folder) }.filter { it.isNotEmpty() }.distinct().sorted()

    /** Returns whether the mission is on. While it is off, players do not see it and make no progress, but keep what they have. */
    @JvmStatic
    fun isEnabled(mission: Mission<*>): Boolean = isEnabled(mission.id, mission.folder)

    /** Turns a mission on or off, whatever its folder is set to. */
    @JvmStatic
    fun setEnabled(mission: Mission<*>, isEnabled: Boolean) = setEnabled(mission.id, isEnabled)

    /**
     * Turns everything in a folder and the folders inside on or off. Missions that are added to it later follow, too.
     *
     * @param folder the path, such as `Part 1/Catching`, or an empty string for all missions. The folder may still be empty
     * @throws IllegalArgumentException if the path contains a colon or is too long
     */
    @JvmStatic
    fun setFolderEnabled(folder: String, isEnabled: Boolean) {
        val path = MissionFolders.normalize(folder)
        MissionFolders.setFolder(data.switches, path, isEnabled, missions.values.filter { MissionFolders.contains(path, it.folder) }.map { it.id })
        switched()
    }

    /**
     * Advances every matching mission of the given type that is on for a player and their team. Can be called from any thread.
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
        data.seen.getOrPut(owner.key) { linkedMapOf() }.getOrPut("$set") { linkedSetOf() }.add(key).also { isChanged = true }

    /**
     * Completes a mission for a player or team no matter their progress, and gives the rewards. Works for missions that are off, too.
     *
     * @param actor who did this, for the log
     * @return `false` if it was already completed
     * @throws IllegalArgumentException if [owner] is a team but the mission is personal, or the other way around
     */
    @JvmStatic
    @JvmOverloads
    fun complete(mission: Mission<*>, owner: MissionOwner, actor: String = ""): Boolean {
        require((owner is MissionOwner.Player) == (mission.scope == MissionScope.PERSONAL)) { "${mission.id} cannot be completed by $owner" }
        if (isCompleted(mission, owner)) return false
        val weights = contributors(mission, owner)
        val id = mission.id.toString()
        forgetProgress(owner.key, id)
        if (!mission.repeatable) data.completed.getOrPut(owner.key) { linkedSetOf() }.add(id)
        complete(mission, owner, weights, RecordKind.FORCED, actor)
        celebrate(mission, owner)
        return true
    }

    /** Every completion and every change of points since the last [resetAll], oldest first. */
    @JvmStatic
    val records: List<MissionRecord>
        get() = requireLog().records

    /**
     * Takes back a record: its points are lost, or returned if it took points away. If it completed a mission, the mission can be
     * completed again. Items and other rewards that players already have are not taken away.
     *
     * @return `false` if there is no such record or it was already cancelled
     */
    @JvmStatic
    fun cancel(number: Int): Boolean {
        val record = records.find { it.number == number && !it.isCancelled } ?: return false
        val isLast = records.none { it.number > number && !it.isCancelled && it.mission == record.mission && it.owner == record.owner }
        requireLog().cancel(number)
        record.pointOwner?.let { changePoints(it, -record.points) }
        if (record.mission != null && isLast) undo(record.mission.toString(), record.owner)
        saveSoon()
        return true
    }

    /**
     * Returns how many points of a team each player earned, highest first. Includes players who left the team.
     *
     * The points of a team mission are divided by how much of it each player did, and those of a [MissionScope.COOP] mission equally
     * between the members who finished. Points given by [addPoints] or without any progress belong to nobody.
     */
    @JvmStatic
    fun getContributions(team: MissionOwner.Team): Map<UUID, Long> {
        val totals = hashMapOf<UUID, Long>()
        for (record in records) {
            if (record.isCancelled || record.pointOwner != team) continue
            record.contributions.forEach { (player, points) -> totals.merge(player, points, Long::plus) }
        }
        return totals.entries.sortedByDescending { it.value }.associate { it.key to it.value }
    }

    /** Clears the progress and completion of one mission for everyone. Rewards already earned are kept. */
    @JvmStatic
    fun reset(mission: Mission<*>) {
        val id = mission.id.toString()
        data.progress.values.forEach { it.remove(id) }
        data.seen.values.forEach { it.remove(id) }
        data.shares.values.forEach { it.remove(id) }
        data.completed.values.forEach { it.remove(id) }
        saveSoon()
        Exploration.forget()
    }

    /** Clears the progress, completions, points and records of everyone. Rewards waiting for offline players are kept. */
    @JvmStatic
    fun resetAll() {
        data.progress.clear()
        data.seen.clear()
        Exploration.forget()
        data.shares.clear()
        data.completed.clear()
        data.points.clear()
        requireLog().clear()
        saveSoon()
    }

    /** Returns the points of a player or team. */
    @JvmStatic
    fun getPoints(owner: MissionOwner): Long = data.points[owner.key] ?: 0

    /**
     * Adds points to a player or team. A negative [amount] takes points away, down to zero.
     *
     * @param reason what to show in the log. Rewards of a mission do not need one
     * @param actor who did this, for the log
     */
    @JvmStatic
    @JvmOverloads
    fun addPoints(owner: MissionOwner, amount: Long, reason: String = "", actor: String = "") {
        val change = changePoints(owner, amount)
        if (!isCompleting && change != 0L) requireLog().add(RecordKind.ADJUSTED, null, reason, owner, owner, change, emptyMap(), actor)
        saveSoon()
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
            log = MissionLog(server)
            load(server)
        }
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register { server, _, success -> if (success) load(server) }
        ServerLifecycleEvents.AFTER_SAVE.register { _, _, _ -> storage?.save() }
        ServerTickEvents.END_SERVER_TICK.register { server ->
            if (isUrgent && server.tickCount % URGENT_SAVE_TICKS == 0 || isChanged && server.tickCount % SAVE_TICKS == 0) {
                storage?.save()
                isUrgent = false
                isChanged = false
            }
        }
        ServerLifecycleEvents.SERVER_STOPPED.register {
            storage?.save()
            storage = null
            log = null
            server = null
            missions = emptyMap()
            missionsByType = emptyMap()
        }
        ServerPlayConnectionEvents.JOIN.register { handler, _, server ->
            server.execute { if (!handler.player.hasDisconnected()) welcome(handler.player) }
        }
    }

    internal fun forget(team: MissionOwner.Team) {
        for (saved in listOf(data.progress, data.seen, data.shares, data.completed)) {
            saved.keys.removeIf { it == team.key || it.startsWith(memberPrefix(team)) }
        }
        data.points.remove(team.key)
        // A new team with the same name must not take over the contributions.
        records.filter { it.pointOwner == team && !it.isCancelled }.forEach { requireLog().cancel(it.number) }
        saveSoon()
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

    internal fun playerNamed(name: String): UUID? = data.names.entries.find { it.value.equals(name, true) }?.key

    internal val playerNames: Collection<String>
        get() = data.names.values

    internal fun isEnabled(id: ResourceLocation, folder: String): Boolean = MissionFolders.isEnabled(data.switches, id, folder)

    internal fun setEnabled(id: ResourceLocation, isEnabled: Boolean) {
        MissionFolders.setMission(data.switches, id, isEnabled)
        switched()
    }

    internal fun load(server: MinecraftServer) {
        missions = MissionLoader.load(server)
        findEnabled()
    }

    private fun switched() {
        findEnabled()
        saveSoon()
    }

    private fun findEnabled() {
        missionsByType = missions.values.filter(::isEnabled).groupBy { it.type }
        Exploration.forget()
    }

    private fun requireLog(): MissionLog = checkNotNull(log) { "Missions can only be used while a server is running" }

    private fun saveSoon() {
        isUrgent = true
    }

    /** @return how much the points really changed */
    private fun changePoints(owner: MissionOwner, amount: Long): Long {
        val before = getPoints(owner)
        data.points[owner.key] = (before + amount).coerceAtLeast(0)
        return getPoints(owner) - before
    }

    private fun <T : Any> advance(mission: Mission<T>, player: ServerPlayer, subject: T, amount: Int) {
        val owner = ownerFor(mission, player.uuid) ?: return
        if (isCompleted(mission, owner)) return
        val key = if (mission.scope == MissionScope.COOP) memberKey(owner as MissionOwner.Team, player.uuid) else owner.key
        if (mission.scope == MissionScope.COOP && isRecorded(mission, key)) return

        val id = mission.id.toString()
        val total = record(mission, key, subject, amount) ?: return
        isChanged = true
        if (mission.scope == MissionScope.TEAM) {
            data.shares.getOrPut(key) { linkedMapOf() }.getOrPut(id) { linkedMapOf() }.merge(player.uuid, if (mission.distinct) 1 else amount, ::addCapped)
        }
        if (total < mission.count) return
        if (mission.repeatable) {
            val rest = (total % mission.count).toInt()
            val weights = contributors(mission, owner, player.uuid)
            data.progress.getValue(key)[id] = rest
            data.shares[key]?.put(id, if (rest == 0) linkedMapOf() else linkedMapOf(player.uuid to rest))
            repeat((total / mission.count).toInt()) { complete(mission, owner, weights) }
        } else {
            val weights = contributors(mission, owner, player.uuid)
            forgetProgress(key, id)
            data.completed.getOrPut(key) { linkedSetOf() }.add(id)
            saveSoon()
            if (mission.scope == MissionScope.COOP) {
                val finished = finishedMembers(mission, owner as MissionOwner.Team)
                announceMember(mission, owner, player, finished)
                if (finished < mission.members) return
                data.completed.getOrPut(owner.key) { linkedSetOf() }.add(id)
            }
            complete(mission, owner, if (mission.scope == MissionScope.COOP) contributors(mission, owner) else weights)
        }
        celebrate(mission, owner)
    }

    private fun celebrate(mission: Mission<*>, owner: MissionOwner) =
        playersOf(owner).mapNotNull { server?.playerList?.getPlayer(it) }.forEach { Celebration.play(mission, it) }

    private fun addCapped(a: Int, b: Int) = (a.toLong() + b).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

    /** How much each player did, compared to the others. Progress from before shares were counted goes to [fallback]. */
    private fun contributors(mission: Mission<*>, owner: MissionOwner, fallback: UUID? = null): Map<UUID, Int> = when (owner) {
        is MissionOwner.Player -> mapOf(owner.uuid to 1)
        is MissionOwner.Team -> {
            val id = mission.id.toString()
            if (mission.scope == MissionScope.COOP) {
                val prefix = memberPrefix(owner)
                data.completed.filter { (key, completed) -> key.startsWith(prefix) && id in completed }.keys.associate { UUID.fromString(it.removePrefix(prefix)) to 1 }
            } else data.shares[owner.key]?.get(id)?.toMap().orEmpty().ifEmpty { fallback?.let { mapOf(it to 1) }.orEmpty() }
        }
    }

    private fun forgetProgress(key: String, id: String) {
        data.progress[key]?.remove(id)
        data.seen[key]?.remove(id)
        data.shares[key]?.remove(id)
    }

    /** Makes a completed mission open again and drops its rewards for players who have not joined since. */
    private fun undo(id: String, owner: MissionOwner) {
        val keys = if (owner is MissionOwner.Team) data.completed.keys.filter { it.startsWith(memberPrefix(owner)) } + owner.key else listOf(owner.key)
        for (key in keys) if (data.completed[key]?.remove(id) == true) forgetProgress(key, id)
        playersOf(owner).forEach { data.pending[it]?.remove(id) }
        Exploration.forget()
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

    private fun complete(mission: Mission<*>, owner: MissionOwner, weights: Map<UUID, Int>, kind: RecordKind = RecordKind.COMPLETED, actor: String = "") {
        val pointOwner = pointOwner(owner)
        val before = pointOwner?.let(::getPoints) ?: 0
        isCompleting = true
        for (reward in mission.rewards) safely(mission) { reward.onComplete(owner) }
        isCompleting = false
        val points = (pointOwner?.let(::getPoints) ?: 0) - before
        requireLog().add(kind, mission.id, mission.name, owner, pointOwner, points, divide(points, weights), actor)
        saveSoon()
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
