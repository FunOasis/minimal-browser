package com.minimalbrowser

import android.app.AlertDialog as PlatformAlertDialog
import android.content.Context
import android.content.DialogInterface
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Menu
import androidx.appcompat.app.AlertDialog

/**
 * Shared styling helpers for negative/destructive actions so every cancel,
 * exit, close, clear, remove, and delete control uses @color/danger.
 */
internal fun AlertDialog.styleDangerButtons(
    context: Context,
    positive: Boolean = false,
    neutral: Boolean = false,
    negative: Boolean = true
): AlertDialog {
    val danger = context.getColor(R.color.danger)
    if (positive) getButton(DialogInterface.BUTTON_POSITIVE)?.setTextColor(danger)
    if (neutral) getButton(DialogInterface.BUTTON_NEUTRAL)?.setTextColor(danger)
    if (negative) getButton(DialogInterface.BUTTON_NEGATIVE)?.setTextColor(danger)
    return this
}

internal fun PlatformAlertDialog.styleDangerButtons(
    context: Context,
    positive: Boolean = false,
    neutral: Boolean = false,
    negative: Boolean = true
): PlatformAlertDialog {
    val danger = context.getColor(R.color.danger)
    if (positive) getButton(DialogInterface.BUTTON_POSITIVE)?.setTextColor(danger)
    if (neutral) getButton(DialogInterface.BUTTON_NEUTRAL)?.setTextColor(danger)
    if (negative) getButton(DialogInterface.BUTTON_NEGATIVE)?.setTextColor(danger)
    return this
}

internal fun colorMenuItemDanger(context: Context, menu: Menu, itemId: Int) {
    val item = menu.findItem(itemId) ?: return
    val title = item.title ?: return
    val danger = context.getColor(R.color.danger)
    item.title = SpannableString(title).apply {
        setSpan(
            ForegroundColorSpan(danger),
            0, length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
    }
    item.icon?.mutate()?.setTint(danger)
}
