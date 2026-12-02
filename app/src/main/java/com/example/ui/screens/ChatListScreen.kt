package com.example.ui.screens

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.ChatRoom
import com.example.data.model.DirectoryUser
import com.example.data.model.UiState
import com.example.ui.components.UserAvatar
import com.example.ui.theme.BartaTheme
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * WhatsApp-style Chat List screen displaying 1-on-1 & Group conversations,
 * Profile button (avatar), New Group shortcut, dark mode toggle, and live typing previews.
 */
@Composable
fun ChatListScreen(
    currentUserId: String,
    myProfile: DirectoryUser?,
    fallbackName: String,
    fallbackPhotoUrl: String?,
    chatsState: UiState<List<ChatRoom>>,
    directoryState: UiState<List<DirectoryUser>>,
    selectedChatId: String?,
    isDarkMode: Boolean,
    onToggleDarkMode: () -> Unit,
    onChatSelected: (String) -> Unit,
    onNewChatClick: () -> Unit,
    onNewGroupClick: () -> Unit,
    onProfileClick: () -> Unit,
    onSignOutClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var searchQuery by remember { mutableStateOf("") }

    val directoryById = remember(directoryState) {
        if (directoryState is UiState.Success) {
            directoryState.data.associateBy { it.userId }
        } else {
            emptyMap()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            Surface(
                color = BartaTheme.colors.headerContainer,
                contentColor = BartaTheme.colors.headerContent,
                shadowElevation = 2.dp,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(24.dp))
                            .clickable(onClick = onProfileClick)
                            .padding(end = 6.dp)
                            .testTag("profile_header_button"),
                    ) {
                        UserAvatar(
                            displayName = myProfile?.displayName ?: fallbackName,
                            photoUrl = myProfile?.photoUrl ?: fallbackPhotoUrl,
                            avatarBase64 = myProfile?.avatarBase64,
                            isOnline = true,
                            showOnlineBadge = false,
                            size = 36.dp,
                        )
                        Text(
                            text = stringResource(R.string.chats_header),
                            style = MaterialTheme.typography.titleLarge,
                            color = BartaTheme.colors.headerContent,
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onToggleDarkMode,
                            modifier = Modifier.testTag("dark_mode_toggle_button"),
                        ) {
                            Icon(
                                imageVector = if (isDarkMode) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                contentDescription = if (isDarkMode) "Switch to light mode" else "Switch to dark mode",
                                tint = BartaTheme.colors.headerContent,
                            )
                        }
                        IconButton(
                            onClick = onNewGroupClick,
                            modifier = Modifier.testTag("new_group_header_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GroupAdd,
                                contentDescription = "Create group",
                                tint = BartaTheme.colors.headerContent,
                            )
                        }
                        IconButton(
                            onClick = onSignOutClick,
                            modifier = Modifier.testTag("sign_out_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Logout,
                                contentDescription = "Sign out",
                                tint = BartaTheme.colors.headerContent,
                            )
                        }
                    }
                }
            }
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onNewChatClick,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .navigationBarsPadding()
                    .testTag("new_chat_fab"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.AddComment,
                    contentDescription = "New chat",
                )
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search chats…") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .testTag("chat_search_input"),
            )

            when (chatsState) {
                UiState.Loading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
                is UiState.Error -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = chatsState.message,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                is UiState.Success -> {
                    val filteredChats = chatsState.data.filter { chat ->
                        searchQuery.isBlank() ||
                            chat.titleFor(currentUserId).contains(searchQuery, ignoreCase = true) ||
                            chat.lastMessageText.contains(searchQuery, ignoreCase = true)
                    }

                    if (filteredChats.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ChatBubbleOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                                modifier = Modifier.size(64.dp),
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = stringResource(R.string.no_chats_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.no_chats_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(modifier = Modifier.height(18.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = onNewChatClick,
                                    modifier = Modifier.testTag("empty_start_chat_button"),
                                ) {
                                    Text("Start a Chat")
                                }
                                OutlinedButton(
                                    onClick = onNewGroupClick,
                                    modifier = Modifier.testTag("empty_create_group_button"),
                                ) {
                                    Text("New Group")
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 88.dp),
                        ) {
                            items(filteredChats, key = { it.id }) { chat ->
                                val peerUid = chat.peerUid(currentUserId)
                                val peerEntry = if (chat.groupChat) null else directoryById[peerUid]
                                val isPeerTyping = chat.typingUids.any { it != currentUserId }
                                val typingPreview = if (isPeerTyping && chat.groupChat) {
                                    val typingUid = chat.typingUids.firstOrNull { it != currentUserId }
                                    val typerName = chat.participantNames[typingUid] ?: "Someone"
                                    "$typerName is typing…"
                                } else {
                                    stringResource(R.string.typing_indicator)
                                }

                                ChatListItem(
                                    chat = chat,
                                    title = chat.titleFor(currentUserId),
                                    photoUrl = peerEntry?.photoUrl ?: chat.photoFor(currentUserId),
                                    avatarBase64 = if (chat.groupChat) chat.groupPhotoBase64 else peerEntry?.avatarBase64,
                                    isOnline = !chat.groupChat && peerEntry?.online == true,
                                    isPeerTyping = isPeerTyping,
                                    typingLabel = typingPreview,
                                    isSelected = chat.id == selectedChatId,
                                    onClick = { onChatSelected(chat.id) },
                                )
                                HorizontalDivider(
                                    color = BartaTheme.colors.divider,
                                    modifier = Modifier.padding(start = 78.dp, end = 16.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatListItem(
    chat: ChatRoom,
    title: String,
    photoUrl: String?,
    avatarBase64: String?,
    isOnline: Boolean,
    isPeerTyping: Boolean,
    typingLabel: String,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val background = if (isSelected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
    } else {
        MaterialTheme.colorScheme.surface
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(background)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("chat_list_item_${chat.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        UserAvatar(
            displayName = title,
            photoUrl = photoUrl,
            avatarBase64 = avatarBase64,
            isGroup = chat.groupChat,
            isOnline = isOnline,
            showOnlineBadge = !chat.groupChat,
            size = 50.dp,
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = formatChatTime(chat.lastMessageAt ?: chat.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isPeerTyping) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }

            Text(
                text = when {
                    isPeerTyping -> typingLabel
                    chat.lastMessageText.isNotBlank() -> chat.lastMessageText
                    else -> "Tap to send a message"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (isPeerTyping) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                fontWeight = if (isPeerTyping) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun formatChatTime(timestamp: Timestamp?): String {
    val date = (timestamp ?: return "").toDate()
    return SimpleDateFormat("h:mm a", Locale.getDefault()).format(date)
}
