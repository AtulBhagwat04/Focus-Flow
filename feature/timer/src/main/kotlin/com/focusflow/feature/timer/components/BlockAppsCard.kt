package com.focusflow.feature.timer.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.focusflow.core.designsystem.theme.FocusCardBorder
import com.focusflow.core.designsystem.theme.FocusDarkText
import com.focusflow.core.designsystem.theme.FocusForestGreen
import com.focusflow.core.designsystem.theme.FocusForestGreenDeep
import com.focusflow.core.designsystem.theme.FocusForestMintBg
import com.focusflow.core.designsystem.theme.FocusMutedText
import com.focusflow.core.designsystem.theme.FocusSwitchTrackUnchecked
import com.focusflow.core.designsystem.theme.OutfitFontFamily
import com.focusflow.feature.timer.R

/**
 * Compact, user-friendly Strict Focus Mode / Block Apps card.
 *
 * Aligned directly below the primary timer action button.
 * Tapping the card opens app selection, while the switch toggles Strict Mode.
 */
@Composable
fun BlockAppsCard(
    isEnabled: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    isSessionActive: Boolean = false,
    blockedAppsCount: Int = 0,
    onNavigateToLimits: (() -> Unit)? = null,
) {
    val title = if (isEnabled) {
        stringResource(R.string.timer_strict_mode_title)
    } else {
        stringResource(R.string.timer_selective_mode_title)
    }

    val subtitle = when {
        isEnabled && isSessionActive -> stringResource(R.string.timer_strict_mode_subtitle_active)
        isEnabled -> stringResource(R.string.timer_strict_mode_subtitle_enabled)
        blockedAppsCount > 0 -> stringResource(R.string.timer_strict_mode_subtitle_disabled_count, blockedAppsCount)
        else -> stringResource(R.string.timer_strict_mode_subtitle_disabled)
    }

    val isTappable = !isSessionActive && onNavigateToLimits != null

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(
                enabled = isTappable,
                indication = ripple(bounded = true),
                interactionSource = remember { MutableInteractionSource() },
                onClick = { onNavigateToLimits?.invoke() },
            )
            .semantics {
                role = Role.Button
                this.contentDescription = "$title, $subtitle"
            },
        shape = RoundedCornerShape(16.dp),
        color = Color.White.copy(alpha = 0.94f),
        border = BorderStroke(
            1.dp,
            FocusCardBorder,
        ),
        shadowElevation = 2.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Compact Icon Badge
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isEnabled) FocusForestMintBg else Color(0xFFF0F4F1)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (isEnabled) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                    contentDescription = null,
                    tint = if (isEnabled) FocusForestGreenDeep else Color(0xFF5A7263),
                    modifier = Modifier.size(18.dp),
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            // Title & Subtitle
            Column(
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = title,
                    fontFamily = OutfitFontFamily,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = FocusDarkText,
                )
                Text(
                    text = subtitle,
                    fontFamily = OutfitFontFamily,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Normal,
                    color = if (isEnabled) FocusForestGreen else FocusMutedText,
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Compact Switch Toggle
            Switch(
                checked = isEnabled,
                onCheckedChange = { if (!isSessionActive) onToggle(it) },
                enabled = !isSessionActive,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = FocusForestGreenDeep,
                    checkedBorderColor = Color.Transparent,
                    disabledCheckedThumbColor = Color.White.copy(alpha = 0.9f),
                    disabledCheckedTrackColor = FocusForestGreenDeep.copy(alpha = 0.8f),
                    uncheckedThumbColor = Color.White,
                    uncheckedTrackColor = FocusSwitchTrackUnchecked,
                    uncheckedBorderColor = Color.Transparent,
                ),
            )
        }
    }
}
