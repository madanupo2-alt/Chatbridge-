package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Brand & WhatsApp-inspired palette tokens
val EmeraldPrimaryLight = Color(0xFF008069)
val EmeraldDeepHeaderLight = Color(0xFF075E54)
val EmeraldAccentLight = Color(0xFF25D366)
val LightSurface = Color(0xFFFFFFFF)
val LightBackground = Color(0xFFF7F8FA)
val LightChatWallpaper = Color(0xFFEFEAE2)
val LightMyBubble = Color(0xFFD9FDD3)
val LightOtherBubble = Color(0xFFFFFFFF)
val LightInk = Color(0xFF111B21)
val LightMutedInk = Color(0xFF667781)
val LightDivider = Color(0xFFE9EDEF)

val EmeraldPrimaryDark = Color(0xFF00A884)
val DarkHeaderSurface = Color(0xFF1F2C34)
val DarkSurface = Color(0xFF111B21)
val DarkChatWallpaper = Color(0xFF0B141A)
val DarkMyBubble = Color(0xFF005C4B)
val DarkOtherBubble = Color(0xFF202C33)
val DarkInk = Color(0xFFE9EDEF)
val DarkMutedInk = Color(0xFF8696A0)
val DarkDivider = Color(0xFF222E35)

@Immutable
data class BartaSemanticColors(
    val headerContainer: Color,
    val headerContent: Color,
    val chatBackground: Color,
    val chatPatternTint: Color,
    val myBubble: Color,
    val otherBubble: Color,
    val bubbleText: Color,
    val timestampText: Color,
    val onlineDot: Color,
    val tickTint: Color,
    val translateChipContainer: Color,
    val translateChipContent: Color,
    val composerBarBackground: Color,
    val divider: Color,
)

val LightBartaColors = BartaSemanticColors(
    headerContainer = EmeraldDeepHeaderLight,
    headerContent = Color.White,
    chatBackground = LightChatWallpaper,
    chatPatternTint = Color(0xFFDAD3C8),
    myBubble = LightMyBubble,
    otherBubble = LightOtherBubble,
    bubbleText = LightInk,
    timestampText = LightMutedInk,
    onlineDot = EmeraldAccentLight,
    tickTint = Color(0xFF53BDEB),
    translateChipContainer = Color(0x14008069),
    translateChipContent = EmeraldPrimaryLight,
    composerBarBackground = Color(0xFFF0F2F5),
    divider = LightDivider,
)

val DarkBartaColors = BartaSemanticColors(
    headerContainer = DarkHeaderSurface,
    headerContent = DarkInk,
    chatBackground = DarkChatWallpaper,
    chatPatternTint = Color(0xFF162128),
    myBubble = DarkMyBubble,
    otherBubble = DarkOtherBubble,
    bubbleText = DarkInk,
    timestampText = DarkMutedInk,
    onlineDot = EmeraldAccentLight,
    tickTint = Color(0xFF53BDEB),
    translateChipContainer = Color(0x2600A884),
    translateChipContent = EmeraldPrimaryDark,
    composerBarBackground = DarkHeaderSurface,
    divider = DarkDivider,
)

val LocalBartaColors = staticCompositionLocalOf { LightBartaColors }
