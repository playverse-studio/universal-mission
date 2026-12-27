package io.github.playverse.mission.client

import icyllis.modernui.R
import icyllis.modernui.core.Context
import icyllis.modernui.graphics.drawable.LayerDrawable
import icyllis.modernui.graphics.drawable.ShapeDrawable
import icyllis.modernui.resources.ResourceId
import icyllis.modernui.text.Editable
import icyllis.modernui.text.TextWatcher
import icyllis.modernui.view.View
import icyllis.modernui.view.ViewGroup
import icyllis.modernui.view.ViewGroup.LayoutParams.MATCH_PARENT
import icyllis.modernui.view.ViewGroup.LayoutParams.WRAP_CONTENT
import icyllis.modernui.widget.ArrayAdapter
import icyllis.modernui.widget.Button
import icyllis.modernui.widget.EditText
import icyllis.modernui.widget.LinearLayout
import icyllis.modernui.widget.Spinner

internal fun Context.button(style: ResourceId, text: String, onClick: () -> Unit) = Button(this, null, null, style).also {
    it.text = text
    it.useSansSerif()
    (it.background as? LayerDrawable)?.let { layers ->
        for (i in 0 until layers.numberOfLayers) (layers.getDrawable(i) as? ShapeDrawable)?.setCornerRadius(it.dp(4).toFloat())
    }
    it.setOnClickListener { onClick() }
}

internal fun Context.chip(text: String, onClick: (() -> Unit)? = null) =
    label(R.attr.textAppearanceLabelLarge, R.attr.colorOnSurfaceVariant, text).also {
        it.outline(4)
        it.setPadding(it.dp(12), it.dp(6), it.dp(12), it.dp(6))
        if (onClick != null) it.setOnClickListener { onClick() }
    }

/** A labeled outlined text field. */
internal class TextField(context: Context, label: String, value: String, private val onChange: (String) -> Unit) {

    private val input = EditText(context, null, R.attr.editTextOutlinedStyle)
    private var isListening = true

    val view: LinearLayout = context.column().also {
        it.addView(context.label(R.attr.textAppearanceLabelMedium, R.attr.colorOnSurfaceVariant, label))
        val params = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        params.topMargin = it.dp(4)
        it.addView(input, params)
    }

    val text: String get() = input.text.toString()

    init {
        input.setSingleLine()
        input.useSansSerif()
        input.setText(value)
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable) {
                if (isListening) onChange(s.toString())
            }
        })
    }

    /** Replaces the text without calling the change listener. */
    fun replace(text: String) {
        isListening = false
        input.setText(text)
        isListening = true
    }

    fun setEnabled(enabled: Boolean) {
        input.isEnabled = enabled
    }
}

/** A labeled dropdown. */
internal fun Context.dropdown(label: String, ids: List<String>, selected: String, name: (String) -> String, onSelect: (String) -> Unit): View {
    val options = if (selected in ids) ids else ids + selected
    val spinner = Spinner(this)
    spinner.setAdapter(object : ArrayAdapter<String>(this, options.map(name)) {
        override fun getView(position: Int, convertView: View?, parent: ViewGroup) = super.getView(position, convertView, parent).also { it.useSansSerif() }
        override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup) =
            super.getDropDownView(position, convertView, parent)?.also { it.useSansSerif() }
    })
    var current = selected
    spinner.setSelection(options.indexOf(selected))
    spinner.setOnItemSelectedListener { _, _, position, _ ->
        if (options[position] != current) {
            current = options[position]
            onSelect(current)
        }
    }
    return column().also {
        it.addView(label(R.attr.textAppearanceLabelMedium, R.attr.colorOnSurfaceVariant, label))
        val params = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        params.topMargin = it.dp(4)
        it.addView(spinner, params)
    }
}
