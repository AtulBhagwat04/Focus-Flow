package com.focusflow.core.designsystem.theme

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * FocusFlow Centralized Spacing, Touch Targets, and Component Dimensions.
 * Follows a 4dp base grid with an 8dp rhythm (UI_UX_SPEC.md §2, Principle 2).
 */
object FocusFlowDimensions {
    // ── Spacing ──────────────────────────────────────────────────────────────
    val SpacingXxs: Dp = 2.dp
    val SpacingXs: Dp  = 4.dp
    val SpacingSm: Dp  = 8.dp
    val SpacingMd: Dp  = 12.dp
    val SpacingLg: Dp  = 16.dp
    val SpacingXl: Dp  = 20.dp
    val SpacingXxl: Dp = 24.dp
    val Spacing3Xl: Dp = 32.dp
    val Spacing4Xl: Dp = 40.dp

    // ── Accessibility Touch Targets (Principle 6) ────────────────────────────
    val MinTouchTarget: Dp = 48.dp

    // ── Standard Button Heights ──────────────────────────────────────────────
    val ButtonHeightSm: Dp  = 40.dp
    val ButtonHeightMd: Dp  = 48.dp
    val ButtonHeightLg: Dp  = 54.dp

    // ── Icon Sizes ───────────────────────────────────────────────────────────
    val IconXs: Dp = 14.dp
    val IconSm: Dp = 18.dp
    val IconMd: Dp = 22.dp
    val IconLg: Dp = 26.dp
    val IconXl: Dp = 32.dp

    // ── Standard Corner Radii ────────────────────────────────────────────────
    val RadiusXs: Dp   = 6.dp
    val RadiusSm: Dp   = 10.dp
    val RadiusMd: Dp   = 14.dp
    val RadiusLg: Dp   = 18.dp
    val RadiusXl: Dp   = 24.dp
    val RadiusPill: Dp = 100.dp
}

