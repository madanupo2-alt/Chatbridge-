package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.ChatMessage
import com.example.data.model.ChatRoom
import com.example.data.model.DirectoryUser
import com.example.data.model.TranslationState
import com.example.data.model.UiState
import com.example.data.repository.ChatRepository
import com.example.data.repository.TranslationRepository
import com.example.util.ImageCompressor
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Represents whether the signed-in phone user has completed initial profile setup.
 */
sealed interface ProfileBootstrapState {
    data object Loading : ProfileBootstrapState
    data object NeedsOnboarding : ProfileBootstrapState
    data class Ready(val profile: DirectoryUser) : ProfileBootstrapState
    data class Error(val message: String) : ProfileBootstrapState
}

/**
 * Scoped to the currently signed-in user ID.
 * Drives real-time chats, directory, profile, group chats, message receipts,
 * swipe/long-press replies, reactions, message deletion, and Gemini Bangla <-> English translation.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(
    private val repository: ChatRepository,
    private val translationRepository: TranslationRepository,
    val currentUserId: String,
) : ViewModel() {

    private val _selectedChatId = MutableStateFlow<String?>(null)
    val selectedChatId: StateFlow<String?> = _selectedChatId.asStateFlow()

    private val _replyingTo = MutableStateFlow<ChatMessage?>(null)
    val replyingTo: StateFlow<ChatMessage?> = _replyingTo.asStateFlow()

    private val _translations = MutableStateFlow<Map<String, TranslationState>>(emptyMap())
    val translations: StateFlow<Map<String, TranslationState>> = _translations.asStateFlow()

    private val _actionError = MutableStateFlow<String?>(null)
    val actionError: StateFlow<String?> = _actionError.asStateFlow()

    private val _isSendingImage = MutableStateFlow(false)
    val isSendingImage: StateFlow<Boolean> = _isSendingImage.asStateFlow()

    private val _isSavingProfile = MutableStateFlow(false)
    val isSavingProfile: StateFlow<Boolean> = _isSavingProfile.asStateFlow()

    private val _profileBootstrapState = MutableStateFlow<ProfileBootstrapState>(ProfileBootstrapState.Loading)
    val profileBootstrapState: StateFlow<ProfileBootstrapState> = _profileBootstrapState.asStateFlow()

    private var typingClearJob: Job? = null
    private var lastTypingChatId: String? = null
    private var currentlyTyping = false
    private val markedDeliveredChats = mutableMapOf<String, String>()

    val myProfile: StateFlow<DirectoryUser?> =
        repository.observeDirectoryUser(currentUserId, currentUserId)
            .catch { error ->
                unwrapFirestoreError(error, "Failed to load profile")
                emit(null)
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = null,
            )

    val chatsState: StateFlow<UiState<List<ChatRoom>>> =
        repository.observeChats(currentUserId)
            .onEach { chats ->
                // Mark incoming messages in other chats as delivered when user is online
                chats.forEach { chat ->
                    if (chat.lastMessageSenderId.isNotBlank() &&
                        chat.lastMessageSenderId != currentUserId &&
                        markedDeliveredChats[chat.id] != chat.lastMessageAt?.toString()
                    ) {
                        markedDeliveredChats[chat.id] = chat.lastMessageAt?.toString().orEmpty()
                        viewModelScope.launch {
                            repository.markChatMessagesDelivered(chat.id, currentUserId)
                        }
                    }
                }
            }
            .map<List<ChatRoom>, UiState<List<ChatRoom>>> { UiState.Success(it) }
            .catch { error -> emit(unwrapFirestoreError(error, "Failed to load chats")) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading,
            )

    val directoryState: StateFlow<UiState<List<DirectoryUser>>> =
        repository.observeDirectory(currentUserId)
            .map<List<DirectoryUser>, UiState<List<DirectoryUser>>> { UiState.Success(it) }
            .catch { error -> emit(unwrapFirestoreError(error, "Failed to load contacts")) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading,
            )

    val activeChatRoom: StateFlow<ChatRoom?> =
        _selectedChatId
            .flatMapLatest { chatId ->
                if (chatId.isNullOrBlank()) flowOf(null)
                else repository.observeChatRoom(chatId, currentUserId)
                    .catch { error ->
                        val unwrapped = unwrapFirestoreError(error, "Failed to observe chat")
                        _actionError.value = unwrapped.message
                        emit(null)
                    }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = null,
            )

    val peerPresence: StateFlow<DirectoryUser?> =
        activeChatRoom
            .map { room ->
                if (room == null || room.groupChat) null else room.peerUid(currentUserId)
            }
            .distinctUntilChanged()
            .flatMapLatest { peerUid ->
                if (peerUid.isNullOrBlank()) flowOf(null)
                else repository.observeDirectoryUser(peerUid, currentUserId)
                    .catch { error ->
                        unwrapFirestoreError(error, "Failed to observe presence")
                        emit(null)
                    }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = null,
            )

    val messagesState: StateFlow<UiState<List<ChatMessage>>> =
        _selectedChatId
            .flatMapLatest { chatId ->
                if (chatId.isNullOrBlank()) {
                    flowOf(UiState.Success(emptyList()))
                } else {
                    repository.observeMessages(chatId, currentUserId)
                        .onEach { messages ->
                            val needReceiptIds = messages
                                .filter { msg ->
                                    msg.senderId != currentUserId &&
                                        (!msg.deliveredTo.contains(currentUserId) || !msg.readBy.contains(currentUserId))
                                }
                                .map { it.id }
                            if (needReceiptIds.isNotEmpty()) {
                                viewModelScope.launch {
                                    repository.markMessagesReceipts(
                                        chatId = chatId,
                                        messageIds = needReceiptIds,
                                        currentUserId = currentUserId,
                                        markDelivered = true,
                                        markRead = true,
                                    )
                                }
                            }
                        }
                        .map<List<ChatMessage>, UiState<List<ChatMessage>>> { list ->
                            UiState.Success(list.filter { !it.deletedFor.contains(currentUserId) })
                        }
                        .catch { error -> emit(unwrapFirestoreError(error, "Failed to load messages")) }
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading,
            )

    fun initializeSignedInSession(user: FirebaseUser, online: Boolean = true) {
        viewModelScope.launch {
            _profileBootstrapState.value = ProfileBootstrapState.Loading
            repository.checkAndSyncUserSession(user, online)
                .onSuccess { existingProfile ->
                    _profileBootstrapState.value = if (existingProfile == null) {
                        ProfileBootstrapState.NeedsOnboarding
                    } else {
                        ProfileBootstrapState.Ready(existingProfile)
                    }
                }
                .onFailure { err ->
                    _profileBootstrapState.value = ProfileBootstrapState.Error(
                        err.localizedMessage ?: "Failed to load your account profile."
                    )
                }
        }
    }

    fun completeFirstTimeProfile(
        context: Context,
        user: FirebaseUser,
        displayName: String,
        about: String,
        photoUri: Uri?,
    ) {
        viewModelScope.launch {
            _isSavingProfile.value = true
            val avatarBase64 = if (photoUri != null) {
                val compressed = ImageCompressor.compressUriToBase64(
                    context = context,
                    uri = photoUri,
                    maxDimensionPx = 320,
                    maxBase64Length = 150_000,
                )
                if (compressed.isFailure) {
                    _actionError.value = compressed.exceptionOrNull()?.localizedMessage
                        ?: "Failed to process selected photo."
                    _isSavingProfile.value = false
                    return@launch
                }
                compressed.getOrNull()
            } else {
                null
            }

            repository.completeFirstLoginProfile(
                user = user,
                displayName = displayName,
                about = about,
                avatarBase64 = avatarBase64,
            ).onSuccess { savedProfile ->
                _profileBootstrapState.value = ProfileBootstrapState.Ready(savedProfile)
            }.onFailure { err ->
                _actionError.value = err.localizedMessage ?: "Could not save your profile."
            }
            _isSavingProfile.value = false
        }
    }

    fun setOnlineStatus(online: Boolean) {
        if (_profileBootstrapState.value !is ProfileBootstrapState.Ready) return
        viewModelScope.launch {
            repository.setOnlineStatus(currentUserId, online)
        }
    }

    suspend fun markOfflineBeforeSignOut() {
        clearTypingImmediately()
        if (_profileBootstrapState.value is ProfileBootstrapState.Ready) {
            repository.setOnlineStatus(currentUserId, false)
        }
    }

    fun selectChat(chatId: String?) {
        if (_selectedChatId.value != chatId) {
            clearTypingImmediately()
            _replyingTo.value = null
            _selectedChatId.value = chatId
        }
    }

    fun setReplyingTo(message: ChatMessage?) {
        _replyingTo.value = message
    }

    fun startChatWith(peer: DirectoryUser, currentUser: FirebaseUser) {
        viewModelScope.launch {
            val me = myProfile.value ?: DirectoryUser(
                userId = currentUser.uid,
                displayName = (currentUser.displayName?.takeIf { it.isNotBlank() }
                    ?: currentUser.phoneNumber?.takeIf { it.isNotBlank() }
                    ?: currentUser.email?.substringBefore("@")
                    ?: "Me").take(80),
                photoUrl = currentUser.photoUrl?.toString()?.take(500),
                discoverable = true,
                online = true,
            )
            repository.getOrCreateChatRoom(me, peer)
                .onSuccess { chatId -> _selectedChatId.value = chatId }
                .onFailure { _actionError.value = it.localizedMessage ?: "Could not open chat." }
        }
    }

    fun createGroupChat(
        context: Context,
        groupName: String,
        selectedMembers: List<DirectoryUser>,
        photoUri: Uri?,
        currentUser: FirebaseUser,
        onCreated: () -> Unit,
    ) {
        viewModelScope.launch {
            val creator = myProfile.value ?: DirectoryUser(
                userId = currentUser.uid,
                displayName = (currentUser.displayName?.takeIf { it.isNotBlank() }
                    ?: currentUser.phoneNumber?.takeIf { it.isNotBlank() }
                    ?: currentUser.email?.substringBefore("@")
                    ?: "Me").take(80),
                photoUrl = currentUser.photoUrl?.toString()?.take(500),
                discoverable = true,
                online = true,
            )
            val photoBase64 = if (photoUri != null) {
                ImageCompressor.compressUriToBase64(context, photoUri, maxDimensionPx = 320, maxBase64Length = 150_000)
                    .getOrNull()
            } else {
                null
            }
            repository.createGroupChat(
                creator = creator,
                groupName = groupName,
                selectedMembers = selectedMembers,
                groupPhotoBase64 = photoBase64,
            ).onSuccess { chatId ->
                _selectedChatId.value = chatId
                onCreated()
            }.onFailure {
                _actionError.value = it.localizedMessage ?: "Could not create group."
            }
        }
    }

    fun addMembersToGroup(chatRoom: ChatRoom, newMembers: List<DirectoryUser>) {
        viewModelScope.launch {
            repository.addGroupMembers(chatRoom, newMembers)
                .onFailure { _actionError.value = it.localizedMessage ?: "Failed to add members." }
        }
    }

    fun updateProfile(
        context: Context,
        displayName: String,
        about: String,
        newAvatarUri: Uri?,
        onSaved: () -> Unit,
    ) {
        viewModelScope.launch {
            _isSavingProfile.value = true
            val avatarBase64 = if (newAvatarUri != null) {
                val compressed = ImageCompressor.compressUriToBase64(
                    context = context,
                    uri = newAvatarUri,
                    maxDimensionPx = 320,
                    maxBase64Length = 150_000,
                )
                if (compressed.isFailure) {
                    _actionError.value = compressed.exceptionOrNull()?.localizedMessage ?: "Failed to process photo."
                    _isSavingProfile.value = false
                    return@launch
                }
                compressed.getOrNull()
            } else {
                null
            }

            repository.updateProfile(
                userId = currentUserId,
                displayName = displayName,
                about = about,
                avatarBase64 = avatarBase64,
            ).onSuccess {
                onSaved()
            }.onFailure {
                _actionError.value = it.localizedMessage ?: "Failed to save profile."
            }
            _isSavingProfile.value = false
        }
    }

    fun onDraftChanged(chatId: String, draft: String) {
        val hasText = draft.isNotBlank()
        if (hasText && !currentlyTyping) {
            currentlyTyping = true
            lastTypingChatId = chatId
            viewModelScope.launch {
                repository.setTyping(chatId, currentUserId, true)
            }
        }
        typingClearJob?.cancel()
        if (hasText) {
            typingClearJob = viewModelScope.launch {
                delay(2_500L)
                currentlyTyping = false
                repository.setTyping(chatId, currentUserId, false)
            }
        } else if (currentlyTyping) {
            clearTypingImmediately()
        }
    }

    fun sendTextMessage(chatRoom: ChatRoom, senderName: String, text: String) {
        if (text.isBlank()) return
        clearTypingImmediately()
        val quoted = _replyingTo.value
        _replyingTo.value = null
        viewModelScope.launch {
            repository.sendMessage(
                chatId = chatRoom.id,
                memberUids = chatRoom.memberUids,
                senderName = senderName,
                text = text,
                imageBase64 = null,
                replyTo = quoted,
                participantNames = chatRoom.participantNames,
                participantPhotos = chatRoom.participantPhotos,
            ).onFailure {
                _actionError.value = it.localizedMessage ?: "Failed to send message."
            }
        }
    }

    fun sendImageMessage(
        context: Context,
        uri: Uri,
        chatRoom: ChatRoom,
        senderName: String,
        caption: String = "",
    ) {
        val quoted = _replyingTo.value
        _replyingTo.value = null
        viewModelScope.launch {
            _isSendingImage.value = true
            val compressed = ImageCompressor.compressUriToBase64(context, uri)
            compressed.onSuccess { base64 ->
                repository.sendMessage(
                    chatId = chatRoom.id,
                    memberUids = chatRoom.memberUids,
                    senderName = senderName,
                    text = caption,
                    imageBase64 = base64,
                    replyTo = quoted,
                    participantNames = chatRoom.participantNames,
                    participantPhotos = chatRoom.participantPhotos,
                ).onFailure {
                    _actionError.value = it.localizedMessage ?: "Failed to send image."
                }
            }.onFailure {
                _actionError.value = it.localizedMessage ?: "Could not process selected image."
            }
            _isSendingImage.value = false
        }
    }

    fun toggleReaction(chatId: String, message: ChatMessage, emoji: String) {
        if (message.deletedForEveryone) return
        viewModelScope.launch {
            repository.toggleReaction(chatId, message, currentUserId, emoji)
                .onFailure { _actionError.value = it.localizedMessage ?: "Could not react to message." }
        }
    }

    fun deleteMessageForMe(chatId: String, messageId: String) {
        viewModelScope.launch {
            repository.deleteMessageForMe(chatId, messageId, currentUserId)
                .onFailure { _actionError.value = it.localizedMessage ?: "Could not delete message." }
        }
    }

    fun deleteMessageForEveryone(chatId: String, messageId: String) {
        viewModelScope.launch {
            repository.deleteMessageForEveryone(chatId, messageId, currentUserId)
                .onFailure { _actionError.value = it.localizedMessage ?: "Could not delete message for everyone." }
        }
    }

    fun onTranslateClicked(message: ChatMessage) {
        if (message.text.isBlank() || message.deletedForEveryone) return
        val existing = _translations.value[message.id]
        if (existing is TranslationState.Success) {
            _translations.update { map ->
                map + (message.id to existing.copy(showOriginal = !existing.showOriginal))
            }
            return
        }
        if (existing is TranslationState.Loading) return

        viewModelScope.launch {
            _translations.update { it + (message.id to TranslationState.Loading) }
            val result = translationRepository.translateBanglaEnglish(message.text)
            result.onSuccess { translated ->
                _translations.update {
                    it + (message.id to TranslationState.Success(translatedText = translated, showOriginal = false))
                }
            }.onFailure { err ->
                _translations.update {
                    it + (message.id to TranslationState.Error(err.localizedMessage ?: "Translation failed"))
                }
            }
        }
    }

    fun clearError() {
        _actionError.value = null
    }

    private fun clearTypingImmediately() {
        typingClearJob?.cancel()
        typingClearJob = null
        val chatId = lastTypingChatId
        if (currentlyTyping && !chatId.isNullOrBlank()) {
            currentlyTyping = false
            lastTypingChatId = null
            viewModelScope.launch {
                repository.setTyping(chatId, currentUserId, false)
            }
        } else {
            currentlyTyping = false
        }
    }

    private fun unwrapFirestoreError(error: Throwable, fallback: String): UiState.Error {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        return UiState.Error(rootError.localizedMessage ?: fallback)
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
