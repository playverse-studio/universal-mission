package io.github.playverse.mission.client

import icyllis.modernui.R
import icyllis.modernui.core.Context
import icyllis.modernui.view.View
import icyllis.modernui.view.ViewGroup.LayoutParams.MATCH_PARENT
import icyllis.modernui.view.ViewGroup.LayoutParams.WRAP_CONTENT
import icyllis.modernui.widget.LinearLayout
import icyllis.modernui.widget.ProgressBar
import io.github.playverse.mission.network.MissionSnapshot
import net.minecraft.client.resources.language.I18n

internal class MissionCard(private val context: Context, private var entry: MissionSnapshot.Entry) {

    private val progressText = context.label(R.attr.textAppearanceLabelLarge, R.attr.colorOnSurfaceVariant)
    private val members = context.pill(R.attr.colorSecondaryContainer, R.attr.colorOnSecondaryContainer, "")
    private val completed = context.pill(R.attr.colorPrimary, R.attr.colorOnPrimary, I18n.get("universal_mission.completed"))
    private val progressBar = ProgressBar(context, null, R.attr.progressBarStyleHorizontal)

    val view: LinearLayout = context.column()

    init {
        view.setPadding(view.dp(16), view.dp(16), view.dp(16), view.dp(16))

        val header = context.row()
        val title = context.label(R.attr.textAppearanceTitleMedium, R.attr.colorOnSurface, entry.name)
        header.addView(title, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        if (entry.isRepeatable) {
            val params = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
            params.marginEnd = view.dp(12)
            header.addView(context.pill(R.attr.colorTertiaryContainer, R.attr.colorOnTertiaryContainer, I18n.get("universal_mission.repeatable")), params)
        }
        if (entry.members > 0) {
            val params = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
            params.marginEnd = view.dp(12)
            header.addView(members, params)
        }
        header.addView(progressText)
        header.addView(completed)
        view.addView(header, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        if (entry.description.isNotEmpty()) {
            add(context.label(R.attr.textAppearanceBodyMedium, R.attr.colorOnSurfaceVariant, entry.description), 4)
        }
        progressBar.isIndeterminate = false
        add(progressBar, 12)
        if (entry.rewards.isNotEmpty()) {
            val rewards = FlowLayout(context, view.dp(8))
            entry.rewards.forEach { rewards.addView(context.chip(it.string)) }
            add(rewards, 12)
        }
        bind(entry, false)
    }

    /** Shows new progress. Returns `false` if [new] is not the same mission, in which case a new card is needed. */
    fun update(new: MissionSnapshot.Entry): Boolean {
        if (entry.copy(progress = new.progress, finishedMembers = new.finishedMembers, isCompleted = new.isCompleted) != new) return false
        if (entry != new) bind(new, true)
        return true
    }

    private fun bind(new: MissionSnapshot.Entry, animate: Boolean) {
        entry = new
        view.fill(if (new.isCompleted) R.attr.colorSurfaceContainerLow else R.attr.colorSurfaceContainerHighest, 12)
        members.text = I18n.get("universal_mission.members", new.finishedMembers, new.members)
        progressText.text = "%,d / %,d".format(new.progress, new.count)
        progressText.visibility = if (new.isCompleted) View.GONE else View.VISIBLE
        completed.visibility = if (new.isCompleted) View.VISIBLE else View.GONE
        progressBar.visibility = if (new.isCompleted) View.GONE else View.VISIBLE
        progressBar.max = new.count
        progressBar.setProgress(new.progress, animate)
    }

    private fun add(child: View, topMargin: Int) {
        val params = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        params.topMargin = view.dp(topMargin)
        view.addView(child, params)
    }
}
