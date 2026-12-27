package io.github.playverse.mission.client

import icyllis.modernui.R
import icyllis.modernui.text.TextUtils
import icyllis.modernui.view.Gravity
import icyllis.modernui.view.View
import icyllis.modernui.view.ViewGroup.LayoutParams.MATCH_PARENT
import icyllis.modernui.view.ViewGroup.LayoutParams.WRAP_CONTENT
import icyllis.modernui.widget.LinearLayout
import icyllis.modernui.widget.ProgressBar
import io.github.playverse.mission.network.MissionSnapshot
import io.github.playverse.window.api.Element
import io.github.playverse.window.api.Widget
import net.minecraft.client.resources.language.I18n
import net.minecraft.resources.ResourceLocation

internal data class MissionList(val entries: List<MissionSnapshot.Entry>, val emptyKey: String)

internal data class Ranking(val titleKey: String, val ranks: List<MissionSnapshot.Rank>)

internal data class Rankings(val rankings: List<Ranking>)

/** Shows the cards of a [MissionList], or a spinner until there is one. */
internal class MissionListWidget(element: Element) : Widget(element.context.column()) {

    private val context = element.context
    private val list = view as LinearLayout
    private val cards = mutableMapOf<ResourceLocation, MissionCard>()

    init {
        list.showLoading()
    }

    override fun setValue(value: Any) {
        value as MissionList
        val views = value.entries.sortedBy { it.isCompleted }.map { entry ->
            val card = cards[entry.id]?.takeIf { it.update(entry) } ?: MissionCard(context, entry)
            cards[entry.id] = card
            card.view
        }
        if (views.isNotEmpty() && views == (0 until list.childCount).map(list::getChildAt)) return
        list.removeAllViews()
        if (views.isEmpty()) list.showEmpty(value.emptyKey)
        views.forEachIndexed { index, view -> list.addSpaced(view, if (index == 0) 0 else 8) }
    }
}

/** Shows [Rankings] below each other. */
internal class RankingsWidget(element: Element) : Widget(element.context.column()) {

    private val context = element.context
    private val list = view as LinearLayout
    private var shown: Rankings? = null

    init {
        list.showLoading()
    }

    override fun setValue(value: Any) {
        value as Rankings
        if (value == shown) return
        shown = value
        list.removeAllViews()
        value.rankings.forEachIndexed { index, ranking ->
            list.addSpaced(context.label(R.attr.textAppearanceTitleSmall, R.attr.colorPrimary, I18n.get(ranking.titleKey)), if (index == 0) 0 else 24)
            if (ranking.ranks.isEmpty()) list.showEmpty("universal_mission.empty.ranking")
            ranking.ranks.forEach { list.addSpaced(row(it), 4) }
        }
    }

    private fun row(rank: MissionSnapshot.Rank): View {
        val row = context.row()
        row.setPadding(row.dp(12), row.dp(8), row.dp(16), row.dp(8))
        if (rank.isSelf) row.fill(R.attr.colorSecondaryContainer, 12)
        val textColor = if (rank.isSelf) R.attr.colorOnSecondaryContainer else R.attr.colorOnSurface

        val isTop = rank.position <= 3
        val position = context.label(R.attr.textAppearanceTitleSmall, if (isTop) R.attr.colorOnPrimary else R.attr.colorOnSurfaceVariant, rank.position.toString())
        position.gravity = Gravity.CENTER
        position.fill(if (isTop) R.attr.colorPrimary else R.attr.colorSurfaceContainerHighest, 16)
        row.addView(position, LinearLayout.LayoutParams(row.dp(32), row.dp(32)))

        val name = context.label(R.attr.textAppearanceBodyLarge, textColor, rank.name.string)
        name.setSingleLine()
        name.ellipsize = TextUtils.TruncateAt.END
        val params = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
        params.marginStart = row.dp(16)
        params.marginEnd = row.dp(16)
        row.addView(name, params)
        row.addView(context.label(R.attr.textAppearanceTitleMedium, textColor, "%,d".format(rank.points)))
        return row
    }
}

private fun LinearLayout.showLoading() {
    val params = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
    params.gravity = Gravity.CENTER_HORIZONTAL
    params.topMargin = dp(48)
    addView(ProgressBar(context).also { it.isIndeterminate = true }, params)
}

private fun LinearLayout.showEmpty(key: String) {
    val text = context.label(R.attr.textAppearanceBodyLarge, R.attr.colorOnSurfaceVariant, I18n.get(key))
    text.gravity = Gravity.CENTER
    text.setPadding(0, dp(32), 0, dp(32))
    addView(text, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
}
