package io.github.playverse.mission.client

import icyllis.modernui.R
import icyllis.modernui.core.Context
import icyllis.modernui.fragment.Fragment
import icyllis.modernui.mc.ScreenCallback
import icyllis.modernui.text.TextUtils
import icyllis.modernui.util.DataSet
import icyllis.modernui.view.Gravity
import icyllis.modernui.view.LayoutInflater
import icyllis.modernui.view.View
import icyllis.modernui.view.ViewGroup
import icyllis.modernui.view.ViewGroup.LayoutParams.MATCH_PARENT
import icyllis.modernui.view.ViewGroup.LayoutParams.WRAP_CONTENT
import icyllis.modernui.widget.FrameLayout
import icyllis.modernui.widget.LinearLayout
import icyllis.modernui.widget.ProgressBar
import icyllis.modernui.widget.ScrollView
import icyllis.modernui.widget.TabLayout
import io.github.playverse.mission.network.MissionSnapshot
import net.minecraft.client.resources.language.I18n
import net.minecraft.resources.ResourceLocation

internal class MissionFragment(private var snapshot: MissionSnapshot?, private val onClosed: (MissionFragment) -> Unit) : Fragment(), ScreenCallback {

    private enum class Tab(val key: String) {
        PERSONAL("personal"), TEAM("team"), RANKING("ranking")
    }

    private companion object {
        const val MIN_WIDTH = 520
        const val MIN_HEIGHT = 360
    }

    private var ui: Ui? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: DataSet?): View {
        val root = FrameLayout(requireContext())
        showUi(root, Tab.PERSONAL)
        return root
    }

    private fun showUi(root: FrameLayout, tab: Tab) {
        val metrics = root.context.resources.displayMetrics
        val room = minOf(metrics.widthPixels / MIN_WIDTH.toFloat(), metrics.heightPixels / MIN_HEIGHT.toFloat()) / metrics.density
        val maxSize = (room * 10).toInt().coerceAtLeast(10) * 10
        val size = ClientSettings.screenSize.coerceAtMost(maxSize)
        val ui = Ui(root.context.resized(size), size, tab) { change, shownTab ->
            ClientSettings.screenSize = (size + change).coerceAtMost(maxSize)
            root.post { showUi(root, shownTab) }
        }
        this.ui = ui
        snapshot?.let(ui::show)
        root.removeAllViews()
        root.addView(ui.root, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }

    // A paused single-player server would stop sending progress.
    override fun isPauseScreen() = false

    override fun onDestroyView() {
        super.onDestroyView()
        ui = null
        onClosed(this)
    }

    fun update(snapshot: MissionSnapshot) {
        this.snapshot = snapshot
        ui?.show(snapshot)
    }

    private class Ui(private val context: Context, size: Int, private var tab: Tab, private val onResize: (change: Int, tab: Tab) -> Unit) {

        val root = FrameLayout(context)
        private val points = context.row()
        private val edit = context.button(R.style.Widget_Material3_Button_OutlinedButton, I18n.get("universal_mission.edit"), MissionEditor::request)
        private val tabs = TabLayout(context)
        private val pages = FrameLayout(context)
        private val lists = Tab.entries.associateWith { context.column() }
        private val scrolls = lists.mapValues { (_, list) -> ScrollView(context).also { it.addView(list, MATCH_PARENT, WRAP_CONTENT) } }
        private val loading = ProgressBar(context)
        private val cards = mutableMapOf<ResourceLocation, MissionCard>()
        private var shown: MissionSnapshot? = null

        init {
            val panel = Panel(context, root.dp(640))
            panel.fill(R.attr.colorSurface, 28)
            panel.setPadding(0, root.dp(20), 0, root.dp(12))

            val header = context.row()
            header.setPadding(root.dp(24), 0, root.dp(24), root.dp(8))
            header.addView(
                context.label(R.attr.textAppearanceHeadlineSmall, R.attr.colorOnSurface, I18n.get("universal_mission.title")),
                LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
            )
            header.addView(points)
            val params = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
            params.marginStart = root.dp(8)
            header.addView(edit, params)
            edit.visibility = View.GONE
            panel.addView(header, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            panel.addView(tabs, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            panel.addView(pages, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

            val footer = context.row()
            footer.gravity = Gravity.CENTER
            footer.setPadding(0, root.dp(4), 0, 0)
            footer.addView(sizeButton("−", -ClientSettings.SIZE_STEP))
            footer.addView(context.label(R.attr.textAppearanceLabelLarge, R.attr.colorOnSurfaceVariant, I18n.get("universal_mission.size", size)))
            footer.addView(sizeButton("+", ClientSettings.SIZE_STEP))
            panel.addView(footer, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

            tabs.setTabMode(TabLayout.MODE_FIXED)
            tabs.setTabGravity(TabLayout.GRAVITY_FILL)
            tabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
                override fun onTabSelected(tab: TabLayout.Tab) = select(tab.tag as Tab)
            })
            for (list in lists.values) list.setPadding(root.dp(24), root.dp(16), root.dp(24), root.dp(12))
            for (scroll in scrolls.values) pages.addView(scroll, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            loading.isIndeterminate = true
            pages.addView(loading, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER))

            val margins = FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT, Gravity.CENTER)
            margins.setMargins(root.dp(16), root.dp(24), root.dp(16), root.dp(24))
            root.addView(panel, margins)
        }

        private fun sizeButton(text: String, change: Int) = context.button(R.style.Widget_Material3_Button_TextButton, text) { onResize(change, tab) }

        fun show(new: MissionSnapshot) {
            val old = shown
            shown = new
            loading.visibility = View.GONE
            edit.visibility = if (new.canEdit) View.VISIBLE else View.GONE
            if (old?.hasTeams != new.hasTeams) showTabs(new.hasTeams)
            showPoints(new)
            showMissions(Tab.PERSONAL, new.missions.filter { !it.isTeam }, "universal_mission.empty.missions")
            showMissions(Tab.TEAM, new.missions.filter { it.isTeam }, if (new.team == null) "universal_mission.empty.team" else "universal_mission.empty.missions")
            if (old?.playerRanking != new.playerRanking || old.teamRanking != new.teamRanking) showRankings(new)
        }

        private fun showTabs(hasTeams: Boolean) {
            val selected = if (tab == Tab.TEAM && !hasTeams) Tab.PERSONAL else tab
            tabs.removeAllTabs()
            for (tab in Tab.entries) {
                if (tab == Tab.TEAM && !hasTeams) continue
                tabs.addTab(tabs.newTab().setText(I18n.get("universal_mission.tab.${tab.key}")).setTag(tab), tab == selected)
            }
            tabs.useSansSerif()
            select(selected)
        }

        private fun select(tab: Tab) {
            this.tab = tab
            scrolls.forEach { (key, view) -> view.visibility = if (key == tab) View.VISIBLE else View.GONE }
        }

        private fun showPoints(new: MissionSnapshot) {
            points.removeAllViews()
            if (new.hasPersonalPoints) points.addView(
                context.pill(R.attr.colorSecondaryContainer, R.attr.colorOnSecondaryContainer, I18n.get("universal_mission.points.personal", "%,d".format(new.points)))
            )
            val team = new.team ?: return
            val params = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)
            params.marginStart = root.dp(8)
            points.addView(
                context.pill(
                    R.attr.colorPrimaryContainer, R.attr.colorOnPrimaryContainer,
                    I18n.get("universal_mission.points.team", team.name.string, "%,d".format(team.points))
                ), params
            )
        }

        private fun showMissions(tab: Tab, entries: List<MissionSnapshot.Entry>, emptyKey: String) {
            val list = lists.getValue(tab)
            val views = entries.sortedBy { it.isCompleted }.map { entry ->
                val card = cards[entry.id]?.takeIf { it.update(entry) } ?: MissionCard(context, entry)
                cards[entry.id] = card
                card.view
            }
            if (views.isNotEmpty() && views == (0 until list.childCount).map(list::getChildAt)) return
            list.removeAllViews()
            if (views.isEmpty()) showEmpty(list, emptyKey)
            views.forEachIndexed { index, view -> list.addView(view, spaced(if (index == 0) 0 else 8)) }
        }

        private fun showRankings(new: MissionSnapshot) {
            val list = lists.getValue(Tab.RANKING)
            list.removeAllViews()
            if (new.hasTeams) {
                showRanking(list, "universal_mission.ranking.team", new.teamRanking, 0)
                if (new.hasPersonalPoints) showRanking(list, "universal_mission.ranking.personal", new.playerRanking, 24)
            } else {
                showRanking(list, "universal_mission.ranking.personal", new.playerRanking, 0)
            }
        }

        private fun showRanking(list: LinearLayout, titleKey: String, ranking: List<MissionSnapshot.Rank>, topMargin: Int) {
            list.addView(context.label(R.attr.textAppearanceTitleSmall, R.attr.colorPrimary, I18n.get(titleKey)), spaced(topMargin))
            if (ranking.isEmpty()) showEmpty(list, "universal_mission.empty.ranking")
            ranking.forEach { list.addView(rankRow(it), spaced(4)) }
        }

        private fun rankRow(rank: MissionSnapshot.Rank): View {
            val row = context.row()
            row.setPadding(row.dp(12), row.dp(8), row.dp(16), row.dp(8))
            if (rank.isSelf) row.fill(R.attr.colorSecondaryContainer, 12)
            val textColor = if (rank.isSelf) R.attr.colorOnSecondaryContainer else R.attr.colorOnSurface

            val isTop = rank.position <= 3
            val position = context.label(
                R.attr.textAppearanceTitleSmall, if (isTop) R.attr.colorOnPrimary else R.attr.colorOnSurfaceVariant, rank.position.toString()
            )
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

        private fun showEmpty(list: LinearLayout, key: String) {
            val text = context.label(R.attr.textAppearanceBodyLarge, R.attr.colorOnSurfaceVariant, I18n.get(key))
            text.gravity = Gravity.CENTER
            text.setPadding(0, root.dp(32), 0, root.dp(32))
            list.addView(text, spaced(0))
        }

        private fun spaced(topMargin: Int) = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).also { it.topMargin = root.dp(topMargin) }
    }
}
