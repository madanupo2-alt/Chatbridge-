package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.ChatRoom
import com.example.data.model.DirectoryUser
import com.example.data.model.UiState
import com.example.ui.components.UserAvatar
import com.example.ui.theme.BartaTheme

/**
 * Bottom sheet to create a new Group Chat with a group photo, group name, and selected members.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateGroupSheet(
    currentUserId: String,
    directoryState: UiState<List<DirectoryUser>>,
    onCreateGroup: (groupName: String, members: List<DirectoryUser>, photoUri: Uri?) -> Unit,
    onDismiss: () -> Unit,
) {
    var groupName by remember { mutableStateOf("") }
    var photoUri by remember { mutableStateOf<Uri?>(null) }
    val selectedUids = remember { mutableStateListOf<String>() }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) photoUri = uri
    }

    val contacts = (directoryState as? UiState.Success)?.data
        ?.filter { it.userId != currentUserId }
        .orEmpty()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = stringResource(R.string.create_group_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f))
                        .clickable {
                            photoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                        .testTag("group_photo_picker"),
                    contentAlignment = Alignment.Center,
                ) {
                    if (photoUri != null) {
                        AsyncImage(
                            model = photoUri,
                            contentDescription = "Group photo",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.CameraAlt,
                            contentDescription = "Choose group photo",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }

                OutlinedTextField(
                    value = groupName,
                    onValueChange = { if (it.length <= 60) groupName = it },
                    label = { Text("Group Name") },
                    placeholder = { Text("e.g., Dhaka Friends") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("group_name_input"),
                )
            }

            Text(
                text = "Select members (${selectedUids.size} selected)",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (contacts.isEmpty()) {
                Text(
                    text = "Other signed-in users will appear here so you can add them. You can still create a group now and add members anytime!",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp),
                ) {
                    items(contacts, key = { it.userId }) { contact ->
                        val checked = selectedUids.contains(contact.userId)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (checked) selectedUids.remove(contact.userId)
                                    else selectedUids.add(contact.userId)
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    if (isChecked) selectedUids.add(contact.userId)
                                    else selectedUids.remove(contact.userId)
                                },
                            )
                            UserAvatar(
                                displayName = contact.displayName,
                                photoUrl = contact.photoUrl,
                                avatarBase64 = contact.avatarBase64,
                                isOnline = contact.online,
                                size = 40.dp,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = contact.displayName,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = contact.about,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }

            Button(
                onClick = {
                    val chosen = contacts.filter { selectedUids.contains(it.userId) }
                    onCreateGroup(groupName, chosen, photoUri)
                },
                enabled = groupName.isNotBlank(),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("create_group_confirm_button"),
            ) {
                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Create Group")
            }
        }
    }
}

/**
 * Bottom sheet showing Group Info, current members, and an "Add Members" selector.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupInfoSheet(
    chatRoom: ChatRoom,
    directoryState: UiState<List<DirectoryUser>>,
    onAddMembers: (List<DirectoryUser>) -> Unit,
    onDismiss: () -> Unit,
) {
    var addingMode by remember { mutableStateOf(false) }
    val newMemberUids = remember { mutableStateListOf<String>() }

    val allDirectory = (directoryState as? UiState.Success)?.data.orEmpty()
    val directoryById = remember(allDirectory) { allDirectory.associateBy { it.userId } }
    val nonMembers = remember(allDirectory, chatRoom.memberUids) {
        allDirectory.filter { !chatRoom.memberUids.contains(it.userId) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                UserAvatar(
                    displayName = chatRoom.groupName ?: "Group",
                    photoUrl = null,
                    avatarBase64 = chatRoom.groupPhotoBase64,
                    isGroup = true,
                    showOnlineBadge = false,
                    size = 58.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = chatRoom.groupName ?: "Group Chat",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = "${chatRoom.memberUids.size} members",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (!addingMode && nonMembers.isNotEmpty()) {
                    OutlinedButton(
                        onClick = { addingMode = true },
                        modifier = Modifier.testTag("add_group_members_button"),
                    ) {
                        Icon(Icons.Rounded.GroupAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Add")
                    }
                }
            }

            HorizontalDivider(color = BartaTheme.colors.divider)

            if (addingMode) {
                Text(
                    text = "Add members to group",
                    style = MaterialTheme.typography.titleMedium,
                )
                LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
                    items(nonMembers, key = { it.userId }) { candidate ->
                        val checked = newMemberUids.contains(candidate.userId)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (checked) newMemberUids.remove(candidate.userId)
                                    else newMemberUids.add(candidate.userId)
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    if (isChecked) newMemberUids.add(candidate.userId)
                                    else newMemberUids.remove(candidate.userId)
                                },
                            )
                            UserAvatar(
                                displayName = candidate.displayName,
                                photoUrl = candidate.photoUrl,
                                avatarBase64 = candidate.avatarBase64,
                                isOnline = candidate.online,
                                size = 40.dp,
                            )
                            Text(
                                text = candidate.displayName,
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            addingMode = false
                            newMemberUids.clear()
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = {
                            val chosen = nonMembers.filter { newMemberUids.contains(it.userId) }
                            onAddMembers(chosen)
                            addingMode = false
                            newMemberUids.clear()
                        },
                        enabled = newMemberUids.isNotEmpty(),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Add (${newMemberUids.size})")
                    }
                }
            } else {
                Text(
                    text = "Members",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LazyColumn(modifier = Modifier.heightIn(max = 280.dp)) {
                    items(chatRoom.memberUids, key = { it }) { uid ->
                        val entry = directoryById[uid]
                        val name = entry?.displayName ?: chatRoom.participantNames[uid] ?: "Member"
                        val isAdmin = chatRoom.adminUids.contains(uid)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            UserAvatar(
                                displayName = name,
                                photoUrl = entry?.photoUrl ?: chatRoom.participantPhotos[uid],
                                avatarBase64 = entry?.avatarBase64,
                                isOnline = entry?.online == true,
                                size = 42.dp,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = entry?.about ?: "Barta Chat user",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                            if (isAdmin) {
                                Text(
                                    text = "Admin",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
