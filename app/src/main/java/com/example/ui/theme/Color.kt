package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// ── iOS (dark mode) system palette ─────────────────────────────────────────────────────────
// Existing constant NAMES are kept so every screen keeps compiling; only the values changed to
// the real iOS dark-mode system colors (systemBlue 0A84FF, systemRed FF453A, systemGreen 30D158,
// systemGray 8E8E93, secondarySystemBackground 1C1C1E, separator 38383A ...).

val PixGramBG = Color(0xFF070707)          // systemBackground (true black, like iOS dark mode)
val PixGramCARD = Color(0xFF1C1C1E)        // secondarySystemBackground — opaque (cheaper than translucent overdraw)
val PixGramBN = Color(0xFFFFFFFF).copy(alpha = 0.08f)
val PixGramBF = Color(0xFF0A84FF)          // systemBlue (dark)
val PixGramBE = Color(0xFFFF453A)          // systemRed (dark)
val PixGramBTN = Color(0xFF0A84FF)
val PixGramONLINE = Color(0xFF30D158)      // systemGreen (dark)
val PixGramOFFLINE = Color(0xFF8E8E93)     // systemGray
val PixGramBADGE = Color(0xFF0A84FF)
val PixGramTEXT_DIM = Color(0xFF8E8E93)    // secondaryLabel-ish
val PixGramTEXT_WHITE = Color(0xFFFFFFFF)
val PixGramTEXT_HINT = Color(0xFF636366)   // placeholderText (was 3A3A3C — almost invisible)
val PixGramTEXT_LABEL = Color(0xFF0A84FF)
val PixGramSIDEBAR_BG = Color(0xFF1C1C1E).copy(alpha = 0.96f) // bars / sheets / dialogs
val PixGramBORDER_SIDEBAR = Color(0xFF38383A)                 // separator
val PixGramERROR_TEXT = Color(0xFFFF453A)
val PixGramLINK_COLOR = Color(0xFF0A84FF)
// A mid-tone blue-grey hairline stays faintly visible against any photo, bright or dark.
val PixGramIMAGE_BORDER = Color(0xFF9AB0C4).copy(alpha = 0.45f)

// ── New iOS tokens (used by IOS.kt and the restyled screens) ───────────────────────────────
val IOSSeparator = Color(0xFF38383A)
val IOSCellHighlight = Color(0xFF2C2C2E)
val IOSFill = Color(0xFF767680).copy(alpha = 0.24f)   // search field / pill fill
val IOSBubbleIn = Color(0xFF202124)                   // Telegram-like graphite received bubble
val IOSChatBG = Color(0xFF070707)
