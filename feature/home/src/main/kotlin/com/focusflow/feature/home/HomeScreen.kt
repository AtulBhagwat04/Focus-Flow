package com.focusflow.feature.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowDropUp
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.util.Locale
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.semantics.selected
import com.focusflow.core.designsystem.component.CustomDurationDialog
import com.focusflow.core.designsystem.component.FocusFlowActionButton
import com.focusflow.core.designsystem.theme.FocusCardBorder
import com.focusflow.core.designsystem.theme.FocusDarkText
import com.focusflow.core.designsystem.theme.FocusDestructive
import com.focusflow.core.designsystem.theme.FocusDestructiveBorder
import com.focusflow.core.designsystem.theme.FocusDestructiveContainer
import com.focusflow.core.designsystem.theme.FocusFlowDimensions
import com.focusflow.core.designsystem.theme.FocusFlowTheme
import com.focusflow.core.designsystem.theme.FocusForestGreen
import com.focusflow.core.designsystem.theme.FocusForestGreenDeep
import com.focusflow.core.designsystem.theme.FocusForestMintBadge
import com.focusflow.core.designsystem.theme.FocusForestMintBg
import com.focusflow.core.designsystem.theme.FocusForestMintBorder
import com.focusflow.core.designsystem.theme.FocusInfo
import com.focusflow.core.designsystem.theme.FocusInfoBorder
import com.focusflow.core.designsystem.theme.FocusInfoContainer
import com.focusflow.core.designsystem.theme.FocusMutedText
import com.focusflow.core.designsystem.theme.FocusSuccess
import com.focusflow.core.designsystem.theme.FocusSuccessBorder
import com.focusflow.core.designsystem.theme.FocusSuccessContainer
import com.focusflow.core.designsystem.theme.FocusWarning
import com.focusflow.core.designsystem.theme.FocusWarningBorder
import com.focusflow.core.designsystem.theme.FocusWarningContainer
import com.focusflow.core.designsystem.theme.OutfitFontFamily


@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = hiltViewModel(),
    onNavigateToFocus: () -> Unit = {},
    onNavigateToLimits: () -> Unit = {},
    onNavigateToSettings: () -> Unit = {},
    onNavigateToProfile: () -> Unit = {},
    onNavigateToStats: () -> Unit = {},
    onNavigateToTasks: () -> Unit = {},
    onNavigateToRooms: () -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    HomeScreenContent(
        uiState = uiState,
        onNavigateToFocus = onNavigateToFocus,
        onNavigateToLimits = onNavigateToLimits,
        onNavigateToSettings = onNavigateToSettings,
        onNavigateToProfile = onNavigateToProfile,
        onNavigateToStats = onNavigateToStats,
        onNavigateToTasks = onNavigateToTasks,
        onNavigateToRooms = onNavigateToRooms,
        onSelectDuration = viewModel::selectDuration,
        onSelectMode = viewModel::selectMode,
        onStartFocus = {
            viewModel.startFocus()
        },
        onStartFocusWithDuration = { minutes ->
            viewModel.startFocus(minutes)
        },
        onPauseFocus = viewModel::pauseFocus,
        onResumeFocus = viewModel::resumeFocus,
        onStopFocus = viewModel::stopFocus,
        modifier = modifier,
    )
}

/**
 * Stateless content composable for Home screen.
 */
@Composable
fun HomeScreenContent(
    uiState: HomeUiState,
    modifier: Modifier = Modifier,
    onNavigateToFocus: () -> Unit = {},
    onNavigateToLimits: () -> Unit = {},
    onNavigateToSettings: () -> Unit = {},
    onNavigateToProfile: () -> Unit = {},
    onNavigateToStats: () -> Unit = {},
    onNavigateToTasks: () -> Unit = {},
    onNavigateToRooms: () -> Unit = {},
    onSelectDuration: (Int) -> Unit = {},
    onSelectMode: (FocusMode) -> Unit = {},
    onStartFocus: () -> Unit = {},
    onStartFocusWithDuration: (Int) -> Unit = {},
    onPauseFocus: () -> Unit = {},
    onResumeFocus: () -> Unit = {},
    onStopFocus: () -> Unit = {},
) {
    var showCustomDurationDialog by remember { mutableStateOf(false) }
    var showFocusModeDialog by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.White),
    ) {
        // ── 1. Full Screen Scenic Nature Background ──────────────────────────
        Image(
            painter = painterResource(id = R.drawable.bg_home_screen),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )

        // ── 2. Soft Ambient Frost Overlay for Content Legibility ─────────────
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.White.copy(alpha = 0.20f),
                        0.22f to Color(0xFFF7FAF8).copy(alpha = 0.65f),
                        0.55f to Color(0xFFF7FAF8).copy(alpha = 0.88f),
                        1.0f to Color(0xFFF7FAF8).copy(alpha = 0.95f),
                    )
                )
        )

        // ── 3. Foreground Content ────────────────────────────────────────────
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(modifier = Modifier.height(8.dp))

                // ── 1. Greeting + Profile Button Row ──────────────────────────
                HomeGreetingSection(
                    greeting = uiState.greeting,
                    onNavigateToProfile = onNavigateToProfile,
                    profileContentDescription = stringResource(R.string.home_cd_profile),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                )

                // ── 2. Hero Card: "Start a Focus Session" / Active Timer Status ──
                HeroFocusCard(
                    isSessionActive = uiState.isSessionActive,
                    isSessionRunning = uiState.isSessionRunning,
                    isSessionPaused = uiState.isSessionPaused,
                    formattedSessionTime = uiState.formattedSessionTime,
                    sessionRemainingMs = uiState.sessionRemainingMs,
                    sessionProgress = uiState.sessionProgress,
                    selectedDurationMinutes = uiState.selectedDurationMinutes,
                    onSelectDuration = onSelectDuration,
                    onCustomDurationClicked = { showCustomDurationDialog = true },
                    onStartFocus = onStartFocus,
                    onPauseFocus = onPauseFocus,
                    onResumeFocus = onResumeFocus,
                    onStopFocus = onStopFocus,
                    onOpenFocusScreen = onNavigateToFocus,
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(modifier = Modifier.height(14.dp))

                // ── 3. Quick Actions Row ─────────────────────────────────────────
                QuickActionsSection(
                    onNavigateToLimits = onNavigateToLimits,
                    onNavigateToStats = onNavigateToStats,
                    onNavigateToTasks = onNavigateToTasks,
                    onNavigateToRooms = onNavigateToRooms,
                    onFocusModeClicked = { showFocusModeDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(modifier = Modifier.height(14.dp))

                // ── 4. Weekly Progress Card ──────────────────────────────────────
                WeeklyProgressCard(
                    focusedFormatted = uiState.weeklyFocusFormatted,
                    goalPercent = uiState.weeklyGoalPercent,
                    dailyHours = uiState.weeklyDailyHours,
                    onViewDetails = onNavigateToStats,
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(modifier = Modifier.height(14.dp))

                // ── 5. Inspirational Quote Banner ────────────────────────────────
                QuoteBannerCard(
                    quote = uiState.quote,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp),
                )

                // ── 6. Bottom Navigation Bar Spacing ─────────────────────────────
                Spacer(
                    modifier = Modifier
                        .navigationBarsPadding()
                        .height(96.dp)
                )
            }
        }
    }

    // ── Dialogs ──────────────────────────────────────────────────────────────
    if (showCustomDurationDialog) {
        CustomDurationDialog(
            currentMinutes = uiState.selectedDurationMinutes,
            onDismiss = { showCustomDurationDialog = false },
            onConfirm = { minutes ->
                onStartFocusWithDuration(minutes)
                showCustomDurationDialog = false
            },
        )
    }

    if (showFocusModeDialog) {
        FocusModeDialog(
            selectedMode = uiState.selectedMode,
            onSelectMode = { mode ->
                onSelectMode(mode)
                showFocusModeDialog = false
            },
            onDismiss = { showFocusModeDialog = false },
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 1. Greeting Section
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun HomeGreetingSection(
    greeting: String,
    onNavigateToProfile: () -> Unit,
    profileContentDescription: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        // ── Left: Greeting Text ───────────────────────────────────────────────
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = greeting,
                fontFamily = OutfitFontFamily,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = FocusMutedText,
            )

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.semantics { heading() },
            ) {
                Text(
                    text = stringResource(R.string.home_headline_lets),
                    fontFamily = OutfitFontFamily,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = FocusDarkText,
                    letterSpacing = (-0.5).sp,
                )
                Text(
                    text = stringResource(R.string.home_headline_focus_word),
                    fontFamily = OutfitFontFamily,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = FocusForestGreen,
                    letterSpacing = (-0.5).sp,
                )
                Text(
                    text = stringResource(R.string.home_headline_today_word),
                    fontFamily = OutfitFontFamily,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = FocusDarkText,
                    letterSpacing = (-0.5).sp,
                )
            }

            Spacer(modifier = Modifier.height(3.dp))

            Text(
                text = stringResource(R.string.home_headline_small_steps),
                fontFamily = OutfitFontFamily,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Normal,
                color = FocusMutedText,
            )
        }

        // ── Right: Profile Action Button ──────────────────────────────────────
        Spacer(modifier = Modifier.width(12.dp))
        FocusFlowActionButton(
            icon = Icons.Outlined.Person,
            onClick = onNavigateToProfile,
            contentDescription = profileContentDescription,
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 2. Hero Focus Card
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun HeroFocusCard(
    isSessionActive: Boolean,
    isSessionRunning: Boolean,
    isSessionPaused: Boolean,
    formattedSessionTime: String,
    sessionRemainingMs: Long,
    sessionProgress: Float,
    selectedDurationMinutes: Int,
    onSelectDuration: (Int) -> Unit,
    onCustomDurationClicked: () -> Unit,
    onStartFocus: () -> Unit,
    onPauseFocus: () -> Unit,
    onResumeFocus: () -> Unit,
    onStopFocus: () -> Unit,
    onOpenFocusScreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val startFocusActionLabel = stringResource(R.string.home_hero_start_btn)
    val minUnitLabel = stringResource(R.string.home_hero_min_label)

    Surface(
        modifier = modifier.shadow(
            elevation = 6.dp,
            shape = RoundedCornerShape(26.dp),
            ambientColor = Color(0x0C000000),
            spotColor = Color(0x18000000),
        ),
        shape = RoundedCornerShape(26.dp),
        color = Color.White,
        border = BorderStroke(1.dp, FocusCardBorder),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp)),
        ) {
            // Calm background photo on the card with warm daylight and plants
            Image(
                painter = painterResource(id = R.drawable.bg_hero_focus_card),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.Center,
                modifier = Modifier.matchParentSize(),
            )

            // Warm subtle scrim preserving the natural light and leaf silhouettes
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.White.copy(alpha = 0.88f),
                            0.45f to Color(0xFFFAF9F6).copy(alpha = 0.84f),
                            1.0f to Color(0xFFFAF9F6).copy(alpha = 0.88f),
                        ),
                    ),
            )

            if (isSessionActive) {
                // ── Active Focus Session Status ─────────────────────────────
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.Start,
                ) {
                    // Row 1: Status Pill ("● Focusing" / "❚❚ Paused") + "Focus Screen >" link
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSessionRunning) FocusSuccessContainer else FocusWarningContainer,
                            border = BorderStroke(1.dp, if (isSessionRunning) FocusSuccessBorder else FocusWarningBorder),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(if (isSessionRunning) FocusSuccess else FocusWarning),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isSessionRunning) stringResource(R.string.home_session_active_focusing)
                                           else stringResource(R.string.home_session_active_paused),
                                    fontFamily = OutfitFontFamily,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSessionRunning) FocusForestGreenDeep else Color(0xFF92400E),
                                )
                            }
                        }

                        val openFocusInteractionSource = remember { MutableInteractionSource() }
                        Row(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp, minWidth = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(
                                    indication = ripple(bounded = true),
                                    interactionSource = openFocusInteractionSource,
                                    onClick = onOpenFocusScreen,
                                )
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.home_session_open_focus_screen),
                                fontFamily = OutfitFontFamily,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = FocusForestGreenDeep,
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = FocusForestGreenDeep,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Row 2: Live Countdown + Subtitle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Column {
                            Text(
                                text = formattedSessionTime,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 32.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = FocusDarkText,
                                letterSpacing = (-0.5).sp,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            val remainingMinutes = ((sessionRemainingMs + 59_999L) / 60_000L).coerceAtLeast(0L)
                            Text(
                                text = "$selectedDurationMinutes min • $remainingMinutes min ${stringResource(R.string.home_session_remaining)}",
                                fontFamily = OutfitFontFamily,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = FocusMutedText,
                            )
                        }

                        Text(
                            text = "${(sessionProgress.coerceIn(0f, 1f) * 100).toInt()}%",
                            fontFamily = OutfitFontFamily,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = FocusForestGreenDeep,
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Row 3: Progress Bar
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(Color(0xFFE4ECE6)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(fraction = sessionProgress.coerceIn(0f, 1f))
                                .clip(RoundedCornerShape(3.dp))
                                .background(FocusForestGreenDeep),
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Row 4: Controls (Pause/Resume + End)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Pause or Resume
                        val pauseInteractionSource = remember { MutableInteractionSource() }
                        Surface(
                            modifier = Modifier
                                .weight(1.4f)
                                .defaultMinSize(minHeight = 48.dp)
                                .height(48.dp)
                                .shadow(
                                    elevation = 3.dp,
                                    shape = RoundedCornerShape(24.dp),
                                    ambientColor = Color(0x201B4E36),
                                    spotColor = Color(0x351B4E36),
                                )
                                .clip(RoundedCornerShape(24.dp))
                                .clickable(
                                    indication = ripple(bounded = true),
                                    interactionSource = pauseInteractionSource,
                                    onClick = if (isSessionRunning) onPauseFocus else onResumeFocus,
                                )
                                .semantics { role = Role.Button },
                            shape = RoundedCornerShape(24.dp),
                            color = FocusForestGreenDeep,
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = if (isSessionRunning) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isSessionRunning) stringResource(R.string.home_session_btn_pause)
                                           else stringResource(R.string.home_session_btn_resume),
                                    fontFamily = OutfitFontFamily,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                )
                            }
                        }

                        // End Session (Solid White Pill with Forest Green contrast)
                        val stopInteractionSource = remember { MutableInteractionSource() }
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .height(48.dp)
                                .shadow(
                                    elevation = 1.5.dp,
                                    shape = RoundedCornerShape(24.dp),
                                    ambientColor = Color(0x101B4E36),
                                    spotColor = Color(0x1A1B4E36),
                                )
                                .clip(RoundedCornerShape(24.dp))
                                .clickable(
                                    indication = ripple(bounded = true),
                                    interactionSource = stopInteractionSource,
                                    onClick = onStopFocus,
                                )
                                .semantics { role = Role.Button },
                            shape = RoundedCornerShape(24.dp),
                            color = Color.White,
                            border = BorderStroke(1.5.dp, Color(0xFFCCE3D5)),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = null,
                                    tint = FocusForestGreenDeep,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = stringResource(R.string.home_session_btn_end),
                                    fontFamily = OutfitFontFamily,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = FocusForestGreenDeep,
                                )
                            }
                        }
                    }
                }
            } else {
                // ── Idle Session Start Config ────────────────────────────────
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.Start,
                ) {
                    Text(
                        text = stringResource(R.string.home_hero_title),
                        fontFamily = OutfitFontFamily,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = FocusDarkText,
                        letterSpacing = (-0.3).sp,
                        textAlign = TextAlign.Start,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Spacer(modifier = Modifier.height(2.dp))

                    Text(
                        text = stringResource(R.string.home_hero_subtitle),
                        fontFamily = OutfitFontFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Normal,
                        color = FocusMutedText,
                        lineHeight = 17.sp,
                        textAlign = TextAlign.Start,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    // Duration Selector Cards: 25, 50, 90, Custom
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val standardDurations = listOf(25, 50, 90)
                        standardDurations.forEach { duration ->
                            val isSelected = selectedDurationMinutes == duration
                            DurationPill(
                                durationNumber = duration.toString(),
                                unitLabel = minUnitLabel,
                                isSelected = isSelected,
                                onClick = { onSelectDuration(duration) },
                                modifier = Modifier.weight(1f),
                            )
                        }

                        // Custom Pill
                        val isCustom = selectedDurationMinutes !in standardDurations
                        CustomPill(
                            isSelected = isCustom,
                            customMinutes = selectedDurationMinutes,
                            unitLabel = minUnitLabel,
                            onClick = onCustomDurationClicked,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // "Start Focus" CTA Button (Wide Pill)
                    val startInteractionSource = remember { MutableInteractionSource() }
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .height(48.dp)
                            .shadow(
                                elevation = 3.dp,
                                shape = RoundedCornerShape(24.dp),
                                ambientColor = Color(0x201B4E36),
                                spotColor = Color(0x351B4E36),
                            )
                            .clip(RoundedCornerShape(24.dp))
                            .clickable(
                                indication = ripple(bounded = true),
                                interactionSource = startInteractionSource,
                                onClickLabel = startFocusActionLabel,
                                onClick = onStartFocus,
                            )
                            .semantics {
                                role = Role.Button
                                contentDescription = startFocusActionLabel
                            },
                        shape = RoundedCornerShape(23.dp),
                        color = FocusForestGreenDeep,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(19.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = startFocusActionLabel,
                                fontFamily = OutfitFontFamily,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DurationPill(
    durationNumber: String,
    unitLabel: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val bgColor by animateColorAsState(
        targetValue = if (isSelected) FocusForestGreenDeep else Color.White,
        animationSpec = tween(durationMillis = 200),
        label = "pill_bg",
    )
    val numberColor = if (isSelected) Color.White else FocusDarkText
    val unitColor = if (isSelected) Color(0xD9FFFFFF) else FocusForestGreenDeep
    val borderColor = if (isSelected) FocusForestGreenDeep else Color(0xFFCCE3D5)

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(
                indication = ripple(bounded = true),
                interactionSource = interactionSource,
                onClick = onClick,
            )
            .semantics {
                role = Role.RadioButton
                this.selected = isSelected
                this.contentDescription = "$durationNumber $unitLabel"
            },
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .shadow(
                    elevation = if (isSelected) 3.dp else 1.5.dp,
                    shape = RoundedCornerShape(12.dp),
                    ambientColor = if (isSelected) Color(0x201B4E36) else Color(0x06000000),
                    spotColor = if (isSelected) Color(0x351B4E36) else Color(0x0C000000),
                ),
            shape = RoundedCornerShape(12.dp),
            color = bgColor,
            border = BorderStroke(1.2.dp, borderColor),
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = durationNumber,
                    fontFamily = OutfitFontFamily,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = numberColor,
                    lineHeight = 16.sp,
                )
                Text(
                    text = unitLabel,
                    fontFamily = OutfitFontFamily,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = unitColor,
                    lineHeight = 11.sp,
                )
            }
        }
    }
}

@Composable
private fun CustomPill(
    isSelected: Boolean,
    customMinutes: Int,
    unitLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val bgColor by animateColorAsState(
        targetValue = if (isSelected) FocusForestGreenDeep else Color.White,
        animationSpec = tween(durationMillis = 200),
        label = "custom_pill_bg",
    )
    val borderColor = if (isSelected) FocusForestGreenDeep else Color(0xFFCCE3D5)
    val customCd = if (isSelected) "$customMinutes $unitLabel" else stringResource(R.string.home_hero_custom)

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(
                indication = ripple(bounded = true),
                interactionSource = interactionSource,
                onClick = onClick,
            )
            .semantics {
                role = Role.RadioButton
                this.selected = isSelected
                this.contentDescription = customCd
            },
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .shadow(
                    elevation = if (isSelected) 3.dp else 1.5.dp,
                    shape = RoundedCornerShape(12.dp),
                    ambientColor = if (isSelected) Color(0x201B4E36) else Color(0x06000000),
                    spotColor = if (isSelected) Color(0x351B4E36) else Color(0x0C000000),
                ),
            shape = RoundedCornerShape(12.dp),
            color = bgColor,
            border = BorderStroke(1.2.dp, borderColor),
        ) {
            if (isSelected) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = customMinutes.toString(),
                        fontFamily = OutfitFontFamily,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        lineHeight = 16.sp,
                    )
                    Text(
                        text = unitLabel,
                        fontFamily = OutfitFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xD9FFFFFF),
                        lineHeight = 11.sp,
                    )
                }
            } else {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.home_hero_custom),
                        fontFamily = OutfitFontFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = FocusDarkText,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 3. Quick Actions Section
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun QuickActionsSection(
    onNavigateToLimits: () -> Unit,
    onNavigateToStats: () -> Unit,
    onNavigateToTasks: () -> Unit,
    onNavigateToRooms: () -> Unit,
    onFocusModeClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        // Section Header
        Text(
            text = stringResource(R.string.home_section_quick_actions),
            fontFamily = OutfitFontFamily,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            color = FocusDarkText,
            letterSpacing = (-0.3).sp,
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Horizontal Row of Compact Action Pills
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            QuickActionPill(
                title = stringResource(R.string.home_action_block_apps),
                containerColor = FocusDestructiveContainer,
                borderColor = FocusDestructiveBorder,
                iconBadgeBg = Color(0xFFFDDCDC),
                iconContent = {
                    Icon(
                        imageVector = Icons.Outlined.Block,
                        contentDescription = null,
                        tint = FocusDestructive,
                        modifier = Modifier.size(15.dp),
                    )
                },
                onClick = onNavigateToLimits,
            )

            QuickActionPill(
                title = stringResource(R.string.home_action_focus_stats),
                containerColor = FocusSuccessContainer.copy(alpha = 0.5f),
                borderColor = FocusSuccessBorder,
                iconBadgeBg = FocusSuccessContainer,
                iconContent = {
                    BarChartStatsIcon(
                        tint = FocusForestGreenDeep,
                        modifier = Modifier.size(15.dp),
                    )
                },
                onClick = onNavigateToStats,
            )

            QuickActionPill(
                title = stringResource(R.string.home_action_tasks),
                containerColor = FocusInfoContainer,
                borderColor = FocusInfoBorder,
                iconBadgeBg = FocusInfoContainer,
                iconContent = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Assignment,
                        contentDescription = null,
                        tint = FocusInfo,
                        modifier = Modifier.size(15.dp),
                    )
                },
                onClick = onNavigateToTasks,
            )

            QuickActionPill(
                title = stringResource(R.string.home_action_focus_mode_card),
                containerColor = FocusForestMintBg,
                borderColor = FocusForestMintBorder.copy(alpha = 0.6f),
                iconBadgeBg = FocusForestMintBadge,
                iconContent = {
                    SproutIcon(
                        tint = FocusForestGreenDeep,
                        modifier = Modifier.size(15.dp),
                    )
                },
                onClick = onFocusModeClicked,
            )

            QuickActionPill(
                title = stringResource(R.string.home_action_rooms),
                containerColor = FocusInfoContainer.copy(alpha = 0.6f),
                borderColor = FocusInfoBorder,
                iconBadgeBg = FocusInfoContainer,
                iconContent = {
                    Icon(
                        imageVector = Icons.Outlined.Groups,
                        contentDescription = null,
                        tint = FocusInfo,
                        modifier = Modifier.size(15.dp),
                    )
                },
                onClick = onNavigateToRooms,
            )
        }
    }
}

@Composable
private fun QuickActionPill(
    title: String,
    containerColor: Color,
    borderColor: Color,
    iconBadgeBg: Color,
    iconContent: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(
                indication = ripple(bounded = true),
                interactionSource = interactionSource,
                onClick = onClick,
            )
            .semantics {
                role = Role.Button
                this.contentDescription = title
            },
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.height(42.dp),
            shape = RoundedCornerShape(21.dp),
            color = containerColor,
            border = BorderStroke(1.dp, borderColor),
            shadowElevation = 1.dp,
        ) {
            Row(
                modifier = Modifier.padding(start = 6.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(iconBadgeBg),
                    contentAlignment = Alignment.Center,
                ) {
                    iconContent()
                }

                Spacer(modifier = Modifier.width(8.dp))

                Text(
                    text = title,
                    fontFamily = OutfitFontFamily,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = FocusDarkText,
                )
            }
        }
    }
}

@Composable
private fun BarChartStatsIcon(
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val barWidth = (w * 0.20f).coerceAtLeast(1.5f)
        val cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)

        // Left bar (medium-short)
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.12f, h * 0.44f),
            size = Size(barWidth, h * 0.46f),
            cornerRadius = cornerRadius,
        )

        // Center bar (tallest)
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.40f, h * 0.16f),
            size = Size(barWidth, h * 0.74f),
            cornerRadius = cornerRadius,
        )

        // Right bar (medium)
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.68f, h * 0.28f),
            size = Size(barWidth, h * 0.62f),
            cornerRadius = cornerRadius,
        )
    }
}

@Composable
private fun SproutIcon(
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val strokeW = (size.width * 0.10f).coerceAtLeast(1.5f)
        val stroke = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val w = size.width
        val h = size.height

        // Stem
        drawLine(
            color = tint,
            start = Offset(w * 0.5f, h * 0.88f),
            end = Offset(w * 0.5f, h * 0.46f),
            strokeWidth = strokeW,
            cap = StrokeCap.Round,
        )

        // Left leaf outline
        val leftLeaf = Path().apply {
            moveTo(w * 0.5f, h * 0.54f)
            cubicTo(
                w * 0.28f, h * 0.65f,
                w * 0.06f, h * 0.35f,
                w * 0.12f, h * 0.18f,
            )
            cubicTo(
                w * 0.28f, h * 0.12f,
                w * 0.44f, h * 0.32f,
                w * 0.5f, h * 0.54f,
            )
        }
        drawPath(leftLeaf, tint, style = stroke)

        // Right leaf outline
        val rightLeaf = Path().apply {
            moveTo(w * 0.5f, h * 0.46f)
            cubicTo(
                w * 0.72f, h * 0.56f,
                w * 0.94f, h * 0.30f,
                w * 0.88f, h * 0.15f,
            )
            cubicTo(
                w * 0.72f, h * 0.08f,
                w * 0.56f, h * 0.28f,
                w * 0.5f, h * 0.46f,
            )
        }
        drawPath(rightLeaf, tint, style = stroke)
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 4. Weekly Progress Card
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun WeeklyProgressCard(
    focusedFormatted: String,
    goalPercent: Int,
    dailyHours: List<Pair<String, Float>>,
    onViewDetails: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.shadow(
            elevation = 3.dp,
            shape = RoundedCornerShape(18.dp),
            ambientColor = Color(0x0A000000),
            spotColor = Color(0x10000000),
        ),
        shape = RoundedCornerShape(18.dp),
        color = Color.White,
        border = BorderStroke(1.dp, FocusCardBorder),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 13.dp),
        ) {
            // Header: Icon + "Weekly Progress" | "View Details >"
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.BarChart,
                        contentDescription = null,
                        tint = FocusForestGreen,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.home_weekly_title),
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF0F172A),
                    )
                }

                val viewDetailsInteraction = remember { MutableInteractionSource() }
                Row(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp, minWidth = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(
                            indication = ripple(bounded = true),
                            interactionSource = viewDetailsInteraction,
                            onClick = onViewDetails,
                        )
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${stringResource(R.string.home_weekly_view_details)} >",
                        fontFamily = OutfitFontFamily,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = FocusForestGreenDeep,
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Body: Weekly Hours & Bar Chart (Left) | Circular Gauge (Right)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                // Left Column: Hours + 7-Day Bar Chart
                Column(
                    modifier = Modifier.weight(1.5f),
                ) {
                    Text(
                        text = focusedFormatted,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFF0F172A),
                        letterSpacing = (-0.5).sp,
                    )
                    Text(
                        text = stringResource(R.string.home_weekly_focused_this_week),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Normal,
                        color = Color(0xFF64748B),
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    // 7-day Bar chart (Mon to Sun)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        val hasAnyFocus = dailyHours.any { it.second > 0f }
                        val maxDailyHour = if (hasAnyFocus) (dailyHours.maxOf { it.second }).coerceAtLeast(0.5f) else 1f
                        dailyHours.forEach { (day, hours) ->
                            val barHeightFraction = if (hours > 0f) (hours / maxDailyHour).coerceIn(0.18f, 1f) else 0.08f
                            val targetBarDp = (42 * barHeightFraction).dp
                            val barColor = if (hours > 0f) Color(0xFF76A88E) else Color(0xFFE2E8F0)

                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(13.dp)
                                        .height(targetBarDp)
                                        .clip(
                                            RoundedCornerShape(
                                                topStart = 5.dp,
                                                topEnd = 5.dp,
                                                bottomStart = 3.dp,
                                                bottomEnd = 3.dp
                                            )
                                        )
                                        .background(barColor),
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = day,
                                    fontSize = 10.sp,
                                    fontWeight = if (hours > 0f) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (hours > 0f) Color(0xFF0F172A) else Color(0xFF64748B),
                                )
                            }
                        }
                    }
                }

                // Right Column: Circular Goal Progress Ring
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .padding(2.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    val animatedSweep by animateFloatAsState(
                        targetValue = (goalPercent / 100f) * 360f,
                        animationSpec = tween(durationMillis = 800),
                        label = "progress_sweep",
                    )

                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val strokeWidth = 6.5.dp.toPx()
                        val diameter = size.minDimension - strokeWidth
                        val topLeft = Offset(strokeWidth / 2, strokeWidth / 2)

                        // Background Track Ring
                        drawArc(
                            color = Color(0xFFE5ECE8),
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = Size(diameter, diameter),
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                        )

                        // Foreground Progress Arc
                        drawArc(
                            color = FocusForestGreenDeep,
                            startAngle = -90f,
                            sweepAngle = animatedSweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = Size(diameter, diameter),
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                        )
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = "$goalPercent%",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color(0xFF0F172A),
                        )
                        Text(
                            text = stringResource(R.string.home_weekly_goal_label),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Normal,
                            color = Color(0xFF64748B),
                        )
                    }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 5. Inspirational Quote Banner
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun QuoteBannerCard(
    quote: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.shadow(
            elevation = 2.dp,
            shape = RoundedCornerShape(18.dp),
            ambientColor = Color(0x06000000),
            spotColor = Color(0x0A000000),
        ),
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFFEAF4EE),
        border = BorderStroke(1.dp, Color(0xFFD6E8DC)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(76.dp)
                .clip(RoundedCornerShape(18.dp)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Left Quote Content
            Column(
                modifier = Modifier
                    .weight(1.4f)
                    .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = "“",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = FocusForestGreenDeep,
                    lineHeight = 20.sp,
                )
                Text(
                    text = quote,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF1E293B),
                    lineHeight = 16.sp,
                )
            }

            // Right Mountain Sunrise Artwork
            Image(
                painter = painterResource(id = R.drawable.bg_quote_mountain),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.CenterEnd,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Dialogs: Custom Duration & Focus Mode
// ─────────────────────────────────────────────────────────────────────────────

// CustomDurationDialog, TimeStepperBox, BotanicalClockBadge, and BotanicalLeafSprig
// are shared from core:designsystem: com.focusflow.core.designsystem.component.CustomDurationDialog


@Composable
private fun FocusModeDialog(
    selectedMode: FocusMode,
    onSelectMode: (FocusMode) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.home_section_focus_mode),
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FocusModeOption(
                    title = stringResource(R.string.home_mode_work_title),
                    subtitle = stringResource(R.string.home_mode_work_subtitle),
                    isSelected = selectedMode == FocusMode.WORK,
                    onClick = { onSelectMode(FocusMode.WORK) },
                )
                FocusModeOption(
                    title = stringResource(R.string.home_mode_study_title),
                    subtitle = stringResource(R.string.home_mode_study_subtitle),
                    isSelected = selectedMode == FocusMode.STUDY,
                    onClick = { onSelectMode(FocusMode.STUDY) },
                )
                FocusModeOption(
                    title = stringResource(R.string.home_mode_personal_title),
                    subtitle = stringResource(R.string.home_mode_personal_subtitle),
                    isSelected = selectedMode == FocusMode.PERSONAL,
                    onClick = { onSelectMode(FocusMode.PERSONAL) },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.home_custom_dialog_cancel), color = Color(0xFF64748B))
            }
        },
        shape = RoundedCornerShape(20.dp),
        containerColor = Color.White,
    )
}

@Composable
private fun FocusModeOption(
    title: String,
    subtitle: String,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(
                indication = ripple(bounded = true),
                interactionSource = interactionSource,
                onClick = onClick,
            )
            .semantics {
                role = Role.RadioButton
                this.selected = isSelected
                this.contentDescription = "$title: $subtitle"
            },
        shape = RoundedCornerShape(14.dp),
        color = if (isSelected) FocusForestMintBg else Color(0xFFF8FAF8),
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) FocusForestMintBorder else Color(0xFFE2E8F0),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text(
                    text = title,
                    fontFamily = OutfitFontFamily,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isSelected) FocusForestGreenDeep else FocusDarkText,
                )
                Text(
                    text = subtitle.replace("\n", " "),
                    fontFamily = OutfitFontFamily,
                    fontSize = 12.sp,
                    color = FocusMutedText,
                )
            }
        }
    }
}

// ── Previews ─────────────────────────────────────────────────────────────────

@Preview(showBackground = true, showSystemUi = true, name = "Home — Reference Design")
@Composable
private fun HomeScreenReferencePreview() {
    FocusFlowTheme(darkTheme = false) {
        HomeScreenContent(uiState = HomeUiState())
    }
}

@Preview(showBackground = true, name = "Custom Duration Dialog")
@Composable
private fun CustomDurationDialogPreview() {
    FocusFlowTheme(darkTheme = false) {
        CustomDurationDialog(
            currentMinutes = 30,
            onDismiss = {},
            onConfirm = {},
        )
    }
}
