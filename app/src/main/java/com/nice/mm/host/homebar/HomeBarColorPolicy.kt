// SPDX-License-Identifier: GPL-3.0-only
package com.nice.mm.host.homebar

/** Shared by the docked and glass-free floating paths; disabled categories retain host colors. */
internal data class HomeBarColors(
    val container: Int,
    val active: Int,
    val inactive: Int,
    val tintNativeActive: Boolean,
    val tintNativeInactive: Boolean,
)

internal fun homeBarColors(
    nativeIcons: Boolean,
    surfaces: Boolean,
    accents: Boolean,
    text: Boolean,
    background: Int,
    nativeActive: Int,
    nativeInactive: Int,
    primary: Int,
    surface: Int,
    onSurfaceVariant: Int,
): HomeBarColors = HomeBarColors(
    container = if (surfaces) surface else background,
    active = if (nativeIcons && !accents) nativeActive else primary,
    inactive = if (text) onSurfaceVariant else nativeInactive,
    tintNativeActive = accents,
    tintNativeInactive = text,
)