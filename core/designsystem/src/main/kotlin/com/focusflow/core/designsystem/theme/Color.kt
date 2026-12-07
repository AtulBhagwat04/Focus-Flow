package com.focusflow.core.designsystem.theme

import androidx.compose.ui.graphics.Color

// ─── Brand palette ──────────────────────────────────────────────────────────
// Design principle: "Calm over loud. Few colors, generous spacing, quiet motion."
// Blocking uses a calm neutral tone — never red (which implies error/danger).

// Primary — deep calm blue: the "focus" brand anchor
val FocusPrimary       = Color(0xFF3D6BCC)
val FocusPrimaryDark   = Color(0xFF6B97F0)

// Secondary — muted teal for progress indicators
val FocusSecondary     = Color(0xFF2E8B7A)
val FocusSecondaryDark = Color(0xFF4DBDA8)

// Tertiary — warm gold reserved for rewards / gamification ONLY
val FocusTertiary      = Color(0xFFE8A838)
val FocusTertiaryDark  = Color(0xFFF5C46A)

// Neutral surfaces
val FocusSurface       = Color(0xFFF5F7FF)
val FocusSurfaceDark   = Color(0xFF0F1524)
val FocusSurface2      = Color(0xFFEBEEFB)
val FocusSurface2Dark  = Color(0xFF161D30)

// On-colors
val FocusOnSurface     = Color(0xFF1B1F2E)
val FocusOnSurfaceDark = Color(0xFFE3E7F8)

// Block neutral — calm, not alarming (never use error red for "blocked" state)
val BlockNeutral       = Color(0xFF6B7393)
val BlockNeutralDark   = Color(0xFF9AA3C2)

// Error — reserved for real system errors only
val FocusError         = Color(0xFFBA1A1A)
val FocusErrorDark     = Color(0xFFFFB4AB)

// ─── Nature & Forest Green palette (FocusFlow Brand UI) ──────────────────────
val FocusForestGreen         = Color(0xFF286D4D)
val FocusForestGreenDark     = Color(0xFF52B788)
val FocusForestGreenLight    = Color(0xFF388E65)
val FocusForestGreenDeep     = Color(0xFF1B4E36)
val FocusForestMintBg        = Color(0xFFEBF6F0)
val FocusForestMintBorder    = Color(0xFF6CBD92)
val FocusForestMintBadge     = Color(0xFFD6EFE1)
val FocusForestAccentWave    = Color(0xFF78B999)
val FocusDarkText            = Color(0xFF14221B)
val FocusMutedText           = Color(0xFF41564D)
val FocusCardBorder          = Color(0xFFE2EBE5)
val FocusInactiveIcon        = Color(0xFF64748B)
val FocusNavInactive         = Color(0xFF8B9D95)

// ─── Brand surface tokens (FocusFlow Brand UI) ───────────────────────────────
// Shared so features never hard-code screen/tile backgrounds.
val FocusScreenBackground    = Color(0xFFF7FAF8)
val FocusTileSurface         = Color(0xFFF4F8F5)
val FocusCompletedCardBg     = Color(0xFFEBF3EE)
val FocusCompletedCardBorder = Color(0xFFDCE8DF)
val FocusCompletedMutedText  = Color(0xFF556E61)
val FocusGaugeTrack          = Color(0xFF2B5643)
val FocusGaugeArc            = Color(0xFF52B788)
val FocusCircleRadioBorder   = Color(0xFFB5C9BD)

// ─── Semantic & Functional Derived Shades ─────────────────────────────────────
val FocusDivider             = Color(0xFFF0F4F1)
val FocusSurfaceSelected     = Color(0xFFEAF5EE)
val FocusSurfaceHover        = Color(0xFFF2F8F4)

// Status & Progress (Success, Warning, Info, Destructive)
val FocusSuccess             = Color(0xFF16A34A)
val FocusSuccessContainer    = Color(0xFFD4F3E1)
val FocusSuccessBorder       = Color(0xFFBAE6CD)
val FocusSuccessOnContainer  = Color(0xFF14532D)

val FocusWarning             = Color(0xFFD97706)
val FocusWarningContainer    = Color(0xFFFEF3C7)
val FocusWarningBorder       = Color(0xFFFDE68A)
val FocusWarningOnContainer  = Color(0xFF92400E)

val FocusInfo                = Color(0xFF2563EB)
val FocusInfoContainer       = Color(0xFFEFF5FE)
val FocusInfoBorder          = Color(0xFFDCEAFE)
val FocusInfoOnContainer     = Color(0xFF1E40AF)

val FocusDestructive         = Color(0xFFDC2626)
val FocusDestructiveContainer= Color(0xFFFDF1F0)
val FocusDestructiveBorder   = Color(0xFFFCDADA)
val FocusDestructiveOnContainer = Color(0xFF991B1B)

// Interactive Controls & Toggles
val FocusSwitchTrackUnchecked = Color(0xFFDCE6DF)
val FocusSwitchDisabledTrack  = Color(0xFFEFEFEF)
val FocusSwitchDisabledThumb  = Color(0xFFCCCCCC)
val FocusButtonBgSubtle       = Color(0xFFEBF2ED)
val FocusButtonBorderSubtle   = Color(0xFFCCE3D5)
val FocusShadowColor          = Color(0x121B4E36)
