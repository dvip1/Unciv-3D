package com.unciv.ui.popups.options

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.InputListener
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.CheckBox
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener
import com.badlogic.gdx.scenes.scene2d.utils.Disableable
import com.unciv.models.translations.tr
import com.unciv.ui.components.extensions.setFontColor
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.input.onClick
import com.unciv.ui.components.widgets.UncivSlider
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.ui.screens.worldscreen.hud3d.Hud3D

/**
 *  One line in the options: a name at the left, and at the right something to change it with.
 *
 *  Everything there is to know about an option stays together in here, so the row can be taken out of its page and shown as a search result.
 *
 *  @param showExplanation Whether to show the [explanation] below the name, for when there is no room for it elsewhere
 *  @param blocked Why the option has no effect at the moment, `null` if it does
 */
class OptionRow internal constructor(
    val text: String,
    val explanation: String,
    val note: String?,
    private val control: Actor,
    controlWidth: Float,
    showExplanation: Boolean,
    private val blocked: (() -> String?)?,
) : Table(BaseScreen.skin) {
    /** @property restore Must also update the widget */
    class Default(val isChanged: () -> Boolean, val text: String, val restore: () -> Unit)

    var default: Default? = null

    /** Runs when the name is clicked */
    var onNameClicked: (() -> Unit)? = null

    var blockedReason: String? = null
        private set

    private val label = text.toLabel(hideIcons = true)
    private val explanationLabel: Label?
    private val changedDot = ImageGetter.getCircle(Hud3D.gold, 6f)
    private val valueLabel: Label?

    init {
        touchable = Touchable.enabled
        pad(0f, 6f, 0f, 8f)
        changedDot.isVisible = false
        add(changedDot).size(6f).padRight(8f)

        label.wrap = true
        val texts = Table()
        texts.add(label).growX().padTop(5f).padBottom(3f).row()
        explanationLabel = if (showExplanation && (explanation.isNotEmpty() || blocked != null))
            explanation.toLabel(Color.LIGHT_GRAY, 14).apply { wrap = true } else null
        if (explanationLabel != null) texts.add(explanationLabel).growX().padBottom(7f)
        add(texts).growX().minHeight(MIN_HEIGHT).padRight(16f)

        val right = Table()
        if (control is UncivSlider) {
            valueLabel = "".toLabel()
            right.add(control).growX()
            right.add(valueLabel).width(48f).padLeft(4f)
            valueLabel.onClick { if (control.canAskForValue) control.askForValue() }
        } else {
            valueLabel = null
            // Those with long entries would otherwise not keep to the column
            if (control is CheckBox) right.add(control).expandX().left()
            else right.add(control).width(controlWidth).minHeight(30f)
        }
        add(right).width(controlWidth).padTop(2f).padBottom(2f)
        updateState()

        addListener(object : InputListener() {
            override fun enter(event: InputEvent?, x: Float, y: Float, pointer: Int, fromActor: Actor?) {
                background = hoverBackground
                getOptions()?.showExplanation(this@OptionRow)
            }
            override fun exit(event: InputEvent?, x: Float, y: Float, pointer: Int, toActor: Actor?) {
                if (toActor != null && toActor.isDescendantOf(this@OptionRow)) return
                background = null
            }
        })
        texts.touchable = Touchable.enabled
        texts.addListener(object : ClickListener() {
            override fun clicked(event: InputEvent?, x: Float, y: Float) {
                if (blockedReason == null) onNameClicked?.invoke()
            }
        })
    }

    private val hoverBackground by lazy {
        // Without padding, or the row would move
        BaseScreen.skinStrings.getUiBackground("OptionsPopup/SelectedRow", tintColor = Color(1f, 1f, 1f, 0.09f)).apply { setPadding(0f, 6f, 0f, 8f) }
    }

    private fun getOptions() = generateSequence(parent) { it.parent }.firstOrNull { it is OptionsPopup } as? OptionsPopup

    override fun act(delta: Float) {
        super.act(delta)
        updateState()
    }

    /** Other options may have changed too, so this doesn't rely on events */
    private fun updateState() {
        changedDot.isVisible = default?.isChanged?.invoke() == true
        valueLabel?.setText((control as UncivSlider).getValueText())
        val reason = blocked?.invoke()
        if (reason == blockedReason) return
        blockedReason = reason
        label.setFontColor(if (reason == null) Color.WHITE else Color.GRAY)
        explanationLabel?.setText((reason ?: explanation).tr())
        when (control) {
            is Disableable -> control.isDisabled = reason != null
            is UncivSlider -> control.isDisabled = reason != null
        }
        control.touchable = if (reason == null) Touchable.enabled else Touchable.disabled
        getOptions()?.showExplanation(this, onlyIfShown = true)
    }

    fun matches(words: List<String>): Boolean {
        val haystack = listOf(text, text.tr(true), explanation, explanation.tr(true)).joinToString("\n").lowercase()
        return words.all { it in haystack }
    }

    private companion object {
        const val MIN_HEIGHT = 34f
    }
}
