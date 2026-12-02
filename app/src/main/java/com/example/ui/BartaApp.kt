package com.example.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.data.preferences.ThemePreferences
import com.example.data.repository.ChatRepository
import com.example.data.repository.TranslationRepository
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.FirstLoginProfileScreen
import com.example.ui.auth.signOutSafely
import com.example.ui.screens.ChatListScreen
import com.example.ui.screens.ChatRoomScreen
import com.example.ui.screens.CreateGroupSheet
import com.example.ui.screens.GroupInfoSheet
import com.example.ui.screens.NewChatSheet
import com.example.ui.screens.ProfileScreen
import com.example.ui.theme.BartaChatTheme
import com.example.ui.theme.BartaTheme
import com.example.ui.viewmodel.ChatViewModel
import com.example.ui.viewmodel.ProfileBootstrapState
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

/**
 * Root application composable gating all Firestore listeners behind Firebase Phone Authentication,
 * keeping signed-in users logged in across sessions, onboarding first-time users, and adapting
 * between mobile single-pane and tablet list-detail layouts.
 */
@Composable
fun BartaApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val themePreferences = remember(context) { ThemePreferences(context.applicationContext) }
    val savedDarkMode by themePreferences.isDarkMode.collectAsStateWithLifecycle(initialValue = null)
    val systemDark = isSystemInDarkTheme()
    val isDarkMode = savedDarkMode ?: systemDark

    val toggleDarkMode: () -> Unit = {
        scope.launch {
            themePreferences.setDarkMode(!isDarkMode)
        }
    }

    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    BartaChatTheme(darkTheme = isDarkMode) {
        val user = currentUser
        if (user == null) {
            AuthScreen(
                isDarkMode = isDarkMode,
                onToggleDarkMode = toggleDarkMode,
                onAuthSuccess = { currentUser = Firebase.auth.currentUser },
            )
        } else {
            key(user.uid) {
                AuthenticatedChatShell(
                    user = user,
                    isDarkMode = isDarkMode,
                    onToggleDarkMode = toggleDarkMode,
                )
            }
        }
    }
}

@Composable
private fun AuthenticatedChatShell(
    user: FirebaseUser,
    isDarkMode: Boolean,
    onToggleDarkMode: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val viewModel: ChatViewModel = viewModel(
        key = user.uid,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                ChatViewModel(
                    repository = ChatRepository(db),
                    translationRepository = TranslationRepository(),
                    currentUserId = user.uid,
                )
            }
        },
    )

    val profileBootstrapState by viewModel.profileBootstrapState.collectAsStateWithLifecycle()
    val isSavingProfile by viewModel.isSavingProfile.collectAsStateWithLifecycle()
    val actionError by viewModel.actionError.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(user.uid) {
        viewModel.initializeSignedInSession(user, online = true)
    }

    LaunchedEffect(actionError) {
        val msg = actionError
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearError()
        }
    }

    val onSignOutClick: () -> Unit = {
        signOutSafely(
            scope = scope,
            beforeFirebaseSignOut = { viewModel.markOfflineBeforeSignOut() },
        )
    }

    when (val bootstrap = profileBootstrapState) {
        ProfileBootstrapState.Loading -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    CircularProgressIndicator()
                    Text(
                        text = "Loading your Barta Chat…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        is ProfileBootstrapState.Error -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = bootstrap.message,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(onClick = { viewModel.initializeSignedInSession(user, online = true) }) {
                            Text("Retry")
                        }
                        OutlinedButton(onClick = onSignOutClick) {
                            Text("Sign out")
                        }
                    }
                }
            }
        }

        ProfileBootstrapState.NeedsOnboarding -> {
            Scaffold(
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            ) { _ ->
                FirstLoginProfileScreen(
                    phoneNumber = user.phoneNumber.orEmpty(),
                    isSaving = isSavingProfile,
                    onCompleteSetup = { name, about, uri ->
                        viewModel.completeFirstTimeProfile(
                            context = context,
                            user = user,
                            displayName = name,
                            about = about,
                            photoUri = uri,
                        )
                    },
                    onUseDifferentNumber = onSignOutClick,
                )
            }
        }

        is ProfileBootstrapState.Ready -> {
            MainChatContent(
                user = user,
                viewModel = viewModel,
                isDarkMode = isDarkMode,
                onToggleDarkMode = onToggleDarkMode,
                onSignOutClick = onSignOutClick,
                snackbarHostState = snackbarHostState,
            )
        }
    }
}

@Composable
private fun MainChatContent(
    user: FirebaseUser,
    viewModel: ChatViewModel,
    isDarkMode: Boolean,
    onToggleDarkMode: () -> Unit,
    onSignOutClick: () -> Unit,
    snackbarHostState: SnackbarHostState,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, user.uid) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.setOnlineStatus(true)
                Lifecycle.Event.ON_STOP -> viewModel.setOnlineStatus(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val myProfile by viewModel.myProfile.collectAsStateWithLifecycle()
    val chatsState by viewModel.chatsState.collectAsStateWithLifecycle()
    val directoryState by viewModel.directoryState.collectAsStateWithLifecycle()
    val selectedChatId by viewModel.selectedChatId.collectAsStateWithLifecycle()
    val activeChatRoom by viewModel.activeChatRoom.collectAsStateWithLifecycle()
    val peerPresence by viewModel.peerPresence.collectAsStateWithLifecycle()
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val replyingTo by viewModel.replyingTo.collectAsStateWithLifecycle()
    val translations by viewModel.translations.collectAsStateWithLifecycle()
    val isSendingImage by viewModel.isSendingImage.collectAsStateWithLifecycle()
    val isSavingProfile by viewModel.isSavingProfile.collectAsStateWithLifecycle()

    var showNewChatSheet by remember { mutableStateOf(false) }
    var showCreateGroupSheet by remember { mutableStateOf(false) }
    var showGroupInfoSheet by remember { mutableStateOf(false) }
    var showProfileScreen by remember { mutableStateOf(false) }

    val fallbackName = remember(user.uid, user.displayName, user.phoneNumber, user.email) {
        user.displayName?.takeIf { it.isNotBlank() }
            ?: user.phoneNumber?.takeIf { it.isNotBlank() }
            ?: user.email?.substringBefore("@")
            ?: "Barta User"
    }
    val currentUserDisplayName = myProfile?.displayName?.takeIf { it.isNotBlank() } ?: fallbackName

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { _ ->
        if (showProfileScreen) {
            ProfileScreen(
                profile = myProfile,
                fallbackName = fallbackName,
                fallbackPhotoUrl = user.photoUrl?.toString(),
                phoneNumber = user.phoneNumber.orEmpty(),
                email = user.email.orEmpty(),
                isSaving = isSavingProfile,
                onSave = { name, about, uri ->
                    viewModel.updateProfile(context, name, about, uri) {
                        showProfileScreen = false
                    }
                },
                onBack = { showProfileScreen = false },
            )
        } else {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val isExpandedScreen = maxWidth >= 840.dp

                if (isExpandedScreen) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        ChatListScreen(
                            currentUserId = user.uid,
                            myProfile = myProfile,
                            fallbackName = fallbackName,
                            fallbackPhotoUrl = user.photoUrl?.toString(),
                            chatsState = chatsState,
                            directoryState = directoryState,
                            selectedChatId = selectedChatId,
                            isDarkMode = isDarkMode,
                            onToggleDarkMode = onToggleDarkMode,
                            onChatSelected = { viewModel.selectChat(it) },
                            onNewChatClick = { showNewChatSheet = true },
                            onNewGroupClick = { showCreateGroupSheet = true },
                            onProfileClick = { showProfileScreen = true },
                            onSignOutClick = onSignOutClick,
                            modifier = Modifier
                                .width(360.dp)
                                .fillMaxHeight(),
                        )
                        VerticalDivider(color = BartaTheme.colors.divider)
                        if (selectedChatId != null && activeChatRoom != null) {
                            val room = activeChatRoom!!
                            ChatRoomScreen(
                                currentUserId = user.uid,
                                chatRoom = room,
                                peerPresence = peerPresence,
                                messagesState = messagesState,
                                replyingTo = replyingTo,
                                translations = translations,
                                isSendingImage = isSendingImage,
                                isDarkMode = isDarkMode,
                                showBackButton = false,
                                onToggleDarkMode = onToggleDarkMode,
                                onBack = { viewModel.selectChat(null) },
                                onGroupHeaderClick = { showGroupInfoSheet = true },
                                onDraftChanged = { draft -> viewModel.onDraftChanged(room.id, draft) },
                                onSendText = { text ->
                                    viewModel.sendTextMessage(room, currentUserDisplayName, text)
                                },
                                onSendImageUri = { uri, caption ->
                                    viewModel.sendImageMessage(
                                        context = context,
                                        uri = uri,
                                        chatRoom = room,
                                        senderName = currentUserDisplayName,
                                        caption = caption,
                                    )
                                },
                                onSetReplyingTo = { viewModel.setReplyingTo(it) },
                                onToggleReaction = { msg, emoji -> viewModel.toggleReaction(room.id, msg, emoji) },
                                onDeleteForMe = { msg -> viewModel.deleteMessageForMe(room.id, msg.id) },
                                onDeleteForEveryone = { msg -> viewModel.deleteMessageForEveryone(room.id, msg.id) },
                                onTranslateMessage = { viewModel.onTranslateClicked(it) },
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                            )
                        } else {
                            EmptyDetailPane(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                            )
                        }
                    }
                } else {
                    AnimatedContent(
                        targetState = selectedChatId,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "chatNavigation",
                    ) { chatId ->
                        if (chatId == null) {
                            ChatListScreen(
                                currentUserId = user.uid,
                                myProfile = myProfile,
                                fallbackName = fallbackName,
                                fallbackPhotoUrl = user.photoUrl?.toString(),
                                chatsState = chatsState,
                                directoryState = directoryState,
                                selectedChatId = null,
                                isDarkMode = isDarkMode,
                                onToggleDarkMode = onToggleDarkMode,
                                onChatSelected = { viewModel.selectChat(it) },
                                onNewChatClick = { showNewChatSheet = true },
                                onNewGroupClick = { showCreateGroupSheet = true },
                                onProfileClick = { showProfileScreen = true },
                                onSignOutClick = onSignOutClick,
                            )
                        } else {
                            ChatRoomScreen(
                                currentUserId = user.uid,
                                chatRoom = activeChatRoom,
                                peerPresence = peerPresence,
                                messagesState = messagesState,
                                replyingTo = replyingTo,
                                translations = translations,
                                isSendingImage = isSendingImage,
                                isDarkMode = isDarkMode,
                                showBackButton = true,
                                onToggleDarkMode = onToggleDarkMode,
                                onBack = { viewModel.selectChat(null) },
                                onGroupHeaderClick = { showGroupInfoSheet = true },
                                onDraftChanged = { draft ->
                                    activeChatRoom?.let { viewModel.onDraftChanged(it.id, draft) }
                                },
                                onSendText = { text ->
                                    activeChatRoom?.let {
                                        viewModel.sendTextMessage(it, currentUserDisplayName, text)
                                    }
                                },
                                onSendImageUri = { uri, caption ->
                                    activeChatRoom?.let {
                                        viewModel.sendImageMessage(
                                            context = context,
                                            uri = uri,
                                            chatRoom = it,
                                            senderName = currentUserDisplayName,
                                            caption = caption,
                                        )
                                    }
                                },
                                onSetReplyingTo = { viewModel.setReplyingTo(it) },
                                onToggleReaction = { msg, emoji ->
                                    activeChatRoom?.let { viewModel.toggleReaction(it.id, msg, emoji) }
                                },
                                onDeleteForMe = { msg ->
                                    activeChatRoom?.let { viewModel.deleteMessageForMe(it.id, msg.id) }
                                },
                                onDeleteForEveryone = { msg ->
                                    activeChatRoom?.let { viewModel.deleteMessageForEveryone(it.id, msg.id) }
                                },
                                onTranslateMessage = { viewModel.onTranslateClicked(it) },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showNewChatSheet) {
        NewChatSheet(
            currentUserId = user.uid,
            directoryState = directoryState,
            onSelectContact = { peer -> viewModel.startChatWith(peer, user) },
            onCreateGroupClick = { showCreateGroupSheet = true },
            onDismiss = { showNewChatSheet = false },
        )
    }

    if (showCreateGroupSheet) {
        CreateGroupSheet(
            currentUserId = user.uid,
            directoryState = directoryState,
            onCreateGroup = { groupName, members, photoUri ->
                viewModel.createGroupChat(
                    context = context,
                    groupName = groupName,
                    selectedMembers = members,
                    photoUri = photoUri,
                    currentUser = user,
                    onCreated = { showCreateGroupSheet = false },
                )
            },
            onDismiss = { showCreateGroupSheet = false },
        )
    }

    if (showGroupInfoSheet && activeChatRoom != null && activeChatRoom!!.groupChat) {
        GroupInfoSheet(
            chatRoom = activeChatRoom!!,
            directoryState = directoryState,
            onAddMembers = { newMembers ->
                viewModel.addMembersToGroup(activeChatRoom!!, newMembers)
            },
            onDismiss = { showGroupInfoSheet = false },
        )
    }
}

@Composable
private fun EmptyDetailPane(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.background(BartaTheme.colors.chatBackground),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(32.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Forum,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                modifier = Modifier.size(72.dp),
            )
            Text(
                text = "Barta Chat",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = "Select a conversation, create a group, or tap your avatar to edit your profile.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}
