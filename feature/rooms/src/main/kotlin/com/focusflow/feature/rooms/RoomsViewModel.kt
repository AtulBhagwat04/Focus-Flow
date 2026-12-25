package com.focusflow.feature.rooms

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.focusflow.core.common.time.Clock
import com.focusflow.core.domain.auth.repository.AuthRepository
import com.focusflow.core.domain.social.model.FocusRoom
import com.focusflow.core.domain.social.model.LeaderboardEntry
import com.focusflow.core.domain.social.model.LeaderboardScope
import com.focusflow.core.domain.social.model.PresenceState
import com.focusflow.core.domain.social.model.RoomParticipant
import com.focusflow.core.domain.social.model.UserPresence
import com.focusflow.core.domain.social.repository.FocusRoomRepository
import com.focusflow.core.domain.social.repository.FriendsRepository
import com.focusflow.core.domain.social.repository.LeaderboardRepository
import com.focusflow.core.domain.social.repository.PresenceRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class RoomsViewModel @Inject constructor(
    private val focusRoomRepository: FocusRoomRepository,
    private val presenceRepository: PresenceRepository,
    private val leaderboardRepository: LeaderboardRepository,
    private val friendsRepository: FriendsRepository,
    private val authRepository: AuthRepository,
    private val clock: Clock,
) : ViewModel() {

    private val selectedTab = MutableStateFlow(0)
    private val leaderboardScope = MutableStateFlow(LeaderboardScope.GLOBAL)
    private val isIncognito = MutableStateFlow(false)
    private val message = MutableStateFlow<String?>(null)

    // Dynamic participants observation for active room
    private val activeRoomParticipants: StateFlow<List<RoomParticipant>> =
        focusRoomRepository.getActiveRoom().flatMapLatest { activeRoom ->
            if (activeRoom != null) {
                presenceRepository.observeRoomPresence(activeRoom.id)
            } else {
                flowOf(emptyList())
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList(),
        )

    private val leaderboardEntries = leaderboardScope.flatMapLatest { scope ->
        leaderboardRepository.getWeeklyLeaderboard(scope)
    }

    val uiState: StateFlow<RoomsUiState> = combine(
        selectedTab,
        focusRoomRepository.getPublicRooms(),
        focusRoomRepository.getActiveRoom(),
        activeRoomParticipants,
        leaderboardEntries,
        leaderboardScope,
        friendsRepository.getFriends(),
        isIncognito,
        message,
    ) { args: Array<Any?> ->
        @Suppress("UNCHECKED_CAST")
        RoomsUiState(
            selectedTab = args[0] as? Int ?: 0,
            publicRooms = args[1] as? List<FocusRoom> ?: emptyList(),
            activeRoom = args[2] as? FocusRoom,
            activeRoomParticipants = args[3] as? List<RoomParticipant> ?: emptyList(),
            leaderboardEntries = args[4] as? List<LeaderboardEntry> ?: emptyList(),
            leaderboardScope = args[5] as? LeaderboardScope ?: LeaderboardScope.GLOBAL,
            friends = args[6] as? List<com.focusflow.core.domain.social.model.Friend> ?: emptyList(),
            isIncognito = args[7] as? Boolean ?: false,
            message = args[8] as? String,
            isLoading = false,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = RoomsUiState(isLoading = true),
    )

    fun onTabSelected(index: Int) {
        selectedTab.value = index
    }

    fun onLeaderboardScopeChanged(scope: LeaderboardScope) {
        leaderboardScope.value = scope
    }

    fun onCreateRoom(
        name: String,
        subjectTag: String,
        durationMinutes: Int,
        isPrivate: Boolean,
        accessCode: String?,
    ) {
        viewModelScope.launch {
            val user = authRepository.currentUser.value
            if (user == null) {
                message.value = "Sign in to host a focus room."
                return@launch
            }
            val boundedDuration = durationMinutes.coerceIn(MIN_ROOM_DURATION_MINUTES, MAX_ROOM_DURATION_MINUTES)
            val room = FocusRoom(
                id = UUID.randomUUID().toString(),
                name = name.ifBlank { "Focus Room" },
                hostUserId = user.id,
                hostDisplayName = user.displayName ?: "Host",
                subjectTag = subjectTag.ifBlank { "General" },
                isPrivate = isPrivate,
                accessCode = if (isPrivate) accessCode else null,
                targetDurationMinutes = boundedDuration,
                participantCount = 1,
                createdAtTimestamp = clock.now(),
            )

            focusRoomRepository.createRoom(room).fold(
                onSuccess = { _ ->
                    message.value = "Created and joined '${room.name}'."
                    // Also register room presence
                    val presence = UserPresence(
                        userId = user.id,
                        displayName = user.displayName ?: "Host",
                        state = PresenceState.FOCUSING,
                        subjectTag = room.subjectTag,
                        lastSeenTimestamp = clock.now(),
                    )
                    presenceRepository.updatePresence(presence)
                },
                onFailure = { error ->
                    message.value = "Failed to create room: ${error.message}"
                },
            )
        }
    }

    fun onJoinRoom(roomId: String, accessCode: String? = null) {
        viewModelScope.launch {
            focusRoomRepository.joinRoom(roomId, accessCode).fold(
                onSuccess = {
                    message.value = "Joined room successfully."
                    val user = authRepository.currentUser.value
                    user?.let { u ->
                        presenceRepository.updatePresence(
                            UserPresence(
                                userId = u.id,
                                displayName = u.displayName ?: "Member",
                                state = PresenceState.FOCUSING,
                                lastSeenTimestamp = clock.now(),
                            )
                        )
                    }
                },
                onFailure = { error ->
                    message.value = "Could not join room: ${error.message}"
                },
            )
        }
    }

    fun onLeaveRoom(roomId: String) {
        viewModelScope.launch {
            focusRoomRepository.leaveRoom(roomId).fold(
                onSuccess = {
                    message.value = "Left room."
                    val user = authRepository.currentUser.value
                    user?.let { u ->
                        presenceRepository.updatePresence(
                            UserPresence(
                                userId = u.id,
                                displayName = u.displayName ?: "Member",
                                state = PresenceState.IDLE,
                                lastSeenTimestamp = clock.now(),
                            )
                        )
                    }
                },
                onFailure = { error ->
                    message.value = "Failed to leave: ${error.message}"
                },
            )
        }
    }

    fun onSendFriendRequest(inviteCode: String) {
        viewModelScope.launch {
            friendsRepository.sendFriendRequest(inviteCode).fold(
                onSuccess = {
                    message.value = "Friend added."
                },
                onFailure = { error ->
                    message.value = "Could not add friend: ${error.message}"
                },
            )
        }
    }

    fun onRemoveFriend(userId: String) {
        viewModelScope.launch {
            friendsRepository.removeFriend(userId).fold(
                onSuccess = {
                    message.value = "Friend removed."
                },
                onFailure = { error ->
                    message.value = "Failed to remove: ${error.message}"
                },
            )
        }
    }

    fun onToggleIncognito(enabled: Boolean) {
        viewModelScope.launch {
            isIncognito.value = enabled
            presenceRepository.setIncognito(enabled)
            message.value = if (enabled) "Incognito active: appearing offline." else "Live presence visible."
        }
    }

    fun onClearMessage() {
        message.value = null
    }

    private companion object {
        const val MIN_ROOM_DURATION_MINUTES = 5
        const val MAX_ROOM_DURATION_MINUTES = 240
    }
}
