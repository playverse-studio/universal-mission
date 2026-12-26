package io.github.playverse.mission

import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.context.CommandContext
import io.github.playverse.mission.api.MissionOwner
import io.github.playverse.mission.api.MissionScope
import io.github.playverse.mission.api.Missions
import net.minecraft.ChatFormatting
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands.argument
import net.minecraft.commands.Commands.literal
import net.minecraft.commands.SharedSuggestionProvider
import net.minecraft.commands.arguments.ResourceLocationArgument
import net.minecraft.network.chat.Component
import java.util.UUID

private typealias Context = CommandContext<CommandSourceStack>

internal object MissionCommand {

    private const val RANKING_SIZE = 10

    fun register(dispatcher: CommandDispatcher<CommandSourceStack>) {
        for (name in listOf("missions", "미션")) {
            dispatcher.register(
                literal(name)
                    .executes(::list)
                    .then(literal("rank").executes(::rank))
                    .then(literal("edit").requires { it.hasPermission(2) }.executes(::edit))
                    .then(
                        literal("reset").requires { it.hasPermission(2) }.then(
                            argument("mission", ResourceLocationArgument.id())
                                .suggests { _, builder -> SharedSuggestionProvider.suggestResource(Missions.all.map { it.id }, builder) }
                                .executes(::reset)
                        )
                    )
                    .then(literal("resetall").requires { it.hasPermission(2) }.executes(::resetAll))
            )
        }
    }

    private fun list(context: Context): Int {
        if (MissionSync.open(context.source.playerOrException)) return 1
        val player = context.source.playerOrException.uuid
        val personal = MissionOwner.Player(player)
        val team = Missions.teamOf(player)
        if (Missions.hasPersonalPoints) context.reply(Component.literal("내 포인트: ${Missions.getPoints(personal)}"))
        if (team != null) context.reply(Component.empty().append(TeamSupport.displayName(team.name)).append(" 포인트: ${Missions.getPoints(team)}"))
        showMissions(context, "개인 미션", MissionScope.PERSONAL, player)
        if (team != null) {
            showMissions(context, "팀 미션", MissionScope.TEAM, player)
            showMissions(context, "협력 미션", MissionScope.COOP, player)
        }
        return 1
    }

    private fun showMissions(context: Context, title: String, scope: MissionScope, player: UUID) {
        context.reply(Component.literal("===== $title =====").withStyle(ChatFormatting.GOLD))
        val views = Missions.all.filter { it.scope == scope }.mapNotNull { mission -> MissionView.of(mission, player)?.let { mission to it } }
        if (views.isEmpty()) context.reply(Component.literal("미션이 없습니다."))
        for ((mission, view) in views) {
            val members = if (scope == MissionScope.COOP) " (달성 ${view.finishedMembers}/${mission.members}명)" else ""
            val progress = if (view.isCompleted) "완료" else "${view.progress}/${mission.count}$members"
            context.reply(Component.literal("${mission.name} - $progress").withStyle(if (view.isCompleted) ChatFormatting.GREEN else ChatFormatting.WHITE))
        }
    }

    private fun edit(context: Context): Int {
        if (MissionEditing.open(context.source.playerOrException)) return 1
        context.source.sendFailure(Component.literal("미션 에디터를 쓰려면 클라이언트에 ModernUI가 필요합니다."))
        return 0
    }

    private fun rank(context: Context): Int {
        if (Missions.hasPersonalPoints) showRanking(context, "개인 순위", MissionScope.PERSONAL)
        if (UniversalMission.hasTeams) showRanking(context, "팀 순위", MissionScope.TEAM)
        return 1
    }

    private fun showRanking(context: Context, title: String, scope: MissionScope) {
        context.reply(Component.literal("===== $title =====").withStyle(ChatFormatting.GOLD))
        val owners = Missions.getRanking(scope).take(RANKING_SIZE)
        if (owners.isEmpty()) context.reply(Component.literal("포인트를 얻은 기록이 없습니다."))
        owners.forEachIndexed { index, owner ->
            context.reply(Component.literal("${index + 1}. ").append(MissionSync.displayName(owner)).append(" - ${Missions.getPoints(owner)}"))
        }
    }

    private fun reset(context: Context): Int {
        val id = ResourceLocationArgument.getId(context, "mission")
        val mission = Missions.get(id)
        if (mission == null) {
            context.source.sendFailure(Component.literal("존재하지 않는 미션입니다: $id"))
            return 0
        }
        Missions.reset(mission)
        context.reply(Component.literal("'${mission.name}' 미션을 초기화했습니다."), true)
        return 1
    }

    private fun resetAll(context: Context): Int {
        Missions.resetAll()
        context.reply(Component.literal("모든 미션 진행도와 포인트를 초기화했습니다."), true)
        return 1
    }

    private fun Context.reply(message: Component, notifyAdmins: Boolean = false) = source.sendSuccess({ message }, notifyAdmins)
}
