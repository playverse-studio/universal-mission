package io.github.playverse.mission.client

import com.mojang.blaze3d.platform.InputConstants
import io.github.playverse.mission.network.MissionSnapshot
import io.github.playverse.mission.network.MissionSnapshotPayload
import io.github.playverse.mission.network.MissionWatchPayload
import io.github.playverse.window.api.WidgetTypes
import io.github.playverse.window.api.Window
import io.github.playverse.window.api.Windows
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.client.resources.language.I18n
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation

// Only touch this class when Universal Window is installed.
internal object MissionScreen {

    private const val MIN_WIDTH = 520
    private const val MIN_HEIGHT = 360

    private val WINDOW = ResourceLocation.fromNamespaceAndPath("universal_mission", "missions")
    private val openKey = KeyMapping("key.universal_mission.open", InputConstants.KEY_G, "key.categories.universal_mission")
    private var window: Window? = null

    fun register() {
        WidgetTypes.register("universal_mission:missions", ::MissionListWidget)
        WidgetTypes.register("universal_mission:rankings", ::RankingsWidget)
        Windows.register(WINDOW, ::setUp)
        KeyBindingHelper.registerKeyBinding(openKey)
        ClientTickEvents.END_CLIENT_TICK.register { client ->
            while (openKey.consumeClick()) if (client.screen == null) request(client)
        }
        ClientPlayNetworking.registerGlobalReceiver(MissionSnapshotPayload.TYPE) { payload, _ ->
            if (payload.open && window == null) Windows.open(WINDOW)
            window?.show(payload.snapshot)
        }
    }

    private fun request(client: Minecraft) {
        if (ClientPlayNetworking.canSend(MissionWatchPayload.TYPE)) Windows.open(WINDOW)
        else client.player?.displayClientMessage(Component.translatable("universal_mission.unavailable"), true)
    }

    private fun setUp(window: Window) {
        this.window = window
        window.onClick("edit", MissionEditor::request)
        window.onClick("smaller") { resize(window, -ClientSettings.SIZE_STEP) }
        window.onClick("larger") { resize(window, ClientSettings.SIZE_STEP) }
        window.onClose {
            this.window = null
            watch(false)
        }
        resize(window, 0)
        watch(true)
    }

    private fun watch(isWatching: Boolean) {
        if (ClientPlayNetworking.canSend(MissionWatchPayload.TYPE)) ClientPlayNetworking.send(MissionWatchPayload(isWatching))
    }

    private fun resize(window: Window, change: Int) {
        val screen = Minecraft.getInstance().window
        val room = minOf(screen.width / MIN_WIDTH.toDouble(), screen.height / MIN_HEIGHT.toDouble()) / (screen.guiScale / 2)
        val maxSize = (room * 10).toInt().coerceAtLeast(10) * 10
        if (change != 0) ClientSettings.screenSize = (window.scale + change).coerceAtMost(maxSize)
        window.scale = ClientSettings.screenSize.coerceAtMost(maxSize)
        window.setText("size", I18n.get("universal_mission.size", window.scale))
    }

    private fun Window.show(snapshot: MissionSnapshot) {
        val team = snapshot.team
        setVisible("points", snapshot.hasPersonalPoints)
        setText("points", I18n.get("universal_mission.points.personal", "%,d".format(snapshot.points)))
        setVisible("team_points", team != null)
        if (team != null) setText("team_points", I18n.get("universal_mission.points.team", team.name.string, "%,d".format(team.points)))
        setVisible("edit", snapshot.canEdit)
        setVisible("team_page", snapshot.hasTeams)
        val (teamMissions, missions) = snapshot.missions.partition { it.isTeam }
        set("personal", MissionList(missions, "universal_mission.empty.missions"))
        set("team", MissionList(teamMissions, if (team == null) "universal_mission.empty.team" else "universal_mission.empty.missions"))
        val personal = Ranking("universal_mission.ranking.personal", snapshot.playerRanking)
        set("rankings", Rankings(if (!snapshot.hasTeams) listOf(personal) else listOfNotNull(Ranking("universal_mission.ranking.team", snapshot.teamRanking), personal.takeIf { snapshot.hasPersonalPoints })))
    }
}
