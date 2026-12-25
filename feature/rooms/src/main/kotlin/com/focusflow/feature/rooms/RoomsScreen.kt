package com.focusflow.feature.rooms

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.focusflow.core.designsystem.component.FocusFlowActionButton
import com.focusflow.core.designsystem.component.FocusFlowAppBar
import com.focusflow.core.designsystem.component.FocusFlowChipBadge
import com.focusflow.core.designsystem.component.FocusFlowEmptyState
import com.focusflow.core.designsystem.theme.FocusForestGreenDeep
import com.focusflow.core.designsystem.theme.OutfitFontFamily
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.focusflow.feature.rooms.R
import com.focusflow.core.domain.social.model.FocusRoom
import com.focusflow.core.domain.social.model.LeaderboardScope
import com.focusflow.feature.rooms.components.ActiveRoomBanner
import com.focusflow.feature.rooms.components.CreateRoomDialog
import com.focusflow.feature.rooms.components.FriendsListTab
import com.focusflow.feature.rooms.components.LeaderboardItemCard
import com.focusflow.feature.rooms.components.NoChatNoticeCard
import com.focusflow.feature.rooms.components.RoomCard

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun RoomsScreen(
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    viewModel: RoomsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var showCreateRoomDialog by remember { mutableStateOf(false) }
    var joiningPrivateRoom by remember { mutableStateOf<FocusRoom?>(null) }
    var privatePasscodeInput by remember { mutableStateOf("") }

    LaunchedEffect(uiState.message) {
        uiState.message?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.onClearMessage()
        }
    }

    Scaffold(
        topBar = {
            FocusFlowAppBar(
                title = stringResource(R.string.rooms_screen_title),
                onBack = onBack,
                actions = {
                    FocusFlowActionButton(
                        icon = if (uiState.isIncognito) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                        onClick = { viewModel.onToggleIncognito(!uiState.isIncognito) },
                        contentDescription = stringResource(
                            if (uiState.isIncognito) R.string.rooms_cd_incognito_on else R.string.rooms_cd_incognito_off,
                        ),
                        iconTint = if (uiState.isIncognito) {
                            MaterialTheme.colorScheme.error
                        } else {
                            FocusForestGreenDeep
                        },
                    )
                    FocusFlowChipBadge(
                        text = stringResource(R.string.rooms_action_host),
                        icon = Icons.Default.Add,
                        onClick = { showCreateRoomDialog = true },
                    )
                },
            )
        },
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            // Active Room Banner if currently joined
            uiState.activeRoom?.let { room ->
                ActiveRoomBanner(
                    room = room,
                    participants = uiState.activeRoomParticipants,
                    onLeaveClicked = { viewModel.onLeaveRoom(room.id) },
                )
                Spacer(modifier = Modifier.height(12.dp))
            }

            NoChatNoticeCard()

            Spacer(modifier = Modifier.height(14.dp))

            // Navigation Tabs
            val tabs = listOf(
                stringResource(R.string.rooms_tab_live),
                stringResource(R.string.rooms_tab_leaderboard),
                stringResource(R.string.rooms_tab_buddies),
            )
            PrimaryTabRow(selectedTabIndex = uiState.selectedTab) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = uiState.selectedTab == index,
                        onClick = { viewModel.onTabSelected(index) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        text = {
                            Text(
                                text = title,
                                fontFamily = OutfitFontFamily,
                                fontWeight = if (uiState.selectedTab == index) FontWeight.Bold else FontWeight.Medium,
                            )
                        },
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            when (uiState.selectedTab) {
                0 -> {
                    // Live Rooms Tab
                    if (uiState.publicRooms.isEmpty()) {
                        FocusFlowEmptyState(
                            icon = Icons.Default.Add,
                            title = stringResource(R.string.rooms_empty_title),
                            description = stringResource(R.string.rooms_empty_description),
                            actionLabel = stringResource(R.string.rooms_empty_action),
                            onActionClick = { showCreateRoomDialog = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                        )
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items(
                                items = uiState.publicRooms,
                                key = { it.id },
                            ) { room ->
                                RoomCard(
                                    room = room,
                                    onJoinClicked = {
                                        if (room.isPrivate) {
                                            joiningPrivateRoom = room
                                        } else {
                                            viewModel.onJoinRoom(room.id)
                                        }
                                    },
                                )
                            }
                        }
                    }
                }

                1 -> {
                    // Leaderboard Tab
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(bottom = 12.dp),
                        ) {
                            FilterChip(
                                selected = uiState.leaderboardScope == LeaderboardScope.GLOBAL,
                                onClick = { viewModel.onLeaderboardScopeChanged(LeaderboardScope.GLOBAL) },
                                label = { Text(stringResource(R.string.rooms_filter_global)) },
                            )
                            FilterChip(
                                selected = uiState.leaderboardScope == LeaderboardScope.FRIENDS,
                                onClick = { viewModel.onLeaderboardScopeChanged(LeaderboardScope.FRIENDS) },
                                label = { Text(stringResource(R.string.rooms_filter_buddies)) },
                            )
                        }

                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items(
                                items = uiState.leaderboardEntries,
                                key = { it.userId },
                            ) { entry ->
                                LeaderboardItemCard(entry = entry)
                            }
                        }
                    }
                }

                2 -> {
                    // Friends Tab
                    FriendsListTab(
                        friends = uiState.friends,
                        onAddFriendClicked = viewModel::onSendFriendRequest,
                        onRemoveFriendClicked = viewModel::onRemoveFriend,
                    )
                }
            }
        }
    }

    if (showCreateRoomDialog) {
        CreateRoomDialog(
            onDismiss = { showCreateRoomDialog = false },
            onConfirm = { name, tag, duration, isPrivate, code ->
                showCreateRoomDialog = false
                viewModel.onCreateRoom(name, tag, duration, isPrivate, code)
            },
        )
    }

    joiningPrivateRoom?.let { room ->
        AlertDialog(
            onDismissRequest = {
                joiningPrivateRoom = null
                privatePasscodeInput = ""
            },
            title = { Text(stringResource(R.string.rooms_passcode_dialog_title)) },
            text = {
                OutlinedTextField(
                    value = privatePasscodeInput,
                    onValueChange = { privatePasscodeInput = it },
                    label = { Text(stringResource(R.string.rooms_passcode_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val code = privatePasscodeInput
                        val targetRoomId = room.id
                        joiningPrivateRoom = null
                        privatePasscodeInput = ""
                        viewModel.onJoinRoom(targetRoomId, code)
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    enabled = privatePasscodeInput.isNotBlank(),
                ) {
                    Text(
                        text = stringResource(R.string.rooms_action_join),
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        joiningPrivateRoom = null
                        privatePasscodeInput = ""
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(
                        text = stringResource(R.string.rooms_action_cancel),
                        fontFamily = OutfitFontFamily,
                    )
                }
            },
        )
    }
}
