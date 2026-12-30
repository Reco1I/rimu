package com.osudroid.editor.document

import kotlin.math.abs

// The numbers of a .osu file: whole ones are written without decimals, as osu! does.

internal fun formatNumber(value: Double): String =
    if (abs(value) < 1e15 && value == value.toLong().toDouble()) value.toLong().toString() else value.toString()

internal fun formatNumber(value: Float): String =
    if (abs(value) < 1e9f && value == value.toInt().toFloat()) value.toInt().toString() else value.toString()

/**
 * Whether the game reads the number, which it doesn't past this.
 */
internal val Double.isInParseLimit: Boolean
    get() = abs(this) <= Int.MAX_VALUE

internal fun String.toFiniteDoubleOrNull(): Double? = toDoubleOrNull()?.takeIf { it.isInParseLimit }
