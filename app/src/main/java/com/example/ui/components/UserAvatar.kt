package com.example.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.ui.theme.BartaTheme
import com.example.util.ImageCompressor

/**
 * Circular avatar supporting Base64 custom photos, Google profile URLs,
 * group chat icon fallback, initials fallback, and live online/offline indicator dot.
 */
@Composable
fun UserAvatar(
    displayName: String,
    photoUrl: String?,
    avatarBase64: String? = null,
    isGroup: Boolean = false,
    isOnline: Boolean = false,
    showOnlineBadge: Boolean = true,
    size: Dp = 46.dp,
    modifier: Modifier = Modifier,
) {
    val initials = displayName
        .trim()
        .split(" ")
        .filter { it.isNotBlank() }
        .take(2)
        .joinToString("") { it.first().uppercaseChar().toString() }
        .ifEmpty { "B" }

    val decodedAvatar = remember(avatarBase64) {
        avatarBase64?.takeIf { it.isNotBlank() }?.let {
            ImageCompressor.decodeBase64ToBitmap(it)?.asImageBitmap()
        }
    }

    Box(modifier = modifier.size(size)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) {
            if (isGroup && decodedAvatar == null) {
                Icon(
                    imageVector = Icons.Rounded.Groups,
                    contentDescription = "$displayName group icon",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(size * 0.56f),
                )
            } else {
                Text(
                    text = initials,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                )
            }

            if (decodedAvatar != null) {
                Image(
                    bitmap = decodedAvatar,
                    contentDescription = "$displayName avatar",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else if (!photoUrl.isNullOrBlank() && !isGroup) {
                AsyncImage(
                    model = photoUrl,
                    contentDescription = "$displayName avatar",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            }
        }

        if (showOnlineBadge && !isGroup) {
            val dotColor = if (isOnline) BartaTheme.colors.onlineDot else Color(0xFF9E9E9E)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 1.dp, y = 1.dp)
                    .size(13.dp)
                    .clip(CircleShape)
                    .background(dotColor)
                    .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape)
            )
        }
    }
}
