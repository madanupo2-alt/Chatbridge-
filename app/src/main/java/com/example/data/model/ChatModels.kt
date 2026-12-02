package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

/**
 * Public non-PII contact, profile & presence entry stored in /directory/{userId}.
 */
@Keep
@IgnoreExtraProperties
data class DirectoryUser(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val photoUrl: String? = null,
    val avatarBase64: String? = null,
    val about: String = "Hey there! I am using Barta Chat.",
    val discoverable: Boolean = true,
    val online: Boolean = false,
    @ServerTimestamp val lastSeen: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

/**
 * 1-on-1, self, or group chat conversation metadata stored in /chats/{chatId}.
 */
@Keep
@IgnoreExtraProperties
data class ChatRoom(
    @DocumentId val id: String = "",
    val memberUids: List<String> = emptyList(),
    val participantNames: Map<String, String> = emptyMap(),
    val participantPhotos: Map<String, String> = emptyMap(),
    val groupChat: Boolean = false,
    val groupName: String? = null,
    val groupPhotoBase64: String? = null,
    val adminUids: List<String> = emptyList(),
    val lastMessageText: String = "",
    val lastMessageSenderId: String = "",
    @ServerTimestamp val lastMessageAt: Timestamp? = null,
    val typingUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    /**
     * Resolves the peer's UID for 1-on-1 chats, or returns currentUserId for self-chat.
     */
    fun peerUid(currentUserId: String): String {
        return memberUids.firstOrNull { it != currentUserId } ?: currentUserId
    }

    /**
     * Resolves display title for the chat list and chat room header.
     */
    fun titleFor(currentUserId: String): String {
        if (groupChat) {
            return groupName?.takeIf { it.isNotBlank() } ?: "Group Chat"
        }
        val peer = peerUid(currentUserId)
        return if (memberUids.size <= 1) {
            "${participantNames[currentUserId] ?: "You"} (You)"
        } else {
            participantNames[peer] ?: "Barta User"
        }
    }

    /**
     * Resolves optional peer photo URL for 1-on-1 chats.
     */
    fun photoFor(currentUserId: String): String? {
        if (groupChat) return null
        val peer = peerUid(currentUserId)
        return participantPhotos[peer]
    }
}

enum class MessageReceiptStatus {
    SENT,
    DELIVERED,
    READ,
}

/**
 * Individual real-time message stored in /chats/{chatId}/messages/{messageId}.
 * Supports text/image messages, reply quoting, delivery/read receipts, emoji reactions, and deletion.
 */
@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val chatId: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val memberUids: List<String> = emptyList(),
    val text: String = "",
    val imageBase64: String? = null,
    val messageType: String = "text",
    val replyToMessageId: String? = null,
    val replyToSenderName: String? = null,
    val replyToText: String? = null,
    val deliveredTo: List<String> = emptyList(),
    val readBy: List<String> = emptyList(),
    val reactions: Map<String, String> = emptyMap(),
    val deletedFor: List<String> = emptyList(),
    val deletedForEveryone: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
) {
    fun receiptStatus(): MessageReceiptStatus {
        if (memberUids.size <= 1) return MessageReceiptStatus.READ
        if (readBy.any { it != senderId }) return MessageReceiptStatus.READ
        if (deliveredTo.any { it != senderId }) return MessageReceiptStatus.DELIVERED
        return MessageReceiptStatus.SENT
    }

    fun snippetForReply(): String {
        return when {
            deletedForEveryone -> "Deleted message"
            text.isNotBlank() -> text.take(120)
            !imageBase64.isNullOrBlank() -> "📷 Photo"
            else -> "Message"
        }
    }
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

sealed interface TranslationState {
    data object Idle : TranslationState
    data object Loading : TranslationState
    data class Success(
        val translatedText: String,
        val showOriginal: Boolean = false,
    ) : TranslationState
    data class Error(val message: String) : TranslationState
}
