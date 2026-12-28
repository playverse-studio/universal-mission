package io.github.playverse.mission

import com.google.gson.Gson
import com.google.gson.JsonParseException
import io.github.playverse.mission.api.MissionOwner
import io.github.playverse.mission.api.MissionRecord
import io.github.playverse.mission.api.RecordKind
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.world.level.storage.LevelResource
import java.io.IOException
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Collections
import java.util.UUID
import kotlin.io.path.createParentDirectories
import kotlin.io.path.exists
import kotlin.io.path.moveTo
import kotlin.io.path.readText
import kotlin.io.path.writeText

/** Appends every record to `log.jsonl` at once, so that a crash cannot lose it. Cancelling appends a line too. */
internal class MissionLog(server: MinecraftServer) {

    private class Line(
        val cancel: Int? = null,
        val number: Int = 0,
        val time: Long = 0,
        val kind: RecordKind? = null,
        val mission: String? = null,
        val title: String = "",
        val owner: String = "",
        val pointOwner: String? = null,
        val points: Long = 0,
        val contributions: Map<UUID, Long> = emptyMap(),
        val actor: String = ""
    )

    private val file: Path = server.getWorldPath(LevelResource.ROOT).resolve(UniversalMission.MOD_ID).resolve("log.jsonl")
    private val mutableRecords = arrayListOf<MissionRecord>()
    private var isLineOpen = false

    val records: List<MissionRecord> = Collections.unmodifiableList(mutableRecords)

    init {
        if (file.exists()) load()
    }

    private fun load() {
        val text = try {
            file.readText()
        } catch (e: IOException) {
            UniversalMission.LOGGER.error("Failed to read {}", file, e)
            return
        }
        isLineOpen = text.isNotEmpty() && !text.endsWith('\n')
        for (line in text.lineSequence().filter(String::isNotBlank)) {
            try {
                read(GSON.fromJson(line, Line::class.java))
            } catch (e: JsonParseException) {
                UniversalMission.LOGGER.error("Skipping a broken line in {}: {}", file, line, e)
            } catch (e: IllegalArgumentException) {
                UniversalMission.LOGGER.error("Skipping a broken line in {}: {}", file, line, e)
            }
        }
    }

    private fun read(line: Line) {
        if (line.cancel != null) return markCancelled(line.cancel)
        mutableRecords += MissionRecord(
            line.number, Instant.ofEpochMilli(line.time), requireNotNull(line.kind), line.mission?.let(ResourceLocation::tryParse), line.title,
            ownerOf(line.owner), line.pointOwner?.let(::ownerOf), line.points, line.contributions, line.actor, false
        )
    }

    fun add(
        kind: RecordKind, mission: ResourceLocation?, title: String, owner: MissionOwner, pointOwner: MissionOwner?, points: Long,
        contributions: Map<UUID, Long>, actor: String
    ) {
        val number = (records.lastOrNull()?.number ?: 0) + 1
        val time = Instant.ofEpochMilli(System.currentTimeMillis())
        mutableRecords += MissionRecord(number, time, kind, mission, title, owner, pointOwner, points, contributions, actor, false)
        append(Line(null, number, time.toEpochMilli(), kind, mission?.toString(), title, owner.key, pointOwner?.key, points, contributions, actor))
    }

    fun cancel(number: Int) {
        markCancelled(number)
        append(Line(cancel = number))
    }

    /** Starts a new log and keeps the old file under another name. */
    fun clear() {
        mutableRecords.clear()
        if (!file.exists()) return
        try {
            file.moveTo(file.resolveSibling("log-${LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS"))}.jsonl"))
            isLineOpen = false
        } catch (e: IOException) {
            UniversalMission.LOGGER.error("Failed to move {}", file, e)
        }
    }

    private fun markCancelled(number: Int) {
        val index = mutableRecords.indexOfFirst { it.number == number }
        if (index >= 0) mutableRecords[index] = mutableRecords[index].copy(isCancelled = true)
    }

    private fun append(line: Line) {
        try {
            file.createParentDirectories()
            file.writeText((if (isLineOpen) "\n" else "") + GSON.toJson(line) + "\n", options = arrayOf(StandardOpenOption.CREATE, StandardOpenOption.APPEND))
            isLineOpen = false
        } catch (e: IOException) {
            UniversalMission.LOGGER.error("Failed to write {}", file, e)
        }
    }

    private companion object {
        val GSON = Gson()
    }
}

private const val PLAYER = "personal:"
private const val TEAM = "team:"

/** How an owner is written in save files. */
internal val MissionOwner.key: String
    get() = when (this) {
        is MissionOwner.Player -> PLAYER + uuid
        is MissionOwner.Team -> TEAM + name
    }

/** @throws IllegalArgumentException if [key] does not come from [MissionOwner.key] */
internal fun ownerOf(key: String): MissionOwner = when {
    key.startsWith(PLAYER) -> MissionOwner.Player(UUID.fromString(key.removePrefix(PLAYER)))
    key.startsWith(TEAM) -> MissionOwner.Team(key.removePrefix(TEAM))
    else -> throw IllegalArgumentException("Unknown owner: $key")
}

/** Divides [total] in proportion to [weights] without losing a point to rounding. */
internal fun divide(total: Long, weights: Map<UUID, Int>): Map<UUID, Long> {
    val sum = weights.values.sumOf { it.toLong() }
    if (total <= 0 || sum <= 0) return emptyMap()
    val shares = weights.mapValuesTo(linkedMapOf()) { (_, weight) -> Math.multiplyExact(total, weight.toLong()) / sum }
    val byRemainder = weights.entries.sortedByDescending { (_, weight) -> total * weight % sum }.map { it.key }
    repeat((total - shares.values.sum()).toInt()) { shares.merge(byRemainder[it], 1, Long::plus) }
    return shares
}
