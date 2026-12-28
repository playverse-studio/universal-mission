package io.github.playverse.mission.client

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import icyllis.modernui.R
import icyllis.modernui.core.Context
import icyllis.modernui.mc.MuiModApi
import icyllis.modernui.view.Gravity
import icyllis.modernui.view.View
import icyllis.modernui.view.ViewGroup.LayoutParams.MATCH_PARENT
import icyllis.modernui.view.ViewGroup.LayoutParams.WRAP_CONTENT
import icyllis.modernui.widget.LinearLayout
import icyllis.modernui.widget.Switch
import io.github.playverse.mission.network.bestMatches
import io.github.playverse.window.api.Dialogs
import net.minecraft.client.Minecraft
import net.minecraft.client.resources.language.I18n
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.ResourceLocation

/** Edits one mission file. Works directly on the JSON of [draft], so properties the form does not know are kept. */
internal class MissionForm(private val context: Context, private val draft: MissionDraft) {

    class InvalidInput(message: String) : Exception(message)

    val view: LinearLayout = context.column()

    private val editor = draft.editor
    private val id = draft.id
    private val json = draft.json
    private val idField = TextField(context, text("id"), draft.idText) {
        draft.idText = it
        onEdit()
    }
    private val targets = FlowLayout(context, view.dp(8))
    private val suggestions = FlowLayout(context, view.dp(8))
    private val targetField = TextField(context, text("target.add"), "") {
        onEdit()
        if (it.isBlank()) suggestions.removeAllViews() else MissionEditor.suggest(string("type"), it)
    }
    private val folders = FlowLayout(context, view.dp(8))
    private val folderField = TextField(context, text("folder"), draft.folder) {
        set("folder", it)
        showFolders()
    }
    private val members = context.column()
    private val rewards = context.column()
    private val brokenRewards = mutableSetOf<JsonObject>()

    init {
        view.setPadding(view.dp(8), 0, view.dp(8), view.dp(8))
        if (id != null) idField.setEnabled(false)
        add(idField.view, 0)
        add(TextField(context, text("name"), string("name")) { set("name", it) }.view)
        add(folderField.view)
        add(folders, 8)
        showFolders()
        add(TextField(context, text("description"), string("description")) { if (it.isEmpty()) remove("description") else set("description", it) }.view)

        val scopes = if (editor.hasTeams) listOf("PERSONAL", "TEAM", "COOP") else listOf("PERSONAL")
        addRow(
            context.dropdown(text("scope"), scopes, string("scope").ifEmpty { "PERSONAL" }, { name("scope", it) }) {
                set("scope", it)
                showMembers()
            },
            context.dropdown(text("type"), editor.missionTypes, string("type"), { name("type", it) }) {
                set("type", it)
                remove("target")
                targetField.replace("")
                suggestions.removeAllViews()
                showTargets()
            }
        )
        add(targets)
        add(targetField.view, 8)
        add(suggestions, 8)
        showTargets()

        add(members, 0)
        showMembers()

        addRow(TextField(context, text("count"), string("count").ifEmpty { "1" }) { setNumber(json, "count", it) }.view, toggle("repeatable"))
        addRow(toggle("distinct"), toggle("hidden"))

        add(context.label(R.attr.textAppearanceTitleMedium, R.attr.colorOnSurface, text("rewards")), 24)
        add(rewards, 0)
        add(context.button(R.style.Widget_Material3_Button_OutlinedButton, text("reward.add")) {
            rewardArray().add(newReward("POINT"))
            onEdit()
            showRewards()
        }, 12)
        showRewards()
    }

    /** Checks the input and returns what to save. */
    fun result(): Pair<ResourceLocation, JsonObject> {
        val text = idField.text.trim()
        val newId = id ?: ResourceLocation.tryParse(if (':' in text) text else "custom:$text")?.takeIf { it.path.isNotEmpty() }
            ?: throw InvalidInput(text("error.id"))
        if (id == null && editor.sources.any { it.id == newId }) throw InvalidInput(text("error.exists"))
        if (string("name").isBlank()) throw InvalidInput(text("error.name"))
        if (':' in string("folder")) throw InvalidInput(text("error.folder"))
        if (!isPositive(json, "count")) throw InvalidInput(text("error.count"))
        if (string("scope") == "COOP" && (string("members").toIntOrNull() ?: 0) <= 0) throw InvalidInput(text("error.members"))
        if (brokenRewards.isNotEmpty()) throw InvalidInput(text("error.json"))
        for (reward in rewardObjects()) {
            if (reward.string("type") in AMOUNT_REWARDS && !isPositive(reward, "amount")) throw InvalidInput(text("error.amount"))
            if (reward.string("type") == "ITEM" && !isPositive(reward, "count")) throw InvalidInput(text("error.amount"))
        }
        if (targetField.text.isNotBlank()) addTarget(targetField.text)
        return newId to json
    }

    fun showSuggestions(type: String, query: String, values: List<String>) {
        if (type != string("type") || query != targetField.text) return
        suggestions.removeAllViews()
        for (value in values) suggestions.addView(context.chip("+ $value") { addTarget(value) })
    }

    private fun onEdit() = draft.onEdit(draft)

    /** Offers existing folders, best while the field is still short. */
    private fun showFolders() {
        folders.removeAllViews()
        val typed = folderField.text.trim()
        val matches = editor.sources.map { it.folder }.distinct().filter { it.isNotEmpty() && it != typed && it.contains(typed, true) }.sorted()
        for (folder in matches.take(MAX_FOLDERS)) folders.addView(context.chip(folder) {
            folderField.replace(folder)
            set("folder", folder)
            showFolders()
        })
    }

    private fun toggle(key: String): View {
        val row = context.row()
        row.addView(context.label(R.attr.textAppearanceBodyLarge, R.attr.colorOnSurface, text(key)), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        val switch = Switch(context)
        switch.isChecked = string(key).toBoolean()
        switch.setOnCheckedChangeListener { _, checked ->
            if (checked) json.addProperty(key, true) else json.remove(key)
            onEdit()
        }
        row.addView(switch)
        return row
    }

    private fun showMembers() {
        members.removeAllViews()
        if (string("scope") != "COOP") {
            json.remove("members")
            return
        }
        if (!json.has("members")) json.addProperty("members", 3)
        members.addSpaced(numberField(json, "members", text("members")), 16)
    }

    private fun targetList(): List<String> {
        val target = json.get("target") ?: return emptyList()
        return (if (target.isJsonArray) target.asJsonArray.toList() else listOf(target)).filterIsInstance<JsonPrimitive>().map { it.asString }
    }

    private fun setTargets(values: List<String>) {
        when (values.size) {
            0 -> json.remove("target")
            1 -> json.addProperty("target", values.single())
            else -> json.add("target", JsonArray().also { array -> values.forEach(array::add) })
        }
        onEdit()
        showTargets()
    }

    private fun addTarget(value: String) {
        targetField.replace("")
        suggestions.removeAllViews()
        setTargets((targetList() + value.trim()).distinct())
    }

    private fun showTargets() {
        targets.removeAllViews()
        val values = targetList()
        if (values.isEmpty()) targets.addView(context.label(R.attr.textAppearanceBodyMedium, R.attr.colorOnSurfaceVariant, text("target.any")))
        for (value in values) {
            val chip = context.pill(R.attr.colorSecondaryContainer, R.attr.colorOnSecondaryContainer, "$value  ✕")
            chip.setOnClickListener { setTargets(targetList() - value) }
            targets.addView(chip)
        }
    }

    private fun rewardArray(): JsonArray {
        json.get("rewards")?.takeIf { it.isJsonArray }?.let { return it.asJsonArray }
        return JsonArray().also { json.add("rewards", it) }
    }

    private fun rewardObjects() = rewardArray().filter { it.isJsonObject }.map { it.asJsonObject }

    private fun showRewards() {
        rewards.removeAllViews()
        rewardObjects().forEach { reward ->
            val params = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
            params.topMargin = view.dp(8)
            rewards.addView(rewardCard(reward), params)
        }
    }

    private fun rewardCard(reward: JsonObject): View {
        val card = context.column()
        card.fill(R.attr.colorSurfaceContainerHigh, 6)
        card.setPadding(card.dp(16), card.dp(12), card.dp(16), card.dp(16))
        val type = reward.string("type")

        val header = context.row()
        header.addView(context.dropdown(text("reward.type"), editor.rewardTypes, type, { name("reward", it) }) { replaceReward(reward, newReward(it)) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        header.addView(context.button(R.style.Widget_Material3_Button_TextButton, text("reward.remove")) { replaceReward(reward, null) })
        card.addView(header, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        when (type) {
            in AMOUNT_REWARDS -> card.addSpaced(numberField(reward, "amount", text("reward.amount")))
            "ITEM" -> {
                val matches = FlowLayout(context, card.dp(8))
                lateinit var item: TextField
                item = TextField(context, text("reward.item"), reward.string("id")) { typed ->
                    setText(reward, "id", typed)
                    matches.removeAllViews()
                    for (id in bestMatches(BuiltInRegistries.ITEM.keySet().map { it.toString() }, typed)) {
                        matches.addView(context.chip(id) {
                            item.replace(id)
                            setText(reward, "id", id)
                            matches.removeAllViews()
                        })
                    }
                }
                val choose = context.button(R.style.Widget_Material3_Button_TonalButton, text("reward.item.choose")) {
                    chooseItem(reward.string("id")) { id ->
                        item.replace(id)
                        setText(reward, "id", id)
                        matches.removeAllViews()
                    }
                }
                val row = context.row()
                row.gravity = Gravity.BOTTOM
                row.addView(item.view, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                row.addView(choose, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).also { it.marginStart = row.dp(8) })
                card.addSpaced(row)
                card.addSpaced(numberField(reward, "count", text("reward.count")))
                card.addSpaced(matches)
            }
            "COMMAND" -> {
                card.addSpaced(TextField(context, text("reward.command"), reward.string("command")) { setText(reward, "command", it) }.view)
                card.addSpaced(TextField(context, text("reward.text"), reward.string("text")) {
                    if (it.isEmpty()) reward.remove("text") else reward.addProperty("text", it)
                    onEdit()
                }.view)
            }
            else -> card.addSpaced(TextField(context, text("reward.json"), reward.deepCopy().also { it.remove("type") }.toString()) { setJson(reward, type, it) }.view)
        }
        return card
    }

    private fun chooseItem(current: String, onChoose: (String) -> Unit) = Minecraft.getInstance().execute {
        val dialog = Dialogs.createItemSelectDialog(text("reward.item.choose"))
        dialog.initial = ResourceLocation.tryParse(current)?.let { BuiltInRegistries.ITEM.getOptional(it).orElse(null) }
        dialog.show { item -> if (item != null) MuiModApi.postToUiThread { onChoose(BuiltInRegistries.ITEM.getKey(item).toString()) } }
    }

    private fun numberField(target: JsonObject, key: String, label: String) =
        TextField(context, label, target.string(key).ifEmpty { "1" }) { setNumber(target, key, it) }.view

    private fun replaceReward(old: JsonObject, new: JsonObject?) {
        brokenRewards.remove(old)
        val array = rewardArray()
        val index = array.indexOfFirst { it === old }
        if (new == null) array.remove(index) else array.set(index, new)
        onEdit()
        showRewards()
    }

    private fun setJson(reward: JsonObject, type: String, text: String) {
        onEdit()
        val parsed = try {
            JsonParser.parseString(text).takeIf { it.isJsonObject }?.asJsonObject
        } catch (_: JsonParseException) {
            null
        }
        if (parsed == null) {
            brokenRewards.add(reward)
            return
        }
        brokenRewards.remove(reward)
        reward.keySet().toList().forEach(reward::remove)
        reward.addProperty("type", type)
        parsed.entrySet().forEach { (key, value) -> reward.add(key, value) }
    }

    private fun string(key: String): String = json.string(key)

    private fun set(key: String, value: String) = setText(json, key, value)

    private fun remove(key: String) {
        json.remove(key)
        onEdit()
    }

    private fun setText(target: JsonObject, key: String, value: String) {
        target.addProperty(key, value)
        onEdit()
    }

    private fun setNumber(target: JsonObject, key: String, value: String) {
        val number = value.trim().toIntOrNull()
        if (number == null) target.addProperty(key, value) else target.addProperty(key, number)
        onEdit()
    }

    private fun isPositive(target: JsonObject, key: String): Boolean {
        val value = target.get(key) ?: return key == "count"
        return value is JsonPrimitive && (value.asString.toIntOrNull() ?: 0) > 0
    }

    private fun add(child: View, topMargin: Int = 16) = view.addSpaced(child, topMargin)

    private fun addRow(first: View, second: View) = add(pair(first, second))

    private fun pair(first: View, second: View): View {
        val row = context.row()
        row.addView(first, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        val params = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
        params.marginStart = row.dp(16)
        row.addView(second, params)
        return row
    }

    companion object {
        private const val MAX_FOLDERS = 6
        private val AMOUNT_REWARDS = setOf("LEVEL", "EXPERIENCE", "POINT")

        fun newMission(folder: String) = JsonObject().also {
            it.addProperty("name", "")
            it.addProperty("folder", folder)
            it.addProperty("scope", "PERSONAL")
            it.addProperty("type", "BLOCK_BREAK")
            it.addProperty("count", 10)
            it.add("rewards", JsonArray().also { rewards -> rewards.add(newReward("POINT")) })
        }

        private fun newReward(type: String) = JsonObject().also {
            it.addProperty("type", type)
            when (type) {
                "POINT" -> it.addProperty("amount", 10)
                "LEVEL", "EXPERIENCE" -> it.addProperty("amount", 1)
                "ITEM" -> {
                    it.addProperty("id", "minecraft:diamond")
                    it.addProperty("count", 1)
                }
                "COMMAND" -> it.addProperty("command", "")
            }
        }

        private fun text(key: String) = MissionEditor.text(key)

        private fun name(kind: String, id: String): String = "universal_mission.$kind.$id".let { if (I18n.exists(it)) I18n.get(it) else id }
    }
}

private fun JsonObject.string(key: String): String = (get(key) as? JsonPrimitive)?.asString.orEmpty()
