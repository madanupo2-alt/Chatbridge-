package com.example.ui.screens

import android.net.Uri
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.model.ChatMessage
import com.example.data.model.ChatRoom
import com.example.data.model.DirectoryUser
import com.example.data.model.TranslationState
import com.example.data.model.UiState
import com.example.ui.components.MessageActionsSheet
import com.example.ui.components.MessageBubble
import com.example.ui.components.UserAvatar
import com.example.ui.theme.BartaTheme
import com.example.util.ImageCompressor
import kotlinx.coroutines.launch

/**
 * WhatsApp-style Chat Room screen featuring:
 * - Real-time Firestore messages + spring arrival animations
 * - Read receipts (1 tick sent, 2 ticks delivered, 2 blue ticks seen)
 * - Swipe-to-reply & long-press menu (reactions, reply, translate, delete for me/everyone)
 * - In-chat message search with Up/Down match jumping & text highlighting
 * - Group chat info & member management
 * - Photo Picker image sharing + Gemini Bangla <-> English translation
 */
@Composable
fun ChatRoomScreen(
    currentUserId: String,
    chatRoom: ChatRoom?,
    peerPresence: DirectoryUser?,
    messagesState: UiState<List<ChatMessage>>,
    replyingTo: ChatMessage?,
    translations: Map<String, TranslationState>,
    isSendingImage: Boolean,
    isDarkMode: Boolean,
    showBackButton: Boolean,
    onToggleDarkMode: () -> Unit,
    onBack: () -> Unit,
    onGroupHeaderClick: () -> Unit,
    onDraftChanged: (String) -> Unit,
    onSendText: (String) -> Unit,
    onSendImageUri: (Uri, String) -> Unit,
    onSetReplyingTo: (ChatMessage?) -> Unit,
    onToggleReaction: (ChatMessage, String) -> Unit,
    onDeleteForMe: (ChatMessage) -> Unit,
    onDeleteForEveryone: (ChatMessage) -> Unit,
    onTranslateMessage: (ChatMessage) -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(enabled = showBackButton) {
        onBack()
    }

    val scope = rememberCoroutineScope()
    var draft by rememberSaveable(chatRoom?.id) { mutableStateOf("") }
    var fullscreenImageBase64 by remember { mutableStateOf<String?>(null) }
    var actionTargetMessage by remember { mutableStateOf<ChatMessage?>(null) }

    // In-chat message search state
    var isSearchOpen by rememberSaveable(chatRoom?.id) { mutableStateOf(false) }
    var searchQuery by rememberSaveable(chatRoom?.id) { mutableStateOf("") }
    var activeMatchCursor by remember(chatRoom?.id, searchQuery) { mutableIntStateOf(0) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val caption = draft.trim()
            onSendImageUri(uri, caption)
            if (caption.isNotEmpty()) {
                draft = ""
                onDraftChanged("")
            }
        }
    }

    val isGroup = chatRoom?.groupChat == true
    val isSelfChat = !isGroup && ((chatRoom?.memberUids?.size ?: 0) <= 1)
    val typingPeers = chatRoom?.typingUids?.filter { it != currentUserId }.orEmpty()
    val isPeerTyping = !isSelfChat && typingPeers.isNotEmpty()
    val isPeerOnline = !isGroup && !isSelfChat && (peerPresence?.online == true)
    val title = chatRoom?.titleFor(currentUserId) ?: "Chat"
    val photoUrl = peerPresence?.photoUrl ?: chatRoom?.photoFor(currentUserId)
    val avatarBase64 = if (isGroup) chatRoom.groupPhotoBase64 else peerPresence?.avatarBase64

    val statusText = when {
        isGroup && isPeerTyping -> {
            val name = chatRoom.participantNames[typingPeers.first()] ?: "Someone"
            "$name is typing…"
        }
        isGroup -> "${chatRoom.memberUids.size} members • tap for info"
        isSelfChat -> "Saved messages & notes"
        isPeerTyping -> stringResource(R.string.typing_indicator)
        isPeerOnline -> stringResource(R.string.status_online)
        peerPresence?.lastSeen != null -> {
            val formatted = DateFormat.format("h:mm a", peerPresence.lastSeen.toDate()).toString()
            "last seen at $formatted"
        }
        else -> stringResource(R.string.status_offline)
    }

    val colors = BartaTheme.colors
    val listState = rememberLazyListState()
    val messages = (messagesState as? UiState.Success)?.data.orEmpty()

    // Compute in-chat search matches (indices in messages list)
    val matchingIndices = remember(messages, searchQuery, isSearchOpen) {
        if (!isSearchOpen || searchQuery.isBlank()) {
            emptyList()
        } else {
            messages.mapIndexedNotNull { index, msg ->
                if (!msg.deletedForEveryone && msg.text.contains(searchQuery, ignoreCase = true)) index
                else null
            }
        }
    }
    val focusedMessageIndex = matchingIndices.getOrNull(activeMatchCursor)

    LaunchedEffect(focusedMessageIndex) {
        if (focusedMessageIndex != null) {
            listState.animateScrollToItem(focusedMessageIndex)
        }
    }

    LaunchedEffect(messages.size, isPeerTyping) {
        if (!isSearchOpen && messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.chatBackground)
            .imePadding(),
    ) {
        // Top Header
        Surface(
            color = colors.headerContainer,
            contentColor = colors.headerContent,
            shadowElevation = 3.dp,
        ) {
            Column(modifier = Modifier.statusBarsPadding()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (showBackButton) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("chat_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back to chats",
                                tint = colors.headerContent,
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.width(8.dp))
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = isGroup) { onGroupHeaderClick() }
                            .padding(vertical = 2.dp, horizontal = 4.dp)
                            .testTag("chat_header_info_area"),
                    ) {
                        UserAvatar(
                            displayName = title,
                            photoUrl = photoUrl,
                            avatarBase64 = avatarBase64,
                            isGroup = isGroup,
                            isOnline = isPeerOnline,
                            showOnlineBadge = !isSelfChat && !isGroup,
                            size = 40.dp,
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.headerContent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isPeerTyping || isPeerOnline) {
                                    Color(0xFFA7F3D0)
                                } else {
                                    colors.headerContent.copy(alpha = 0.82f)
                                },
                                fontWeight = if (isPeerTyping) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("peer_status_text"),
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            isSearchOpen = !isSearchOpen
                            if (!isSearchOpen) searchQuery = ""
                        },
                        modifier = Modifier.testTag("in_chat_search_toggle"),
                    ) {
                        Icon(
                            imageVector = if (isSearchOpen) Icons.Rounded.Close else Icons.Rounded.Search,
                            contentDescription = "Search messages",
                            tint = colors.headerContent,
                        )
                    }

                    IconButton(
                        onClick = onToggleDarkMode,
                        modifier = Modifier.testTag("room_dark_mode_toggle"),
                    ) {
                        Icon(
                            imageVector = if (isDarkMode) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                            contentDescription = if (isDarkMode) "Light mode" else "Dark mode",
                            tint = colors.headerContent,
                        )
                    }
                }

                // Expandable In-Chat Search Bar
                AnimatedVisibility(
                    visible = isSearchOpen,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.weight(1f),
                        ) {
                            TextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text(stringResource(R.string.search_messages_hint)) },
                                singleLine = true,
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent,
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("in_chat_search_input"),
                            )
                        }
                        if (searchQuery.isNotBlank()) {
                            Text(
                                text = if (matchingIndices.isEmpty()) "0/0"
                                else "${activeMatchCursor + 1}/${matchingIndices.size}",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.headerContent,
                            )
                            IconButton(
                                onClick = {
                                    if (matchingIndices.isNotEmpty()) {
                                        activeMatchCursor =
                                            if (activeMatchCursor > 0) activeMatchCursor - 1
                                            else matchingIndices.lastIndex
                                    }
                                },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowUp,
                                    contentDescription = "Previous match",
                                    tint = colors.headerContent,
                                )
                            }
                            IconButton(
                                onClick = {
                                    if (matchingIndices.isNotEmpty()) {
                                        activeMatchCursor = (activeMatchCursor + 1) % matchingIndices.size
                                    }
                                },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = "Next match",
                                    tint = colors.headerContent,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Chat wallpaper & messages area
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            ChatDoodleBackdrop(patternColor = colors.chatPatternTint)

            when (messagesState) {
                UiState.Loading -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }
                is UiState.Error -> {
                    Text(
                        text = messagesState.message,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp),
                    )
                }
                is UiState.Success -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 10.dp, bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        if (messages.isEmpty()) {
                            item {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 28.dp, vertical = 24.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = colors.otherBubble.copy(alpha = 0.92f),
                                        shadowElevation = 1.dp,
                                    ) {
                                        Text(
                                            text = "Say hello in English or বাংলা! Swipe or long-press any message to reply, react, delete, or translate.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = colors.timestampText,
                                            modifier = Modifier.padding(14.dp),
                                        )
                                    }
                                }
                            }
                        }

                        items(messages, key = { it.id }) { msg ->
                            val isMine = msg.senderId == currentUserId
                            val msgIndex = messages.indexOf(msg)
                            MessageBubble(
                                message = msg,
                                currentUserId = currentUserId,
                                isMine = isMine,
                                isGroupChat = isGroup,
                                isSearchFocused = focusedMessageIndex != null && focusedMessageIndex == msgIndex,
                                searchQuery = if (isSearchOpen) searchQuery else "",
                                translationState = translations[msg.id] ?: TranslationState.Idle,
                                onTranslateClick = { onTranslateMessage(msg) },
                                onSwipeReply = { onSetReplyingTo(msg) },
                                onLongPress = { actionTargetMessage = msg },
                                onReplyQuoteClick = { targetId ->
                                    val idx = messages.indexOfFirst { it.id == targetId }
                                    if (idx >= 0) {
                                        scope.launch { listState.animateScrollToItem(idx) }
                                    }
                                },
                                onReactionChipClick = { emoji -> onToggleReaction(msg, emoji) },
                                onImageClick = { base64 -> fullscreenImageBase64 = base64 },
                                modifier = Modifier.animateItem(),
                            )
                        }

                        if (isPeerTyping) {
                            item(key = "typing_bubble") {
                                TypingIndicatorBubble()
                            }
                        }
                    }
                }
            }
        }

        // Quoted Reply Banner above composer
        AnimatedVisibility(
            visible = replyingTo != null,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            replyingTo?.let { quoted ->
                Surface(
                    color = colors.composerBarBackground,
                    tonalElevation = 3.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(4.dp)
                                .height(34.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(MaterialTheme.colorScheme.primary)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Replying to ${quoted.senderName}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = quoted.snippetForReply(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.timestampText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(
                            onClick = { onSetReplyingTo(null) },
                            modifier = Modifier
                                .size(32.dp)
                                .testTag("cancel_reply_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Cancel reply",
                                tint = colors.timestampText,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }

        // Bottom message composer bar
        Surface(
            color = colors.composerBarBackground,
            tonalElevation = 2.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 1.dp,
                    modifier = Modifier.weight(1f),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextField(
                            value = draft,
                            onValueChange = { updated ->
                                draft = updated
                                onDraftChanged(updated)
                            },
                            placeholder = {
                                Text(
                                    text = stringResource(R.string.type_message_hint),
                                    color = colors.timestampText,
                                )
                            },
                            maxLines = 4,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(
                                onSend = {
                                    if (draft.isNotBlank()) {
                                        onSendText(draft)
                                        draft = ""
                                    }
                                }
                            ),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("message_input_field"),
                        )

                        if (isSendingImage) {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .padding(end = 12.dp)
                                    .size(22.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            IconButton(
                                onClick = {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                modifier = Modifier.testTag("attach_image_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Image,
                                    contentDescription = "Send image",
                                    tint = colors.timestampText,
                                )
                            }
                        }
                    }
                }

                FloatingActionButton(
                    onClick = {
                        if (draft.isNotBlank()) {
                            onSendText(draft)
                            draft = ""
                        }
                    },
                    shape = CircleShape,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 2.dp),
                    modifier = Modifier
                        .size(50.dp)
                        .testTag("send_message_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Send message",
                    )
                }
            }
        }
    }

    // Long-press actions bottom sheet (Reactions, Reply, Translate, Delete)
    actionTargetMessage?.let { target ->
        MessageActionsSheet(
            message = target,
            currentUserId = currentUserId,
            onSelectReaction = { emoji -> onToggleReaction(target, emoji) },
            onReply = { onSetReplyingTo(target) },
            onTranslate = { onTranslateMessage(target) },
            onDeleteForMe = { onDeleteForMe(target) },
            onDeleteForEveryone = { onDeleteForEveryone(target) },
            onDismiss = { actionTargetMessage = null },
        )
    }

    // Fullscreen image viewer modal
    if (fullscreenImageBase64 != null) {
        val bitmap = remember(fullscreenImageBase64) {
            fullscreenImageBase64?.let { ImageCompressor.decodeBase64ToBitmap(it)?.asImageBitmap() }
        }
        Dialog(
            onDismissRequest = { fullscreenImageBase64 = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.94f))
                    .clickable { fullscreenImageBase64 = null },
            ) {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = "Expanded photo",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                    )
                }
                IconButton(
                    onClick = { fullscreenImageBase64 = null },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(16.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.5f)),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close image",
                        tint = Color.White,
                    )
                }
            }
        }
    }
}

@Composable
private fun TypingIndicatorBubble() {
    val transition = rememberInfiniteTransition(label = "typingDots")
    val offsets = List(3) { idx ->
        transition.animateFloat(
            initialValue = 0f,
            targetValue = -5f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 420, delayMillis = idx * 140),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "dot_$idx",
        )
    }

    AnimatedVisibility(visible = true, enter = fadeIn(), exit = fadeOut()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.Start,
        ) {
            Surface(
                shape = RoundedCornerShape(topStart = 4.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 16.dp),
                color = BartaTheme.colors.otherBubble,
                shadowElevation = 1.dp,
                modifier = Modifier.testTag("typing_indicator_bubble"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    offsets.forEach { offsetState ->
                        Box(
                            modifier = Modifier
                                .offset(y = offsetState.value.dp)
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(BartaTheme.colors.timestampText)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatDoodleBackdrop(patternColor: Color) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val spacing = 52.dp.toPx()
        val cols = (size.width / spacing).toInt() + 1
        val rows = (size.height / spacing).toInt() + 1
        for (r in 0..rows) {
            for (c in 0..cols) {
                val x = c * spacing + if (r % 2 == 0) 0f else spacing * 0.5f
                val y = r * spacing
                drawCircle(
                    color = patternColor.copy(alpha = 0.25f),
                    radius = if ((r + c) % 3 == 0) 3.dp.toPx() else 1.8.dp.toPx(),
                    center = Offset(x, y),
                )
            }
        }
    }
}
