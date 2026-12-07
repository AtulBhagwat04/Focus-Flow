package com.focusflow.core.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.focusflow.core.designsystem.theme.FocusCardBorder
import com.focusflow.core.designsystem.theme.FocusShadowColor

/**
 * Standard Surface Card for FocusFlow.
 *
 * Implements:
 * - Principle 2 (Consistency): Uniform 18dp corner radius and standard subtle border.
 * - Principle 10 (Aesthetic & Minimalist): Clean whitespace, soft elevation.
 */
@Composable
fun FocusFlowCard(
    modifier: Modifier = Modifier,
    containerColor: Color = Color.White,
    borderColor: Color = FocusCardBorder,
    borderWidth: Dp = 1.dp,
    elevation: Dp = 1.5.dp,
    shape: Shape = RoundedCornerShape(18.dp),
    content: @Composable BoxScope.() -> Unit,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = elevation,
                shape = shape,
                ambientColor = FocusShadowColor,
                spotColor = FocusShadowColor,
            ),
        shape = shape,
        color = containerColor,
        border = BorderStroke(borderWidth, borderColor),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape),
            content = content,
        )
    }
}

/**
 * Elevated Hero Card for signature sections (Home Timer Hero, Stats Summary, Profile Header).
 */
@Composable
fun FocusFlowHeroCard(
    modifier: Modifier = Modifier,
    containerColor: Color = Color.White,
    borderColor: Color = FocusCardBorder,
    shape: Shape = RoundedCornerShape(24.dp),
    elevation: Dp = 4.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = elevation,
                shape = shape,
                ambientColor = FocusShadowColor,
                spotColor = FocusShadowColor,
            ),
        shape = shape,
        color = containerColor,
        border = BorderStroke(1.2.dp, borderColor),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape),
            content = content,
        )
    }
}

