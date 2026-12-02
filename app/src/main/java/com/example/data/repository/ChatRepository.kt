package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.model.ChatMessage
import com.example.data.model.ChatRoom
import com.example.data.model.DirectoryUser
import com.example.util.OperationType
import com.example.util.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.auth.userProfileChangeRequest
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

private const val DEFAULT_ABOUT = "Hey there! I am using Barta Chat."

/**
 * Handles all Cloud Firestore real-time chat listeners, presence updates,
 * read receipts, replies, reactions, message deletion, group chats, and user profiles.
 */
class ChatRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in before accessing Firestore.")
    }

    /**
     * Checks whether the signed-in user already has a completed profile in Firestore.
     * Returns null when first-login onboarding (name & photo) is required; otherwise updates
     * presence and returns the user's DirectoryUser profile.
     */
    suspend fun checkAndSyncUserSession(user: FirebaseUser, online: Boolean): Result<DirectoryUser?> {
        val uid = user.uid
        return try {
            val userRef = db.collection("users").document(uid)
            val dirRef = db.collection("directory").document(uid)
            val userSnap = userRef.get().await()
            val dirSnap = dirRef.get().await()

            val dirProfile = dirSnap.toObject(
                DirectoryUser::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
            val existingName = dirProfile?.displayName?.trim().orEmpty()

            if (!userSnap.exists() || !dirSnap.exists() || existingName.isBlank()) {
                return Result.success(null)
            }

            val batch = db.batch()
            val phone = user.phoneNumber?.takeIf { it.isNotBlank() }?.take(30)
            val userUpdates = buildMap<String, Any> {
                if (phone != null) put("phoneNumber", phone)
                put("updatedAt", FieldValue.serverTimestamp())
            }
            batch.update(userRef, userUpdates)
            batch.update(
                dirRef,
                mapOf(
                    "discoverable" to true,
                    "online" to online,
                    "lastSeen" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.commit().await()

            Result.success(dirProfile?.copy(online = online))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "directory/$uid")
            Result.failure(e)
        }
    }

    /**
     * Completes first-time phone login onboarding by saving name, about, optional photo,
     * and verified phone number to /users/{uid} (private) and /directory/{uid} (public).
     */
    suspend fun completeFirstLoginProfile(
        user: FirebaseUser,
        displayName: String,
        about: String,
        avatarBase64: String? = null,
    ): Result<DirectoryUser> {
        val uid = user.uid
        val cleanName = displayName.trim().take(80)
        val cleanAbout = about.trim().take(140).ifBlank { DEFAULT_ABOUT }
        if (cleanName.isBlank()) {
            return Result.failure(IllegalArgumentException("Please enter your name to continue."))
        }

        return try {
            val authedUid = requireUserId()
            check(authedUid == uid) { "Refusing cross-user onboarding write." }

            // Best-effort sync of display name onto FirebaseAuth user profile
            try {
                user.updateProfile(
                    userProfileChangeRequest { this.displayName = cleanName }
                ).await()
            } catch (_: Exception) {
                // Non-fatal if Auth profile update is offline/delayed
            }

            val phone = user.phoneNumber?.takeIf { it.isNotBlank() }?.take(30)
            val email = user.email?.takeIf { it.isNotBlank() }?.take(120)
            val userRef = db.collection("users").document(uid)
            val dirRef = db.collection("directory").document(uid)
            val userSnap = userRef.get().await()
            val dirSnap = dirRef.get().await()

            val batch = db.batch()
            if (!userSnap.exists()) {
                val userPayload = mapOf(
                    "userId" to uid,
                    "displayName" to cleanName,
                    "phoneNumber" to phone,
                    "email" to email,
                    "avatarBase64" to avatarBase64,
                    "about" to cleanAbout,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ).filterValues { it != null }
                batch.set(userRef, userPayload)
            } else {
                val userUpdate = mapOf(
                    "displayName" to cleanName,
                    "phoneNumber" to phone,
                    "email" to email,
                    "avatarBase64" to avatarBase64,
                    "about" to cleanAbout,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ).filterValues { it != null }
                batch.update(userRef, userUpdate)
            }

            if (!dirSnap.exists()) {
                val dirPayload = mapOf(
                    "userId" to uid,
                    "displayName" to cleanName,
                    "avatarBase64" to avatarBase64,
                    "about" to cleanAbout,
                    "discoverable" to true,
                    "online" to true,
                    "lastSeen" to FieldValue.serverTimestamp(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ).filterValues { it != null }
                batch.set(dirRef, dirPayload)
            } else {
                val dirUpdate = mapOf(
                    "displayName" to cleanName,
                    "avatarBase64" to avatarBase64,
                    "about" to cleanAbout,
                    "discoverable" to true,
                    "online" to true,
                    "lastSeen" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ).filterValues { it != null }
                batch.update(dirRef, dirUpdate)
            }
            batch.commit().await()

            Result.success(
                DirectoryUser(
                    id = uid,
                    userId = uid,
                    displayName = cleanName,
                    avatarBase64 = avatarBase64,
                    about = cleanAbout,
                    discoverable = true,
                    online = true,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "directory/$uid")
            Result.failure(e)
        }
    }

    /**
     * Updates the current user's display name, about status, and optional custom photo.
     */
    suspend fun updateProfile(
        userId: String,
        displayName: String,
        about: String,
        avatarBase64: String? = null,
    ): Result<Unit> {
        val cleanName = displayName.trim().take(80)
        val cleanAbout = about.trim().take(140).ifBlank { DEFAULT_ABOUT }
        if (cleanName.isBlank()) {
            return Result.failure(IllegalArgumentException("Name cannot be empty."))
        }
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Refusing cross-user profile update." }

            val userUpdates = buildMap<String, Any> {
                put("displayName", cleanName)
                put("about", cleanAbout)
                if (avatarBase64 != null) put("avatarBase64", avatarBase64)
                put("updatedAt", FieldValue.serverTimestamp())
            }
            val dirUpdates = buildMap<String, Any> {
                put("displayName", cleanName)
                put("about", cleanAbout)
                if (avatarBase64 != null) put("avatarBase64", avatarBase64)
                put("updatedAt", FieldValue.serverTimestamp())
            }

            val batch = db.batch()
            batch.update(db.collection("users").document(uid), userUpdates)
            batch.update(db.collection("directory").document(uid), dirUpdates)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "directory/$userId")
            Result.failure(e)
        }
    }

    suspend fun setOnlineStatus(userId: String, online: Boolean): Result<Unit> {
        val path = "directory/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Refusing cross-user presence update." }
            db.collection("directory").document(uid).update(
                mapOf(
                    "online" to online,
                    "lastSeen" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun observeChats(currentUserId: String): Flow<List<ChatRoom>> = flow {
        val uid = requireUserId()
        check(uid == currentUserId)
        val path = "chats"
        emitAll(
            db.collection(path)
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ChatRoom::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.lastMessageAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    logStreamErrorIfActive(error, uid, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeDirectory(currentUserId: String): Flow<List<DirectoryUser>> = flow {
        val uid = requireUserId()
        check(uid == currentUserId)
        val path = "directory"
        emitAll(
            db.collection(path)
                .whereEqualTo("discoverable", true)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        DirectoryUser::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(
                        compareByDescending<DirectoryUser> { it.userId != uid }
                            .thenByDescending { it.online }
                            .thenBy { it.displayName.lowercase() }
                    )
                }
                .catch { error ->
                    logStreamErrorIfActive(error, uid, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeChatRoom(chatId: String, currentUserId: String): Flow<ChatRoom?> = flow {
        val uid = requireUserId()
        check(uid == currentUserId)
        val path = "chats/$chatId"
        emitAll(
            db.collection("chats").document(chatId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(
                        ChatRoom::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    logStreamErrorIfActive(error, uid, OperationType.GET, path)
                    throw error
                }
        )
    }

    fun observeDirectoryUser(targetUid: String, currentUserId: String): Flow<DirectoryUser?> = flow {
        val uid = requireUserId()
        check(uid == currentUserId)
        val path = "directory/$targetUid"
        emitAll(
            db.collection("directory").document(targetUid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(
                        DirectoryUser::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    logStreamErrorIfActive(error, uid, OperationType.GET, path)
                    throw error
                }
        )
    }

    fun observeMessages(chatId: String, currentUserId: String): Flow<List<ChatMessage>> = flow {
        val uid = requireUserId()
        check(uid == currentUserId)
        val path = "chats/$chatId/messages"
        emitAll(
            db.collection("chats").document(chatId).collection("messages")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ChatMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    logStreamErrorIfActive(error, uid, OperationType.LIST, path)
                    throw error
                }
        )
    }

    /**
     * Opens or creates a 1-on-1 (or self) chat room deterministically.
     */
    suspend fun getOrCreateChatRoom(
        currentUser: DirectoryUser,
        peerUser: DirectoryUser,
    ): Result<String> {
        val memberUids = listOf(currentUser.userId, peerUser.userId).distinct().sorted()
        val chatId = memberUids.joinToString("_")
        val path = "chats/$chatId"
        return try {
            val uid = requireUserId()
            check(uid == currentUser.userId)
            val docRef = db.collection("chats").document(chatId)
            val snap = docRef.get().await()
            if (!snap.exists()) {
                val participantNames = memberUids.associateWith { id ->
                    if (id == currentUser.userId) currentUser.displayName else peerUser.displayName
                }
                val participantPhotos = buildMap {
                    currentUser.photoUrl?.let { put(currentUser.userId, it) }
                    peerUser.photoUrl?.let { put(peerUser.userId, it) }
                }
                val payload = mapOf(
                    "memberUids" to memberUids,
                    "participantNames" to participantNames,
                    "participantPhotos" to participantPhotos,
                    "groupChat" to false,
                    "adminUids" to emptyList<String>(),
                    "lastMessageText" to "",
                    "lastMessageSenderId" to "",
                    "lastMessageAt" to FieldValue.serverTimestamp(),
                    "typingUids" to emptyList<String>(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.set(payload).await()
            }
            Result.success(chatId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    /**
     * Creates a new Group Chat with a name, optional Base64 photo, and selected members.
     */
    suspend fun createGroupChat(
        creator: DirectoryUser,
        groupName: String,
        selectedMembers: List<DirectoryUser>,
        groupPhotoBase64: String? = null,
    ): Result<String> {
        val cleanName = groupName.trim().take(60)
        if (cleanName.isBlank()) {
            return Result.failure(IllegalArgumentException("Group name cannot be empty."))
        }
        val allMembers = (listOf(creator) + selectedMembers)
            .distinctBy { it.userId }
            .take(25)
        val memberUids = allMembers.map { it.userId }
        val participantNames = allMembers.associate { it.userId to it.displayName.take(80) }
        val participantPhotos = buildMap {
            allMembers.forEach { member ->
                member.photoUrl?.let { put(member.userId, it) }
            }
        }

        val docRef = db.collection("chats").document()
        return try {
            val uid = requireUserId()
            check(uid == creator.userId)
            val payload = mapOf(
                "memberUids" to memberUids,
                "participantNames" to participantNames,
                "participantPhotos" to participantPhotos,
                "groupChat" to true,
                "groupName" to cleanName,
                "groupPhotoBase64" to groupPhotoBase64,
                "adminUids" to listOf(uid),
                "lastMessageText" to "${creator.displayName} created group \"$cleanName\"",
                "lastMessageSenderId" to uid,
                "lastMessageAt" to FieldValue.serverTimestamp(),
                "typingUids" to emptyList<String>(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null }
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    /**
     * Adds new members to an existing group chat and syncs memberUids onto recent messages
     * so new members can read group history cleanly.
     */
    suspend fun addGroupMembers(
        chatRoom: ChatRoom,
        newMembers: List<DirectoryUser>,
    ): Result<Unit> {
        if (!chatRoom.groupChat || newMembers.isEmpty()) return Result.success(Unit)
        val path = "chats/${chatRoom.id}"
        return try {
            val uid = requireUserId()
            val updatedMemberUids = (chatRoom.memberUids + newMembers.map { it.userId })
                .distinct()
                .take(25)
            val updatedNames = chatRoom.participantNames.toMutableMap().apply {
                newMembers.forEach { put(it.userId, it.displayName.take(80)) }
            }
            val updatedPhotos = chatRoom.participantPhotos.toMutableMap().apply {
                newMembers.forEach { member ->
                    member.photoUrl?.let { put(member.userId, it) }
                }
            }

            db.collection("chats").document(chatRoom.id).update(
                mapOf(
                    "memberUids" to updatedMemberUids,
                    "participantNames" to updatedNames,
                    "participantPhotos" to updatedPhotos,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()

            // Sync memberUids onto existing messages in the group
            val existingMsgs = db.collection("chats").document(chatRoom.id)
                .collection("messages")
                .whereArrayContains("memberUids", uid)
                .get()
                .await()
            if (!existingMsgs.isEmpty) {
                existingMsgs.documents.chunked(400).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { doc ->
                        batch.update(doc.reference, "memberUids", updatedMemberUids)
                    }
                    batch.commit().await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /**
     * Sends a text or image message (optionally replying to a quoted message)
     * and updates parent chat summary atomically.
     */
    suspend fun sendMessage(
        chatId: String,
        memberUids: List<String>,
        senderName: String,
        text: String,
        imageBase64: String? = null,
        replyTo: ChatMessage? = null,
        participantNames: Map<String, String>,
        participantPhotos: Map<String, String>,
    ): Result<Unit> {
        val path = "chats/$chatId/messages"
        return try {
            val uid = requireUserId()
            val cleanText = text.trim().take(2000)
            require(cleanText.isNotEmpty() || !imageBase64.isNullOrEmpty()) {
                "Message text or image must not be empty."
            }
            if (imageBase64 != null) {
                require(imageBase64.length <= 300_000) {
                    "Image is too large after compression."
                }
            }

            val messageRef = db.collection("chats").document(chatId).collection("messages").document()
            val messageType = if (!imageBase64.isNullOrEmpty()) "image" else "text"
            val messagePayload = mapOf(
                "chatId" to chatId,
                "senderId" to uid,
                "senderName" to senderName.ifBlank { "Barta User" }.take(80),
                "memberUids" to memberUids,
                "text" to cleanText,
                "imageBase64" to imageBase64,
                "messageType" to messageType,
                "replyToMessageId" to replyTo?.id?.takeIf { it.isNotBlank() },
                "replyToSenderName" to replyTo?.senderName?.take(80),
                "replyToText" to replyTo?.snippetForReply()?.take(300),
                "deliveredTo" to listOf(uid),
                "readBy" to listOf(uid),
                "reactions" to emptyMap<String, String>(),
                "deletedFor" to emptyList<String>(),
                "deletedForEveryone" to false,
                "createdAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null }

            val preview = when {
                cleanText.isNotEmpty() -> cleanText.take(480)
                else -> "📷 Photo"
            }

            val chatUpdate = mapOf(
                "lastMessageText" to preview,
                "lastMessageSenderId" to uid,
                "lastMessageAt" to FieldValue.serverTimestamp(),
                "participantNames" to participantNames,
                "participantPhotos" to participantPhotos,
                "typingUids" to FieldValue.arrayRemove(uid),
                "updatedAt" to FieldValue.serverTimestamp(),
            )

            val batch = db.batch()
            batch.set(messageRef, messagePayload)
            batch.update(db.collection("chats").document(chatId), chatUpdate)
            batch.commit().await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    /**
     * Marks messages in an active chat as delivered and/or read by the current user.
     */
    suspend fun markMessagesReceipts(
        chatId: String,
        messageIds: List<String>,
        currentUserId: String,
        markDelivered: Boolean,
        markRead: Boolean,
    ): Result<Unit> {
        if (messageIds.isEmpty() || (!markDelivered && !markRead)) return Result.success(Unit)
        val path = "chats/$chatId/messages"
        return try {
            val uid = requireUserId()
            check(uid == currentUserId)
            val updates = buildMap<String, Any> {
                if (markDelivered) put("deliveredTo", FieldValue.arrayUnion(uid))
                if (markRead) put("readBy", FieldValue.arrayUnion(uid))
            }
            messageIds.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { msgId ->
                    val ref = db.collection("chats").document(chatId).collection("messages").document(msgId)
                    batch.update(ref, updates)
                }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /**
     * Marks any incoming messages in a chat as delivered when the user's device receives chat updates.
     */
    suspend fun markChatMessagesDelivered(chatId: String, currentUserId: String): Result<Unit> {
        val path = "chats/$chatId/messages"
        return try {
            val uid = requireUserId()
            check(uid == currentUserId)
            val snap = db.collection("chats").document(chatId)
                .collection("messages")
                .whereArrayContains("memberUids", uid)
                .get()
                .await()
            val undeliveredIds = snap.toObjects(ChatMessage::class.java)
                .filter { it.senderId != uid && !it.deliveredTo.contains(uid) }
                .map { it.id }
            if (undeliveredIds.isNotEmpty()) {
                markMessagesReceipts(chatId, undeliveredIds, uid, markDelivered = true, markRead = false)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /**
     * Toggles or sets the current user's emoji reaction on a message.
     */
    suspend fun toggleReaction(
        chatId: String,
        message: ChatMessage,
        currentUserId: String,
        emoji: String,
    ): Result<Unit> {
        val path = "chats/$chatId/messages/${message.id}"
        return try {
            val uid = requireUserId()
            check(uid == currentUserId)
            val currentEmoji = message.reactions[uid]
            val value: Any = if (currentEmoji == emoji) FieldValue.delete() else emoji
            db.collection("chats").document(chatId)
                .collection("messages").document(message.id)
                .update("reactions.$uid", value)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /**
     * Hides a message for the current user only ("Delete for me").
     */
    suspend fun deleteMessageForMe(
        chatId: String,
        messageId: String,
        currentUserId: String,
    ): Result<Unit> {
        val path = "chats/$chatId/messages/$messageId"
        return try {
            val uid = requireUserId()
            check(uid == currentUserId)
            db.collection("chats").document(chatId)
                .collection("messages").document(messageId)
                .update("deletedFor", FieldValue.arrayUnion(uid))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /**
     * Permanently clears message content for all participants ("Delete for everyone", sender only).
     */
    suspend fun deleteMessageForEveryone(
        chatId: String,
        messageId: String,
        currentUserId: String,
    ): Result<Unit> {
        val path = "chats/$chatId/messages/$messageId"
        return try {
            val uid = requireUserId()
            check(uid == currentUserId)
            db.collection("chats").document(chatId)
                .collection("messages").document(messageId)
                .update(
                    mapOf(
                        "deletedForEveryone" to true,
                        "text" to "",
                        "imageBase64" to FieldValue.delete(),
                        "reactions" to emptyMap<String, String>(),
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun setTyping(chatId: String, currentUserId: String, isTyping: Boolean): Result<Unit> {
        val path = "chats/$chatId"
        return try {
            val uid = requireUserId()
            check(uid == currentUserId)
            val transform = if (isTyping) FieldValue.arrayUnion(uid) else FieldValue.arrayRemove(uid)
            db.collection("chats").document(chatId).update(
                mapOf(
                    "typingUids" to transform,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    private fun logStreamErrorIfActive(
        error: Throwable,
        uid: String,
        operationType: OperationType,
        path: String,
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
    }
}
