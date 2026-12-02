package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.ChatMessage
import com.example.data.model.MessageReceiptStatus
import com.example.data.model.TranslationState
import com.example.ui.theme.BartaTheme
import com.example.ui.theme.NotoSansBengaliFamily
import com.example.util.ImageCompressor
import com.google.firebase.Timestamp
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.roundToInt

/**
 * WhatsApp-style message bubble supporting:
 * - Sent (1 tick) / Delivered (2 gray ticks) / Seen (2 blue ticks) receipts
 * - Swipe-right-to-reply gesture & long-press menu
 * - Quoted reply preview (tappable to jump to original message)
 * - Grouped emoji reaction chips
 * - Deleted-for-everyone state
 * - In-chat search highlighting & Gemini Bangla <-> English translation
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun MessageBubble(
    message: ChatMessage,
    currentUserId: String,
    isMine: Boolean,
    isGroupChat: Boolean,
    isSearchFocused: Boolean,
    searchQuery: String,
    translationState: TranslationState,
    onTranslateClick: () -> Unit,
    onSwipeReply: () -> Unit,
    onLongPress: () -> Unit,
    onReplyQuoteClick: (String) -> Unit,
    onReactionChipClick: (String) -> Unit,
    onImageClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var visible by remember(message.id) { mutableStateOf(false) }
    LaunchedEffect(message.id) { visible = true }

    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val maxDragPx = with(density) { 64.dp.toPx() }
    val triggerDragPx = with(density) { 42.dp.toPx() }
    val dragOffset = remember(message.id) { Animatable(0f) }

    val colors = BartaTheme.colors
    val bubbleColor = when {
        isSearchFocused -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.28f)
        isMine -> colors.myBubble
        else -> colors.otherBubble
    }
    val bubbleShape = if (isMine) {
        RoundedCornerShape(topStart = 16.dp, topEnd = 4.dp, bottomStart = 16.dp, bottomEnd = 16.dp)
    } else {
        RoundedCornerShape(topStart = 4.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 16.dp)
    }

    val decodedBitmap = remember(message.id, message.imageBase64) {
        message.imageBase64?.let { ImageCompressor.decodeBase64ToBitmap(it)?.asImageBitmap() }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) +
            slideInHorizontally(
                animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy),
                initialOffsetX = { fullWidth -> if (isMine) fullWidth / 4 else -fullWidth / 4 },
            ),
        modifier = modifier.fillMaxWidth(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(message.id, message.deletedForEveryone) {
                    if (message.deletedForEveryone) return@pointerInput
                    var triggered = false
                    detectHorizontalDragGestures(
                        onDragStart = { triggered = false },
                        onHorizontalDrag = { _, dragAmount ->
                            val next = (dragOffset.value + dragAmount).coerceIn(0f, maxDragPx)
                            scope.launch { dragOffset.snapTo(next) }
                            if (!triggered && next >= triggerDragPx) {
                                triggered = true
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                        },
                        onDragEnd = {
                            if (dragOffset.value >= triggerDragPx) {
                                onSwipeReply()
                            }
                            scope.launch {
                                dragOffset.animateTo(0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
                            }
                        },
                        onDragCancel = {
                            scope.launch { dragOffset.animateTo(0f) }
                        },
                    )
                },
        ) {
            // Swipe reply indicator arrow behind the bubble
            if (dragOffset.value > 6f) {
                val progress = (dragOffset.value / triggerDragPx).coerceIn(0f, 1f)
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 14.dp)
                        .size(32.dp)
                        .alpha(progress),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Reply,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(dragOffset.value.roundToInt(), 0) }
                    .padding(horizontal = 10.dp, vertical = 3.dp),
                horizontalAlignment = if (isMine) Alignment.End else Alignment.Start,
            ) {
                Surface(
                    shape = bubbleShape,
                    color = bubbleColor,
                    shadowElevation = 1.dp,
                    modifier = Modifier
                        .widthIn(min = 104.dp, max = 312.dp)
                        .clip(bubbleShape)
                        .combinedClickable(
                            onClick = {},
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onLongPress()
                            },
                        )
                        .testTag("message_bubble_${message.id}"),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        // Show sender name in group chats for other participants
                        if (isGroupChat && !isMine && !message.deletedForEveryone) {
                            Text(
                                text = message.senderName,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        if (message.deletedForEveryone) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Block,
                                    contentDescription = null,
                                    tint = colors.timestampText,
                                    modifier = Modifier.size(15.dp),
                                )
                                Text(
                                    text = stringResource(R.string.deleted_for_everyone),
                                    style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                                    color = colors.timestampText,
                                )
                            }
                        } else {
                            // Quoted reply preview inside bubble
                            if (!message.replyToMessageId.isNullOrBlank()) {
                                val replyId = message.replyToMessageId
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onReplyQuoteClick(replyId) },
                                ) {
                                    Row(modifier = Modifier.padding(8.dp)) {
                                        Box(
                                            modifier = Modifier
                                                .width(3.dp)
                                                .height(34.dp)
                                                .clip(RoundedCornerShape(2.dp))
                                                .background(MaterialTheme.colorScheme.primary)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column {
                                            Text(
                                                text = message.replyToSenderName ?: "Reply",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = message.replyToText.orEmpty(),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.timestampText,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }

                            if (decodedBitmap != null && message.imageBase64 != null) {
                                Image(
                                    bitmap = decodedBitmap,
                                    contentDescription = "Shared photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 120.dp, max = 230.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { onImageClick(message.imageBase64) },
                                )
                            }

                            if (message.text.isNotBlank()) {
                                val isBangla = remember(message.text) { containsBengaliScript(message.text) }
                                val highlightedText = remember(message.text, searchQuery) {
                                    highlightSearchMatch(message.text, searchQuery)
                                }
                                Text(
                                    text = highlightedText,
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontFamily = if (isBangla) NotoSansBengaliFamily else MaterialTheme.typography.bodyLarge.fontFamily
                                    ),
                                    color = colors.bubbleText,
                                )
                            }

                            // Expandable AI translation block
                            AnimatedVisibility(
                                visible = translationState !is TranslationState.Idle,
                                enter = expandVertically() + fadeIn(),
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    HorizontalDivider(color = colors.divider.copy(alpha = 0.7f))
                                    when (translationState) {
                                        TranslationState.Loading -> {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(13.dp),
                                                    strokeWidth = 2.dp,
                                                    color = colors.translateChipContent,
                                                )
                                                Text(
                                                    text = stringResource(R.string.translating_label),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = colors.translateChipContent,
                                                )
                                            }
                                        }
                                        is TranslationState.Success -> {
                                            if (!translationState.showOriginal) {
                                                val translatedIsBangla = containsBengaliScript(translationState.translatedText)
                                                Text(
                                                    text = "Gemini • ${stringResource(R.string.translated_label)}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = colors.translateChipContent,
                                                    fontWeight = FontWeight.SemiBold,
                                                )
                                                Text(
                                                    text = translationState.translatedText,
                                                    style = MaterialTheme.typography.bodyMedium.copy(
                                                        fontFamily = if (translatedIsBangla) NotoSansBengaliFamily else MaterialTheme.typography.bodyMedium.fontFamily
                                                    ),
                                                    color = colors.bubbleText,
                                                )
                                            }
                                        }
                                        is TranslationState.Error -> {
                                            Text(
                                                text = translationState.message,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.error,
                                            )
                                        }
                                        TranslationState.Idle -> Unit
                                    }
                                }
                            }
                        }

                        // Footer row: Translate button + Timestamp + Read Receipt Ticks
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (!message.deletedForEveryone && message.text.isNotBlank()) {
                                val buttonLabel = when {
                                    translationState is TranslationState.Success && !translationState.showOriginal ->
                                        stringResource(R.string.show_original_label)
                                    translationState is TranslationState.Loading ->
                                        stringResource(R.string.translating_label)
                                    else -> stringResource(R.string.translate_button)
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = colors.translateChipContainer,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable(enabled = translationState !is TranslationState.Loading) {
                                            onTranslateClick()
                                        }
                                        .testTag("translate_button_${message.id}"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Translate,
                                            contentDescription = "Translate message",
                                            tint = colors.translateChipContent,
                                            modifier = Modifier.size(13.dp),
                                        )
                                        Text(
                                            text = buttonLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.translateChipContent,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            } else {
                                Spacer(modifier = Modifier.width(4.dp))
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = formatMessageTime(message.createdAt),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.timestampText,
                                )
                                if (isMine && !message.deletedForEveryone) {
                                    val status = message.receiptStatus()
                                    val (tickIcon, tickColor, tickDesc) = when (status) {
                                        MessageReceiptStatus.SENT -> Triple(Icons.Rounded.Done, colors.timestampText, "Sent")
                                        MessageReceiptStatus.DELIVERED -> Triple(Icons.Rounded.DoneAll, colors.timestampText, "Delivered")
                                        MessageReceiptStatus.READ -> Triple(Icons.Rounded.DoneAll, colors.tickTint, "Seen")
                                    }
                                    Icon(
                                        imageVector = tickIcon,
                                        contentDescription = tickDesc,
                                        tint = tickColor,
                                        modifier = Modifier
                                            .size(15.dp)
                                            .testTag("receipt_tick_${message.id}_${status.name.lowercase()}"),
                                    )
                                }
                            }
                        }
                    }
                }

                // Grouped Emoji Reactions underneath the bubble
                if (!message.deletedForEveryone && message.reactions.isNotEmpty()) {
                    val grouped = remember(message.reactions) {
                        message.reactions.entries.groupBy({ it.value }, { it.key })
                    }
                    FlowRow(
                        modifier = Modifier.padding(top = 2.dp, start = 4.dp, end = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        grouped.forEach { (emoji, reactorUids) ->
                            val reactedByMe = reactorUids.contains(currentUserId)
                            Surface(
                                shape = CircleShape,
                                color = if (reactedByMe) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                                } else {
                                    MaterialTheme.colorScheme.surface
                                },
                                shadowElevation = 1.dp,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { onReactionChipClick(emoji) }
                                    .testTag("reaction_pill_${message.id}_$emoji"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Text(text = emoji, style = MaterialTheme.typography.labelMedium)
                                    if (reactorUids.size > 1) {
                                        Text(
                                            text = reactorUids.size.toString(),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun highlightSearchMatch(text: String, query: String) = buildAnnotatedString {
    append(text)
    if (query.isBlank()) return@buildAnnotatedString
    val lowerText = text.lowercase()
    val lowerQuery = query.lowercase()
    var startIndex = 0
    while (true) {
        val found = lowerText.indexOf(lowerQuery, startIndex)
        if (found < 0) break
        addStyle(
            style = SpanStyle(
                background = Color(0xFFFFEB3B).copy(alpha = 0.65f),
                color = Color(0xFF111B21),
                fontWeight = FontWeight.Bold,
            ),
            start = found,
            end = found + query.length,
        )
        startIndex = found + query.length
    }
}

private fun containsBengaliScript(text: String): Boolean {
    return text.any { ch -> ch in '\u0980'..'\u09FF' }
}

private fun formatMessageTime(timestamp: Timestamp?): String {
    val date = (timestamp ?: Timestamp.now()).toDate()
    return SimpleDateFormat("h:mm a", Locale.getDefault()).format(date)
}
