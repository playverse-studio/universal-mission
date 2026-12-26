package io.github.playverse.mission

import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.context.CommandContext
import io.github.playverse.mission.api.MissionOwner
import io.github.playverse.mission.api.MissionScope
import io.github.playverse.mission.api.Missions
import io.github.playverse.nickname.api.Nicknames
import net.minecraft.ChatFormatting
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands.argument
import net.minecraft.commands.Commands.literal
import net.minecraft.commands.SharedSuggestionProvider
import net.minecraft.commands.arguments.ResourceLocationArgument
import net.minecraft.network.chat.Component

private typealias Context = CommandContext<CommandSourceStack>

internal object MissionCommand {

    private const val RANKING_SIZE = 10

    fun register(dispatcher: CommandDispatcher<CommandSourceStack>) {
        for (name in listOf("missions", "미션")) {
            dispatcher.register(
                literal(name)
                    .executes(::list)
                    .then(literal("rank").executes(::rank))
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
        val player = context.source.playerOrException.uuid
        val personal = MissionOwner.Player(player)
        val team = if (UniversalMission.hasTeams) TeamSupport.teamOf(player) else null
        val points = Component.literal("내 포인트: ${Missions.getPoints(personal)}")
        if (team != null) points.append(" / ").append(TeamSupport.displayName(team.name)).append(" 포인트: ${Missions.getPoints(team)}")
        context.reply(points)
        showMissions(context, "개인 미션", MissionScope.PERSONAL, personal)
        if (team != null) showMissions(context, "팀 미션", MissionScope.TEAM, team)
        return 1
    }

    private fun showMissions(context: Context, title: String, scope: MissionScope, owner: MissionOwner) {
        context.reply(Component.literal("===== $title =====").withStyle(ChatFormatting.GOLD))
        val missions = Missions.all.filter { it.scope == scope }
        if (missions.isEmpty()) context.reply(Component.literal("미션이 없습니다."))
        for (mission in missions) {
            val done = Missions.isCompleted(mission, owner)
            val progress = if (done) "완료" else "${Missions.getProgress(mission, owner)}/${mission.count}"
            context.reply(Component.literal("${mission.name} - $progress").withStyle(if (done) ChatFormatting.GREEN else ChatFormatting.WHITE))
        }
    }

    private fun rank(context: Context): Int {
        showRanking(context, "개인 순위", MissionScope.PERSONAL)
        if (UniversalMission.hasTeams) showRanking(context, "팀 순위", MissionScope.TEAM)
        return 1
    }

    private fun showRanking(context: Context, title: String, scope: MissionScope) {
        context.reply(Component.literal("===== $title =====").withStyle(ChatFormatting.GOLD))
        val owners = Missions.getRanking(scope).take(RANKING_SIZE)
        if (owners.isEmpty()) context.reply(Component.literal("포인트를 얻은 기록이 없습니다."))
        owners.forEachIndexed { index, owner ->
            val name = when (owner) {
                is MissionOwner.Player -> Nicknames.displayNameOf(owner.uuid, Missions.accountName(owner.uuid))
                is MissionOwner.Team -> TeamSupport.displayName(owner.name)
            }
            context.reply(Component.literal("${index + 1}. ").append(name).append(" - ${Missions.getPoints(owner)}"))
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
