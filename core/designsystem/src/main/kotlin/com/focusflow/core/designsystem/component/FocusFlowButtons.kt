package com.focusflow.core.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.focusflow.core.designsystem.theme.FocusButtonBorderSubtle
import com.focusflow.core.designsystem.theme.FocusDarkText
import com.focusflow.core.designsystem.theme.FocusForestGreenDeep
import com.focusflow.core.designsystem.theme.FocusForestMintBg
import com.focusflow.core.designsystem.theme.FocusForestMintBorder
import com.focusflow.core.designsystem.theme.FocusShadowColor
import com.focusflow.core.designsystem.theme.OutfitFontFamily

/**
 * Standard Primary Action Button for FocusFlow.
 *
 * Adheres to:
 * - Principle 1 (Simplicity): One clear primary visual anchor.
 * - Principle 6 (Accessibility): 48dp+ touch target, high contrast.
 * - Principle 5 (Feedback): Ripple feedback and integrated loading spinner.
 */
@Composable
fun FocusFlowPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isLoading: Boolean = false,
    leadingIcon: ImageVector? = null,
    containerColor: Color = FocusForestGreenDeep,
    contentColor: Color = Color.White,
) {
    val interactionSource = remember { MutableInteractionSource() }

    Surface(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .shadow(
                elevation = if (enabled && !isLoading) 3.dp else 0.dp,
                shape = RoundedCornerShape(24.dp),
                ambientColor = FocusShadowColor,
                spotColor = FocusShadowColor,
            )
            .clip(RoundedCornerShape(24.dp))
            .clickable(
                enabled = enabled && !isLoading,
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                onClick = onClick,
            )
            .semantics {
                role = Role.Button
                contentDescription = text
            },
        shape = RoundedCornerShape(24.dp),
        color = if (enabled) containerColor else containerColor.copy(alpha = 0.45f),
    ) {
        Row(
            modifier = Modifier
                .defaultMinSize(minHeight = 48.dp)
                .padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = contentColor,
                    strokeWidth = 2.5.dp,
                )
                Spacer(modifier = Modifier.width(10.dp))
            } else if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(19.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
            }

            Text(
                text = text,
                fontFamily = OutfitFontFamily,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = contentColor,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * Standard Secondary Button for FocusFlow (outlined or soft tinted surface).
 */
@Composable
fun FocusFlowSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
    containerColor: Color = Color.White,
    contentColor: Color = FocusForestGreenDeep,
    borderColor: Color = FocusButtonBorderSubtle,
) {
    val interactionSource = remember { MutableInteractionSource() }

    Surface(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .shadow(
                elevation = if (enabled) 1.dp else 0.dp,
                shape = RoundedCornerShape(24.dp),
                ambientColor = FocusShadowColor,
                spotColor = FocusShadowColor,
            )
            .clip(RoundedCornerShape(24.dp))
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                onClick = onClick,
            )
            .semantics {
                role = Role.Button
                contentDescription = text
            },
        shape = RoundedCornerShape(24.dp),
        color = if (enabled) containerColor else containerColor.copy(alpha = 0.5f),
        border = BorderStroke(1.2.dp, if (enabled) borderColor else borderColor.copy(alpha = 0.5f)),
    ) {
        Row(
            modifier = Modifier
                .defaultMinSize(minHeight = 48.dp)
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(17.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
            }

            Text(
                text = text,
                fontFamily = OutfitFontFamily,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
                color = contentColor,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * Reusable Selectable Pill Button (e.g. for duration selectors, mode options, tabs).
 * Guarantees a minimum 48dp touch target and accessibility semantics.
 */
@Composable
fun FocusFlowSelectablePill(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subLabel: String? = null,
    contentDescriptionText: String? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val bgColor by animateColorAsState(
        targetValue = if (isSelected) FocusForestGreenDeep else Color.White,
        animationSpec = tween(durationMillis = 200),
        label = "pill_bg_anim",
    )
    val textColor = if (isSelected) Color.White else FocusDarkText
    val subTextColor = if (isSelected) Color(0xD9FFFFFF) else FocusForestGreenDeep
    val borderColor = if (isSelected) FocusForestGreenDeep else FocusButtonBorderSubtle

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                onClick = onClick,
            )
            .semantics {
                role = Role.RadioButton
                this.selected = isSelected
                contentDescription = contentDescriptionText ?: (if (subLabel != null) "$label $subLabel" else label)
            },
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .shadow(
                    elevation = if (isSelected) 3.dp else 1.dp,
                    shape = RoundedCornerShape(14.dp),
                    ambientColor = FocusShadowColor,
                    spotColor = FocusShadowColor,
                ),
            shape = RoundedCornerShape(14.dp),
            color = bgColor,
            border = BorderStroke(1.2.dp, borderColor),
        ) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                if (subLabel != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = label,
                            fontFamily = OutfitFontFamily,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = textColor,
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = subLabel,
                            fontFamily = OutfitFontFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = subTextColor,
                        )
                    }
                } else {
                    Text(
                        text = label,
                        fontFamily = OutfitFontFamily,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = textColor,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

