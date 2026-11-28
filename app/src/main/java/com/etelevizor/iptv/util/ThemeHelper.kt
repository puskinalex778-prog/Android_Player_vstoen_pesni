package com.etelevizor.iptv.util

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import com.etelevizor.iptv.model.AppTheme

/**
 * Generates dynamic focus-aware backgrounds tinted to the active AppTheme
 * so all 10 color schemes (Dark Blue + Gold, Dark Blue + Teal, Indigo + Lime, etc.)
 * apply live across cards, folder tiles, channel tiles, and buttons.
 */
object ThemeHelper {

    fun createFocusTileDrawable(context: Context, theme: AppTheme, cornerDp: Float = 8f): StateListDrawable {
        val d = context.resources.displayMetrics.density
        val r = cornerDp * d
        val strokeFocus = (2.5f * d).toInt().coerceAtLeast(2)
        val strokeNormal = (1f * d).toInt().coerceAtLeast(1)

        val focused = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = r
            setColor(theme.focusFillColor)
            setStroke(strokeFocus, Color.WHITE)
        }
        val pressed = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = r
            setColor(theme.focusFillColor)
            setStroke(strokeFocus, theme.accentColor)
        }
        val selected = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = r
            setColor(blendColors(theme.cardColor, theme.accentColor, 0.25f))
            setStroke((1.5f * d).toInt(), theme.accentColor)
        }
        val normal = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = r
            setColor(theme.cardColor)
            setStroke(strokeNormal, blendColors(theme.cardColor, Color.WHITE, 0.12f))
        }

        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), focused)
            addState(intArrayOf(android.R.attr.state_pressed), pressed)
            addState(intArrayOf(android.R.attr.state_selected), selected)
            addState(intArrayOf(), normal)
        }
    }

    fun createCircleButtonDrawable(context: Context, theme: AppTheme): StateListDrawable {
        val d = context.resources.displayMetrics.density
        val strokeFocus = (2.5f * d).toInt().coerceAtLeast(2)

        val focused = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(theme.focusFillColor)
            setStroke(strokeFocus, Color.WHITE)
        }
        val pressed = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(theme.accentColor)
        }
        val normal = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(blendColors(theme.cardColor, Color.BLACK, 0.15f))
            setStroke((1f * d).toInt(), blendColors(theme.accentColor, Color.WHITE, 0.2f))
        }

        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), focused)
            addState(intArrayOf(android.R.attr.state_pressed), pressed)
            addState(intArrayOf(), normal)
        }
    }

    fun blendColors(c1: Int, c2: Int, ratio: Float): Int {
        val inv = 1f - ratio
        val r = (Color.red(c1) * inv + Color.red(c2) * ratio).toInt().coerceIn(0, 255)
        val g = (Color.green(c1) * inv + Color.green(c2) * ratio).toInt().coerceIn(0, 255)
        val b = (Color.blue(c1) * inv + Color.blue(c2) * ratio).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }
}
