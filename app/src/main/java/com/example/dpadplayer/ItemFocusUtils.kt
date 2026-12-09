package com.example.dpadplayer

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.util.TypedValue
import android.view.KeyEvent
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton

/**
 * Applies a D-pad-friendly focus background to a list item view.
 *
 * Layers (bottom → top):
 *   1. Focused state: high-contrast outline with a very light tint
 *   2. Activated state: subtle now-playing tint
 *   3. RippleDrawable for touch feedback
 *
 * Call this once per ViewHolder in its `init` block.
 */
fun applyItemFocusBackground(view: View) {
    val primary = resolveColor(view.context, R.attr.colorAccentContent)
    val onSurface = resolveColor(view.context, com.google.android.material.R.attr.colorOnSurface)

    // Keep fill light so overlay-based focus targets do not hide underlying titles.
    val focusFill = Color.argb(0x16, Color.red(primary), Color.green(primary), Color.blue(primary))
    val activeFill = Color.argb(0x12, Color.red(primary), Color.green(primary), Color.blue(primary))
    val focusOuterStroke = Color.argb(0xD9, Color.red(onSurface), Color.green(onSurface), Color.blue(onSurface))
    val focusInnerStroke = Color.argb(0xFF, Color.red(primary), Color.green(primary), Color.blue(primary))
    val activeStroke = Color.argb(0xB3, Color.red(primary), Color.green(primary), Color.blue(primary))

    val focusOuter = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(view.context, 10f)
        setColor(Color.TRANSPARENT)
        setStroke(dp(view.context, 2f).toInt(), focusOuterStroke)
    }

    val focusInner = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(view.context, 8f)
        setColor(focusFill)
        setStroke(dp(view.context, 2f).toInt(), focusInnerStroke)
    }

    val focusDrawable = LayerDrawable(arrayOf(focusOuter, focusInner)).apply {
        val inset = dp(view.context, 2f).toInt()
        setLayerInset(1, inset, inset, inset, inset)
    }

    val activeDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(view.context, 8f)
        setColor(activeFill)
        setStroke(dp(view.context, 1.5f).toInt(), activeStroke)
    }

    val stateDrawable = StateListDrawable().apply {
        // focused + playing: focus remains dominant over the now-playing state
        addState(intArrayOf(android.R.attr.state_selected, android.R.attr.state_activated), focusDrawable)
        addState(intArrayOf(android.R.attr.state_selected), focusDrawable)
        addState(intArrayOf(android.R.attr.state_activated), activeDrawable)
        addState(intArrayOf(),                                ColorDrawable(Color.TRANSPARENT))
    }

    val rippleColor = resolveColor(view.context, android.R.attr.colorControlHighlight)
    val ripple = RippleDrawable(
        ColorStateList.valueOf(rippleColor),
        stateDrawable,
        null
    )
    view.background = ripple
}

fun applyMiniPlayerFocusBackground(view: View) {
    if (view is MaterialButton) return

    val primary = resolveColor(view.context, R.attr.colorAccentContent)
    val onSurface = resolveColor(view.context, com.google.android.material.R.attr.colorOnSurface)

    val focusFill = Color.argb(0x1E, Color.red(primary), Color.green(primary), Color.blue(primary))
    val activeFill = Color.argb(0x10, Color.red(primary), Color.green(primary), Color.blue(primary))
    val focusOuterStroke = Color.argb(0xFF, Color.red(onSurface), Color.green(onSurface), Color.blue(onSurface))
    val focusInnerStroke = Color.argb(0xFF, Color.red(primary), Color.green(primary), Color.blue(primary))
    val activeStroke = Color.argb(0xCC, Color.red(primary), Color.green(primary), Color.blue(primary))

    val focusOuter = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(view.context, 14f)
        setColor(Color.TRANSPARENT)
        setStroke(dp(view.context, 3f).toInt(), focusOuterStroke)
    }

    val focusInner = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(view.context, 11f)
        setColor(focusFill)
        setStroke(dp(view.context, 2f).toInt(), focusInnerStroke)
    }

    val focusDrawable = LayerDrawable(arrayOf(focusOuter, focusInner)).apply {
        val inset = dp(view.context, 3f).toInt()
        setLayerInset(1, inset, inset, inset, inset)
    }

    val activeDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(view.context, 11f)
        setColor(activeFill)
        setStroke(dp(view.context, 2f).toInt(), activeStroke)
    }

    val stateDrawable = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_selected, android.R.attr.state_activated), focusDrawable)
        addState(intArrayOf(android.R.attr.state_selected), focusDrawable)
        addState(intArrayOf(android.R.attr.state_activated), activeDrawable)
        addState(intArrayOf(), ColorDrawable(Color.TRANSPARENT))
    }

    val rippleColor = resolveColor(view.context, android.R.attr.colorControlHighlight)
    view.background = RippleDrawable(
        ColorStateList.valueOf(rippleColor),
        stateDrawable,
        null
    )
}

fun applyPlayerControlFocusBackground(view: View) {
    if (view is MaterialButton) return
    applyMiniPlayerFocusBackground(view)
}

fun applyTopBarTabFocusBackground(view: View) {
    val primary = resolveColor(view.context, R.attr.colorAccentContent)
    val onSurface = resolveColor(view.context, com.google.android.material.R.attr.colorOnSurface)

    val selectedFill = Color.argb(0x14, Color.red(primary), Color.green(primary), Color.blue(primary))
    val focusFill = Color.argb(0x24, Color.red(primary), Color.green(primary), Color.blue(primary))
    // Outer ring in onSurface so focus is unmistakable even for light accents.
    val focusOuterStroke = Color.argb(0xF2, Color.red(onSurface), Color.green(onSurface), Color.blue(onSurface))
    val focusInnerStroke = Color.argb(0xCC, Color.red(primary), Color.green(primary), Color.blue(primary))

    val selectedDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(view.context, 12f)
        setColor(selectedFill)
    }

    val focusOuter = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(view.context, 12f)
        setColor(Color.TRANSPARENT)
        setStroke(dp(view.context, 2f).toInt(), focusOuterStroke)
    }

    val focusInner = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(view.context, 10f)
        setColor(focusFill)
        setStroke(dp(view.context, 1.5f).toInt(), focusInnerStroke)
    }

    val focusDrawable = LayerDrawable(arrayOf(focusOuter, focusInner)).apply {
        val inset = dp(view.context, 2f).toInt()
        setLayerInset(1, inset, inset, inset, inset)
    }

    val stateDrawable = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_focused, android.R.attr.state_selected), focusDrawable)
        addState(intArrayOf(android.R.attr.state_focused), focusDrawable)
        addState(intArrayOf(android.R.attr.state_selected), selectedDrawable)
        addState(intArrayOf(), ColorDrawable(Color.TRANSPARENT))
    }

    val rippleColor = Color.argb(0x33, Color.red(primary), Color.green(primary), Color.blue(primary))
    view.background = RippleDrawable(
        ColorStateList.valueOf(rippleColor),
        stateDrawable,
        null
    )
}

fun materialButtonFocusChangeHandler(button: MaterialButton): (View, Boolean) -> Unit {
    val context = button.context
    val primary = resolveColor(context, R.attr.colorAccentContent)
    val onSurface = resolveColor(context, com.google.android.material.R.attr.colorOnSurface)
    val defaultBackgroundTint = button.backgroundTintList
    val defaultStrokeColor = button.strokeColor
    val defaultStrokeWidth = button.strokeWidth
    val defaultScaleX = button.scaleX
    val defaultScaleY = button.scaleY
    val focusFill = ColorStateList.valueOf(
        Color.argb(0x36, Color.red(primary), Color.green(primary), Color.blue(primary))
    )
    val focusStroke = ColorStateList.valueOf(onSurface)
    val focusStrokeWidth = maxOf(defaultStrokeWidth, dp(context, 3f).toInt())
    val defaultTintAlpha = Color.alpha(defaultBackgroundTint?.defaultColor ?: Color.TRANSPARENT)

    return { _, hasFocus ->
        if (hasFocus) {
            if (defaultTintAlpha <= 0x20) {
                button.backgroundTintList = focusFill
            }
            button.strokeColor = focusStroke
            button.strokeWidth = focusStrokeWidth
            button.scaleX = 1.08f
            button.scaleY = 1.08f
            button.translationZ = dp(context, 2f)
        } else {
            button.backgroundTintList = defaultBackgroundTint
            button.strokeColor = defaultStrokeColor
            button.strokeWidth = defaultStrokeWidth
            button.scaleX = defaultScaleX
            button.scaleY = defaultScaleY
            button.translationZ = 0f
        }
        button.invalidate()
    }
}

private fun dp(context: Context, value: Float): Float =
    value * context.resources.displayMetrics.density

/**
 * Resolves a theme color attribute to an ARGB int.
 */
fun resolveColor(context: Context, attrRes: Int): Int {
    val tv = TypedValue()
    context.theme.resolveAttribute(attrRes, tv, true)
    return if (tv.type >= TypedValue.TYPE_FIRST_COLOR_INT && tv.type <= TypedValue.TYPE_LAST_COLOR_INT) {
        tv.data
    } else {
        context.getColor(tv.resourceId)
    }
}

/**
 * Sets up standard D-pad behaviour on a RecyclerView item view:
 *  - onFocusChangeListener: sets isSelected = hasFocus (drives focus highlight)
 *  - onKeyListener: fires onClick when DPAD_CENTER or ENTER is pressed
 */
fun View.setupDpadItem(
    onFocusChanged: ((View, Boolean) -> Unit)? = null,
    onClick: () -> Unit
) {
    setOnFocusChangeListener { v, hasFocus ->
        v.isSelected = hasFocus
        onFocusChanged?.invoke(v, hasFocus)
    }
    setOnKeyListener { _, keyCode, event ->
        if (event.action == KeyEvent.ACTION_DOWN &&
            (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER)) {
            // Holding the key repeats ACTION_DOWN; don't toggle/add repeatedly.
            if (event.repeatCount == 0) onClick()
            true
        } else false
    }
}

/**
 * Requests focus on the row at [position], retrying for a few frames while
 * the RecyclerView lays out. A single post can run before any child exists,
 * which would strand a D-pad user with nothing focused.
 */
fun RecyclerView.focusItemAt(position: Int, attemptsLeft: Int = 5) {
    post {
        if (!isAttachedToWindow || !isShown) return@post
        val count = adapter?.itemCount ?: 0
        if (position !in 0 until count) return@post

        val laidOut = try {
            layoutManager?.findViewByPosition(position)
        } catch (_: Exception) {
            null
        }
        if (laidOut == null && position > 0) {
            scrollToPosition(position)
            if (attemptsLeft > 0) focusItemAt(position, attemptsLeft - 1)
            return@post
        }
        val child = laidOut ?: if (childCount > 0) getChildAt(0) else null
        val target = child?.findViewById<View?>(R.id.clickable_item) ?: child
        if (target?.requestFocus() != true && attemptsLeft > 0) {
            focusItemAt(position, attemptsLeft - 1)
        }
    }
}

/**
 * Gives a list row's transparent focus overlay a spoken label.
 *
 * Rows are built as a focusable/clickable overlay on top of sibling TextViews
 * (the transparent-overlay style used throughout this app). That keeps D-pad focus to a
 * single stop per row, but it also means the overlay has no text of its own —
 * so a screen reader announces an unlabeled button. Pointing the overlay's
 * contentDescription at the row's own text keeps one focus stop *and* gives it
 * a name.
 */
fun View.announceAs(label: CharSequence) {
    contentDescription = label
}

/**
 * Describes a row as a button, optionally including its secondary detail line
 * (e.g. "Abbey Road, 17 songs").
 */
fun View.announceRow(primary: CharSequence, secondary: CharSequence? = null) {
    contentDescription = if (secondary.isNullOrBlank()) "$primary" else "$primary, $secondary"
}
