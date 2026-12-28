package io.github.playverse.mission

import com.mojang.brigadier.arguments.IntegerArgumentType
import com.mojang.brigadier.arguments.LongArgumentType
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType
import io.github.playverse.mission.api.MissionOwner
import io.github.playverse.mission.api.MissionRecord
import io.github.playverse.mission.api.MissionScope
import io.github.playverse.mission.api.Missions
import io.github.playverse.mission.api.RecordKind
import net.minecraft.ChatFormatting
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands.argument
import net.minecraft.commands.Commands.literal
import net.minecraft.commands.SharedSuggestionProvider
import net.minecraft.commands.arguments.ResourceLocationArgument
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent
import net.minecraft.resources.ResourceLocation
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

/** Subcommands of `/missions` that run an event: switching folders, correcting points and looking up who did what. */
internal object MissionAdminCommand {

    private const val PAGE_SIZE = 10
    private const val ROOT = "/"
    private val TIME = DateTimeFormatter.ofPattern("MM-dd HH:mm").withZone(ZoneId.systemDefault())

    fun addTo(root: LiteralArgumentBuilder<CommandSourceStack>) {
        for ((name, isEnabled) in listOf("on" to true, "off" to false)) root.then(
            admin(name).then(
                argument("target", StringArgumentType.greedyString())
                    .suggests { _, builder -> SharedSuggestionProvider.suggest(listOf(ROOT) + Missions.folders + Missions.all.map { "${it.id}" }, builder) }
                    .executes { switch(it, isEnabled) }
            )
        )
        root.then(admin("tree").executes(::tree))
            .then(
                admin("complete").then(
                    argument("mission", ResourceLocationArgument.id())
                        .suggests { _, builder -> SharedSuggestionProvider.suggestResource(Missions.all.map { it.id }, builder) }
                        .then(
                            argument("who", StringArgumentType.word())
                                .suggests { context, builder ->
                                    val isPersonal = Missions.get(ResourceLocationArgument.getId(context, "mission"))?.scope == MissionScope.PERSONAL
                                    SharedSuggestionProvider.suggest(if (isPersonal) Missions.playerNames else teams(), builder)
                                }
                                .executes(::complete)
                        )
                )
            )
            .then(
                admin("points").then(
                    pointOwner().then(
                        argument("amount", LongArgumentType.longArg(-1_000_000_000, 1_000_000_000))
                            .executes { points(it, "") }
                            .then(argument("reason", StringArgumentType.greedyString()).executes { points(it, StringArgumentType.getString(it, "reason").trim()) })
                    )
                )
            )
            .then(
                admin("log").executes { log(it, null, 1) }
                    .then(literal("page").then(page().executes { log(it, null, it.page()) }))
                    .then(
                        literal("of").then(
                            argument("who", StringArgumentType.word())
                                .suggests { _, builder -> SharedSuggestionProvider.suggest(teams() + Missions.playerNames, builder) }
                                .executes { log(it, it.who(), 1) }
                                .then(page().executes { log(it, it.who(), it.page()) })
                        )
                    )
            )
            .then(admin("cancel").then(argument("number", IntegerArgumentType.integer(1)).executes(::cancel)))
        if (UniversalMission.hasTeams) root.then(
            admin("contributions").executes { context -> teams().forEach { contributions(context, it) }; 1 }
                .then(
                    argument("team", StringArgumentType.word()).suggests { _, builder -> SharedSuggestionProvider.suggest(teams(), builder) }
                        .executes { contributions(it, team(StringArgumentType.getString(it, "team"))) }
                )
        )
    }

    private fun admin(name: String) = literal(name).requires { it.hasPermission(2) }

    private fun page() = argument("page", IntegerArgumentType.integer(1))

    private fun pointOwner() = argument("who", StringArgumentType.word()).suggests { _, builder ->
        SharedSuggestionProvider.suggest(if (Missions.hasPersonalPoints) teams() + Missions.playerNames else teams(), builder)
    }

    private fun teams() = if (UniversalMission.hasTeams) TeamSupport.names() else emptyList()

    private fun switch(context: Context, isEnabled: Boolean): Int {
        val target = StringArgumentType.getString(context, "target").trim()
        val state = if (isEnabled) "켰습니다" else "껐습니다"
        if (':' in target) {
            val mission = ResourceLocation.tryParse(target)?.let(Missions::get) ?: fail("존재하지 않는 미션입니다: $target")
            Missions.setEnabled(mission, isEnabled)
            context.reply(Component.literal("'${mission.name}' 미션을 $state."), true)
            return 1
        }
        val folder = try {
            MissionFolders.normalize(target)
        } catch (_: IllegalArgumentException) {
            fail("폴더 이름이 너무 깁니다.")
        }
        val missions = Missions.all.filter { MissionFolders.contains(folder, it.folder) }
        if (missions.isEmpty()) fail("미션이 없는 폴더입니다: $target")
        Missions.setFolderEnabled(folder, isEnabled)
        context.reply(Component.literal("${if (folder.isEmpty()) "모든" else "'$folder' 폴더의"} 미션 ${missions.size}개를 $state."), true)
        return missions.size
    }

    private fun tree(context: Context): Int {
        if (Missions.all.isEmpty()) context.reply(Component.literal("미션이 없습니다."))
        showFolder(context, "", 0)
        return Missions.all.size
    }

    private fun showFolder(context: Context, folder: String, depth: Int) {
        for (child in Missions.folders.filter { it.substringBeforeLast('/', "") == folder }) {
            val missions = Missions.all.filter { MissionFolders.contains(child, it.folder) }
            val enabled = missions.count(Missions::isEnabled)
            val color = if (enabled == 0) ChatFormatting.GRAY else if (enabled == missions.size) ChatFormatting.GREEN else ChatFormatting.YELLOW
            context.reply(line(depth, "▼ ${child.substringAfterLast('/')} ($enabled/${missions.size} 켜짐)", color, enabled == missions.size, child))
            showFolder(context, child, depth + 1)
        }
        for (mission in Missions.all.filter { it.folder == folder }) {
            val isEnabled = Missions.isEnabled(mission)
            context.reply(line(depth, "${if (isEnabled) "●" else "○"} ${mission.name}", if (isEnabled) ChatFormatting.WHITE else ChatFormatting.GRAY, isEnabled, "${mission.id}"))
        }
    }

    private fun line(depth: Int, text: String, color: ChatFormatting, isEnabled: Boolean, target: String): Component =
        Component.literal("  ".repeat(depth)).append(Component.literal("$text ").withStyle(color))
            .append(button(if (isEnabled) "[끄기]" else "[켜기]", "/missions ${if (isEnabled) "off" else "on"} $target"))

    private fun complete(context: Context): Int {
        val id = ResourceLocationArgument.getId(context, "mission")
        val mission = Missions.get(id) ?: fail("존재하지 않는 미션입니다: $id")
        val name = StringArgumentType.getString(context, "who")
        val owner = if (mission.scope == MissionScope.PERSONAL) player(name) else MissionOwner.Team(team(name))
        if (!Missions.complete(mission, owner, context.source.textName)) fail("이미 완료한 미션입니다.")
        context.reply(Component.empty().append(MissionSync.displayName(owner)).append("의 '${mission.name}' 미션을 완료 처리했습니다. ").append(cancelButton(Missions.records.last())), true)
        return 1
    }

    private fun points(context: Context, reason: String): Int {
        val name = StringArgumentType.getString(context, "who")
        val owner = if (name in teams()) MissionOwner.Team(name) else if (Missions.hasPersonalPoints) player(name) else fail("존재하지 않는 팀입니다: $name")
        val before = Missions.getPoints(owner)
        Missions.addPoints(owner, LongArgumentType.getLong(context, "amount"), reason, context.source.textName)
        context.reply(Component.empty().append(MissionSync.displayName(owner)).append(" 포인트: $before → ${Missions.getPoints(owner)}"), true)
        return 1
    }

    private fun log(context: Context, who: Set<MissionOwner>?, page: Int): Int {
        val records = Missions.records.filter { who == null || it.isAbout(who) }
        if (records.isEmpty()) {
            context.reply(Component.literal("기록이 없습니다."))
            return 0
        }
        val pages = (records.size + PAGE_SIZE - 1) / PAGE_SIZE
        if (page > pages) fail("마지막 쪽은 ${pages}쪽입니다.")
        context.reply(Component.literal("===== 미션 기록 ($page/$pages) =====").withStyle(ChatFormatting.GOLD))
        records.asReversed().drop((page - 1) * PAGE_SIZE).take(PAGE_SIZE).forEach { context.reply(describe(it)) }
        return records.size
    }

    private fun MissionRecord.isAbout(who: Set<MissionOwner>) =
        owner in who || pointOwner in who || contributions.keys.any { MissionOwner.Player(it) in who }

    private fun describe(record: MissionRecord): Component {
        val text = Component.literal("#${record.number} ${TIME.format(record.time)} ").withStyle(ChatFormatting.GRAY)
            .append(Component.empty().withStyle(ChatFormatting.WHITE).append(MissionSync.displayName(record.owner)))
        val title = record.title.ifEmpty { "점수 조정" }
        text.append(Component.literal(" $title").withStyle(ChatFormatting.YELLOW))
        if (record.points != 0L) text.append(Component.literal(" %+d".format(record.points)).withStyle(if (record.points > 0) ChatFormatting.GREEN else ChatFormatting.RED))
        if (record.owner is MissionOwner.Team && record.contributions.isNotEmpty()) {
            text.append(" (${record.contributions.entries.sortedByDescending { it.value }.joinToString { (player, points) -> "${nameOf(player)} $points" }})")
        }
        if (record.kind != RecordKind.COMPLETED && record.actor.isNotEmpty()) text.append(" [${if (record.kind == RecordKind.FORCED) "강제 완료" else "조정"}: ${record.actor}]")
        return text.append(" ").append(if (record.isCancelled) Component.literal("취소됨").withStyle(ChatFormatting.DARK_GRAY) else cancelButton(record))
    }

    private fun cancel(context: Context): Int {
        val number = IntegerArgumentType.getInteger(context, "number")
        val record = Missions.records.find { it.number == number } ?: fail("없는 기록입니다: #$number")
        if (!Missions.cancel(number)) fail("이미 취소한 기록입니다: #$number")
        val owner = record.pointOwner ?: record.owner
        context.reply(Component.literal("#$number 기록을 취소했습니다. ").append(MissionSync.displayName(owner)).append(" 포인트: ${Missions.getPoints(owner)}"), true)
        return 1
    }

    private fun contributions(context: Context, team: String): Int {
        val owner = MissionOwner.Team(team)
        val contributions = Missions.getContributions(owner)
        context.reply(Component.literal("===== ").withStyle(ChatFormatting.GOLD).append(MissionSync.displayName(owner)).append(" 기여도 (총 ${Missions.getPoints(owner)}점) ====="))
        val members = contributions + TeamSupport.members(team).filter { it !in contributions }.associateWith { 0L }
        members.entries.forEachIndexed { index, (player, points) -> context.reply(Component.literal("${index + 1}. ${nameOf(player)} - ${points}점")) }
        return members.size
    }

    private fun nameOf(player: UUID) = MissionSync.displayName(MissionOwner.Player(player)).string

    private fun cancelButton(record: MissionRecord) = button("[취소]", "/missions cancel ${record.number}")

    /** Puts the command into the chat box, so that a wrong click does nothing yet. */
    private fun button(text: String, command: String): MutableComponent =
        Component.literal(text).withStyle { it.withColor(ChatFormatting.AQUA).withClickEvent(ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, command)) }

    private fun player(name: String) = MissionOwner.Player(Missions.playerNamed(name) ?: fail("접속한 적이 없는 플레이어입니다: $name"))

    private fun team(name: String): String = name.takeIf { it in teams() } ?: fail("존재하지 않는 팀입니다: $name")

    private fun Context.who(): Set<MissionOwner> {
        val name = StringArgumentType.getString(this, "who")
        val owners = listOfNotNull(MissionOwner.Team(name).takeIf { name in teams() }, Missions.playerNamed(name)?.let(MissionOwner::Player))
        return owners.toSet().ifEmpty { fail("존재하지 않는 팀이나 플레이어입니다: $name") }
    }

    private fun Context.page() = IntegerArgumentType.getInteger(this, "page")

    private fun Context.reply(message: Component, notifyAdmins: Boolean = false) = source.sendSuccess({ message }, notifyAdmins)

    private fun fail(message: String): Nothing = throw SimpleCommandExceptionType(Component.literal(message)).create()
}
