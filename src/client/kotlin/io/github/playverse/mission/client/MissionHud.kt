package io.github.playverse.mission.client

import com.mojang.blaze3d.platform.InputConstants
import io.github.playverse.mission.network.HudPayload
import io.github.playverse.mission.network.HudWatchPayload
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback
import net.minecraft.ChatFormatting
import net.minecraft.Util
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.player.LocalPlayer
import net.minecraft.locale.Language
import net.minecraft.network.chat.CommonComponents
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.ComponentUtils
import net.minecraft.network.chat.FormattedText
import net.minecraft.network.chat.Style
import net.minecraft.util.FormattedCharSequence
import net.minecraft.world.scores.DisplaySlot
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Shows what to do for the current missions on the right side, as a translucent panel. Does not need Modern UI. */
internal object MissionHud {

    private const val MIN_WIDTH = 120
    private const val MAX_WIDTH = 160
    private const val MAX_SCREEN_SHARE = 0.6F
    private const val MARGIN = 6
    private const val PADDING = 7
    private const val GAP = 10
    private const val TITLE_HEIGHT = 14
    private const val LINE_HEIGHT = 10
    private const val BAR_HEIGHT = 3
    private const val SPACING = 9
    private const val BACKGROUND = 0x90101318.toInt()
    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val MUTED = 0xFFB4BAC4.toInt()
    private const val REWARD = 0xFFFFD479.toInt()
    private const val TRACK = 0x30FFFFFF
    private const val OPAQUE = 0xFF000000.toInt()
    private const val DIVIDER = 0x1CFFFFFF

    private enum class Align { TOP, CENTER, BOTTOM }

    private class Area(val top: Int, val bottom: Int, val align: Align)

    private class Block(val entry: HudPayload.Entry, val name: FormattedCharSequence, val texts: List<FormattedCharSequence>, val reward: FormattedCharSequence?) {
        val height = LINE_HEIGHT * (1 + texts.size) + 1 + BAR_HEIGHT + if (reward == null) 0 else LINE_HEIGHT + 2
    }

    private val toggleKey = KeyMapping("key.universal_mission.hud", InputConstants.KEY_H, "key.categories.universal_mission")
    private val shrinkKey = KeyMapping("key.universal_mission.hud.shrink", InputConstants.KEY_LBRACKET, "key.categories.universal_mission")
    private val enlargeKey = KeyMapping("key.universal_mission.hud.enlarge", InputConstants.KEY_RBRACKET, "key.categories.universal_mission")
    private var entries = emptyList<HudPayload.Entry>()
    private var isWatching = false
    private val shownFractions = hashMapOf<Pair<String, Boolean>, Float>()
    private var lastRender = 0L

    fun register() {
        listOf(toggleKey, shrinkKey, enlargeKey).forEach(KeyBindingHelper::registerKeyBinding)
        ClientTickEvents.END_CLIENT_TICK.register(::tick)
        ClientPlayNetworking.registerGlobalReceiver(HudPayload.TYPE) { payload, _ -> if (isWatching) entries = payload.entries }
        ClientPlayConnectionEvents.JOIN.register { _, _, client -> client.execute(::clear) }
        ClientPlayConnectionEvents.DISCONNECT.register { _, client -> client.execute(::clear) }
        HudRenderCallback.EVENT.register { graphics, _ -> render(graphics) }
    }

    private fun tick(client: Minecraft) {
        while (toggleKey.consumeClick()) {
            ClientSettings.isHudEnabled = !ClientSettings.isHudEnabled
            val state = if (ClientSettings.isHudEnabled) "on" else "off"
            client.player?.displayClientMessage(Component.translatable("universal_mission.hud.$state"), true)
        }
        while (shrinkKey.consumeClick()) resize(client, -ClientSettings.SIZE_STEP)
        while (enlargeKey.consumeClick()) resize(client, ClientSettings.SIZE_STEP)
        if (client.player == null || isWatching == ClientSettings.isHudEnabled || !ClientPlayNetworking.canSend(HudWatchPayload.TYPE)) return
        clear()
        isWatching = ClientSettings.isHudEnabled
        ClientPlayNetworking.send(HudWatchPayload(isWatching))
    }

    private fun resize(client: Minecraft, change: Int) {
        ClientSettings.hudSize = (sizeOn(client.window.guiScaledWidth) + change).coerceAtMost(maxSizeOn(client.window.guiScaledWidth))
        client.player?.displayClientMessage(Component.translatable("universal_mission.hud.size", ClientSettings.hudSize), true)
    }

    private fun maxSizeOn(screenWidth: Int) = (screenWidth * MAX_SCREEN_SHARE / MAX_WIDTH * 10).toInt() * 10

    private fun sizeOn(screenWidth: Int) = ClientSettings.hudSize.coerceAtMost(maxSizeOn(screenWidth))

    private fun clear() {
        isWatching = false
        entries = emptyList()
        shownFractions.clear()
    }

    private fun render(graphics: GuiGraphics) {
        val client = Minecraft.getInstance()
        val player = client.player ?: return
        if (entries.isEmpty() || !ClientSettings.isHudEnabled || client.options.hideGui || client.debugOverlay.showDebugScreen()) return

        val font = client.font
        val width = (entries.maxOf { contentWidth(font, it) } + PADDING * 2).coerceIn(MIN_WIDTH, MAX_WIDTH)
        val textWidth = width - PADDING * 2
        val scale = sizeOn(graphics.guiWidth()) / 100F
        val area = areaFor(player, graphics.guiHeight(), scale)
        val blocks = fit(font, textWidth, area.bottom - area.top)
        val height = heightOf(blocks)
        val left = (graphics.guiWidth() / scale).toInt() - width - MARGIN
        val top = when (area.align) {
            Align.TOP -> area.top
            Align.CENTER -> (area.top + area.bottom - height) / 2
            Align.BOTTOM -> (area.bottom - height).coerceAtLeast(MARGIN)
        }

        val now = Util.getMillis()
        val easing = 1 - exp(-(now - lastRender) / 120F)
        lastRender = now

        graphics.pose().pushPose()
        graphics.pose().scale(scale, scale, 1F)
        roundRect(graphics, scale, left, top, width, height, 6, BACKGROUND)
        graphics.drawString(font, Component.translatable("universal_mission.title").withStyle(ChatFormatting.BOLD), left + PADDING, top + PADDING, WHITE)
        var y = top + PADDING + TITLE_HEIGHT
        blocks.forEachIndexed { index, block ->
            if (index > 0) graphics.fill(left + PADDING, y - SPACING / 2 - 1, left + width - PADDING, y - SPACING / 2, DIVIDER)
            renderBlock(graphics, font, block, scale, left + PADDING, y, textWidth, easing)
            y += block.height + SPACING
        }
        graphics.pose().popPose()
    }

    private fun heightOf(blocks: List<Block>) = PADDING * 2 + TITLE_HEIGHT + blocks.sumOf { it.height } + SPACING * (blocks.size - 1)

    private fun fit(font: Font, width: Int, maxHeight: Int): List<Block> {
        val compact = entries.map { blockOf(font, it, width, false) }
        val detailed = listOf(blockOf(font, entries.first(), width, true)) + compact.drop(1)
        return listOf(detailed, compact).firstNotNullOfOrNull { blocks ->
            (blocks.size downTo 1).map(blocks::take).firstOrNull { heightOf(it) <= maxHeight }
        } ?: compact.take(1)
    }

    private fun contentWidth(font: Font, entry: HudPayload.Entry): Int =
        maxOf(font.width(nameOf(entry)) + GAP + font.width(progressOf(entry)), font.width(objectiveOf(entry)))

    private fun blockOf(font: Font, entry: HudPayload.Entry, width: Int, isDetailed: Boolean): Block {
        val texts = when {
            entry.isCompleted -> emptyList()
            isDetailed -> wrap(font, objectiveOf(entry), width) + wrap(font, Component.literal(entry.description).withColor(MUTED), width)
            else -> listOf(shorten(font, objectiveOf(entry), width))
        }
        val reward = if (!isDetailed || entry.rewards.isEmpty()) null
        else shorten(font, Component.translatable("universal_mission.hud.rewards", ComponentUtils.formatList(entry.rewards, Component.literal(", "))).withColor(REWARD), width)
        return Block(entry, shorten(font, nameOf(entry), width - font.width(progressOf(entry)) - GAP), texts, reward)
    }

    private fun wrap(font: Font, text: Component, width: Int): List<FormattedCharSequence> {
        if (text.string.isBlank()) return emptyList()
        if (font.split(text, width).size <= 2) return font.split(text, width)
        val first = font.splitter.splitLines(text, width, Style.EMPTY).first()
        val rest = text.string.substring(first.string.length).trimStart()
        return listOf(Language.getInstance().getVisualOrder(first), shorten(font, Component.literal(rest).withStyle(text.style), width))
    }

    private fun shorten(font: Font, text: Component, width: Int): FormattedCharSequence {
        if (font.width(text) <= width) return text.visualOrderText
        val start = font.substrByWidth(text, width - font.width(CommonComponents.ELLIPSIS))
        return Language.getInstance().getVisualOrder(FormattedText.composite(start, CommonComponents.ELLIPSIS))
    }

    private fun areaFor(player: LocalPlayer, screenHeight: Int, scale: Float): Area {
        val area = screenAreaFor(player, screenHeight)
        return Area((area.top / scale).toInt(), (area.bottom / scale).toInt(), area.align)
    }

    private fun screenAreaFor(player: LocalPlayer, screenHeight: Int): Area {
        val scoreboard = player.scoreboard
        val teamSlot = scoreboard.getPlayersTeam(player.scoreboardName)?.let { DisplaySlot.teamColorToSlot(it.color) }
        val sidebar = teamSlot?.let(scoreboard::getDisplayObjective) ?: scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR)
            ?: return Area(screenHeight / 6, screenHeight * 5 / 6, Align.CENTER)

        // Where Gui.displayScoreboardSidebar draws it.
        val rows = scoreboard.listPlayerScores(sidebar).count { !it.isHidden }.coerceAtMost(15)
        val sidebarBottom = screenHeight / 2 + rows * 3
        val sidebarTop = sidebarBottom - rows * 9 - 10

        val effects = player.activeEffects.filter { it.showIcon() }
        val effectRows = if (effects.any { !it.effect.value().isBeneficial }) 2 else if (effects.isNotEmpty()) 1 else 0
        val above = Area(effectRows * 26 + MARGIN, sidebarTop - MARGIN, Align.BOTTOM)
        val below = Area(sidebarBottom + MARGIN, screenHeight - MARGIN, Align.TOP)
        return if (above.bottom - above.top >= below.bottom - below.top) above else below
    }

    private fun nameOf(entry: HudPayload.Entry): Component {
        if (!entry.isTeam) return Component.literal(entry.name)
        val tag = if (entry.members == 0) Component.translatable("universal_mission.hud.team")
        else Component.translatable("universal_mission.hud.coop", entry.finishedMembers, entry.members)
        return tag.withColor(ClientSettings.teamColor).append(Component.literal(" ${entry.name}").withColor(WHITE))
    }

    private fun objectiveOf(entry: HudPayload.Entry): Component =
        Component.literal("» ").withColor(colorOf(entry)).append(Component.empty().append(entry.objective).withColor(WHITE))

    private fun progressOf(entry: HudPayload.Entry): Component =
        if (entry.isCompleted) Component.translatable("universal_mission.completed").withColor(colorOf(entry))
        else Component.literal("${entry.progress}/${entry.count}").withColor(MUTED)

    private fun colorOf(entry: HudPayload.Entry) = (if (entry.isTeam) ClientSettings.teamColor else ClientSettings.personalColor) or OPAQUE

    private fun renderBlock(graphics: GuiGraphics, font: Font, block: Block, scale: Float, x: Int, top: Int, width: Int, easing: Float) {
        val entry = block.entry
        val progress = progressOf(entry)
        graphics.drawString(font, block.name, x, top, WHITE)
        graphics.drawString(font, progress, x + width - font.width(progress), top, WHITE)
        var y = top + LINE_HEIGHT
        for (text in block.texts) {
            graphics.drawString(font, text, x, y, WHITE)
            y += LINE_HEIGHT
        }
        y++

        val target = if (entry.isCompleted) 1F else entry.progress.toFloat() / entry.count
        val key = entry.name to entry.isTeam
        val shown = shownFractions[key]?.let { it + (target - it) * easing } ?: target
        shownFractions[key] = shown
        roundRect(graphics, scale, x, y, width, BAR_HEIGHT, 2, TRACK)
        if (shown > 0) roundRect(graphics, scale, x, y, (width * shown).roundToInt().coerceAtLeast(3), BAR_HEIGHT, 2, colorOf(entry))
        block.reward?.let { graphics.drawString(font, it, x, y + BAR_HEIGHT + 3, WHITE) }
    }

    // Draws in screen pixels instead of GUI pixels to keep the corners smooth.
    private fun roundRect(graphics: GuiGraphics, hudScale: Float, x: Int, y: Int, width: Int, height: Int, radius: Int, color: Int) {
        val scale = Minecraft.getInstance().window.guiScale.toFloat() * hudScale
        val left = (x * scale).roundToInt()
        val top = (y * scale).roundToInt()
        val right = ((x + width) * scale).roundToInt()
        val bottom = ((y + height) * scale).roundToInt()
        val r = minOf((radius * scale).roundToInt(), (right - left) / 2, (bottom - top) / 2)
        graphics.pose().pushPose()
        graphics.pose().scale(1F / scale, 1F / scale, 1F)
        for (row in 0 until r) {
            val distance = r - row - 0.5F
            val inset = (r - sqrt(r * r - distance * distance)).roundToInt()
            graphics.fill(left + inset, top + row, right - inset, top + row + 1, color)
            graphics.fill(left + inset, bottom - row - 1, right - inset, bottom - row, color)
        }
        graphics.fill(left, top + r, right, bottom - r, color)
        graphics.pose().popPose()
    }
}
