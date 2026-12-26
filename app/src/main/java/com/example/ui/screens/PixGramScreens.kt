package com.example.ui.screens

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateDecay
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.sync.withPermit
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.paint
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.launch
import androidx.compose.ui.input.key.*
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.api.ProfileObj
import com.example.data.local.ChatPartnerEntity
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawBehind
import com.example.data.local.MessageEntity
import com.example.ui.theme.*
import com.example.viewmodel.AppScreen
import com.example.viewmodel.MainViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*
import androidx.compose.ui.res.painterResource
import com.example.R
import kotlin.math.abs
import kotlin.math.roundToInt

// PERF: this used to build a brand-new SimpleDateFormat (and format 3 dates with it) on every
// single call. It runs TWICE per chat bubble (once for the item, once for its predecessor, to
// decide whether to draw a date separator) on every recomposition — during a scroll of a
// text-heavy chat that was dozens of formatter allocations per frame, and was the main remaining
// jank source for plain text messages (image bubbles have fewer items on screen at once, so the
// same cost was less noticeable there). The formatter is now built once and reused, and
// "today"/"yesterday" labels are cached and only recomputed when the calendar day rolls over.
private val dateSeparatorFormatter = SimpleDateFormat("d-MMMM yyyy", Locale("uz", "UZ"))
private var cachedDaySeparatorKey: Long = -1L
private var cachedTodayLabel: String = ""
private var cachedYesterdayLabel: String = ""

fun getReadableDateSeparator(timestamp: Long): String {
    val dayKey = System.currentTimeMillis() / 86400000
    if (dayKey != cachedDaySeparatorKey) {
        cachedTodayLabel = dateSeparatorFormatter.format(Date(System.currentTimeMillis()))
        cachedYesterdayLabel = dateSeparatorFormatter.format(Date(System.currentTimeMillis() - 86400000))
        cachedDaySeparatorKey = dayKey
    }
    val targetDate = dateSeparatorFormatter.format(Date(timestamp))
    return when (targetDate) {
        cachedTodayLabel -> "Bugun"
        cachedYesterdayLabel -> "Kecha"
        else -> targetDate
    }
}

fun Modifier.swipeToBack(onBack: () -> Unit): Modifier = composed {
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    var settleJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val currentOnBack by rememberUpdatedState(onBack)
    val gestureScope = rememberCoroutineScope()

    this
        // Translation is read in the graphics layer, not in composition, so a drag does not
        // recompose the whole screen on every pointer event.
        .graphicsLayer { translationX = dragOffsetPx }
        .pointerInput(Unit) {
            val edgeWidthPx = 28.dp.toPx()
            val backThresholdPx = 96.dp.toPx()
            val springSpec = spring<Float>(
                dampingRatio = 1f,
                stiffness = 480f
            )

            var edge = 0 // -1 = left edge, 1 = right edge
            var dragX = 0f
            var dragY = 0f
            var startOffset = 0f

            detectDragGestures(
                onDragStart = { start ->
                    dragX = 0f
                    dragY = 0f
                    settleJob?.cancel()
                    startOffset = dragOffsetPx
                    edge = when {
                        start.x <= edgeWidthPx -> -1
                        start.x >= size.width - edgeWidthPx -> 1
                        else -> 0
                    }
                },
                onDragEnd = {
                    val gestureEdge = edge
                    val gestureDistance = dragX
                    val isHorizontal = abs(dragX) > abs(dragY) * 1.25f
                    val movingBack =
                        (gestureEdge == -1 && gestureDistance > 0f) ||
                        (gestureEdge == 1 && gestureDistance < 0f)
                    val exitThreshold = maxOf(backThresholdPx, size.width * 0.25f)
                    val shouldPop =
                        gestureEdge != 0 && movingBack && isHorizontal &&
                        abs(gestureDistance) >= exitThreshold
                    val target = when {
                        !shouldPop -> 0f
                        gestureEdge == -1 -> size.width.toFloat()
                        else -> -size.width.toFloat()
                    }

                    edge = 0
                    dragX = 0f
                    dragY = 0f

                    val fromOffset = dragOffsetPx
                    settleJob = gestureScope.launch {
                        // Continue from the current visual position; a new gesture cancels this
                        // spring and takes control from the value already on screen.
                        androidx.compose.animation.core.animate(
                            initialValue = fromOffset,
                            targetValue = target,
                            animationSpec = springSpec
                        ) { value, _ -> dragOffsetPx = value }
                        if (shouldPop) currentOnBack()
                    }
                },
                onDragCancel = {
                    edge = 0
                    dragX = 0f
                    dragY = 0f
                    val fromOffset = dragOffsetPx
                    settleJob = gestureScope.launch {
                        androidx.compose.animation.core.animate(
                            initialValue = fromOffset,
                            targetValue = 0f,
                            animationSpec = springSpec
                        ) { value, _ -> dragOffsetPx = value }
                    }
                },
                onDrag = { change, dragAmount ->
                    if (edge != 0) {
                        dragX += dragAmount.x
                        dragY += dragAmount.y

                        val horizontalIntent = abs(dragX) > abs(dragY) * 1.25f
                        val verticalIntent = abs(dragY) > abs(dragX) * 1.25f
                        val movingBack =
                            (edge == -1 && dragX > 0f) ||
                            (edge == 1 && dragX < 0f)

                        when {
                            verticalIntent -> {
                                // Let the parent scroll view keep the gesture.
                                edge = 0
                            }
                            horizontalIntent && !movingBack -> {
                                // A swipe in the wrong direction is not a back gesture.
                                edge = 0
                            }
                            horizontalIntent && movingBack -> {
                                change.consume()
                                val nextOffset = startOffset + dragX
                                val boundedOffset = if (edge == -1) {
                                    nextOffset.coerceIn(0f, size.width.toFloat())
                                } else {
                                    nextOffset.coerceIn(-size.width.toFloat(), 0f)
                                }
                                dragOffsetPx = boundedOffset
                            }
                        }
                    }
                }
            )
        }
}

// Country code lookup matching Flet implementation
object Lang {
    fun t(key: String, lang: String): String {
        val dict = mapOf(
            "UZ" to mapOf(
                "select_language" to "TILNI TANLANG!",
                "register_title" to "RO'YHATDAN O'TISH",
                "phone_placeholder" to "TELEFON RAQAM",
                "send_code" to "YUBORISH",
                "enter_code" to "KODNI KIRITING",
                "otp_desc" to "SMS kodni kiriting",
                "profile_title" to "PROFIL SOZLAMASI",
                "profile_name" to "Ism",
                "profile_username" to "Username",
                "profile_save" to "SAQLASH",
                "search_placeholder" to "Qidiruv...",
                "no_chats" to "HOZIRDA HECH QANDAY\nCHATGA EGA EMASSIZ",
                "no_groups" to "HOZIRDA HECH QANDAY\nGURUHGA EGA EMASSIZ",
                "no_news" to "HOZIRDA HECH QANDAY\nYANGILIK YO'Q",
                "logout" to "Chiqish",
                "online" to "ONLINE",
                "offline" to "OFFLINE",
                "typing" to "yozmoqda...",
                "voice_msg" to "[Ovozli xabar]",
                "history" to "QIDIRUV TARIXI",
                "empty_history" to "Tarix bo'sh",
                "search_title" to "FOYDALANUVCHILARNI QIDIRISH",
                "country" to "Mamlakat",
                "phone" to "Telefon"
            ),
            "EN" to mapOf(
                "select_language" to "SELECT LANGUAGE!",
                "register_title" to "REGISTER",
                "phone_placeholder" to "PHONE NUMBER",
                "send_code" to "SEND",
                "enter_code" to "ENTER OTP",
                "otp_desc" to "Enter the SMS Code",
                "profile_title" to "PROFILE SETTINGS",
                "profile_name" to "Name",
                "profile_username" to "Username",
                "profile_save" to "SAVE",
                "search_placeholder" to "Search...",
                "no_chats" to "YOU HAVE NO CHATS CURRENTLY",
                "no_groups" to "YOU HAVE NO GROUPS CURRENTLY",
                "no_news" to "THERE'S NO NEWS CURRENTLY",
                "logout" to "Logout",
                "online" to "ONLINE",
                "offline" to "OFFLINE",
                "typing" to "typing...",
                "voice_msg" to "[Voice message]",
                "history" to "SEARCH HISTORY",
                "empty_history" to "History is empty",
                "search_title" to "SEARCH USERS",
                "country" to "Country",
                "phone" to "Phone"
            ),
            "RU" to mapOf(
                "select_language" to "ВЫБЕРИТЕ ЯЗЫК!",
                "register_title" to "РЕГИСТРАЦИЯ",
                "phone_placeholder" to "НОМЕР ТЕЛЕФОНА",
                "send_code" to "ОТПРАВИТЬ",
                "enter_code" to "ВВЕДИТЕ СМС-КОД",
                "otp_desc" to "Введите СМС код",
                "profile_title" to "НАСТРОЙКА ПРОФИЛЯ",
                "profile_name" to "Имя",
                "profile_username" to "Имя пользователя",
                "profile_save" to "СОХРАНИТЬ",
                "search_placeholder" to "Поиск...",
                "no_chats" to "У ВАС НЕТ ЧАТОВ",
                "no_groups" to "У ВАС НЕТ ГРУПП",
                "no_news" to "НЕТ НОВОСТЕЙ",
                "logout" to "Выйти",
                "online" to "ОНЛАЙН",
                "offline" to "ОФЛАЙН",
                "typing" to "печатает...",
                "voice_msg" to "[Голосовое сообщение]",
                "history" to "ИСТОРИЯ ПОИСКА",
                "empty_history" to "История пуста",
                "search_title" to "ПОИСК ПОЛЬЗОВАТЕЛЕЙ",
                "country" to "Страна",
                "phone" to "Телефон"
            )
        )
        val lMap = dict[lang] ?: dict["UZ"]!!
        return lMap[key] ?: key
    }
}

data class Country(val code: String, val name: String, val length: Int, val flag: String)
val countries = listOf(
    Country("1", "AQSh", 10, "🇺🇸"),
    Country("1", "Kanada", 10, "🇨🇦"),
    Country("7", "Rossiya", 10, "🇷🇺"),
    Country("7", "Qozog'iston", 10, "🇰🇿"),
    Country("20", "Misr", 10, "🇪🇬"),
    Country("211", "Janubiy Sudan", 9, "🇸🇸"),
    Country("212", "Marokash", 9, "🇲🇦"),
    Country("213", "Jazoir", 9, "🇩🇿"),
    Country("216", "Tunis", 8, "🇹🇳"),
    Country("218", "Liviya", 9, "🇱🇾"),
    Country("220", "Gambiya", 7, "🇬🇲"),
    Country("221", "Senegal", 9, "🇸🇳"),
    Country("222", "Mavritaniya", 8, "🇲🇷"),
    Country("223", "Mali", 8, "🇲🇱"),
    Country("224", "Gvineya", 9, "🇬🇳"),
    Country("225", "Kot-d'Ivuar", 10, "🇨🇮"),
    Country("226", "Burkina-Faso", 8, "🇧🇫"),
    Country("227", "Niger", 8, "🇳🇪"),
    Country("228", "Togo", 8, "🇹🇬"),
    Country("229", "Benin", 8, "🇧🇯"),
    Country("230", "Mavrikiy", 7, "🇲🇺"),
    Country("231", "Liberiya", 8, "🇱🇷"),
    Country("232", "Serra-Leone", 8, "🇸🇱"),
    Country("233", "Gana", 9, "🇬🇭"),
    Country("234", "Nigeriya", 10, "🇳🇬"),
    Country("235", "Chad", 8, "🇹🇩"),
    Country("236", "MAR", 8, "🇨🇫"),
    Country("237", "Kamerun", 9, "🇨🇲"),
    Country("238", "Kabo-Verde", 7, "🇨🇻"),
    Country("239", "San-Tome va Prinsipi", 7, "🇸🇹"),
    Country("240", "Ekvatorial Gvineya", 9, "🇬🇶"),
    Country("241", "Gabon", 8, "🇬🇦"),
    Country("242", "Kongo", 9, "🇨🇬"),
    Country("243", "KDR", 9, "🇨🇩"),
    Country("244", "Angola", 9, "🇦🇴"),
    Country("245", "Gvineya-Bisau", 7, "🇬🇼"),
    Country("246", "BHOH", 7, "🇮🇴"),
    Country("248", "Seyshel orollari", 7, "🇸🇨"),
    Country("249", "Sudan", 9, "🇸🇩"),
    Country("250", "Ruanda", 9, "🇷🇼"),
    Country("251", "Efiopiya", 9, "🇪🇹"),
    Country("252", "Somali", 8, "🇸🇴"),
    Country("253", "Jibuti", 8, "🇩🇯"),
    Country("254", "Keniya", 9, "🇰🇪"),
    Country("255", "Tanzaniya", 9, "🇹🇿"),
    Country("256", "Uganda", 9, "🇺🇬"),
    Country("257", "Burundi", 8, "🇧🇮"),
    Country("258", "Mozambik", 9, "🇲🇿"),
    Country("260", "Zambiya", 9, "🇿🇲"),
    Country("261", "Madagaskar", 9, "🇲🇬"),
    Country("262", "Reyunon", 9, "🇷🇪"),
    Country("263", "Zimbabve", 9, "🇿🇼"),
    Country("264", "Namibiya", 9, "🇳🇦"),
    Country("265", "Malavi", 9, "🇲🇼"),
    Country("266", "Lesoto", 8, "🇱🇸"),
    Country("267", "Botsvana", 8, "🇧🇼"),
    Country("268", "Svazilend", 8, "🇸🇿"),
    Country("269", "Komor orollari", 7, "🇰🇲"),
    Country("27", "JAR", 9, "🇿🇦"),
    Country("290", "Muqaddas Yelena", 4, "🇸🇭"),
    Country("291", "Eritreya", 7, "🇪🇷"),
    Country("297", "Aruba", 7, "🇦🇼"),
    Country("298", "Farer orollari", 6, "🇫🇴"),
    Country("299", "Grenlandiya", 6, "🇬🇱"),
    Country("30", "Gretsiya", 10, "🇬🇷"),
    Country("31", "Niderlandiya", 9, "🇳🇱"),
    Country("32", "Belgiya", 9, "🇧🇪"),
    Country("33", "Frantsiya", 9, "🇫🇷"),
    Country("34", "Ispaniya", 9, "🇪🇸"),
    Country("350", "Gibraltar", 8, "🇬🇮"),
    Country("351", "Portugaliya", 9, "🇵🇹"),
    Country("352", "Lyuksemburg", 9, "🇱🇺"),
    Country("353", "Irlandiya", 9, "🇮🇪"),
    Country("354", "Islandiya", 7, "🇮🇸"),
    Country("355", "Albaniya", 9, "🇦🇱"),
    Country("356", "Malta", 8, "🇲🇹"),
    Country("357", "Kipr", 8, "🇨🇾"),
    Country("358", "Finlyandiya", 9, "🇫🇮"),
    Country("359", "Bolgariya", 9, "🇧🇬"),
    Country("36", "Vengriya", 9, "🇭🇺"),
    Country("370", "Litva", 8, "🇱🇹"),
    Country("371", "Latviya", 8, "🇱🇻"),
    Country("372", "Estoniya", 8, "🇪🇪"),
    Country("373", "Moldova", 8, "🇲🇩"),
    Country("374", "Armaniston", 8, "🇦🇲"),
    Country("375", "Belarus", 9, "🇧🇾"),
    Country("376", "Andorra", 6, "🇦🇩"),
    Country("377", "Monako", 8, "🇲🇨"),
    Country("378", "San-Marino", 10, "🇸🇲"),
    Country("380", "Ukraina", 9, "🇺🇦"),
    Country("381", "Serbiya", 9, "🇷🇸"),
    Country("382", "Chernogoriya", 8, "🇲🇪"),
    Country("383", "Kosovo", 8, "🇽🇰"),
    Country("385", "Xorvatiya", 9, "🇭🇷"),
    Country("386", "Sloveniya", 8, "🇸🇮"),
    Country("387", "Bosniya va Gersegovina", 8, "🇧🇦"),
    Country("389", "Shimoliy Makedoniya", 8, "🇲🇰"),
    Country("39", "Italiya", 10, "🇮🇹"),
    Country("40", "Ruminiya", 9, "🇷🇴"),
    Country("41", "Shveytsariya", 9, "🇨🇭"),
    Country("420", "Chexiya", 9, "🇨🇿"),
    Country("421", "Slovakiya", 9, "🇸🇰"),
    Country("423", "Lixtenshteyn", 7, "🇱🇮"),
    Country("43", "Avstriya", 10, "🇦🇹"),
    Country("44", "Britaniya", 10, "🇬🇧"),
    Country("45", "Daniya", 8, "🇩🇰"),
    Country("46", "Shvetsiya", 9, "🇸🇪"),
    Country("47", "Norvegiya", 8, "🇳🇴"),
    Country("48", "Polsha", 9, "🇵🇱"),
    Country("49", "Germaniya", 10, "🇩🇪"),
    Country("51", "Peru", 9, "🇵🇪"),
    Country("52", "Meksika", 10, "🇲🇽"),
    Country("53", "Kuba", 8, "🇨🇺"),
    Country("54", "Argentina", 10, "🇦🇷"),
    Country("55", "Braziliya", 11, "🇧🇷"),
    Country("56", "Chili", 9, "🇨🇱"),
    Country("57", "Kolumbiya", 10, "🇨🇴"),
    Country("58", "Venesuela", 10, "🇻🇪"),
    Country("60", "Malayziya", 9, "🇲🇾"),
    Country("61", "Avstraliya", 9, "🇦🇺"),
    Country("62", "Indoneziya", 10, "🇮🇩"),
    Country("63", "Filippin", 10, "🇵🇭"),
    Country("64", "Yangi Zelandiya", 9, "🇳🇿"),
    Country("65", "Singapur", 8, "🇸🇬"),
    Country("66", "Tailand", 9, "🇹🇭"),
    Country("670", "Sharqiy Timor", 8, "🇹🇱"),
    Country("673", "Bruney", 7, "🇧🇳"),
    Country("674", "Nauru", 7, "🇳🇷"),
    Country("675", "Papua-Yangi Gvineya", 8, "🇵🇬"),
    Country("676", "Tonga", 5, "🇹🇴"),
    Country("677", "Solomon orollari", 7, "🇸🇧"),
    Country("678", "Vanuatu", 7, "🇻🇺"),
    Country("679", "Fiji", 7, "🇫🇯"),
    Country("680", "Palau", 7, "🇵🇼"),
    Country("685", "Samoa", 7, "🇼🇸"),
    Country("686", "Kiribati", 5, "🇰🇮"),
    Country("687", "Yangi Kaledoniya", 6, "🇳🇨"),
    Country("688", "Tuvalu", 5, "🇹🇻"),
    Country("689", "Frantsuz Polineziyasi", 6, "🇵🇫"),
    Country("691", "Mikroneziya", 7, "🇫🇲"),
    Country("692", "Marshall orollari", 7, "🇲🇭"),
    Country("81", "Yaponiya", 10, "🇯🇵"),
    Country("82", "Janubiy Koreya", 10, "🇰🇷"),
    Country("84", "Vyetnam", 9, "🇻🇳"),
    Country("850", "Shimoliy Koreya", 10, "🇰🇵"),
    Country("852", "Gonkong", 8, "🇭🇰"),
    Country("853", "Makao", 8, "🇲🇴"),
    Country("855", "Kambodja", 9, "🇰🇭"),
    Country("856", "Laos", 9, "🇱🇦"),
    Country("86", "Xitoy", 11, "🇨🇳"),
    Country("880", "Bangladesh", 10, "🇧🇩"),
    Country("886", "Tayvan", 9, "🇹🇼"),
    Country("90", "Turkiya", 10, "🇹🇷"),
    Country("91", "Hindiston", 10, "🇮🇳"),
    Country("92", "Pokiston", 10, "🇵🇰"),
    Country("93", "Afg'oniston", 9, "🇦🇫"),
    Country("94", "Shri-Lanka", 9, "🇱🇰"),
    Country("95", "Myanma", 9, "🇲🇲"),
    Country("960", "Maldiv orollari", 7, "🇲🇻"),
    Country("961", "Livan", 8, "🇱🇧"),
    Country("962", "Iordaniya", 9, "🇯🇴"),
    Country("963", "Suriya", 9, "🇸🇾"),
    Country("964", "Iroq", 10, "🇮🇶"),
    Country("965", "Quvayt", 8, "🇰🇼"),
    Country("966", "Saudiya Arabistoni", 9, "🇸🇦"),
    Country("967", "Yaman", 9, "🇾🇪"),
    Country("968", "Ummon", 8, "🇴🇲"),
    Country("970", "Falastin", 9, "🇵🇸"),
    Country("971", "BAA", 9, "🇦🇪"),
    Country("972", "Isroil", 9, "🇮🇱"),
    Country("973", "Bahrayn", 8, "🇧🇭"),
    Country("974", "Qatar", 8, "🇶🇦"),
    Country("975", "Butan", 8, "🇧🇹"),
    Country("976", "Mongoliya", 8, "🇲🇳"),
    Country("977", "Nepal", 10, "🇳🇵"),
    Country("98", "Eron", 10, "🇮🇷"),
    Country("992", "Tojikiston", 9, "🇹🇯"),
    Country("993", "Turkmaniston", 8, "🇹🇲"),
    Country("994", "Ozarbayjon", 9, "🇦🇿"),
    Country("995", "Gruziya", 9, "🇬🇪"),
    Country("996", "Qirg'iziston", 9, "🇰🇬"),
    Country("998", "O'zbekiston", 9, "🇺🇿"),
)

@Composable
fun PixGramLogo(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(80.dp)
            .background(Color(0xFF0F0F0F), CircleShape)
            .border(1.5.dp, Color(0xFF222222), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        val painter = painterResource(id = R.drawable.pixgram_logo)
        Image(
            painter = painter,
            contentDescription = "PixGram Logo",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
        )
    }
}

@Composable
fun PixGramSplashScreen() {
    var animateStart by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        animateStart = true
    }
    
    val scale by animateFloatAsState(
        targetValue = if (animateStart) 1.1f else 0.7f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "logoScale"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PixGramBG),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .scale(scale)
                    .size(130.dp)
                    .background(Color(0xFF0F0F0F), CircleShape)
                    .border(2.dp, PixGramBN, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                val painter = painterResource(id = R.drawable.pixgram_logo)
                Image(
                    painter = painter,
                    contentDescription = "PixGram Logo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                )
            }
            
            Spacer(modifier = Modifier.height(30.dp))
            
            Text(
                text = "PixGram",
                color = Color.White,
                fontSize = 34.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.SansSerif,
                modifier = Modifier.scale(scale)
            )
            
            Spacer(modifier = Modifier.height(10.dp))
            
            Text(
                text = "Xavfsiz do'stona muloqot",
                color = PixGramTEXT_DIM,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                fontFamily = FontFamily.SansSerif
            )
            
            Spacer(modifier = Modifier.height(64.dp))
            
            CircularProgressIndicator(
                color = PixGramBF,
                strokeWidth = 3.dp,
                modifier = Modifier.size(34.dp)
            )
        }
    }
}

// A fast flick on a long chat (lots of text + image bubbles) can fling the list past many items
// within a couple of frames — each of those items still needs to compose, measure, and (for
// images) kick off a decode, all within that same fraction of a second. Slowing the fling down a
// bit spreads that same work over more frames instead of trying to cram it into fewer, which is
// what actually reads as "stutter" during a fast scroll. This doesn't touch normal drag-scrolling
// at all — only the post-release momentum/fling.
@Composable
fun rememberDampenedFlingBehavior(dampenFactor: Float = 0.62f): FlingBehavior {
    val baseDecay = rememberSplineBasedDecay<Float>()
    return remember(baseDecay, dampenFactor) {
        object : FlingBehavior {
            override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
                var velocityLeft = initialVelocity * dampenFactor
                var lastValue = 0f
                AnimationState(initialValue = 0f, initialVelocity = velocityLeft).animateDecay(baseDecay) {
                    val delta = value - lastValue
                    val consumed = scrollBy(delta)
                    lastValue = value
                    velocityLeft = this.velocity
                    if (kotlin.math.abs(delta - consumed) > 0.5f) {
                        this.cancelAnimation()
                    }
                }
                return velocityLeft
            }
        }
    }
}

@Composable
fun AnimatedWaveProgressBar(progress: Float, modifier: Modifier = Modifier) {
    val infiniteTransition = rememberInfiniteTransition(label = "wave_phase")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = LinearEasing)
        ),
        label = "wave_phase_anim"
    )
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(300, easing = LinearEasing),
        label = "progress_anim"
    )

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(18.dp)
    ) {
        val barWidth = size.width
        val barHeight = size.height
        val cornerRadius = barHeight / 2f
        val trackPath = Path().apply {
            addRoundRect(
                androidx.compose.ui.geometry.RoundRect(
                    0f, 0f, barWidth, barHeight,
                    cornerRadius, cornerRadius
                )
            )
        }

        // Track background
        drawPath(trackPath, color = Color.White.copy(alpha = 0.08f))

        val fillWidth = barWidth * animatedProgress
        if (fillWidth > 0f) {
            clipPath(trackPath) {
                // Solid filled portion
                drawRect(
                    color = PixGramBF,
                    size = androidx.compose.ui.geometry.Size(fillWidth, barHeight)
                )

                // Liquid-wave overlay: a lighter, semi-transparent sine wave riding along the
                // top edge of the filled section, animated continuously so the bar feels alive
                // (a static bar reads as "stuck", which is exactly what we want to avoid here).
                val wavePath = Path()
                val waveHeight = barHeight * 0.22f
                val waveLength = barHeight * 3.2f
                wavePath.moveTo(0f, barHeight)
                var x = 0f
                while (x <= fillWidth + waveLength) {
                    val y = (barHeight - waveHeight) + waveHeight * kotlin.math.sin((x / waveLength) * 2 * Math.PI.toFloat() + phase).toFloat() * 0.5f
                    wavePath.lineTo(x, y)
                    x += 4f
                }
                wavePath.lineTo(fillWidth + waveLength, barHeight)
                wavePath.close()
                drawPath(wavePath, color = Color.White.copy(alpha = 0.18f))
            }
        }
    }
}

@Stable
class SearchMorphState {
    var sourceBounds by mutableStateOf<androidx.compose.ui.geometry.Rect?>(null)
    var targetBounds by mutableStateOf<androidx.compose.ui.geometry.Rect?>(null)
    var isActive by mutableStateOf(false)
    var progress by mutableFloatStateOf(1f)
    var requestId by mutableIntStateOf(0)
    var completedRequestId by mutableIntStateOf(0)

    fun begin() {
        targetBounds = null
        progress = 0f
        isActive = true
        requestId += 1
    }

    fun reset() {
        isActive = false
        progress = 1f
        targetBounds = null
    }
}

@Composable
private fun SearchMorphOverlay(morph: SearchMorphState) {
    val source = morph.sourceBounds ?: return
    val target = morph.targetBounds ?: return
    if (!morph.isActive || source.width <= 0f || source.height <= 0f) return

    Canvas(modifier = Modifier.fillMaxSize()) {
        val p = morph.progress.coerceIn(0f, 1f)
        val left = source.left + (target.left - source.left) * p
        val top = source.top + (target.top - source.top) * p
        val width = source.width + (target.width - source.width) * p
        val height = source.height + (target.height - source.height) * p
        val topLeft = androidx.compose.ui.geometry.Offset(left, top)
        val capsuleSize = androidx.compose.ui.geometry.Size(width, height)
        val sourceCorner = 10.dp.toPx()
        val targetCorner = height / 2f
        val interpolatedCorner = sourceCorner + (targetCorner - sourceCorner) * p
        val corner = androidx.compose.ui.geometry.CornerRadius(interpolatedCorner, interpolatedCorner)

        drawRoundRect(
            color = Color.Black.copy(alpha = 0.24f),
            topLeft = androidx.compose.ui.geometry.Offset(left, top + 3.dp.toPx()),
            size = capsuleSize,
            cornerRadius = corner
        )
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFF29292D).copy(alpha = 0.98f), Color(0xFF151518).copy(alpha = 0.98f)),
                startY = top,
                endY = top + height
            ),
            topLeft = topLeft,
            size = capsuleSize,
            cornerRadius = corner
        )
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.045f)),
                startY = top,
                endY = top + height
            ),
            topLeft = topLeft,
            size = capsuleSize,
            cornerRadius = corner,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 0.8.dp.toPx())
        )
    }

    Row(
        modifier = Modifier.offset {
            val p = morph.progress.coerceIn(0f, 1f)
            val left = source.left + (target.left - source.left) * p
            val top = source.top + (target.top - source.top) * p
            val height = source.height + (target.height - source.height) * p
            val contentInset = 8.dp.toPx() + (15.dp.toPx() - 8.dp.toPx()) * p
            IntOffset(
                (left + contentInset).roundToInt(),
                (top + (height - 28.dp.toPx()) / 2f).roundToInt()
            )
        }.height(28.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Default.Search,
            contentDescription = null,
            tint = PixGramTEXT_DIM,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = "Qidirish",
            color = PixGramTEXT_DIM,
            fontSize = 17.sp,
            maxLines = 1
        )
    }
}
@Composable
fun AppNavigationContainer(viewModel: MainViewModel) {
    val searchMorph = remember { SearchMorphState() }
    val screenStack by viewModel.screenStack.collectAsState()
    val activeScreen = screenStack.lastOrNull() ?: AppScreen.LANGUAGE

    BackHandler(enabled = screenStack.size > 1) {
        viewModel.popScreen()
    }

    LaunchedEffect(activeScreen, searchMorph.requestId, searchMorph.targetBounds) {
        if (activeScreen != AppScreen.SEARCH) {
            searchMorph.reset()
            return@LaunchedEffect
        }
        val source = searchMorph.sourceBounds
        val target = searchMorph.targetBounds
        if (searchMorph.isActive && target != null) {
            val hasValidSource = source != null && source.width > 0f && source.height > 0f
            if (hasValidSource) {
                androidx.compose.animation.core.animate(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec = tween(560, easing = CubicBezierEasing(0.22f, 0.82f, 0.2f, 1f))
                ) { value, _ ->
                    searchMorph.progress = value
                }
            } else {
                // The Home pill may not have reported its bounds yet after a cold layout or
                // rotation. Never leave search invisible or keep its keyboard wait suspended.
                searchMorph.progress = 1f
            }
            searchMorph.progress = 1f
            searchMorph.isActive = false
            searchMorph.completedRequestId = searchMorph.requestId
        }
    }

    var showSplash by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        delay(1200)
        showSplash = false
    }

    Box(modifier = Modifier.fillMaxSize().background(PixGramBG)) {
        // Base navigation layer
        IOSStackScreen(
            visible = screenStack.contains(AppScreen.LANGUAGE),
            covered = activeScreen != AppScreen.LANGUAGE,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Screen1Language(viewModel)
        }

        IOSStackScreen(
            visible = screenStack.contains(AppScreen.PHONE),
            covered = activeScreen != AppScreen.PHONE && activeScreen != AppScreen.SEARCH
        ) {
            Screen2Phone(viewModel)
        }

        IOSStackScreen(
            visible = screenStack.contains(AppScreen.OTP),
            covered = activeScreen != AppScreen.OTP && activeScreen != AppScreen.SEARCH
        ) {
            Screen3OTP(viewModel)
        }

        IOSStackScreen(
            visible = screenStack.contains(AppScreen.PROFILE),
            covered = activeScreen != AppScreen.PROFILE && activeScreen != AppScreen.SEARCH
        ) {
            Screen4Profile(viewModel)
        }

        IOSStackScreen(
            visible = screenStack.contains(AppScreen.HOME),
            // Keep the search capsule's source position stable while its shared-element overlay
            // moves to the top bar; other pushed screens still get the normal parallax cover.
            covered = activeScreen != AppScreen.HOME && activeScreen != AppScreen.SEARCH
        ) {
            Screen5Home(viewModel, searchMorph)
        }

        // Overlays (Top stack elements)
        IOSStackScreen(
            visible = screenStack.contains(AppScreen.SEARCH),
            covered = false,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(130))
        ) {
            Screen6Search(viewModel, searchMorph)
        }


        IOSStackScreen(
            visible = screenStack.contains(AppScreen.CHAT),
            covered = activeScreen != AppScreen.CHAT && activeScreen != AppScreen.SEARCH
        ) {
            Screen7Chat(viewModel)
        }

        IOSStackScreen(
            visible = screenStack.contains(AppScreen.SETTINGS),
            covered = activeScreen != AppScreen.SETTINGS && activeScreen != AppScreen.SEARCH
        ) {
            ScreenProfileSettings(viewModel)
        }

        IOSStackScreen(
            visible = screenStack.contains(AppScreen.DEVICES),
            covered = activeScreen != AppScreen.DEVICES && activeScreen != AppScreen.SEARCH
        ) {
            ScreenLinkedDevices(viewModel)
        }

        IOSStackScreen(
            visible = screenStack.contains(AppScreen.SAFETY),
            covered = activeScreen != AppScreen.SAFETY && activeScreen != AppScreen.SEARCH
        ) {
            ScreenSecurityPrivacy(viewModel)
        }

        IOSStackScreen(
            visible = screenStack.contains(AppScreen.TWO_FACTOR_PROMPT),
            covered = activeScreen != AppScreen.TWO_FACTOR_PROMPT && activeScreen != AppScreen.SEARCH
        ) {
            ScreenTwoFactorPrompt(viewModel)
        }

        IOSStackScreen(
            visible = screenStack.contains(AppScreen.COMPLAINT),
            covered = activeScreen != AppScreen.COMPLAINT && activeScreen != AppScreen.SEARCH
        ) {
            ScreenComplaint(viewModel)
        }

        IOSStackScreen(
            visible = screenStack.contains(AppScreen.ADMIN_PANEL),
            covered = activeScreen != AppScreen.ADMIN_PANEL && activeScreen != AppScreen.SEARCH
        ) {
            ScreenAdminPanel(viewModel)
        }

        IOSStackScreen(
            visible = screenStack.contains(AppScreen.ADMIN_USER_LIST),
            covered = activeScreen != AppScreen.ADMIN_USER_LIST && activeScreen != AppScreen.SEARCH
        ) {
            ScreenAdminUserList(viewModel)
        }

        IOSStackScreen(
            visible = screenStack.contains(AppScreen.ADMIN_COMPLAINTS_DETAIL),
            covered = activeScreen != AppScreen.ADMIN_COMPLAINTS_DETAIL && activeScreen != AppScreen.SEARCH
        ) {
            ScreenAdminComplaintsDetail(viewModel)
        }

        // DEVICE PASSCODE PIN OVERLAY SHIELD
        val isLockedByPasscode by viewModel.isLockedByPasscode.collectAsState()
        AnimatedVisibility(
            visible = isLockedByPasscode,
            enter = fadeIn(animationSpec = tween(200)),
            exit = fadeOut(animationSpec = tween(200))
        ) {
            ScreenPasscodeLock(viewModel)
        }

        // ACCOUNT SWITCHING OVERLAY LOADER
        val isAccountSwitching by viewModel.isAccountSwitching.collectAsState()
        AnimatedVisibility(
            visible = isAccountSwitching,
            enter = fadeIn(animationSpec = tween(250)),
            exit = fadeOut(animationSpec = tween(250))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(PixGramBG.copy(alpha = 0.95f)),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(color = PixGramBADGE, strokeWidth = 3.dp)
                    Text(
                        text = "Hisob almashtirilmoqda...",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Iltimos, kuting...",
                        color = PixGramTEXT_DIM,
                        fontSize = 13.sp
                    )
                }
            }
        }

        // CHAT BACKUP RESTORE DIALOGS
        val showRestoreDialog by viewModel.showRestoreDialog.collectAsState()
        val showRestoreRequestedDialog by viewModel.showRestoreRequestedDialog.collectAsState()
        val syncRequestingDeviceId by viewModel.syncRequestingDeviceId.collectAsState()

        if (showRestoreDialog) {
            androidx.compose.ui.window.Dialog(
                onDismissRequest = { viewModel.dismissRestoreDialog() }
            ) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = PixGramSIDEBAR_BG),
                    border = BorderStroke(1.dp, PixGramBORDER_SIDEBAR)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .background(PixGramBTN.copy(alpha = 0.2f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.CloudDownload,
                                contentDescription = "Restore",
                                tint = PixGramBF,
                                modifier = Modifier.size(32.dp)
                            )
                        }

                        Text(
                            text = "Yozishmalarni tiklash",
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )

                        Text(
                            text = "Boshqa qurilmada faol seans aniqlandi. Ushbu yangi qurilmaga barcha xavfsiz yozishmalar va kontaktlarni tiklashni xohlaysizmi?",
                            color = PixGramTEXT_DIM,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                            lineHeight = 20.sp
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Button(
                                onClick = { viewModel.dismissRestoreDialog() },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                                border = BorderStroke(1.dp, PixGramBORDER_SIDEBAR),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(text = "Yo'q", color = Color.White)
                            }

                            Button(
                                onClick = { viewModel.requestChatRestore() },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = PixGramBF),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(text = "Ha, tiklash", color = Color.White, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }

        if (showRestoreRequestedDialog) {
            androidx.compose.ui.window.Dialog(
                onDismissRequest = { viewModel.dismissRestoreRequestedDialog() }
            ) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = PixGramSIDEBAR_BG),
                    border = BorderStroke(1.dp, PixGramBORDER_SIDEBAR)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .background(PixGramBADGE.copy(alpha = 0.2f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Devices,
                                contentDescription = "Sync Request",
                                tint = PixGramBADGE,
                                modifier = Modifier.size(32.dp)
                            )
                        }

                        Text(
                            text = "Sinxronizatsiya so'rovi",
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )

                        Text(
                            text = "Boshqa qurilma sizning hisobingizdan yozishmalarni ko'chirishni so'ramoqda.\nRuxsat berish orqali barcha chatlaringiz ushbu qurilmaga xavfsiz uzatiladi.",
                            color = PixGramTEXT_DIM,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                            lineHeight = 20.sp
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = { viewModel.approveChatRestoreRequest(false) },
                                modifier = Modifier.weight(1f).height(46.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                                border = BorderStroke(1.dp, PixGramBORDER_SIDEBAR),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp)
                            ) {
                                Text(
                                    text = "Rad etish",
                                    color = PixGramERROR_TEXT,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Button(
                                onClick = { viewModel.approveChatRestoreRequest(true) },
                                modifier = Modifier.weight(1f).height(46.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = PixGramBF),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp)
                            ) {
                                Text(
                                    text = "Ruxsat berish",
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // SHARE CHATS TO DEVICE — confirmation, then animated progress
        val pendingShareDeviceName by viewModel.pendingShareDeviceName.collectAsState()
        val isSharingChats by viewModel.isSharingChats.collectAsState()
        val shareProgress by viewModel.shareProgress.collectAsState()
        val shareTargetDeviceName by viewModel.shareTargetDeviceName.collectAsState()

        if (pendingShareDeviceName != null) {
            androidx.compose.ui.window.Dialog(
                onDismissRequest = { viewModel.cancelShareChatsRequest() }
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = PixGramSIDEBAR_BG),
                    border = BorderStroke(1.dp, PixGramBORDER_SIDEBAR)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Icon(
                            Icons.Default.Share,
                            contentDescription = null,
                            tint = PixGramBF,
                            modifier = Modifier.size(40.dp)
                        )
                        Text(
                            text = "Chatlarni ulashish",
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Barcha yozishmalaringiz \"$pendingShareDeviceName\" qurilmasiga nusxalanadi. Bu qurilma sizning barcha chatlaringizga kirish imkoniga ega bo'ladi. Davom etasizmi?",
                            color = PixGramTEXT_DIM,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                            lineHeight = 20.sp
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = { viewModel.cancelShareChatsRequest() },
                                modifier = Modifier.weight(1f).height(46.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                                border = BorderStroke(1.dp, PixGramBORDER_SIDEBAR),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp)
                            ) {
                                Text(
                                    text = "Rad etish",
                                    color = PixGramERROR_TEXT,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Button(
                                onClick = { viewModel.confirmShareChatsToDevice() },
                                modifier = Modifier.weight(1f).height(46.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = PixGramBF),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp)
                            ) {
                                Text(
                                    text = "Roziman",
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        if (isSharingChats) {
            androidx.compose.ui.window.Dialog(
                onDismissRequest = { /* not dismissible mid-transfer */ },
                properties = androidx.compose.ui.window.DialogProperties(
                    dismissOnBackPress = false,
                    dismissOnClickOutside = false
                )
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = PixGramSIDEBAR_BG),
                    border = BorderStroke(1.dp, PixGramBORDER_SIDEBAR)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp).fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            text = "Chatlar \"$shareTargetDeviceName\" qurilmasiga yuklanmoqda...",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AnimatedWaveProgressBar(
                                progress = shareProgress,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${(shareProgress * 100).toInt()}%",
                                color = PixGramTEXT_DIM,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.width(40.dp)
                            )
                        }

                        Text(
                            text = "Iltimos, ilovani yopmang",
                            color = PixGramTEXT_DIM,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }

        // FULL SCREEN MAIN SPLASH OVERLAY with smooth fade exit
        AnimatedVisibility(
            visible = showSplash,
            enter = fadeIn(),
            exit = fadeOut(animationSpec = tween(600))
        ) {
            PixGramSplashScreen()
        }
    }
}

@Composable
fun rememberUriImage(uri: android.net.Uri?): androidx.compose.ui.graphics.ImageBitmap? {
    if (uri == null) return null
    val context = LocalContext.current
    var bitmapState by remember(uri) {
        mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null)
    }

    LaunchedEffect(uri, context) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            // The composer can show up to 20 selected photos. Reuse the shared decode limit so
            // thumbnail work cannot flood weak CPUs while the user is opening or scrolling a chat.
            imageDecodeSemaphore.withPermit {
                try {
                    val resolver = context.contentResolver
                    val bounds = BitmapFactory.Options().apply {
                        inJustDecodeBounds = true
                    }

                    // Read only image headers first. readBytes() here used to retain the entire
                    // original camera file in memory for every selected thumbnail at once.
                    resolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream, null, bounds)
                    }
                    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withPermit

                    val targetSize = 240
                    var sampleSize = 1
                    while (
                        maxOf(
                            bounds.outWidth / (sampleSize * 2),
                            bounds.outHeight / (sampleSize * 2)
                        ) >= targetSize
                    ) {
                        sampleSize *= 2
                    }

                    val decodeOptions = BitmapFactory.Options().apply {
                        inSampleSize = sampleSize
                        inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
                    }
                    val bitmap = resolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream, null, decodeOptions)
                    }
                    bitmapState = bitmap?.asImageBitmap()
                } catch (e: Exception) {
                    // A deleted or revoked content URI should not crash the chat composer.
                    bitmapState = null
                }
            }
        }
    }
    return bitmapState
}

// Detects low-RAM devices (ActivityManager.isLowRamDevice() — set by the OEM/OS based on total
// device memory, roughly <=2GB on most devices) so we can skip expensive purely-decorative effects
// (rotated/tilted "petal" photo stacks, each of which needs its own GPU compositing layer) on
// hardware where that compositing cost is what's actually causing the scroll/animation stutter.
@Composable
fun rememberIsLowRamDevice(): Boolean {
    val context = LocalContext.current
    return remember {
        val am = context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        am.isLowRamDevice
    }
}

// Limits how many image decodes run at the same time. Without this, opening Home (or a chat) right
// after a cold process start — when the in-memory decodedImageCache below is empty and every avatar
// and photo bubble needs decoding at once — fires off one Dispatchers.Default coroutine per visible
// image simultaneously. On weak/old CPUs (2 cores or fewer) that many decode coroutines running at
// once genuinely steal cycles from the main/render thread, which is what shows up as the splash-exit
// and slide-in animations stuttering hard right after a fresh launch. Capping concurrency spreads the
// same total decode work over more frames instead of trying to cram it into the first few.
val imageDecodeSemaphore = kotlinx.coroutines.sync.Semaphore(2)

// Memory-aware cache: sized by actual decoded-bitmap bytes (not just entry count), capped at ~1/8th
// of the app's available heap. This matters a lot for chats with many photos — previously the cache
// only capped at 400 *entries* regardless of size, so heavy image chats could balloon memory usage
// and trigger GC pauses that show up as scroll stutter.
val decodedImageCache = object : android.util.LruCache<String, androidx.compose.ui.graphics.ImageBitmap>(
    (Runtime.getRuntime().maxMemory() / 8).toInt()
) {
    override fun sizeOf(key: String, value: androidx.compose.ui.graphics.ImageBitmap): Int {
        return value.width * value.height * 2 // RGB_565 = 2 bytes per pixel
    }
}

// Helper to decode Base64 image with memory-efficient downsampling
@Composable
fun rememberDecodedImage(base64Str: String?): androidx.compose.ui.graphics.ImageBitmap? {
    if (base64Str.isNullOrEmpty()) return null
    val cached = synchronized(decodedImageCache) { decodedImageCache.get(base64Str) }
    if (cached != null) return cached
    
    var bitmapState by remember(base64Str) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    
    LaunchedEffect(base64Str) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            imageDecodeSemaphore.withPermit {
            try {
                val imagePayload = base64Str.substringAfter("base64,", base64Str)
                val decoded = Base64.decode(imagePayload, Base64.DEFAULT)
                
                // Decode bounds first to get original size
                val options = BitmapFactory.Options().apply {
                    inJustDecodeBounds = true
                }
                BitmapFactory.decodeByteArray(decoded, 0, decoded.size, options)
                
                // Downsample to max width/height of 360px (perfect for bubbles)
                val reqSize = 360
                var inSampleSize = 1
                val height = options.outHeight
                val width = options.outWidth
                if (height > reqSize || width > reqSize) {
                    val halfHeight = height / 2
                    val halfWidth = width / 2
                    while (halfHeight / inSampleSize >= reqSize && halfWidth / inSampleSize >= reqSize) {
                        inSampleSize *= 2
                    }
                }
                options.inSampleSize = inSampleSize
                options.inJustDecodeBounds = false
                // Photos have no alpha channel to preserve; RGB_565 halves the memory each decoded
                // bitmap holds onto (2 bytes/pixel vs 4), which matters most on weaker/low-RAM
                // devices where bitmap memory pressure is the main driver of GC-pause stutter.
                options.inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
                
                val bmp = BitmapFactory.decodeByteArray(decoded, 0, decoded.size, options)
                // 1x1 transparent PNG is the server's no-photo sentinel, not an actual avatar.
                val imgBmp = bmp?.takeIf { it.width > 1 && it.height > 1 }?.asImageBitmap()
                if (imgBmp != null) {
                    synchronized(decodedImageCache) {
                        decodedImageCache.put(base64Str, imgBmp)
                    }
                    bitmapState = imgBmp
                }
            } catch (e: Exception) {
                // ignore
            }
            }
        }
    }
    return bitmapState
}

@Composable
private fun PixGramAvatarFallback(displayName: String?, modifier: Modifier = Modifier) {
    val normalizedName = displayName?.trim().orEmpty()
    val initial = remember(normalizedName) {
        normalizedName.firstOrNull()?.uppercaseChar()?.toString() ?: "•"
    }

    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(Color(0xFFB1B1B1)),
        contentAlignment = Alignment.Center
    ) {
        BoxWithConstraints {
            Text(
                text = initial,
                color = Color.White,
                fontSize = (maxWidth.value * 0.44f).coerceIn(15f, 44f).sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
fun PixGramAvatar(
    avatarBase64: String?,
    modifier: Modifier = Modifier,
    onlineBorder: Color? = null,
    placeholderSizeFraction: Float = 0.5f,
    displayName: String? = null
) {
    val decoded = rememberDecodedImage(avatarBase64)
    
    Box(
        modifier = modifier,
        contentAlignment = Alignment.BottomEnd
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(PixGramCARD),
            contentAlignment = Alignment.Center
        ) {
            if (decoded != null) {
                Image(
                    bitmap = decoded,
                    contentDescription = "User Avatar",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                PixGramAvatarFallback(displayName, Modifier.fillMaxSize())
            }
        }
        
        if (onlineBorder != null) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(PixGramBG) // cut-out matches the canvas
                    .padding(1.5.dp)
                    .clip(CircleShape)
                    .background(onlineBorder)
            )
        }
    }
}

// ────────────────────────────────────────────────────────
// SCREEN 1 — LANGUAGE SELECTION
// ────────────────────────────────────────────────────────
@Composable
fun Screen1Language(viewModel: MainViewModel) {
    val selectedLang by viewModel.selectedLanguage.collectAsState()
    val scope = rememberCoroutineScope()

    var headlineVisible by remember { mutableStateOf(false) }
    var listOffsetState by remember { mutableStateOf(300.dp) }
    var listOpacity by remember { mutableStateOf(0f) }

    var showServerDialog by remember { mutableStateOf(false) }
    var inputUrl by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        headlineVisible = true
        delay(150)
        listOffsetState = 0.dp
        listOpacity = 1f
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PixGramBG)
    ) {
        // Settings gear button on top-right to edit Server URL (Hidden as Ngrok URL is fixed)
        /*
        IconButton(
            onClick = {
                inputUrl = viewModel.getCurrentServerUrl()
                showServerDialog = true
            },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(16.dp)
                .testTag("server_settings_button_lang")
        ) {
            Icon(
                imageVector = Icons.Default.Settings,
                contentDescription = "Server Sozlamalari",
                tint = Color.White.copy(alpha = 0.5f)
            )
        }
        */

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            AnimatedVisibility(
                visible = headlineVisible,
                enter = fadeIn(animationSpec = tween(500)),
                exit = fadeOut()
            ) {
                Text(
                    text = Lang.t("select_language", selectedLang),
                    color = Color.White,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.SansSerif,
                    modifier = Modifier.testTag("language_title")
                )
            }

            Spacer(modifier = Modifier.height(32.dp))

            // Language table container
            val animatedOffset by animateDpAsState(
                targetValue = listOffsetState,
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
                label = "listOffset"
            )
            val animatedOpacity by animateFloatAsState(
                targetValue = listOpacity,
                animationSpec = tween(400, easing = LinearEasing),
                label = "listOpacity"
            )

            Box(
                modifier = Modifier
                    .offset(y = animatedOffset)
                    .width(310.dp)
                    .iosGlassSurface(shape = RoundedCornerShape(18.dp), elevation = 2.dp)
            ) {
                Column {
                    val langs = listOf(
                        Triple("UZ", "UZBEK", "UZ"),
                        Triple("ENG", "ENGLISH", "EN"),
                        Triple("RUS", "РУССКИЙ", "RU")
                    )

                    langs.forEachIndexed { index, lang ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(58.dp)
                                .clickable {
                                    viewModel.selectLanguage(lang.third)
                                    viewModel.pushScreen(AppScreen.PHONE)
                                }
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = lang.first,
                                color = PixGramTEXT_DIM,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.width(60.dp),
                                textAlign = TextAlign.Center
                            )

                            Divider(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .width(1.dp)
                                    .padding(vertical = 12.dp),
                                color = PixGramBN
                            )

                            Spacer(modifier = Modifier.width(10.dp))

                            Text(
                                text = lang.second,
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(start = 16.dp)
                            )
                        }

                        if (index < langs.lastIndex) {
                            Divider(color = PixGramBN, thickness = 1.dp)
                        }
                    }
                }
            }
        }

        if (showServerDialog) {
            AlertDialog(
                onDismissRequest = { showServerDialog = false },
                title = {
                    Text(
                        text = "Server manzili",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                text = {
                    Column {
                        Text(
                            text = "Hozirgi server:\n${viewModel.getCurrentServerUrl()}",
                            color = PixGramTEXT_DIM,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(bottom = 12.dp)
                        )
                        OutlinedTextField(
                            value = inputUrl,
                            onValueChange = { inputUrl = it },
                            label = { Text("Server URL", color = PixGramTEXT_DIM) },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = PixGramBF,
                                unfocusedBorderColor = PixGramBN,
                                focusedLabelColor = PixGramBF,
                                unfocusedLabelColor = PixGramTEXT_DIM
                            ),
                            modifier = Modifier.fillMaxWidth().testTag("server_url_input_lang")
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            viewModel.changeServerUrl(inputUrl)
                            showServerDialog = false
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = PixGramBTN),
                        modifier = Modifier.testTag("server_url_save_lang")
                    ) {
                        Text("Saqlash", color = Color.White)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showServerDialog = false }) {
                        Text("Bekor qilish", color = PixGramTEXT_DIM)
                    }
                },
                containerColor = PixGramCARD,
                shape = RoundedCornerShape(16.dp)
            )
        }
    }
}

// ────────────────────────────────────────────────────────
// SCREEN 2 — PHONE NUMBER ENTRY
// ────────────────────────────────────────────────────────
@Composable
fun Screen2Phone(viewModel: MainViewModel) {
    val selectedLang by viewModel.selectedLanguage.collectAsState()
    val phoneCode by viewModel.phoneCode.collectAsState()
    val phoneNumber by viewModel.phoneNumber.collectAsState()
    val networkError by viewModel.networkErrorText.collectAsState()
    val isLoading by viewModel.isNetworkLoading.collectAsState()
    val screenStack by viewModel.screenStack.collectAsState()
    val isAddAccountMode = screenStack.size > 1

    val focusRequester1 = remember { FocusRequester() }
    val focusRequester2 = remember { FocusRequester() }

    var showServerDialog by remember { mutableStateOf(false) }
    var inputUrl by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        focusRequester1.requestFocus()
    }

    val evaluatedCountry = remember(phoneCode) {
        countries.find { it.code == phoneCode }
    }

    val expectedLength = evaluatedCountry?.length ?: 9
    val hasValidPhone = phoneNumber.length == expectedLength

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PixGramBG)
    ) {
        // Settings gear button on top-right to edit Server URL (Hidden as Ngrok URL is fixed)
        /*
        IconButton(
            onClick = {
                inputUrl = viewModel.getCurrentServerUrl()
                showServerDialog = true
            },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(16.dp)
                .testTag("server_settings_button")
        ) {
            Icon(
                imageVector = Icons.Default.Settings,
                contentDescription = "Server Sozlamalari",
                tint = Color.White.copy(alpha = 0.5f)
            )
        }
        */

        Column(
            modifier = Modifier
                .fillMaxSize()
                .swipeToBack { if (isAddAccountMode) viewModel.popScreen() }
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            if (isAddAccountMode) {
                Row(
                    modifier = Modifier
                        .width(310.dp)
                        .padding(bottom = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { viewModel.popScreen() },
                        modifier = Modifier.testTag("add_account_back")
                    ) {
                        Icon(
                            Icons.Default.ChevronLeft,
                            contentDescription = "Ortga",
                            tint = PixGramBF,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Hisob qo'shish",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Column(
                modifier = Modifier.width(310.dp),
                horizontalAlignment = Alignment.Start
            ) {
                Text(
                    text = Lang.t("register_title", selectedLang),
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.SansSerif,
                    lineHeight = 28.sp
                )

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = evaluatedCountry?.let { "${it.flag}  ${it.name}" } ?: "🇺🇿  O'zbekiston",
                    color = Color(0xFF4A8FBE),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )

                Spacer(modifier = Modifier.height(20.dp))

                // Phone number composite box
                var isFocused by remember { mutableStateOf(false) }
                val borderGlow = if (isFocused) PixGramBF else PixGramBN

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .iosGlassSurface(shape = RoundedCornerShape(18.dp), elevation = 2.dp)
                        .then(if (isFocused) Modifier.border(1.dp, PixGramBF.copy(alpha = 0.8f), RoundedCornerShape(18.dp)) else Modifier)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "+",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold
                    )

                    BasicTextField(
                        value = phoneCode,
                        onValueChange = { newVal ->
                            val digits = newVal.filter { it.isDigit() }.take(3)
                            viewModel.setPhoneCode(digits)
                            // Trigger dynamic lookup
                            val matched = countries.any { it.code == digits }
                            if (matched) {
                                focusRequester2.requestFocus()
                            }
                        },
                        modifier = Modifier
                            .focusRequester(focusRequester1)
                            .width(52.dp)
                            .padding(horizontal = 4.dp),
                        textStyle = LocalTextStyle.current.copy(
                            color = Color.White,
                            fontSize = 18.sp,
                            textAlign = TextAlign.Center
                        ),
                        cursorBrush = SolidColor(PixGramBF),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )

                    Divider(
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(1.dp)
                            .padding(vertical = 12.dp),
                        color = PixGramBN
                    )

                    Spacer(modifier = Modifier.width(10.dp))

                    TextField(
                        value = phoneNumber,
                        onValueChange = { newVal ->
                            val filtered = newVal.filter { it.isDigit() }.take(expectedLength)
                            viewModel.setPhoneNumber(filtered)
                        },
                        placeholder = {
                            Text(
                                text = "XX XXX XX XX",
                                color = PixGramTEXT_HINT,
                                fontSize = 18.sp
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(focusRequester2)
                            .onPreviewKeyEvent { keyEvent ->
                                val isDelete = keyEvent.type == KeyEventType.KeyDown && keyEvent.key == Key.Backspace
                                if (isDelete && phoneNumber.isEmpty()) {
                                    focusRequester1.requestFocus()
                                    true
                                } else {
                                    false
                                }
                            },
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            disabledContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            cursorColor = Color.White
                        ),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Floating Arrow Navigation Action
                if (hasValidPhone || isLoading) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        IconButton(
                            onClick = { viewModel.requestCode() },
                            modifier = Modifier
                                .size(50.dp)
                                .iosGlassSurface(shape = RoundedCornerShape(17.dp), elevation = 2.dp)
                                .background(Color(0xFF168BFA).copy(alpha = 0.18f), RoundedCornerShape(17.dp))
                                .testTag("submit_phone_button"),
                            enabled = !isLoading
                        ) {
                            if (isLoading) {
                                CircularProgressIndicator(color = Color.White, modifier = Modifier.size(24.dp))
                            } else {
                                Icon(Icons.Default.ArrowForward, contentDescription = "Next", tint = Color.White)
                            }
                        }
                    }
                }

                if (networkError.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = networkError,
                        color = PixGramERROR_TEXT,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.testTag("error_text")
                    )
                }
            }
        }

        if (showServerDialog) {
            AlertDialog(
                onDismissRequest = { showServerDialog = false },
                title = {
                    Text(
                        text = "Server manzili",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                text = {
                    Column {
                        Text(
                            text = "Hozirgi server:\n${viewModel.getCurrentServerUrl()}",
                            color = PixGramTEXT_DIM,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(bottom = 12.dp)
                        )
                        OutlinedTextField(
                            value = inputUrl,
                            onValueChange = { inputUrl = it },
                            label = { Text("Server URL", color = PixGramTEXT_DIM) },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = PixGramBF,
                                unfocusedBorderColor = PixGramBN,
                                focusedLabelColor = PixGramBF,
                                unfocusedLabelColor = PixGramTEXT_DIM
                            ),
                            modifier = Modifier.fillMaxWidth().testTag("server_url_input")
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            viewModel.changeServerUrl(inputUrl)
                            showServerDialog = false
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = PixGramBTN),
                        modifier = Modifier.testTag("server_url_save")
                    ) {
                        Text("Saqlash", color = Color.White)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showServerDialog = false }) {
                        Text("Bekor qilish", color = PixGramTEXT_DIM)
                    }
                },
                containerColor = PixGramCARD,
                shape = RoundedCornerShape(16.dp)
            )
        }
    }
}

// ────────────────────────────────────────────────────────
// SCREEN 3 — OTP CODES CAPTURE
// ────────────────────────────────────────────────────────
@Composable
fun Screen3OTP(viewModel: MainViewModel) {
    val selectedLang by viewModel.selectedLanguage.collectAsState()
    val otpDigits by viewModel.otpDigits.collectAsState()
    val errorTrigger by viewModel.otpErrorTrigger.collectAsState()
    val context = LocalContext.current

    val focusRequesters = remember { List(5) { FocusRequester() } }
    val shakeOffset = remember { Animatable(0f) }

    LaunchedEffect(errorTrigger) {
        if (errorTrigger > 0) {
            // Shake visual effect
            val step = 60
            repeat(3) {
                shakeOffset.animateTo(15f, animationSpec = tween(step, easing = LinearEasing))
                shakeOffset.animateTo(-15f, animationSpec = tween(step, easing = LinearEasing))
            }
            shakeOffset.animateTo(0f, animationSpec = tween(step, easing = LinearEasing))
            focusRequesters[0].requestFocus()
        }
    }

    LaunchedEffect(Unit) {
        focusRequesters[0].requestFocus()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PixGramBG)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Column(
            modifier = Modifier
                .width(310.dp)
                .offset { IntOffset(shakeOffset.value.roundToInt(), 0) },
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = Lang.t("enter_code", selectedLang),
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.SansSerif,
                lineHeight = 28.sp
            )

            Spacer(modifier = Modifier.height(32.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                otpDigits.forEachIndexed { index, digit ->
                    val isActive = digit.isNotEmpty()
                    val borderHex = if (errorTrigger > 0 && digit.isEmpty()) PixGramBE else if (isActive) Color(0xFF2A6AAA) else Color(0xFF1A3A6A)

                    Box(
                        modifier = Modifier
                            .size(52.dp, 56.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .background(Color.White.copy(alpha = if (isActive) 0.105f else 0.055f))
                            .border(0.8.dp, if (errorTrigger > 0 && digit.isEmpty()) PixGramBE else borderHex.copy(alpha = 0.68f), RoundedCornerShape(15.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        BasicTextField(
                            value = digit,
                            onValueChange = { newVal ->
                                val cleanVal = newVal.filter { it.isLetterOrDigit() }
                                if (cleanVal.length >= 5) {
                                    for (i in 0 until 5) {
                                        if (i < cleanVal.length) {
                                            viewModel.updateOtpDigit(i, cleanVal[i].toString().uppercase())
                                        }
                                    }
                                    focusRequesters[4].requestFocus()
                                    viewModel.verifyCode()
                                } else if (cleanVal.length > 1) {
                                    val newChar = newVal.replace(digit, "").filter { it.isLetterOrDigit() }
                                    val digitToUse = if (newChar.isNotEmpty()) newChar.take(1) else cleanVal.takeLast(1)
                                    viewModel.updateOtpDigit(index, digitToUse.uppercase())
                                    if (digitToUse.isNotEmpty()) {
                                        if (index < 4) {
                                            focusRequesters[index + 1].requestFocus()
                                        } else {
                                            viewModel.verifyCode()
                                        }
                                    }
                                } else {
                                    viewModel.updateOtpDigit(index, cleanVal.uppercase())
                                    if (cleanVal.isNotEmpty()) {
                                        if (index < 4) {
                                            focusRequesters[index + 1].requestFocus()
                                        } else {
                                            viewModel.verifyCode()
                                        }
                                    } else {
                                        if (index > 0) {
                                            focusRequesters[index - 1].requestFocus()
                                        }
                                    }
                                }
                            },
                            modifier = Modifier
                                .focusRequester(focusRequesters[index])
                                .fillMaxSize()
                                .padding(top = 14.dp)
                                .onPreviewKeyEvent { keyEvent ->
                                    if (keyEvent.type == KeyEventType.KeyDown && keyEvent.key == Key.Backspace) {
                                        if (digit.isEmpty() && index > 0) {
                                            viewModel.updateOtpDigit(index - 1, "")
                                            focusRequesters[index - 1].requestFocus()
                                            true
                                        } else {
                                            false
                                        }
                                    } else {
                                        false
                                    }
                                },
                            textStyle = LocalTextStyle.current.copy(
                                color = Color.White,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center
                            ),
                            cursorBrush = SolidColor(PixGramBF),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Instructions to Telegram bot Link
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "[KODNI TELEGRAM ",
                    color = PixGramTEXT_DIM,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "@PixGramBot",
                    color = PixGramLINK_COLOR,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/PixGramBot"))
                        context.startActivity(intent)
                    }
                )
                Text(
                    text = " DAN OLASIZ]",
                    color = PixGramTEXT_DIM,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Resend code timer block
            var timerCount by remember { mutableStateOf(30) }
            LaunchedEffect(timerCount) {
                if (timerCount > 0) {
                    delay(1000L)
                    timerCount--
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center
            ) {
                if (timerCount > 0) {
                    Text(
                        text = "Qayta yuborish (${timerCount}s)",
                        color = PixGramTEXT_DIM,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                } else {
                    Text(
                        text = "Kodni qayta yuborish",
                        color = PixGramLINK_COLOR,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clickable {
                                viewModel.requestCode()
                                timerCount = 30
                            }
                            .testTag("resend_otp_button")
                    )
                }
            }
        }
    }
}

// ────────────────────────────────────────────────────────
// SCREEN 4 — CREATE PROFILE PROMPT
// ────────────────────────────────────────────────────────
@Composable
fun Screen4Profile(viewModel: MainViewModel) {
    val selectedLang by viewModel.selectedLanguage.collectAsState()
    val name by viewModel.profileName.collectAsState()
    val username by viewModel.profileUsername.collectAsState()
    val avatarPath by viewModel.profileAvatarPath.collectAsState()
    val avatarB64 by viewModel.profileAvatarBase64.collectAsState()
    val errorText by viewModel.networkErrorText.collectAsState()
    val isLoading by viewModel.isNetworkLoading.collectAsState()

    val context = LocalContext.current

    val isNameValid = name.trim().length in 1..20
    val isUsernameValid = remember(username) {
        username.length in 5..15 &&
                username.firstOrNull()?.isLetter() == true &&
                !username.contains("__") &&
                username.all { it.isLetterOrDigit() || it == '_' }
    }

    val visualPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) {
                viewModel.compressAndSetAvatar(context, uri)
            }
        }
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PixGramBG)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Column(
            modifier = Modifier.width(310.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Profile circular Avatar
            Box(
                modifier = Modifier
                    .size(90.dp)
                    .clip(CircleShape)
                    .border(1.dp, PixGramBN, CircleShape)
                    .clickable {
                        visualPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                val decoded = rememberDecodedImage(avatarB64)
                if (decoded != null) {
                    Image(
                        bitmap = decoded,
                        contentDescription = "Avatar",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    PixGramAvatarFallback(name, Modifier.fillMaxSize())
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.White.copy(alpha = 0.035f))
                        .border(0.8.dp, Color.White.copy(alpha = 0.22f), CircleShape),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Box(
                        modifier = Modifier
                            .padding(bottom = 5.dp)
                            .iosClearGlassSurface(shape = RoundedCornerShape(10.dp), elevation = 0.dp)
                            .padding(horizontal = 9.dp, vertical = 3.dp)
                    ) {
                        Text("Rasm", color = Color.White.copy(alpha = 0.92f), fontSize = 10.sp)
                    }
                }
            }

            Spacer(modifier = Modifier.height(28.dp))

            // Floating Custom labels Input Maydonlari (Name)
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = Lang.t("profile_name", selectedLang),
                    color = PixGramTEXT_LABEL,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 14.dp)
                )
                Spacer(modifier = Modifier.height(2.dp))
                TextField(
                    value = name,
                    onValueChange = { viewModel.setProfileName(it) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White.copy(alpha = 0.065f))
                        .border(0.8.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
                        .testTag("name_field"),
                    shape = RoundedCornerShape(12.dp),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        disabledContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    singleLine = true
                )
                if (!isNameValid && name.isNotEmpty()) {
                    Text(
                        text = "Ism uzunligi 1-20 belgi bo'lishi lozim",
                        color = PixGramERROR_TEXT,
                        fontSize = 10.sp,
                        modifier = Modifier.padding(start = 14.dp, top = 2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Username input
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = Lang.t("profile_username", selectedLang),
                    color = PixGramTEXT_LABEL,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 14.dp)
                )
                Spacer(modifier = Modifier.height(2.dp))
                TextField(
                    value = username,
                    onValueChange = { viewModel.setProfileUsername(it) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White.copy(alpha = 0.065f))
                        .border(0.8.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
                        .testTag("username_field"),
                    shape = RoundedCornerShape(12.dp),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        disabledContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    singleLine = true
                )
                if (!isUsernameValid && username.isNotEmpty()) {
                    Text(
                        text = "Username: 5-15 belgi, harf, raqam va underscore",
                        color = PixGramERROR_TEXT,
                        fontSize = 10.sp,
                        modifier = Modifier.padding(start = 14.dp, top = 2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            if (!isNameValid || !isUsernameValid) {
                Text(
                    text = "[MA'LUMOTINGIZNI KIRITING!]",
                    color = Color(0xFF2A5A80),
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    IconButton(
                        onClick = { viewModel.createProfile() },
                        modifier = Modifier
                            .size(50.dp)
                            .iosGlassSurface(shape = RoundedCornerShape(17.dp), elevation = 2.dp)
                            .background(Color(0xFF168BFA).copy(alpha = 0.18f), RoundedCornerShape(17.dp))
                            .testTag("submit_profile_button"),
                        enabled = !isLoading
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(color = Color.White, modifier = Modifier.size(24.dp))
                        } else {
                            Icon(Icons.Default.ArrowForward, contentDescription = "Sumbit Profile", tint = Color.White)
                        }
                    }
                }
            }

            if (errorText.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = errorText,
                    color = PixGramERROR_TEXT,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

// ────────────────────────────────────────────────────────
// SCREEN 5 — HOME SCREEN (LEFT MENU & MAIN VIEWER)
// ────────────────────────────────────────────────────────
@Composable
fun Screen5Home(viewModel: MainViewModel, searchMorph: SearchMorphState) {
    val selectedLang by viewModel.selectedLanguage.collectAsState()
    val myName by viewModel.myName.collectAsState()
    val partners by viewModel.chatPartners.collectAsState()
    val myPhone by viewModel.myPhone.collectAsState()
    var currentTab by remember { mutableStateOf("chats") } // "chats", "groups", "news", "settings"
    var showAccountSheet by remember { mutableStateOf(false) }
    var isHomeSearchActive by remember { mutableStateOf(false) }
    val searchQuery by viewModel.searchQuery.collectAsState()
    val homeSearchFocusRequester = remember { FocusRequester() }
    val homeKeyboardController = LocalSoftwareKeyboardController.current

    BackHandler(enabled = isHomeSearchActive) {
        isHomeSearchActive = false
        viewModel.clearSearchQuery()
        homeKeyboardController?.hide()
    }

    LaunchedEffect(isHomeSearchActive) {
        if (isHomeSearchActive) {
            delay(140)
            homeSearchFocusRequester.requestFocus()
            homeKeyboardController?.show()
        } else {
            homeKeyboardController?.hide()
        }
    }

    Box(
        modifier = (if (isHomeSearchActive) {
            Modifier.fillMaxSize().swipeToBack {
                isHomeSearchActive = false
                viewModel.clearSearchQuery()
                homeKeyboardController?.hide()
            }
        } else Modifier.fillMaxSize())
    ) {
        Column(modifier = Modifier.fillMaxSize().background(PixGramBG)) {
            // iOS large-title header. Title on the left; my avatar on the right keeps ALL the old
            // gestures (tap = settings, double-tap = switch account, long-press = account sheet).
            val myAvatar by viewModel.myAvatar.collectAsState()
            val decodedMe = rememberDecodedImage(myAvatar)
            val hapticFeedback = LocalHapticFeedback.current
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = when (currentTab) {
                        "groups" -> "Guruhlar"
                        "news" -> "Yangiliklar"
                        else -> "Chatlar"
                    },
                    color = Color.White,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = {
                                    viewModel.startEditingSettings()
                                    viewModel.pushScreen(AppScreen.SETTINGS)
                                },
                                onDoubleTap = {
                                    // Double-tap the avatar to jump to the other signed-in account,
                                    // with a short vibration so the switch feels confirmed.
                                    hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                    viewModel.switchActiveAccount()
                                },
                                onLongPress = {
                                    hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                    showAccountSheet = true
                                }
                            )
                        }
                        .background(PixGramCARD),
                    contentAlignment = Alignment.Center
                ) {
                    if (decodedMe != null) {
                        Image(
                            bitmap = decodedMe,
                            contentDescription = "Me profile avatar",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        PixGramAvatarFallback(myName, Modifier.fillMaxSize())
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .height(36.dp)
                    .iosClearGlassSurface(shape = RoundedCornerShape(10.dp), elevation = 1.dp)
                    .clickable(enabled = !isHomeSearchActive) {
                        viewModel.clearSearchQuery()
                        isHomeSearchActive = true
                    }
                    .padding(horizontal = 8.dp)
                    .testTag("search_icon"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Qidirish",
                    tint = PixGramTEXT_DIM,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                if (isHomeSearchActive) {
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = { viewModel.setSearchQuery(it) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .focusRequester(homeSearchFocusRequester)
                            .testTag("home_search_field"),
                        textStyle = TextStyle(color = Color.White, fontSize = 17.sp),
                        singleLine = true,
                        cursorBrush = SolidColor(PixGramBF),
                        decorationBox = { innerTextField ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        "Qidiruv",
                                        color = PixGramTEXT_DIM,
                                        fontSize = 17.sp,
                                        maxLines = 1
                                    )
                                }
                                innerTextField()
                            }
                        }
                    )
                } else {
                    Text(
                        text = "Qidirish",
                        color = PixGramTEXT_DIM,
                        fontSize = 17.sp,
                        maxLines = 1
                    )
                }
                if (isHomeSearchActive) {
                    Spacer(modifier = Modifier.width(6.dp))
                    IconButton(
                        onClick = {
                            isHomeSearchActive = false
                            viewModel.clearSearchQuery()
                            homeKeyboardController?.hide()
                        },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Qidiruvni yopish",
                            tint = Color.White.copy(alpha = 0.82f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

        if (isHomeSearchActive) {
            AnimatedVisibility(
                visible = true,
                modifier = Modifier.weight(1f),
                enter = fadeIn(tween(260)) + slideInVertically(
                    animationSpec = tween(360, easing = FastOutSlowInEasing),
                    initialOffsetY = { it / 28 }
                ),
                exit = fadeOut(tween(180)) + slideOutVertically(
                    animationSpec = tween(260, easing = FastOutSlowInEasing),
                    targetOffsetY = { it / 36 }
                )
            ) {
                Screen6Search(
                    viewModel = viewModel,
                    searchMorph = searchMorph,
                    inlineMode = true,
                    modifier = Modifier.fillMaxSize(),
                    onInlineResultSelected = { profile ->
                        isHomeSearchActive = false
                        homeKeyboardController?.hide()
                        viewModel.clickSearchResult(profile, closeSearchScreen = false)
                    }
                )
            }
        } else {
        Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
            // MAIN RIGHT PANEL WITH TRANSITION ANIMATIONS (Issue #3 solved!)
            AnimatedContent(
                targetState = currentTab,
                transitionSpec = {
                    fadeIn(tween(180)).togetherWith(fadeOut(tween(120)))
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(PixGramBG)
            ) { targetTab ->
                when (targetTab) {
                    "chats" -> {
                        if (partners.isEmpty()) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    text = Lang.t("no_chats", selectedLang),
                                    color = PixGramTEXT_DIM,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center
                                )
                            }
                        } else {
                            var deletedPartnerPrompt by remember { mutableStateOf<ChatPartnerEntity?>(null) }

                            if (deletedPartnerPrompt != null) {
                                androidx.compose.material3.AlertDialog(
                                    onDismissRequest = { deletedPartnerPrompt = null },
                                    title = { Text("Chatni o'chirish", color = Color.White, fontWeight = FontWeight.SemiBold) },
                                    text = { Text("Ushbu o'chirilgan foydalanuvchi bilan suhbat tarixini butunlay o'chirib tashlamoqchimisiz?", color = Color.White) },
                                    containerColor = PixGramSIDEBAR_BG,
                                    confirmButton = {
                                        TextButton(onClick = {
                                            viewModel.deletePartnerChatHistory(deletedPartnerPrompt!!.phone)
                                            deletedPartnerPrompt = null
                                        }) {
                                            Text("Ha", color = PixGramONLINE, fontWeight = FontWeight.SemiBold)
                                        }
                                    },
                                    dismissButton = {
                                        TextButton(onClick = { deletedPartnerPrompt = null }) {
                                            Text("Yo'q", color = Color.White)
                                        }
                                    }
                                )
                            }

                            val showBanner by viewModel.showNewDeviceConnectedBanner.collectAsState()

                            Column(modifier = Modifier.fillMaxSize()) {
                                if (showBanner) {
                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(8.dp)
                                            .testTag("new_device_banner"),
                                        colors = CardDefaults.cardColors(containerColor = PixGramCARD),
                                        border = BorderStroke(1.dp, PixGramBORDER_SIDEBAR),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Column(modifier = Modifier.padding(12.dp)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(
                                                    Icons.Default.Devices,
                                                    contentDescription = "Device info",
                                                    tint = PixGramBADGE,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = "Yangi qurilma ulandi. Bu sizmisiz?",
                                                    color = Color.White,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.End,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                TextButton(
                                                    onClick = {
                                                        viewModel.dismissNewDeviceBanner()
                                                        viewModel.pushScreen(AppScreen.DEVICES)
                                                    }
                                                ) {
                                                    Text("Yo'q", color = PixGramERROR_TEXT, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                                }
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Button(
                                                    onClick = { viewModel.dismissNewDeviceBanner() },
                                                    colors = ButtonDefaults.buttonColors(containerColor = PixGramONLINE),
                                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                                    modifier = Modifier.height(32.dp)
                                                ) {
                                                    Text("Ha", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                                }
                                            }
                                        }
                                    }
                                }

                                LazyColumn(
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                    // Room for the floating tab bar (64dp bar + 20dp margins + breathing space).
                                    contentPadding = PaddingValues(bottom = 96.dp),
                                    flingBehavior = rememberDampenedFlingBehavior()
                                ) {
                                    items(partners, key = { it.phone }) { partner ->
                                        ChatRowItem(partner, isMe = partner.phone == myPhone) {
                                            viewModel.openChatThread(partner)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    "groups" -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = Lang.t("no_groups", selectedLang),
                                color = PixGramTEXT_DIM,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                    "news" -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = Lang.t("no_news", selectedLang),
                                color = PixGramTEXT_DIM,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                    "settings" -> {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(16.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Button(
                                onClick = { viewModel.logout() },
                                colors = ButtonDefaults.buttonColors(containerColor = PixGramBE),
                                modifier = Modifier.testTag("logout_button")
                            ) {
                                Text(Lang.t("logout", selectedLang), color = Color.White)
                            }
                        }
                    }
                }
            }
        }
        }

    }

        // Main navigation is intentionally limited to Chats, Groups and News.
        // Settings opens from the profile avatar; Admin is inside the account sheet.
        val tabBarUsername by viewModel.myUsername.collectAsState()
        val tabItems = remember {
            listOf(
                IOSTab("chats", "Chatlar", Icons.Default.ChatBubble, "tab_chats"),
                IOSTab("groups", "Guruhlar", Icons.Default.Group, "tab_groups"),
                IOSTab("news", "Yangiliklar", Icons.Default.Announcement, "tab_news")
            )
        }
        if (!isHomeSearchActive) {
            IOSTabBar(
                modifier = Modifier.align(Alignment.BottomCenter),
                tabs = tabItems,
                selectedId = currentTab,
                onSelect = { id -> currentTab = id }
            )
        }

        // Custom Animated Bottom Sheet Overlay
        AnimatedVisibility(
            visible = showAccountSheet,
            enter = fadeIn(animationSpec = tween(300)),
            exit = fadeOut(animationSpec = tween(300))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.6f))
                    .clickable { showAccountSheet = false }
            )
        }

        AnimatedVisibility(
            visible = showAccountSheet,
            enter = slideInVertically(
                initialOffsetY = { it },
                animationSpec = tween(350, easing = LinearOutSlowInEasing)
            ) + fadeIn(animationSpec = tween(200)),
            exit = slideOutVertically(
                targetOffsetY = { it },
                animationSpec = tween(300, easing = FastOutLinearInEasing)
            ) + fadeOut(animationSpec = tween(200)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = false) {} // prevent touch pass-through
                    .background(Color(0xFF191919), RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)),
                shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF191919))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 620.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(24.dp)
                        .navigationBarsPadding(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 50.dp, height = 5.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.2f))
                    )
                    
                    Spacer(modifier = Modifier.height(24.dp))
                    
                    Text(
                        text = "Mening Akkauntlarim",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp
                    )
                    
                    Spacer(modifier = Modifier.height(20.dp))
                    
                    val activePhones = viewModel.sessionManager.getActiveAccounts()
                    val currentPhone = viewModel.sessionManager.getPhone() ?: ""
                    
                    // Main Active Profile Card with complete details
                    val currentDetails = viewModel.sessionManager.getAccountDetails(currentPhone)
                    if (currentDetails != null) {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    BorderStroke(1.dp, PixGramONLINE.copy(alpha = 0.3f)),
                                    RoundedCornerShape(20.dp)
                                ),
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = PixGramCARD.copy(alpha = 0.4f))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(contentAlignment = Alignment.BottomEnd) {
                                    PixGramAvatar(
                                        avatarBase64 = currentDetails.avatar,
                                        displayName = currentDetails.name,
                                        modifier = Modifier
                                            .size(80.dp)
                                            .border(2.dp, PixGramONLINE, CircleShape)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .background(PixGramONLINE)
                                            .border(2.dp, PixGramSIDEBAR_BG, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "Active",
                                            tint = Color.Black,
                                            modifier = Modifier.size(12.dp)
                                        )
                                    }
                                }
                                
                                Spacer(modifier = Modifier.height(12.dp))
                                
                                Text(
                                    text = currentDetails.name,
                                    color = Color.White,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                
                                if (currentDetails.username.isNotEmpty()) {
                                    Text(
                                        text = "@${currentDetails.username}",
                                        color = PixGramONLINE,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                
                                Text(
                                    text = "+${currentDetails.phone}",
                                    color = PixGramTEXT_DIM,
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                                
                                if (currentDetails.bio.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(12.dp))
                                    HorizontalDivider(color = Color.White.copy(alpha = 0.1f), thickness = 1.dp)
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = "Bio",
                                        color = PixGramTEXT_DIM,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.align(Alignment.Start)
                                    )
                                    Text(
                                        text = currentDetails.bio,
                                        color = Color.White.copy(alpha = 0.9f),
                                        fontSize = 13.sp,
                                        textAlign = TextAlign.Start,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .align(Alignment.Start)
                                            .padding(top = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                    
                    Spacer(modifier = Modifier.height(16.dp))
                    
                    // Other Accounts list
                    activePhones.forEach { phone ->
                        if (phone != currentPhone) {
                            val details = viewModel.sessionManager.getAccountDetails(phone)
                            if (details != null) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(Color.White.copy(alpha = 0.05f))
                                        .border(BorderStroke(1.dp, Color.White.copy(alpha = 0.1f)), RoundedCornerShape(16.dp))
                                        .clickable {
                                            viewModel.sessionManager.switchAccount(phone)
                                            viewModel.reinitializeForSwitchedUser()
                                            showAccountSheet = false
                                        }
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    PixGramAvatar(
                                        avatarBase64 = details.avatar,
                                        displayName = details.name,
                                        modifier = Modifier.size(44.dp)
                                    )
                                    
                                    Spacer(modifier = Modifier.width(12.dp))
                                    
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = details.name,
                                            color = Color.White,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "+${phone}",
                                            color = PixGramTEXT_DIM,
                                            fontSize = 12.sp
                                        )
                                    }
                                    
                                    Text(
                                        text = "O'tish",
                                        color = PixGramONLINE,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier
                                            .background(PixGramONLINE.copy(alpha = 0.1f), RoundedCornerShape(8.dp))
                                            .padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                            }
                        }
                    }
                    
                    // Add Account Button
                    if (activePhones.size < 2) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                        .fillMaxWidth()
                                        .height(56.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(PixGramONLINE.copy(alpha = 0.1f))
                                        .border(BorderStroke(1.dp, PixGramONLINE.copy(alpha = 0.3f)), RoundedCornerShape(16.dp))
                                        .clickable {
                                            showAccountSheet = false
                                            viewModel.initiateAddAccount()
                                        }
                                        .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = "Add Account",
                                tint = PixGramONLINE,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Hisob qo'shish",
                                color = PixGramONLINE,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.045f))
                            .clickable {
                                showAccountSheet = false
                                viewModel.startEditingSettings()
                                viewModel.pushScreen(AppScreen.SETTINGS)
                            }
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Settings, contentDescription = null, tint = PixGramBF)
                        Spacer(modifier = Modifier.width(12.dp))
                        Text("Sozlamalar", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Spacer(modifier = Modifier.weight(1f))
                        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = PixGramTEXT_DIM)
                    }

                    if (tabBarUsername == "PixGram") {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White.copy(alpha = 0.045f))
                                .clickable {
                                    showAccountSheet = false
                                    viewModel.loadAdminRealData()
                                    viewModel.pushScreen(AppScreen.ADMIN_PANEL)
                                }
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Security, contentDescription = null, tint = PixGramBADGE)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text("Admin panel", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Spacer(modifier = Modifier.weight(1f))
                            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = PixGramTEXT_DIM)
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }
}

private val chatListTimeFormatter = SimpleDateFormat("HH:mm", Locale.getDefault())
private val chatListWeekdayFormatter = SimpleDateFormat("EEE", Locale("uz", "UZ"))
private val chatListDateFormatter = SimpleDateFormat("dd.MM.yy", Locale.getDefault())

// iOS Messages-style list timestamp: today -> time, yesterday -> "Kecha", this week -> weekday,
// older -> short absolute date (never "340 days ago").
fun formatChatListTime(ts: Long): String {
    if (ts <= 0L) return ""
    val cal = Calendar.getInstance()
    cal.set(Calendar.HOUR_OF_DAY, 0)
    cal.set(Calendar.MINUTE, 0)
    cal.set(Calendar.SECOND, 0)
    cal.set(Calendar.MILLISECOND, 0)
    val startOfToday = cal.timeInMillis
    val dayMs = 86_400_000L
    val date = Date(ts)
    return when {
        ts >= startOfToday -> chatListTimeFormatter.format(date)
        ts >= startOfToday - dayMs -> "Kecha"
        ts >= startOfToday - 6 * dayMs -> chatListWeekdayFormatter.format(date)
        else -> chatListDateFormatter.format(date)
    }
}

@Composable
fun ChatRowItem(partner: ChatPartnerEntity, isMe: Boolean = false, onClick: () -> Unit) {
    val timeLabel = remember(partner.lastMsgTimestamp) { formatChatListTime(partner.lastMsgTimestamp) }
    val hasUnread = partner.unreadCount > 0

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(PixGramBG)
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(76.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // iOS has no presence dots in the chat list: only show the green one while online.
            PixGramAvatar(
                avatarBase64 = partner.avatar,
                displayName = partner.name,
                modifier = Modifier.size(54.dp),
                onlineBorder = if (partner.online) PixGramONLINE else null
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = partner.name,
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isMe) {
                        Text(
                            text = "[me]",
                            color = Color.White.copy(alpha = 0.70f),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(start = 5.dp)
                        )
                    }
                    if (timeLabel.isNotEmpty()) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = timeLabel,
                            color = if (hasUnread) PixGramBF else PixGramTEXT_DIM,
                            fontSize = 14.sp,
                            maxLines = 1
                        )
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = partner.lastMsg,
                        color = PixGramTEXT_DIM,
                        fontSize = 15.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (hasUnread) {
                        val unreadCountStr = if (partner.unreadCount > 99) "99+" else partner.unreadCount.toString()
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 22.dp, minHeight = 22.dp)
                                .background(PixGramBADGE, RoundedCornerShape(11.dp))
                                .padding(horizontal = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = unreadCountStr,
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
        // Hairline separator, inset to the text column (avatar 54 + gaps 16 + 12 = 82dp).
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 82.dp)
                .height(0.5.dp)
                .background(IOSSeparator)
        )
    }
}

// ────────────────────────────────────────────────────────
// SCREEN 6 — SEARCH USERS OVERLAY
// ────────────────────────────────────────────────────────
@Composable
fun Screen6Search(
    viewModel: MainViewModel,
    searchMorph: SearchMorphState,
    inlineMode: Boolean = false,
    onInlineResultSelected: ((ProfileObj) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val query by viewModel.searchQuery.collectAsState()
    val results by viewModel.searchResults.collectAsState()
    val history by viewModel.searchHistory.collectAsState()
    val isSearchLoading by viewModel.isSearchLoading.collectAsState()

    val searchFieldFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        if (!inlineMode) {
            delay(220)
            searchFieldFocusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    BackHandler(enabled = !inlineMode) {
        keyboardController?.hide()
        viewModel.popScreen()
    }

    Column(
        modifier = (if (!inlineMode) {
            modifier.fillMaxSize().background(PixGramBG).swipeToBack {
                keyboardController?.hide()
                viewModel.popScreen()
            }
        } else modifier.fillMaxSize().background(PixGramBG))
    ) {
        if (!inlineMode) {
        // A separate material layer drops from above while the search capsule travels to its slot.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .iosGlassSurface(
                        shape = RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp),
                        elevation = 8.dp
                    )
            )
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = {
                    keyboardController?.hide()
                    viewModel.popScreen()
                }) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = PixGramBF, modifier = Modifier.size(24.dp))
                }

                BasicTextField(
                    value = query,
                    onValueChange = { viewModel.setSearchQuery(it) },
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .focusRequester(searchFieldFocusRequester)
                        .testTag("search_field"),
                    textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
                    singleLine = true,
                    cursorBrush = SolidColor(PixGramBF),
                    decorationBox = { innerTextField ->
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .iosClearGlassSurface(shape = RoundedCornerShape(21.dp), elevation = 0.dp)
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Search icon",
                                tint = PixGramTEXT_DIM,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (query.isEmpty()) {
                                    Text("Username...", color = PixGramTEXT_DIM, fontSize = 15.sp)
                                }
                                innerTextField()
                            }
                        }
                    }
                )
            }
        }

        }

        // Search body results
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (query.trim().isEmpty() && history.isNotEmpty()) {
                LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = if (inlineMode) PaddingValues(bottom = 92.dp) else PaddingValues(0.dp)
                    ) {
                    item {
                        Text(
                            text = "Oxirgi qidiruv",
                            color = PixGramTEXT_DIM,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp)
                        )
                    }
                    items(history, key = { it.phone }) { histItem ->
                        SearchRowItem(histItem) {
                            if (inlineMode) onInlineResultSelected?.invoke(histItem)
                            else viewModel.clickSearchResult(histItem)
                        }
                    }
                }
            } else if (query.trim().isNotEmpty()) {
                if (results.isEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (isSearchLoading) {
                            CircularProgressIndicator(
                                color = PixGramBF,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(28.dp)
                            )
                        } else {
                            Icon(Icons.Default.SearchOff, contentDescription = "No Results", tint = PixGramTEXT_DIM, modifier = Modifier.size(48.dp))
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "NATIJA YO'Q",
                                color = PixGramTEXT_DIM,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = if (inlineMode) PaddingValues(bottom = 92.dp) else PaddingValues(0.dp)
                    ) {
                        item {
                            Text(
                                text = "Qidiruv natijalari",
                                color = PixGramTEXT_DIM,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp)
                            )
                        }
                        items(results, key = { it.phone }) { resItem ->
                            SearchRowItem(resItem) {
                            if (inlineMode) onInlineResultSelected?.invoke(resItem)
                            else viewModel.clickSearchResult(resItem)
                        }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SearchRowItem(profile: ProfileObj, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp)
            .clickable { onClick() }
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .border(1.dp, PixGramBN, CircleShape)
                .background(PixGramCARD),
            contentAlignment = Alignment.Center
        ) {
            val decoded = rememberDecodedImage(profile.avatar)
            if (decoded != null) {
                Image(
                    bitmap = decoded,
                    contentDescription = "Search contact image",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                PixGramAvatarFallback(profile.name, Modifier.fillMaxSize())
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = profile.name,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "@${profile.username}",
                color = PixGramTEXT_DIM,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
    Divider(color = IOSSeparator, thickness = 1.dp)
}

// Helper function to save a Base64 image directly to the gallery
suspend fun saveBase64ImageToGallery(context: android.content.Context, base64: String) {
    val failure = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        var bitmap: android.graphics.Bitmap? = null
        try {
            val decodedBytes = android.util.Base64.decode(base64, android.util.Base64.DEFAULT)
            val decodedBitmap = android.graphics.BitmapFactory.decodeByteArray(
                decodedBytes, 0, decodedBytes.size
            ) ?: return@withContext "Rasmni dekodlab bo'lmadi"
            bitmap = decodedBitmap

            val filename = "PixGram_Img_${System.currentTimeMillis()}.jpg"
            var output: java.io.OutputStream? = null
            val resolver = context.contentResolver

            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                val values = android.content.ContentValues().apply {
                    put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, filename)
                    put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                    put(
                        android.provider.MediaStore.MediaColumns.RELATIVE_PATH,
                        android.os.Environment.DIRECTORY_PICTURES + "/PixGram"
                    )
                }
                val uri = resolver.insert(
                    android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    values
                )
                if (uri != null) output = resolver.openOutputStream(uri)
            } else {
                val imagesDir = android.os.Environment.getExternalStoragePublicDirectory(
                    android.os.Environment.DIRECTORY_PICTURES
                )
                val pixgramDir = java.io.File(imagesDir, "PixGram")
                if (!pixgramDir.exists() && !pixgramDir.mkdirs()) {
                    return@withContext "Galereya papkasini yaratib bo'lmadi"
                }
                output = java.io.FileOutputStream(java.io.File(pixgramDir, filename))
            }

            val streamToWrite = output ?: return@withContext "Galereyaga yozish oqimi ochilmadi"
            val saved = streamToWrite.use {
                decodedBitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 96, it)
            }
            if (saved) null else "Rasm faylga yozilmadi"
        } catch (e: Exception) {
            e.message ?: "Noma'lum xatolik"
        } finally {
            bitmap?.takeIf { !it.isRecycled }?.recycle()
        }
    }

    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
        val message = if (failure == null) {
            "Rasm galereyaga saqlandi!"
        } else {
            "Xatolik yuz berdi: $failure"
        }
        android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
    }
}

// Sealed class representing individual or grouped chat elements for high-density rendering
@Immutable
sealed class ChatItem {
    abstract val id: String
    abstract val ts: Long
    abstract val fromPhone: String
    
    data class SingleMessage(val msg: MessageEntity) : ChatItem() {
        override val id: String = msg.id
        override val ts: Long = msg.ts
        override val fromPhone: String = msg.fromPhone
    }
    
    data class GroupedImages(
        override val id: String,
        override val fromPhone: String,
        val messages: List<MessageEntity>,
        override val ts: Long
    ) : ChatItem()
}

// "Photo fan / stack" style multi-image preview (replaces the old Instagram-style grid).
// 1 photo -> a single rounded card. 2 photos -> two overlapping tilted cards. 3+ photos -> a
// three-card fan (two tilted "petals" peeking out behind a straight front card), with a "+N" badge
// on the front card when the group holds more photos than the 3 shown (capped at 7 per group).
@Composable
fun InstagramImageGrid(
    messages: List<MessageEntity>,
    onImageClick: (List<String>, Int) -> Unit
) {
    val allBase64 = remember(messages) { messages.mapNotNull { it.wavBase64 } }
    val count = messages.size
    val extraCount = (count - 3).coerceAtLeast(0)
    val boxWidth = 200.dp
    val boxHeight = 230.dp
    // On low-RAM devices, skip the tilt: rotationZ forces each petal into its own GPU
    // compositing layer on top of the clip it already needs. Flattening them to 0f removes that
    // extra transform cost for every grouped-photo bubble on screen during a scroll/fling.
    val isLowRam = rememberIsLowRamDevice()

    Box(
        modifier = Modifier
            .width(boxWidth)
            .height(boxHeight),
        contentAlignment = Alignment.Center
    ) {
        when {
            count == 1 -> {
                val decoded = rememberDecodedImage(messages[0].wavBase64)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(28.dp))
                        .background(PixGramCARD)
                        .border(1.dp, PixGramIMAGE_BORDER, RoundedCornerShape(28.dp))
                ) {
                    if (decoded != null) {
                        Image(
                            bitmap = decoded,
                            contentDescription = "Image message",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
            count == 2 -> {
                // The first photo the user picked/sent is the one they care about most, so it
                // renders as the prominent front card (drawn last = on top); the second photo
                // becomes the tilted card peeking out behind it.
                val backDecoded = rememberDecodedImage(messages[1].wavBase64)
                val frontDecoded = rememberDecodedImage(messages[0].wavBase64)
                val cardWidth = boxWidth * 0.82f
                val cardHeight = boxHeight * 0.82f

                Box(
                    modifier = Modifier
                        .width(cardWidth)
                        .height(cardHeight)
                        .offset(x = (-16).dp, y = (-10).dp)
                        .graphicsLayer { rotationZ = if (isLowRam) 0f else -9f }
                        .clip(RoundedCornerShape(26.dp))
                        .background(PixGramCARD)
                        .border(1.dp, PixGramIMAGE_BORDER, RoundedCornerShape(26.dp))
                ) {
                    if (backDecoded != null) {
                        Image(
                            bitmap = backDecoded,
                            contentDescription = "Image message",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .width(cardWidth)
                        .height(cardHeight)
                        .offset(x = 16.dp, y = 10.dp)
                        .graphicsLayer { rotationZ = if (isLowRam) 0f else 7f }
                        .clip(RoundedCornerShape(26.dp))
                        .background(PixGramCARD)
                        .border(1.dp, PixGramIMAGE_BORDER, RoundedCornerShape(26.dp))
                ) {
                    if (frontDecoded != null) {
                        Image(
                            bitmap = frontDecoded,
                            contentDescription = "Image message",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
            else -> {
                // Same rule as the 2-photo case: the first picked photo is always the big, straight
                // front card on top. The next two become the tilted petals peeking out behind it.
                val leftDecoded = rememberDecodedImage(messages[1].wavBase64)
                val rightDecoded = rememberDecodedImage(messages[2].wavBase64)
                val frontDecoded = rememberDecodedImage(messages[0].wavBase64)
                val petalWidth = boxWidth * 0.58f
                val petalHeight = boxHeight * 0.62f
                val frontWidth = boxWidth * 0.78f
                val frontHeight = boxHeight * 0.78f

                Box(
                    modifier = Modifier
                        .width(petalWidth)
                        .height(petalHeight)
                        .offset(x = (-46).dp, y = 6.dp)
                        .graphicsLayer { rotationZ = if (isLowRam) 0f else -16f }
                        .clip(RoundedCornerShape(24.dp))
                        .background(PixGramCARD)
                        .border(1.dp, PixGramIMAGE_BORDER, RoundedCornerShape(24.dp))
                ) {
                    if (leftDecoded != null) {
                        Image(
                            bitmap = leftDecoded,
                            contentDescription = "Image message",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .width(petalWidth)
                        .height(petalHeight)
                        .offset(x = 46.dp, y = 6.dp)
                        .graphicsLayer { rotationZ = if (isLowRam) 0f else 16f }
                        .clip(RoundedCornerShape(24.dp))
                        .background(PixGramCARD)
                        .border(1.dp, PixGramIMAGE_BORDER, RoundedCornerShape(24.dp))
                ) {
                    if (rightDecoded != null) {
                        Image(
                            bitmap = rightDecoded,
                            contentDescription = "Image message",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .width(frontWidth)
                        .height(frontHeight)
                        .clip(RoundedCornerShape(28.dp))
                        .background(PixGramCARD)
                        .border(1.dp, PixGramIMAGE_BORDER, RoundedCornerShape(28.dp))
                ) {
                    if (frontDecoded != null) {
                        Image(
                            bitmap = frontDecoded,
                            contentDescription = "Image message",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    if (extraCount > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(10.dp)
                                .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "+$extraCount",
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

// ────────────────────────────────────────────────────────
// SCREEN 7 — INSTANT MESSENGER CHAT COMPONENT
// ────────────────────────────────────────────────────────
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Screen7Chat(viewModel: MainViewModel) {
    // DIAGNOSTIC: timing markers to pin down exactly what's slow when a chat opens. Safe/cheap to
    // leave in — a few Log.d calls, no behavior change. Filter Logcat by "PixGramPerf" while
    // reproducing the freeze; the gaps between these timestamps point at the slow phase.
    val screenMountStartTime = remember { System.currentTimeMillis() }
    LaunchedEffect(Unit) {
        Log.d("PixGramPerf", "Screen7Chat: composition started at $screenMountStartTime")
    }
    val selectedLang by viewModel.selectedLanguage.collectAsState()
    val myPhone by viewModel.myPhone.collectAsState()
    val partnerState by viewModel.activeChatPartner.collectAsState()
    var lastNonNullPartner by remember { mutableStateOf<ChatPartnerEntity?>(null) }
    if (partnerState != null) {
        lastNonNullPartner = partnerState
    }
    val partner = partnerState ?: lastNonNullPartner

    val messagesState by viewModel.activeChatMessages.collectAsState()
    var lastNonEmptyMessages by remember { mutableStateOf<List<MessageEntity>>(emptyList()) }
    if (messagesState.isNotEmpty()) {
        lastNonEmptyMessages = messagesState
    }
    val messages = if (messagesState.isNotEmpty()) messagesState else lastNonEmptyMessages
    LaunchedEffect(messagesState.isNotEmpty()) {
        if (messagesState.isNotEmpty()) {
            Log.d("PixGramPerf", "Screen7Chat: messages arrived (${messagesState.size}) at ${System.currentTimeMillis()}, +${System.currentTimeMillis() - screenMountStartTime}ms since mount")
        }
    }

    val inputHasText by viewModel.chatInputHasText.collectAsState()
    val isPlayingId by viewModel.isPlayingId.collectAsState()
    val playbackProgress by viewModel.playbackProgress.collectAsState()

    // Mic recording states
    val isRecording by viewModel.isRecording.collectAsState()
    val recordingLocked by viewModel.recordingLocked.collectAsState()
    val recDuration by viewModel.recordingDurationSec.collectAsState()
    val waves by viewModel.waveformBars.collectAsState()
    var isArmedToCancelRecording by remember { mutableStateOf(false) }
    val micDragOffsetX = remember { Animatable(0f) }

    val context = LocalContext.current
    val recordAudioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            viewModel.startAudioRecording()
        } else {
            android.widget.Toast.makeText(context, "Microphone ruxsati berilmadi. Ovozli xabar yuborish uchun ruxsat zarur.", android.widget.Toast.LENGTH_LONG).show()
        }
    }
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris: List<android.net.Uri>? ->
        if (!uris.isNullOrEmpty()) {
            viewModel.attachImages(uris)
        }
    }
    var showAttachMenu by remember { mutableStateOf(false) }
    var showStickerPicker by remember { mutableStateOf(false) }
    val mediaPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(20)
    ) { uris: List<android.net.Uri> ->
        if (uris.isNotEmpty()) {
            viewModel.addPendingMediaFiles(uris)
        }
    }
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris: List<android.net.Uri>? ->
        if (!uris.isNullOrEmpty()) {
            viewModel.addPendingDocumentFiles(uris)
        }
    }
    val attachedImageUris by viewModel.attachedImageUris.collectAsState()
    val compressingImageUris by viewModel.compressingImageUris.collectAsState()
    val replyingTo by viewModel.replyingTo.collectAsState()
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    var isSelectionMode by remember { mutableStateOf(false) }
    var selectedMessageIds by remember { mutableStateOf(setOf<String>()) }
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }
    var highlightedMessageId by remember { mutableStateOf<String?>(null) }
    var contextMenuForItemId by remember { mutableStateOf<String?>(null) }
    var forwardPickerForItem by remember { mutableStateOf<ChatItem?>(null) }
    var deleteConfirmForSingleItem by remember { mutableStateOf<ChatItem?>(null) }
    val clipboardManager = LocalClipboardManager.current
    val editingMessage by viewModel.editingMessage.collectAsState()
    val fileUploadProgress by viewModel.fileUploadProgress.collectAsState()
    val pendingFiles by viewModel.pendingFileAttachments.collectAsState()
    var inAppVideoPlayerPath by remember { mutableStateOf<String?>(null) }

    fun exitSelectionMode() {
        isSelectionMode = false
        selectedMessageIds = emptySet()
    }

    fun toggleMessageSelection(ids: List<String>) {
        val allSelected = ids.all { selectedMessageIds.contains(it) }
        selectedMessageIds = if (allSelected) {
            selectedMessageIds - ids.toSet()
        } else {
            selectedMessageIds + ids.toSet()
        }
        if (selectedMessageIds.isEmpty()) isSelectionMode = false
    }

    val lazyListState = rememberLazyListState()
    var fullscreenGallery by remember { mutableStateOf<List<String>?>(null) }
    var fullscreenGalleryStartIndex by remember { mutableStateOf(0) }

    // Pagination: when the user scrolls near the top of the loaded window, ask the ViewModel to widen
    // it (load the next batch of older messages) — rather than ever loading the whole conversation.
    LaunchedEffect(lazyListState) {
        var isFirstCheck = true
        snapshotFlow { lazyListState.firstVisibleItemIndex }
            .collect { firstVisible ->
                // The very first emission fires the instant this chat screen is composed (before the
                // user has scrolled at all) — triggering a Room query right in the middle of the
                // 400ms entrance slide/fade transition, which is what made opening a chat stutter.
                // Skip it; only react to an actual scroll gesture toward the top.
                if (isFirstCheck) {
                    isFirstCheck = false
                    return@collect
                }
                if (firstVisible <= 5) {
                    viewModel.loadOlderMessages()
                }
            }
    }

    val chatItems = remember(messages) {
        val groupingStartTime = System.currentTimeMillis()
        val visibleMessages = messages.filter { it.type != "edit" && it.type != "delete" && it.type != "delete_chat" }
        val items = mutableListOf<ChatItem>()
        var i = 0
        while (i < visibleMessages.size) {
            val currentMsg = visibleMessages[i]
            if (currentMsg.type == "image") {
                val group = mutableListOf(currentMsg)
                var j = i + 1
                // Only merge the NEXT message into this visual group when it explicitly shares the
                // same groupId (i.e. it was picked and sent together, in the same Send tap). A photo
                // sent later — even a second later — always gets its own group/bubble, never glued
                // onto an earlier one. (currentMsg.groupId == null means "not part of any batch", so
                // it never merges with anything either way.)
                while (j < visibleMessages.size) {
                    val nextMsg = visibleMessages[j]
                    if (nextMsg.type == "image" &&
                        nextMsg.fromPhone == currentMsg.fromPhone &&
                        currentMsg.groupId != null &&
                        nextMsg.groupId == currentMsg.groupId
                    ) {
                        group.add(nextMsg)
                        j++
                    } else {
                        break
                    }
                }
                // Always render image messages (even a lone one) as GroupedImages, so a single photo
                // gets the same nicely-rounded fan/stack shape instead of the older flat rectangle.
                items.add(ChatItem.GroupedImages(
                    id = group.joinToString("_") { it.id },
                    fromPhone = currentMsg.fromPhone,
                    messages = group,
                    ts = group.last().ts
                ))
                i = j
            } else {
                items.add(ChatItem.SingleMessage(currentMsg))
                i++
            }
        }
        Log.d("PixGramPerf", "Screen7Chat: chatItems grouping took ${System.currentTimeMillis() - groupingStartTime}ms for ${visibleMessages.size} messages -> ${items.size} items")
        items
    }

    // Follow new messages only when the reader was already at the bottom.
    // The new bubble entrance and the list movement are coordinated by the same item ID.
    var wasAtChatBottom by remember { mutableStateOf(true) }
    var enteringChatItemId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(lazyListState) {
        snapshotFlow {
            val info = lazyListState.layoutInfo
            info.totalItemsCount > 0 &&
                info.visibleItemsInfo.lastOrNull()?.index == info.totalItemsCount - 1
        }.collect { wasAtChatBottom = it }
    }

    var showPartnerProfileDialog by remember { mutableStateOf(false) }
    var partnerProfileDetails by remember { mutableStateOf<com.example.data.api.ProfileObj?>(null) }

    LaunchedEffect(showPartnerProfileDialog, partner) {
        if (showPartnerProfileDialog && partner != null) {
            try {
                val api = com.example.data.api.RetrofitClient.getService(viewModel.getApplication())
                val res = api.checkUser(com.example.data.api.CheckUserRequest(partner.phone))
                if (res.isSuccessful && res.body()?.profile != null) {
                    partnerProfileDetails = res.body()!!.profile
                }
            } catch (e: Exception) {
                // ignore
            }
        }
    }

    var isInitialScrollDone by remember { mutableStateOf(false) }
    var lastKnownLastItemId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(chatItems.lastOrNull()?.id) {
        if (chatItems.isNotEmpty()) {
            val newLastId = chatItems.last().id
            if (!isInitialScrollDone) {
                val scrollStartTime = System.currentTimeMillis()
                lazyListState.scrollToItem(chatItems.size - 1)
                Log.d("PixGramPerf", "Screen7Chat: initial scrollToItem took ${System.currentTimeMillis() - scrollStartTime}ms, total since mount: ${System.currentTimeMillis() - screenMountStartTime}ms")
                isInitialScrollDone = true
                lastKnownLastItemId = newLastId
            } else if (newLastId != lastKnownLastItemId) {
                val shouldFollow = wasAtChatBottom
                lastKnownLastItemId = newLastId
                enteringChatItemId = newLastId
                if (shouldFollow) {
                    lazyListState.animateScrollToItem(
                        chatItems.size - 1,
                        animationSpec = tween(400, easing = FastOutSlowInEasing)
                    )
                }
            }
        }
    }

    if (partner == null) return

    // READ RECEIPTS: report the newest message FROM THE PARTNER that's actually visible in the
    // viewport right now (not just "the chat is open") — matches what was asked for: a message
    // only counts as "seen" once it's genuinely scrolled into view on screen, not merely because
    // the chat happens to be open.
    LaunchedEffect(lazyListState, partner!!.phone) {
        snapshotFlow { lazyListState.layoutInfo.visibleItemsInfo.map { it.index } }
            .collect { visibleIndices ->
                if (visibleIndices.isEmpty()) return@collect
                val maxTs = visibleIndices.mapNotNull { idx ->
                    chatItems.getOrNull(idx)?.takeIf { it.fromPhone == partner!!.phone }?.ts
                }.maxOrNull()
                if (maxTs != null) {
                    viewModel.reportMessagesVisibleUpTo(partner!!.phone, maxTs)
                }
            }
    }

    val isBlockedNow = viewModel.isPartnerBlocked(partner!!.phone)
    val partnerStatusText = if (isBlockedNow) "Chat yopildi" else (if (partner!!.online) Lang.t("online", selectedLang) else Lang.t("offline", selectedLang))
    val partnerStatusColor = if (isBlockedNow) Color.Gray else (if (partner!!.online) PixGramONLINE else PixGramOFFLINE)

    // Render Fullscreen Dialog if requested
    if (showPartnerProfileDialog) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { showPartnerProfileDialog = false }
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(24.dp)),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = PixGramCARD)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.TopEnd) {
                        IconButton(
                            onClick = { showPartnerProfileDialog = false },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close",
                                tint = Color.White
                            )
                        }
                    }
                    
                    Spacer(modifier = Modifier.height(8.dp))
                    
                    val displayAvatar = partnerProfileDetails?.avatar ?: partner!!.avatar
                    PixGramAvatar(
                        avatarBase64 = displayAvatar,
                        displayName = partnerProfileDetails?.name ?: partner!!.name,
                        modifier = Modifier
                            .size(160.dp)
                            .border(3.dp, partnerStatusColor, CircleShape),
                        placeholderSizeFraction = 0.6f
                    )
                    
                    Spacer(modifier = Modifier.height(16.dp))
                    
                    Text(
                        text = partnerProfileDetails?.name ?: partner!!.name,
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center
                    )
                    
                    Spacer(modifier = Modifier.height(4.dp))
                    
                    val displayUsername = partnerProfileDetails?.username ?: partner!!.username
                    Text(
                        text = if (displayUsername.isNotEmpty()) "@$displayUsername" else "",
                        color = PixGramONLINE,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center
                    )
                    
                    Spacer(modifier = Modifier.height(20.dp))
                    HorizontalDivider(color = PixGramBORDER_SIDEBAR, thickness = 1.dp)
                    Spacer(modifier = Modifier.height(16.dp))
                    
                    Text(
                        text = "Bio / Ma'lumot",
                        color = PixGramTEXT_DIM,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.align(Alignment.Start)
                    )
                    
                    Spacer(modifier = Modifier.height(6.dp))
                    
                    val displayBio = partnerProfileDetails?.bio ?: ""
                    Text(
                        text = if (displayBio.isNotEmpty()) displayBio else "Hech narsa yozilmagan",
                        color = Color.White,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Start,
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.Start)
                    )
                }
            }
        }
    }

    // Use the same shared PixGram chat background as the rest of the app's visual system.
    Column(
        modifier = Modifier
            .fillMaxSize()
            .chatWallpaper()
            .swipeToBack { viewModel.closeChatThread() }
    ) {
        // CHAT HEADER TOPBAR
        if (isSelectionMode) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .background(Color(0xFF0A0A0A))
                    .drawBehind {
                        drawLine(
                            color = Color.White.copy(alpha = 0.075f),
                            start = androidx.compose.ui.geometry.Offset(0f, size.height - 1.dp.toPx()),
                            end = androidx.compose.ui.geometry.Offset(size.width, size.height - 1.dp.toPx()),
                            strokeWidth = 1.dp.toPx()
                        )
                    },
                color = Color(0xFF0A0A0A),
                tonalElevation = 0.dp
            ) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { exitSelectionMode() }) {
                        Icon(Icons.Default.Close, contentDescription = "Bekor qilish", tint = Color.White, modifier = Modifier.size(24.dp))
                    }
                    Text(
                        text = "${selectedMessageIds.size} ta tanlandi",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { showDeleteConfirmDialog = true },
                        enabled = selectedMessageIds.isNotEmpty()
                    ) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = "O'chirish",
                            tint = if (selectedMessageIds.isNotEmpty()) Color(0xFFFF5555) else PixGramTEXT_HINT,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        } else {
        Surface(
            modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .background(Color(0xFF0A0A0A))
                    .drawBehind {
                        drawLine(
                            color = Color.White.copy(alpha = 0.075f),
                            start = androidx.compose.ui.geometry.Offset(0f, size.height - 1.dp.toPx()),
                            end = androidx.compose.ui.geometry.Offset(size.width, size.height - 1.dp.toPx()),
                            strokeWidth = 1.dp.toPx()
                        )
                    },
                color = Color(0xFF0A0A0A),
                tonalElevation = 0.dp
        ) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { viewModel.closeChatThread() },
                    modifier = Modifier
                        .size(40.dp)
                        .iosGlassSurface(shape = CircleShape, elevation = 1.dp)
                ) {
                    Icon(Icons.Default.ChevronLeft, contentDescription = "Back", tint = PixGramBF, modifier = Modifier.size(34.dp))
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { showPartnerProfileDialog = true }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PixGramAvatar(
                        avatarBase64 = partner!!.avatar,
                        displayName = partner!!.name,
                        modifier = Modifier.size(42.dp),
                        onlineBorder = partnerStatusColor
                    )

                    Spacer(modifier = Modifier.width(10.dp))

                    Column(
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = partner!!.name,
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = partnerStatusText,
                            color = partnerStatusColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Normal,
                            maxLines = 1
                        )
                    }
                }

                var optionsMenuExpanded by remember { mutableStateOf(false) }
                val isBlocked = viewModel.isPartnerBlocked(partner!!.phone)

                val partnerPhoneNormalized = partner?.phone?.replace("+", "") ?: ""
                val showOptionsMenu = partnerPhoneNormalized != "998937781434" && partnerPhoneNormalized != "998937866626"

                if (showOptionsMenu) {
                    Box {
                        IconButton(
                            onClick = { optionsMenuExpanded = true },
                            modifier = Modifier.testTag("chat_menu_button")
                        ) {
                            Icon(
                                Icons.Default.MoreHoriz,
                                contentDescription = "Options",
                                tint = PixGramBF,
                                modifier = Modifier.size(26.dp)
                            )
                        }

                        DropdownMenu(
                            expanded = optionsMenuExpanded,
                            onDismissRequest = { optionsMenuExpanded = false },
                            containerColor = Color.Transparent,
                            tonalElevation = 0.dp,
                            shadowElevation = 0.dp,
                            modifier = Modifier
                                .background(Color(0xD91F1F1F), RoundedCornerShape(18.dp))
                                .iosGlassSurface(shape = RoundedCornerShape(18.dp), elevation = 0.dp)
                        ) {
                            DropdownMenuItem(
                                text = { Text("Shikoyat qilish", color = Color.White) },
                                onClick = {
                                    optionsMenuExpanded = false
                                    viewModel.setComplaintText("")
                                    viewModel.pushScreen(AppScreen.COMPLAINT)
                                },
                                modifier = Modifier.testTag("menu_report")
                            )
                            DropdownMenuItem(
                                text = { Text(if (isBlocked) "Blokdan chiqarish" else "Bloklash", color = Color.White) },
                                onClick = {
                                    optionsMenuExpanded = false
                                    viewModel.toggleBlockCurrentPartner()
                                },
                                modifier = Modifier.testTag("menu_block")
                            )
                            DropdownMenuItem(
                                text = { Text("O'chirish", color = Color.Red) },
                                onClick = {
                                    optionsMenuExpanded = false
                                    viewModel.deleteCurrentChat()
                                },
                                modifier = Modifier.testTag("menu_delete")
                            )
                        }
                    }
                }
            }
        }
        }

        if (showDeleteConfirmDialog) {
            AlertDialog(
                onDismissRequest = { showDeleteConfirmDialog = false },
                containerColor = PixGramCARD,
                title = { Text("Xabarlarni o'chirish", color = Color.White) },
                text = {
                    Text(
                        "${selectedMessageIds.size} ta xabarni o'chirmoqchimisiz? Bu amalni orqaga qaytarib bo'lmaydi.",
                        color = Color(0xFFCCCCCC)
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        viewModel.deleteMessages(selectedMessageIds, partner?.phone)
                        showDeleteConfirmDialog = false
                        exitSelectionMode()
                    }) {
                        Text("O'chirish", color = Color(0xFFFF5555), fontWeight = FontWeight.SemiBold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showDeleteConfirmDialog = false }) {
                        Text("Bekor qilish", color = PixGramTEXT_DIM)
                    }
                }
            )
        }

        deleteConfirmForSingleItem?.let { item ->
            val ids = when (item) {
                is ChatItem.SingleMessage -> setOf(item.msg.id)
                is ChatItem.GroupedImages -> item.messages.map { it.id }.toSet()
            }
            AlertDialog(
                onDismissRequest = { deleteConfirmForSingleItem = null },
                containerColor = PixGramCARD,
                title = { Text("Xabarni o'chirish", color = Color.White) },
                text = { Text("Bu xabarni o'chirmoqchimisiz? Ikkala tarafdan ham o'chadi.", color = Color(0xFFCCCCCC)) },
                confirmButton = {
                    TextButton(onClick = {
                        viewModel.deleteMessages(ids, partner?.phone)
                        deleteConfirmForSingleItem = null
                    }) {
                        Text("O'chirish", color = Color(0xFFFF5555), fontWeight = FontWeight.SemiBold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { deleteConfirmForSingleItem = null }) {
                        Text("Bekor qilish", color = PixGramTEXT_DIM)
                    }
                }
            )
        }

        forwardPickerForItem?.let { item ->
            val allPartners by viewModel.chatPartners.collectAsState()
            AlertDialog(
                onDismissRequest = { forwardPickerForItem = null },
                containerColor = PixGramCARD,
                title = { Text("Kimga forward qilish?", color = Color.White) },
                text = {
                    Column(modifier = Modifier.heightIn(max = 320.dp)) {
                        LazyColumn {
                            items(allPartners, key = { it.phone }) { targetPartner ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            val representativeMsg = when (item) {
                                                is ChatItem.SingleMessage -> item.msg
                                                is ChatItem.GroupedImages -> item.messages.first()
                                            }
                                            viewModel.forwardMessage(representativeMsg, targetPartner.phone)
                                            forwardPickerForItem = null
                                        }
                                        .padding(vertical = 10.dp, horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = targetPartner.name,
                                        color = Color.White,
                                        fontSize = 15.sp
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { forwardPickerForItem = null }) {
                        Text("Bekor qilish", color = PixGramTEXT_DIM)
                    }
                }
            )
        }
        HorizontalDivider(color = IOSSeparator, thickness = 0.5.dp)

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
        // CHAT BUBBLES LIST — full viewport behind the composer.
        LazyColumn(
            state = lazyListState,
            modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 8.dp),
            contentPadding = PaddingValues(bottom = 128.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
            flingBehavior = rememberDampenedFlingBehavior()
        ) {
            itemsIndexed(chatItems, key = { _, item -> item.id }) { index, item ->
                val previousTs = if (index == 0) null else chatItems[index - 1].ts
                val showDateSeparator = remember(item.ts, previousTs) {
                    previousTs == null || getReadableDateSeparator(previousTs) != getReadableDateSeparator(item.ts)
                }

                if (showDateSeparator) {
                    val separatorMsg = when (item) {
                        is ChatItem.SingleMessage -> item.msg
                        is ChatItem.GroupedImages -> item.messages.first()
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .iosClearGlassSurface(shape = RoundedCornerShape(12.dp), elevation = 0.dp)
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = getReadableDateSeparator(separatorMsg.ts),
                                color = Color.White.copy(alpha = 0.78f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                val itemFromPhone = item.fromPhone
                val isMine = itemFromPhone == myPhone || (partner != null && itemFromPhone != partner.phone)
                val timeString = remember(item.ts) {
                    val df = SimpleDateFormat("HH:mm", Locale.getDefault())
                    df.format(Date(item.ts))
                }
                // Telegram-style compact grouping: only the LAST bubble in a run of consecutive
                // messages from the same sender shows the time/tick row — the ones before it don't,
                // which both saves vertical space and cuts down on visual clutter from a timestamp
                // on every single line.
                val nextItem = chatItems.getOrNull(index + 1)
                val showTimestamp = remember(item.ts, nextItem?.ts, itemFromPhone, nextItem?.fromPhone) {
                    nextItem == null || nextItem.fromPhone != itemFromPhone ||
                        getReadableDateSeparator(nextItem.ts) != getReadableDateSeparator(item.ts)
                }

                // Animate only the newly appended message, never recycled history rows.
                // A restrained rise + fade + scale gives the optimistic sent bubble a soft arrival.
                val isEnteringItem = enteringChatItemId == item.id
                val bubbleEntrance = remember(item.id, isEnteringItem) {
                    Animatable(if (isEnteringItem) 0.94f else 1f)
                }
                LaunchedEffect(isEnteringItem) {
                    if (isEnteringItem) {
                        bubbleEntrance.animateTo(
                            1f,
                            animationSpec = tween(240, easing = FastOutSlowInEasing)
                        )
                        if (enteringChatItemId == item.id) enteringChatItemId = null
                    }
                }

                val itemMessageIds = remember(item.id) {
                    when (item) {
                        is ChatItem.SingleMessage -> listOf(item.msg.id)
                        is ChatItem.GroupedImages -> item.messages.map { it.id }
                    }
                }
                val isItemSelected = itemMessageIds.any { selectedMessageIds.contains(it) }
                val isHighlighted = itemMessageIds.any { it == highlightedMessageId }
                val rowBackgroundColor by animateColorAsState(
                    targetValue = when {
                        isItemSelected -> PixGramONLINE.copy(alpha = 0.4f)
                        isHighlighted -> PixGramONLINE.copy(alpha = 0.22f)
                        else -> Color.Transparent
                    },
                    animationSpec = tween(if (isHighlighted) 150 else 400),
                    label = "rowBackground"
                )
                // Swipe-to-reply (Telegram/Instagram style): the bubble follows your finger a little,
                // a reply icon fades in behind it, and letting go past the threshold opens the reply
                // preview above the composer. Disabled while in multi-select mode.
                //
                // Direction mirrors the bubble's side: your own messages sit on the right, so you
                // swipe LEFT (pulling it toward the open space); the other person's messages sit on
                // the left, so you swipe RIGHT — always "pulling the bubble toward the center".
                val dragOffsetX = remember(item.id) { Animatable(0f) }
                val dragMinX = if (isMine) -90f else 0f
                val dragMaxX = if (isMine) 0f else 90f
                val dragThreshold = if (isMine) -60f else 60f

                Box(
                    modifier = Modifier
                        .animateItemPlacement(animationSpec = tween(400, easing = FastOutSlowInEasing))
                        .fillMaxWidth()
                        .graphicsLayer {
                            alpha = bubbleEntrance.value
                            scaleX = bubbleEntrance.value
                            scaleY = bubbleEntrance.value
                            translationY = (1f - bubbleEntrance.value) * 18.dp.toPx()
                        }
                        .background(rowBackgroundColor)
                        .pointerInput(item.id, isSelectionMode) {
                            detectTapGestures(
                                onLongPress = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    contextMenuForItemId = item.id
                                },
                                onTap = {
                                    if (isSelectionMode) {
                                        toggleMessageSelection(itemMessageIds)
                                    } else if (item is ChatItem.GroupedImages && item.messages.all { it.delivered }) {
                                        fullscreenGallery = item.messages.mapNotNull { it.wavBase64 }
                                        fullscreenGalleryStartIndex = 0
                                    }
                                }
                            )
                        }
                        .pointerInput(item.id, isSelectionMode) {
                            if (!isSelectionMode) {
                                var hasBuzzedThisDrag = false
                                detectHorizontalDragGestures(
                                    onDragStart = {
                                        hasBuzzedThisDrag = false
                                    },
                                    onDragEnd = {
                                        val shouldReply = if (isMine) dragOffsetX.value < dragThreshold else dragOffsetX.value > dragThreshold
                                        scope.launch {
                                            if (shouldReply) {
                                                val replyMsg = when (item) {
                                                    is ChatItem.SingleMessage -> item.msg
                                                    is ChatItem.GroupedImages -> item.messages.first()
                                                }
                                                viewModel.startReply(replyMsg)
                                            }
                                            dragOffsetX.animateTo(0f, animationSpec = tween(200))
                                        }
                                    },
                                    onDragCancel = {
                                        scope.launch { dragOffsetX.animateTo(0f, animationSpec = tween(200)) }
                                    },
                                    onHorizontalDrag = { change, dragAmount ->
                                        // Only take over from the list's own vertical scroll once the
                                        // gesture is clearly horizontal — detectHorizontalDragGestures
                                        // already does this touch-slop check before calling us, so by
                                        // the time we're here it's safe to consume.
                                        change.consume()
                                        val newVal = (dragOffsetX.value + dragAmount).coerceIn(dragMinX, dragMaxX)
                                        val crossedThreshold = if (isMine) newVal < dragThreshold else newVal > dragThreshold
                                        if (crossedThreshold && !hasBuzzedThisDrag) {
                                            hasBuzzedThisDrag = true
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        } else if (!crossedThreshold) {
                                            // Dragged back below the threshold — re-arm so crossing
                                            // it again (without lifting the finger) buzzes again.
                                            hasBuzzedThisDrag = false
                                        }
                                        scope.launch { dragOffsetX.snapTo(newVal) }
                                    }
                                )
                            }
                        }
                ) {
                    if (kotlin.math.abs(dragOffsetX.value) > 2f) {
                        Icon(
                            imageVector = Icons.Default.Reply,
                            contentDescription = "Javob berish",
                            tint = PixGramONLINE.copy(alpha = (kotlin.math.abs(dragOffsetX.value) / 60f).coerceIn(0f, 1f)),
                            modifier = Modifier
                                .align(if (isMine) Alignment.CenterEnd else Alignment.CenterStart)
                                .padding(horizontal = 6.dp)
                                .size(20.dp)
                                .let { if (isMine) it.graphicsLayer(scaleX = -1f) else it }
                        )
                    }

                    DropdownMenu(
                        expanded = contextMenuForItemId == item.id,
                        onDismissRequest = { contextMenuForItemId = null },
                        containerColor = Color(0xE61F1F1F),
                        shadowElevation = 0.dp,
                        modifier = Modifier.iosClearGlassSurface(shape = RoundedCornerShape(18.dp), elevation = 0.dp)
                    ) {
                        val representativeMsg = when (item) {
                            is ChatItem.SingleMessage -> item.msg
                            is ChatItem.GroupedImages -> item.messages.first()
                        }
                        if (item is ChatItem.SingleMessage && item.msg.type == "text") {
                            DropdownMenuItem(
                                text = { Text("Nusxalash") },
                                leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                                onClick = {
                                    clipboardManager.setText(AnnotatedString(item.msg.text))
                                    contextMenuForItemId = null
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Forward qilish") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null) },
                            onClick = {
                                forwardPickerForItem = item
                                contextMenuForItemId = null
                            }
                        )
                        if (item is ChatItem.SingleMessage && viewModel.canEditMessage(item.msg, myPhone)) {
                            DropdownMenuItem(
                                text = { Text("Tahrirlash") },
                                leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                                onClick = {
                                    viewModel.startEditingMessage(item.msg)
                                    contextMenuForItemId = null
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Tanlash") },
                            leadingIcon = { Icon(Icons.Default.CheckCircle, contentDescription = null) },
                            onClick = {
                                isSelectionMode = true
                                toggleMessageSelection(itemMessageIds)
                                contextMenuForItemId = null
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("O'chirish", color = Color(0xFFFF5555)) },
                            leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = Color(0xFFFF5555)) },
                            onClick = {
                                deleteConfirmForSingleItem = item
                                contextMenuForItemId = null
                            }
                        )
                    }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .offset { IntOffset(dragOffsetX.value.roundToInt(), 0) },
                    horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start
                ) {
                    if (isSelectionMode) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterVertically)
                                .padding(end = 6.dp)
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(if (isItemSelected) PixGramONLINE else Color.Transparent)
                                .border(1.5.dp, if (isItemSelected) PixGramONLINE else PixGramTEXT_HINT, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isItemSelected) {
                                Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
                            }
                        }
                    }
                    val isImageOnlyBubble = when (item) {
                        is ChatItem.SingleMessage -> item.msg.type == "image"
                        is ChatItem.GroupedImages -> true
                    }
                    val isStickerOnlyBubble =
                        item is ChatItem.SingleMessage && item.msg.type == "sticker"

                    if (isImageOnlyBubble) {
                        val replyRepresentative = when (item) {
                            is ChatItem.SingleMessage -> item.msg
                            is ChatItem.GroupedImages -> item.messages.first()
                        }
                        Column {
                        if (replyRepresentative.replyToId != null && replyRepresentative.replyToPreviewText != null) {
                            val targetId = replyRepresentative.replyToId
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 4.dp)
                                    .background(
                                        brush = Brush.verticalGradient(
                                            colors = listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.05f))
                                        ),
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                    .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(8.dp))
                                    .clickable {
                                        val targetIndex = chatItems.indexOfFirst { ci ->
                                            when (ci) {
                                                is ChatItem.SingleMessage -> ci.msg.id == targetId
                                                is ChatItem.GroupedImages -> ci.messages.any { it.id == targetId }
                                            }
                                        }
                                        if (targetIndex >= 0) {
                                            scope.launch {
                                                lazyListState.animateScrollToItem(targetIndex)
                                                highlightedMessageId = targetId
                                                delay(1200)
                                                if (highlightedMessageId == targetId) highlightedMessageId = null
                                            }
                                        }
                                    }
                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(2.5.dp)
                                        .height(24.dp)
                                        .background(PixGramONLINE, RoundedCornerShape(2.dp))
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (replyRepresentative.replyToIsMine) "Siz" else (partner?.name ?: "Foydalanuvchi"),
                                        color = PixGramONLINE,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = replyRepresentative.replyToPreviewText!!,
                                        color = Color.White.copy(alpha = 0.75f),
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        // Photo messages: no colored bubble box behind them — just the photo itself
                        // with rounded corners, and the time (+ delivery tick) as a small dark pill
                        // overlaid on the photo's bottom-right corner, Telegram-style.
                        Box(
                            modifier = Modifier
                                .widthIn(max = if (item is ChatItem.GroupedImages) 280.dp else 248.dp)
                                .let {
                                    // Only clip for a single plain photo. The multi-photo "fan" stack
                                    // intentionally has tilted petal cards peeking out beyond the front
                                    // card's footprint — clipping this container was cutting their
                                    // edges off (each petal card already clips/rounds itself).
                                    if (item is ChatItem.GroupedImages) it else it.clip(RoundedCornerShape(18.dp))
                                }
                        ) {
                            when (item) {
                                is ChatItem.SingleMessage -> {
                                    val msg = item.msg
                                    val decodedImage = rememberDecodedImage(msg.wavBase64)
                                    if (decodedImage != null) {
                                        Image(
                                            bitmap = decodedImage,
                                            contentDescription = "Image message",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(220.dp)
                                                .border(1.dp, PixGramIMAGE_BORDER, RoundedCornerShape(18.dp))
                                                .clickable { msg.wavBase64?.let { fullscreenGallery = listOf(it); fullscreenGalleryStartIndex = 0 } }
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(220.dp)
                                                .background(PixGramCARD),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "[Rasm yuklanmoqda...]",
                                                color = Color.White.copy(alpha = 0.6f),
                                                fontSize = 14.sp
                                            )
                                        }
                                    }
                                }
                                is ChatItem.GroupedImages -> {
                                    val groupDelivered = item.messages.all { it.delivered }
                                    if (groupDelivered) {
                                        InstagramImageGrid(
                                            messages = item.messages,
                                            onImageClick = { images, startIndex ->
                                                fullscreenGallery = images
                                                fullscreenGalleryStartIndex = startIndex
                                            }
                                        )
                                    } else {
                                        // Still sending: just show the first selected photo as a plain
                                        // thumbnail (no fan/stack effect, no border) — once every photo
                                        // in the group is confirmed delivered, it switches to the full
                                        // stack look above.
                                        val firstBase64 = item.messages.firstOrNull()?.wavBase64
                                        val decodedFirst = rememberDecodedImage(firstBase64)
                                        Box(
                                            modifier = Modifier
                                                .width(200.dp)
                                                .height(230.dp)
                                                .clip(RoundedCornerShape(18.dp))
                                                .background(PixGramCARD)
                                                .border(1.dp, PixGramIMAGE_BORDER, RoundedCornerShape(18.dp))
                                        ) {
                                            if (decodedFirst != null) {
                                                Image(
                                                    bitmap = decodedFirst,
                                                    contentDescription = "Image message",
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            val isDelivered = when (item) {
                                is ChatItem.SingleMessage -> item.msg.delivered
                                is ChatItem.GroupedImages -> item.messages.all { it.delivered }
                            }
                            val isRead = when (item) {
                                is ChatItem.SingleMessage -> item.msg.isRead
                                is ChatItem.GroupedImages -> item.messages.all { it.isRead }
                            }
                            Row(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(7.dp)
                                    .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = if (!isMine || isDelivered) timeString else "...",
                                    color = Color.White,
                                    fontSize = 9.sp,
                                    lineHeight = 9.sp
                                )
                                if (isMine) {
                                    if (isDelivered) {
                                        AnimatedContent(
                                            targetState = isRead,
                                            transitionSpec = {
                                                (fadeIn(tween(200)) + scaleIn(initialScale = 0.6f, animationSpec = tween(200))) togetherWith
                                                    fadeOut(tween(150))
                                            },
                                            label = "readTick"
                                        ) { read ->
                                            Icon(
                                                if (read) Icons.Default.DoneAll else Icons.Default.Done,
                                                contentDescription = if (read) "Seen" else "Sent",
                                                tint = if (read) Color(0xFF4FC3F7) else Color.White,
                                                modifier = Modifier.size(9.dp)
                                            )
                                        }
                                    } else {
                                        CircularProgressIndicator(
                                            color = Color.White,
                                            strokeWidth = 1.dp,
                                            modifier = Modifier.size(7.dp)
                                        )
                                    }
                                }
                            }
                        }
                        }
                    } else {
                    Box(
                        modifier = Modifier
                            .widthIn(max = 290.dp)
                            .then(
                                if (isStickerOnlyBubble) {
                                    Modifier
                                } else {
                                    Modifier
                                        .background(
                                            brush = if (isMine) IOSSentBubbleBrush else SolidColor(IOSBubbleIn),
                                            shape = RoundedCornerShape(
                                                topStart = 19.dp,
                                                topEnd = 19.dp,
                                                bottomStart = if (isMine) 19.dp else 5.dp,
                                                bottomEnd = if (isMine) 5.dp else 19.dp
                                            )
                                        )
                                        .padding(horizontal = 10.dp, vertical = 7.dp)
                                }
                            )
                    ) {
                        Column {
                            when (item) {
                                is ChatItem.SingleMessage -> {
                                    val msg = item.msg
                                    if (msg.replyToId != null && msg.replyToPreviewText != null) {
                                        val targetId = msg.replyToId
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(bottom = 4.dp)
                                                .background(
                                                    brush = Brush.verticalGradient(
                                                        colors = listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.05f))
                                                    ),
                                                    shape = RoundedCornerShape(8.dp)
                                                )
                                                .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(8.dp))
                                                .clickable {
                                                    val targetIndex = chatItems.indexOfFirst { ci ->
                                                        when (ci) {
                                                            is ChatItem.SingleMessage -> ci.msg.id == targetId
                                                            is ChatItem.GroupedImages -> ci.messages.any { it.id == targetId }
                                                        }
                                                    }
                                                    if (targetIndex >= 0) {
                                                        scope.launch {
                                                            lazyListState.animateScrollToItem(targetIndex)
                                                            highlightedMessageId = targetId
                                                            delay(1200)
                                                            if (highlightedMessageId == targetId) highlightedMessageId = null
                                                        }
                                                    }
                                                }
                                                .padding(start = 8.dp, top = 4.dp, bottom = 4.dp, end = 6.dp)
                                        ) {
                                            Text(
                                                text = if (msg.replyToIsMine) "Siz" else (partner?.name ?: "Foydalanuvchi"),
                                                color = PixGramONLINE,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = msg.replyToPreviewText,
                                                color = Color.White.copy(alpha = 0.75f),
                                                fontSize = 12.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    if (msg.type == "voice") {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            val isPlaying = isPlayingId == msg.id
                                            IconButton(
                                                onClick = {
                                                    msg.wavBase64?.let {
                                                        viewModel.playRecordedVoice(msg.id, it)
                                                    }
                                                },
                                                modifier = Modifier
                                                    .size(36.dp)
                                                    .background(Color.White.copy(alpha = 0.2f), CircleShape)
                                            ) {
                                                Icon(
                                                    if (isPlaying) Icons.Default.Close else Icons.Default.PlayArrow,
                                                    contentDescription = "Play voice audio",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }

                                            Spacer(modifier = Modifier.width(8.dp))

                                            // Real waveform: uses this specific recording's actual captured
                                            // amplitude pattern when available (messages sent after this
                                            // feature shipped); older messages fall back to a fixed pattern
                                            // derived from the message id so it's at least stable/consistent
                                            // rather than blank.
                                            val bars = remember(msg.id, msg.waveformData) {
                                                msg.waveformData?.split(",")?.mapNotNull { it.trim().toIntOrNull() }
                                                    ?.takeIf { it.isNotEmpty() }
                                                    ?: run {
                                                        val seed = msg.id.hashCode()
                                                        List(40) { idx -> 4 + ((seed + idx * 37) % 24).let { if (it < 0) it + 24 else it } }
                                                    }
                                            }
                                            val progress = if (isPlaying) playbackProgress else 0f
                                            val playbackWave = if (isPlaying) {
                                                val motion = rememberInfiniteTransition(label = "sentVoiceWater")
                                                motion.animateFloat(
                                                    initialValue = 0.82f,
                                                    targetValue = 1.18f,
                                                    animationSpec = infiniteRepeatable(
                                                        animation = tween(520, easing = LinearEasing),
                                                        repeatMode = RepeatMode.Reverse
                                                    ),
                                                    label = "sentVoiceWaveScale"
                                                ).value
                                            } else 1f
                                            Row(
                                                modifier = Modifier.height(34.dp),
                                                horizontalArrangement = Arrangement.spacedBy(1.5.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                bars.forEachIndexed { idx, level ->
                                                    val isPlayed = isPlaying && (idx.toFloat() / bars.size) < progress
                                                    val water = if (isPlaying) playbackWave else 1f
                                                    Box(
                                                        modifier = Modifier
                                                            .size(2.dp, (level * water).coerceIn(2f, 30f).dp)
                                                            .background(
                                                                Color.White.copy(alpha = if (isPlayed) 1f else 0.52f),
                                                                RoundedCornerShape(2.dp)
                                                            )
                                                    )
                                                }
                                            }

                                            Spacer(modifier = Modifier.width(8.dp))

                                            val calculatedDurationMin = msg.duration.toInt()
                                            Text(
                                                text = "${calculatedDurationMin}s",
                                                color = Color.White.copy(alpha = 0.6f),
                                                fontSize = 11.sp
                                            )
                                        }
                                    } else if (msg.type == "video") {
                                        val payload = remember(msg.text) {
                                            try { org.json.JSONObject(msg.text) } catch (e: Exception) { null }
                                        }
                                        val fileId = payload?.optString("file_id") ?: ""
                                        val fileName = payload?.optString("file_name") ?: "video.mp4"
                                        val durationSec = payload?.optInt("duration_sec") ?: 0
                                        val thumbB64 = payload?.optString("thumbnail_b64")
                                        // Use the shared bounded background decoder; decoding a video
                                        // thumbnail inside remember ran BitmapFactory on the UI thread.
                                        val thumb = rememberDecodedImage(thumbB64)
                                        val progressKey = "dl_${msg.id}"
                                        val dlProgress = fileUploadProgress[progressKey]
                                        val videoScope = rememberCoroutineScope()
                                        Box(
                                            modifier = Modifier
                                                .size(200.dp, 230.dp)
                                                .clip(RoundedCornerShape(18.dp))
                                                .background(Color.Black)
                                                .clickable(enabled = dlProgress == null) {
                                                    videoScope.launch {
                                                        val file = viewModel.downloadFileWithProgress(fileId, fileName, progressKey)
                                                        if (file != null) {
                                                            inAppVideoPlayerPath = file.absolutePath
                                                        } else {
                                                            android.widget.Toast.makeText(context, "Video yuklanmadi", android.widget.Toast.LENGTH_SHORT).show()
                                                        }
                                                    }
                                                }
                                        ) {
                                            if (thumb != null) {
                                                Image(bitmap = thumb, contentDescription = "Video", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                            }
                                            if (dlProgress != null) {
                                                Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
                                                    CircularProgressIndicator(progress = dlProgress, color = Color.White, modifier = Modifier.size(40.dp))
                                                }
                                            } else {
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.Center)
                                                        .size(48.dp)
                                                        .background(Color.Black.copy(alpha = 0.45f), CircleShape),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(Icons.Default.PlayArrow, contentDescription = "Play", tint = Color.White, modifier = Modifier.size(28.dp))
                                                }
                                            }
                                            Text(
                                                text = "${durationSec / 60}:${(durationSec % 60).toString().padStart(2, '0')}",
                                                color = Color.White,
                                                fontSize = 11.sp,
                                                modifier = Modifier
                                                    .align(Alignment.BottomStart)
                                                    .padding(8.dp)
                                                    .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    } else if (msg.type == "file") {
                                        val payload = remember(msg.text) {
                                            try { org.json.JSONObject(msg.text) } catch (e: Exception) { null }
                                        }
                                        val fileId = payload?.optString("file_id") ?: ""
                                        val fileName = payload?.optString("file_name") ?: "fayl"
                                        val sizeBytes = payload?.optLong("size_bytes") ?: 0L
                                        val progressKey = "dl_${msg.id}"
                                        val dlProgress = fileUploadProgress[progressKey]
                                        val fileScope = rememberCoroutineScope()
                                        Row(
                                            modifier = Modifier
                                                .widthIn(min = 160.dp, max = 240.dp)
                                                .clickable(enabled = dlProgress == null) {
                                                    fileScope.launch {
                                                        val file = viewModel.downloadFileWithProgress(fileId, fileName, progressKey)
                                                        if (file != null) {
                                                            try {
                                                                val uri = androidx.core.content.FileProvider.getUriForFile(
                                                                    context, "${context.packageName}.fileprovider", file
                                                                )
                                                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                                                    setDataAndType(uri, context.contentResolver.getType(uri) ?: "*/*")
                                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                                }
                                                                context.startActivity(intent)
                                                            } catch (e: Exception) {
                                                                android.widget.Toast.makeText(context, "Faylni ochib bo'lmadi", android.widget.Toast.LENGTH_SHORT).show()
                                                            }
                                                        } else {
                                                            android.widget.Toast.makeText(context, "Fayl yuklanmadi", android.widget.Toast.LENGTH_SHORT).show()
                                                        }
                                                    }
                                                }
                                                .padding(horizontal = 4.dp, vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (dlProgress != null) {
                                                CircularProgressIndicator(progress = dlProgress, color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                                            } else {
                                                Icon(Icons.Default.InsertDriveFile, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Column {
                                                Text(fileName, color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text(
                                                    "${(sizeBytes / 1024f / 1024f).let { "%.1f".format(it) }} MB",
                                                    color = Color.White.copy(alpha = 0.6f), fontSize = 10.sp
                                                )
                                            }
                                        }
                                    } else if (msg.type == "sticker") {
                                        Text(
                                            text = msg.text,
                                            color = Color.White,
                                            fontSize = 66.sp,
                                            lineHeight = 72.sp,
                                            modifier = Modifier.padding(vertical = 1.dp)
                                        )
                                    } else {
                                        Text(
                                            text = msg.text,
                                            color = Color.White,
                                            fontSize = 16.sp,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                is ChatItem.GroupedImages -> {
                                    // unreachable here (isImageOnlyBubble handles all GroupedImages), kept
                                    // only so the `when` remains exhaustive.
                                }
                            }

                            val isDelivered = when (item) {
                                is ChatItem.SingleMessage -> item.msg.delivered
                                is ChatItem.GroupedImages -> item.messages.all { it.delivered }
                            }
                            val isRead = when (item) {
                                is ChatItem.SingleMessage -> item.msg.isRead
                                is ChatItem.GroupedImages -> item.messages.all { it.isRead }
                            }
                            val isEdited = when (item) {
                                is ChatItem.SingleMessage -> item.msg.isEdited
                                is ChatItem.GroupedImages -> false
                            }
                            if (showTimestamp || !isDelivered) {
                                Spacer(modifier = Modifier.height(1.dp))

                                Row(
                                    modifier = Modifier.align(Alignment.End),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    if (isEdited && (!isMine || isDelivered)) {
                                        Text(
                                            text = "tahrirlangan",
                                            color = if (isMine) Color.White.copy(alpha = 0.7f) else PixGramTEXT_DIM,
                                            fontSize = 11.sp,
                                            fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                                            lineHeight = 12.sp
                                        )
                                    }
                                    if (!isMine || isDelivered) {
                                        Text(
                                            text = timeString,
                                            color = if (isMine) Color.White.copy(alpha = 0.7f) else PixGramTEXT_DIM,
                                            fontSize = 11.sp,
                                            lineHeight = 12.sp
                                        )
                                    }
                                    if (isMine) {
                                        if (isDelivered) {
                                            AnimatedContent(
                                                targetState = isRead,
                                                transitionSpec = {
                                                    (fadeIn(tween(200)) + scaleIn(initialScale = 0.6f, animationSpec = tween(200))) togetherWith
                                                        fadeOut(tween(150))
                                                },
                                                label = "readTick"
                                            ) { read ->
                                                Icon(
                                                    if (read) Icons.Default.DoneAll else Icons.Default.Done,
                                                    contentDescription = if (read) "Seen" else "Sent",
                                                    tint = if (read) Color(0xFF4FC3F7) else Color.White.copy(alpha = 0.8f),
                                                    modifier = Modifier.size(13.dp)
                                                )
                                            }
                                        } else {
                                            CircularProgressIndicator(
                                                color = Color.White,
                                                strokeWidth = 1.dp,
                                                modifier = Modifier.size(9.dp)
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
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .imePadding()
                .offset(y = 92.dp)
        ) {
        // Soft fade is painted BEHIND the composer. Keep the composer itself clear.
        // Deep fade overlay sits over the scrolling messages but UNDER the composer.
        // Messages visually sink into this dark zone as they approach the input bar.
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(208.dp)
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color.Transparent,
                            0.18f to Color.Black.copy(alpha = 0.06f),
                            0.48f to Color.Black.copy(alpha = 0.32f),
                            0.74f to Color.Black.copy(alpha = 0.72f),
                            1.0f to Color.Black.copy(alpha = 0.94f)
                        )
                    )
                )
        )

        // CHAT BOTTOM BAR AND VOICE CONTROLS
        if (partner?.name == "Delete Account" || partner?.username.isNullOrEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth().wrapContentHeight().padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                    Text(
                        text = "Siz bu foydalanuvchiga xabar yubora olmaysiz, chunki hisob o'chirilgan.",
                        color = PixGramTEXT_DIM,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center
                    )
                    Button(
                        onClick = { viewModel.deleteCurrentChat() },
                        colors = ButtonDefaults.buttonColors(containerColor = PixGramERROR_TEXT),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("delete_chat_button")
                    ) {
                        Text("Chatni o'chirish", color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                }
        } else if (isBlockedNow) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 34.dp, vertical = 8.dp)
                    .iosGlassSurface(shape = RoundedCornerShape(18.dp), elevation = 1.dp)
                    .clickable { viewModel.toggleBlockCurrentPartner() }
                    .padding(horizontal = 18.dp, vertical = 11.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("Blokdan chiqarish", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        } else {
            Column(modifier = Modifier.fillMaxWidth().wrapContentHeight().padding(horizontal = 8.dp, vertical = 4.dp)) {
                    if (editingMessage != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp)
                                .background(PixGramCARD, RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = null, tint = PixGramONLINE, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Xabarni tahrirlash",
                                color = PixGramONLINE,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { viewModel.cancelEditingMessage() }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "Bekor qilish", tint = PixGramTEXT_DIM, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    val currentReply = replyingTo
                    if (currentReply != null && editingMessage == null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 5.dp, vertical = 0.dp)
                                .padding(bottom = 8.dp)
                                .clip(RoundedCornerShape(15.dp))
                                .background(Color.White.copy(alpha = 0.055f), RoundedCornerShape(15.dp))
                                .border(0.8.dp, Color.White.copy(alpha = 0.13f), RoundedCornerShape(15.dp))
                                .padding(start = 11.dp, end = 7.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(36.dp)
                                    .background(
                                        Brush.verticalGradient(listOf(PixGramONLINE, PixGramONLINE.copy(alpha = 0.35f))),
                                        RoundedCornerShape(3.dp)
                                    )
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "JAVOB",
                                    color = PixGramONLINE,
                                    fontSize = 9.sp,
                                    letterSpacing = 1.1.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (currentReply.fromPhone == myPhone) "Sizga" else (partner?.name ?: "Foydalanuvchi"),
                                    color = Color.White.copy(alpha = 0.92f),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = when (currentReply.type) {
                                        "image" -> "\uD83D\uDCF7 Rasm"
                                        "voice" -> "\uD83C\uDFA4 Ovozli xabar"
                                        else -> currentReply.text.ifBlank { "Xabar" }
                                    },
                                    color = Color.White.copy(alpha = 0.62f),
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { viewModel.cancelReply() },
                                modifier = Modifier.size(32.dp).iosClearGlassSurface(shape = CircleShape, elevation = 0.dp)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Javobni bekor qilish", tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(15.dp))
                            }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .offset(y = 4.dp)
                            .padding(horizontal = 9.dp)
                            .heightIn(min = 56.dp)
                            .clip(RoundedCornerShape(26.dp))
                            .background(Color.White.copy(alpha = 0.018f), RoundedCornerShape(26.dp))
                            .border(
                                width = 0.7.dp,
                                brush = Brush.verticalGradient(
                                    listOf(Color.White.copy(alpha = 0.20f), Color.White.copy(alpha = 0.035f))
                                ),
                                shape = RoundedCornerShape(26.dp)
                            )
                            .padding(horizontal = 6.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isRecording) {
                            // Active recording overlay Panel
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp, max = 48.dp)
                                    .background(Color.White.copy(alpha = 0.045f), RoundedCornerShape(22.dp))
                                    .padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // TRASH / CANCEL ZONE — starts as a faint, semi-transparent "ghost"
                                // icon (a visual hint that dragging here cancels, like Telegram) and
                                // smoothly solidifies + grows as you drag closer to the threshold;
                                // tapping it directly also cancels immediately at any time.
                                val cancelDragProgress = (kotlin.math.abs(micDragOffsetX.value) / 100f).coerceIn(0f, 1f)
                                val trashScale by animateFloatAsState(
                                    targetValue = 1f + cancelDragProgress * 0.35f,
                                    label = "trashScale"
                                )
                                IconButton(
                                    onClick = { viewModel.cancelAudioRecording() },
                                    modifier = Modifier
                                        .size(36.dp)
                                        .graphicsLayer { scaleX = trashScale; scaleY = trashScale }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = "Cancel recording",
                                        tint = if (isArmedToCancelRecording) {
                                            Color(0xFFFF4444)
                                        } else {
                                            PixGramERROR_TEXT.copy(alpha = 0.35f + cancelDragProgress * 0.65f)
                                        }
                                    )
                                }
                                
                                Spacer(modifier = Modifier.width(8.dp))

                                // Live water-like waveform: captured mic levels plus a travelling phase.
                                val recordingWave = rememberInfiniteTransition(label = "recordingWaterWave")
                                val wavePhase by recordingWave.animateFloat(
                                    initialValue = 0f,
                                    targetValue = (Math.PI * 2.0).toFloat(),
                                    animationSpec = infiniteRepeatable(
                                        animation = tween(920, easing = LinearEasing),
                                        repeatMode = RepeatMode.Restart
                                    ),
                                    label = "recordingWavePhase"
                                )
                                Row(
                                    modifier = Modifier.weight(1f).height(34.dp),
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    waves.forEachIndexed { index, amplitudeValue ->
                                        val water = 0.58f + 0.42f * kotlin.math.abs(kotlin.math.sin(wavePhase + index * 0.42f))
                                        Box(
                                            modifier = Modifier
                                                .size(2.5.dp, (amplitudeValue * water).coerceIn(3f, 28f).dp)
                                                .background(Color(0xFFB8DFFF).copy(alpha = 0.70f + water * 0.25f), RoundedCornerShape(3.dp))
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(8.dp))

                                val min = recDuration / 600
                                val sec = (recDuration / 10) % 60
                                if (isArmedToCancelRecording) {
                                    Text(
                                        text = "Bekor qilish uchun qo'yib yuboring",
                                        color = Color(0xFFFF4444),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                } else {
                                    Text(
                                        text = String.format("%d:%02d", min, sec),
                                        color = Color.White,
                                        fontSize = 14.sp
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    if (recDuration <= 20) {
                                        Text(
                                            text = "◀ suring, bekor qilish uchun",
                                            color = Color.White.copy(alpha = (0.5f - cancelDragProgress * 0.5f).coerceIn(0f, 0.5f)),
                                            fontSize = 10.sp
                                        )
                                    }
                                }
                            }
                        } else {
                        // Modern compact composer: tighter corners, thinner border, and no reliance on
                        // the default Material TextField (whose built-in min-height/padding was making
                        // the whole bar look bulky) — a BasicTextField keeps just the padding we set.
                        // iOS-style "water glass" look: a soft translucent white gradient over the dark
                        // background plus a faint light border reads as frosted glass without needing a
                        // true backdrop blur (which Compose can't cheaply do across all Android versions).
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 1.dp, horizontal = 4.dp)
                        ) {
                            if (attachedImageUris.isNotEmpty()) {
                                androidx.compose.foundation.lazy.LazyRow(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    items(attachedImageUris) { uri ->
                                        val thumbnailBitmap = rememberUriImage(uri)
                                        val isCompressing = compressingImageUris.contains(uri)
                                        Box(
                                            modifier = Modifier
                                                .size(52.dp)
                                                .clip(RoundedCornerShape(11.dp))
                                                .background(Color.Black.copy(alpha = 0.3f))
                                                .border(1.dp, PixGramIMAGE_BORDER, RoundedCornerShape(11.dp))
                                        ) {
                                            if (thumbnailBitmap != null) {
                                                Image(
                                                    bitmap = thumbnailBitmap,
                                                    contentDescription = "Attached thumbnail",
                                                    modifier = Modifier.fillMaxSize(),
                                                    contentScale = ContentScale.Crop
                                                )
                                            } else {
                                                Box(
                                                    modifier = Modifier.fillMaxSize(),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    CircularProgressIndicator(
                                                        color = PixGramONLINE,
                                                        strokeWidth = 2.dp,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                }
                                            }

                                            // Still preparing (compressing) this photo in the background —
                                            // a dim overlay + small spinner shows it's not "send-ready" yet,
                                            // even though the raw thumbnail preview above is already visible.
                                            if (isCompressing) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .background(Color.Black.copy(alpha = 0.35f)),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    CircularProgressIndicator(
                                                        color = Color.White,
                                                        strokeWidth = 2.dp,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                            
                                            // Close / Delete Badge button
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(3.dp)
                                                    .size(16.dp)
                                                    .background(Color.Black.copy(alpha = 0.65f), CircleShape)
                                                    .clickable { viewModel.removeAttachedImage(uri) },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Close,
                                                    contentDescription = "Remove attached image",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(11.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (pendingFiles.isNotEmpty()) {
                                androidx.compose.foundation.lazy.LazyRow(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    items(pendingFiles, key = { it.uri.toString() }) { attachment ->
                                        val progressKey = "${attachment.fileName}_${attachment.sizeBytes}"
                                        val uploadProgress = fileUploadProgress[progressKey]
                                        if (attachment.isVideo) {
                                            Box(
                                                modifier = Modifier
                                                    .size(52.dp)
                                                    .clip(RoundedCornerShape(11.dp))
                                                    .background(Color.Black.copy(alpha = 0.3f))
                                                    .border(1.dp, PixGramIMAGE_BORDER, RoundedCornerShape(11.dp))
                                            ) {
                                                val thumb = rememberDecodedImage(attachment.thumbnailBase64)
                                                if (thumb != null) {
                                                    Image(bitmap = thumb, contentDescription = "Video thumbnail", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                                }
                                                Text(
                                                    text = "${attachment.durationSec / 60}:${(attachment.durationSec % 60).toString().padStart(2, '0')}",
                                                    color = Color.White,
                                                    fontSize = 9.sp,
                                                    modifier = Modifier
                                                        .align(Alignment.BottomStart)
                                                        .padding(3.dp)
                                                        .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                                                        .padding(horizontal = 3.dp, vertical = 1.dp)
                                                )
                                                if (uploadProgress != null) {
                                                    Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                                                        CircularProgressIndicator(progress = uploadProgress, color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                                                    }
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .padding(3.dp)
                                                        .size(16.dp)
                                                        .background(Color.Black.copy(alpha = 0.65f), CircleShape)
                                                        .clickable { viewModel.removePendingFileAttachment(attachment.uri) },
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(Icons.Default.Close, contentDescription = "Remove", tint = Color.White, modifier = Modifier.size(11.dp))
                                                }
                                            }
                                        } else {
                                            Box(
                                                modifier = Modifier
                                                    .height(52.dp)
                                                    .widthIn(min = 120.dp, max = 180.dp)
                                                    .clip(RoundedCornerShape(11.dp))
                                                    .background(PixGramCARD)
                                                    .border(1.dp, PixGramIMAGE_BORDER, RoundedCornerShape(11.dp))
                                                    .padding(8.dp)
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    if (uploadProgress != null) {
                                                        CircularProgressIndicator(progress = uploadProgress, color = PixGramONLINE, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                                                    } else {
                                                        Icon(Icons.Default.InsertDriveFile, contentDescription = null, tint = PixGramONLINE, modifier = Modifier.size(24.dp))
                                                    }
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Column {
                                                        Text(attachment.fileName, color = Color.White, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                        Text(
                                                            "${(attachment.sizeBytes / 1024f / 1024f).let { "%.1f".format(it) }} MB",
                                                            color = PixGramTEXT_DIM, fontSize = 9.sp
                                                        )
                                                    }
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .size(16.dp)
                                                        .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                                                        .clickable { viewModel.removePendingFileAttachment(attachment.uri) },
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(Icons.Default.Close, contentDescription = "Remove", tint = Color.White, modifier = Modifier.size(10.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 2.dp, vertical = 1.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box {
                                    IconButton(
                                        onClick = { showAttachMenu = true },
                                        modifier = Modifier
                                            .size(38.dp)
                                            .shadow(2.dp, CircleShape, clip = false)
                                            .clip(CircleShape)
                                            .background(Color.White.copy(alpha = 0.075f))
                                            .border(0.8.dp, Color.White.copy(alpha = 0.13f), CircleShape)
                                            .testTag("attachment_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.AttachFile,
                                            contentDescription = "Biriktirish",
                                            tint = Color(0xFF8FC7FF),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = showAttachMenu,
                                        onDismissRequest = { showAttachMenu = false },
                                        containerColor = Color(0xE61F1F1F),
                                        shadowElevation = 0.dp,
                                        modifier = Modifier.iosGlassSurface(shape = RoundedCornerShape(18.dp), elevation = 0.dp)
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("Surat & Video") },
                                            leadingIcon = { Icon(Icons.Default.PhotoLibrary, contentDescription = null) },
                                            onClick = {
                                                showAttachMenu = false
                                                mediaPickerLauncher.launch(
                                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                                )
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Clipboarddan rasm") },
                                            leadingIcon = { Icon(Icons.Default.ContentPaste, contentDescription = null) },
                                            onClick = {
                                                showAttachMenu = false
                                                val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                                                    as? android.content.ClipboardManager
                                                val clip = clipboard?.primaryClip
                                                val imageUris = clip?.let { clipData ->
                                                    (0 until clipData.itemCount).mapNotNull { index ->
                                                        val clipItem = clipData.getItemAt(index)
                                                        val uriFromText = clipItem.text?.toString()?.trim()?.let { raw ->
                                                            runCatching { Uri.parse(raw) }.getOrNull()?.takeIf {
                                                                it.scheme == "content" || it.scheme == "file"
                                                            }
                                                        }
                                                        val candidate = clipItem.uri ?: clipItem.intent?.data ?: uriFromText
                                                        val mime = candidate?.let { context.contentResolver.getType(it) }
                                                        candidate?.takeIf {
                                                            clipData.description.hasMimeType("image/*") ||
                                                                mime?.startsWith("image/") == true
                                                        }
                                                    }.distinct()
                                                }.orEmpty()
                                                if (imageUris.isNotEmpty()) {
                                                    viewModel.attachImages(imageUris)
                                                } else {
                                                    android.widget.Toast.makeText(
                                                        context,
                                                        "Clipboardda yuboriladigan rasm topilmadi",
                                                        android.widget.Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Fayl") },
                                            leadingIcon = { Icon(Icons.Default.InsertDriveFile, contentDescription = null) },
                                            onClick = {
                                                showAttachMenu = false
                                                filePickerLauncher.launch("*/*")
                                            }
                                        )
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(horizontal = 5.dp, vertical = 3.dp)
                                ) {
                                    ChatMessageField(viewModel)
                                }
                                Box {
                                    Box(
                                        modifier = Modifier
                                            .size(42.dp)
                                            .clip(CircleShape)
                                            .clickable { showStickerPicker = true }
                                            .testTag("sticker_picker_button"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Default.EmojiEmotions,
                                            contentDescription = "Stikerlar",
                                            tint = Color.White.copy(alpha = 0.90f),
                                            modifier = Modifier.size(31.dp)
                                        )
                                    }
                                    if (showStickerPicker) {
                                        StickerPickerSheet(
                                            ownerKey = myPhone,
                                            onDismiss = { showStickerPicker = false },
                                            onStickerSelected = { sticker ->
                                                showStickerPicker = false
                                                viewModel.sendStickerMessage(sticker)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    // MIC AND SUBMIT ACTIONS. Only the text-present boolean is collected by this
                    // parent; the actual draft is isolated in ChatMessageField below.
                    val hasMessageOrImage = inputHasText || attachedImageUris.isNotEmpty() || pendingFiles.isNotEmpty()

                    if (hasMessageOrImage && !isRecording) {
                        Box(
                            modifier = Modifier.size(48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            IconButton(
                                onClick = {
                                    if (editingMessage != null) viewModel.submitEditedMessage() else viewModel.sendMessage()
                                },
                                modifier = Modifier
                                    .size(44.dp)
                                    .shadow(3.dp, CircleShape, clip = false)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(Color(0xFF72BCFF), Color(0xFF168BFA), Color(0xFF0872DE))
                                        )
                                    )
                                    .border(
                                        0.8.dp,
                                        Brush.verticalGradient(
                                            listOf(Color.White.copy(alpha = 0.48f), Color.White.copy(alpha = 0.06f))
                                        ),
                                        CircleShape
                                    )
                                    .testTag("send_button")
                            ) {
                                Icon(Icons.Default.ArrowUpward, contentDescription = "Yuborish", tint = Color.White, modifier = Modifier.size(24.dp))
                            }
                        }
                    } else {
                        // Press-and-hold to record (WhatsApp/Telegram style): recording starts the
                        // instant you touch down — not after a full tap, and not only once a drag is
                        // recognized (detectDragGestures's onDragStart only fires after the finger has
                        // already moved past touch-slop, so a plain press-and-hold without moving used
                        // to never actually start a recording via that path; only the separate tap
                        // handler did, making this feel like tap-to-toggle instead of press-and-hold).
                        // A single low-level pointer loop here replaces both old handlers.
                        Box(
                            modifier = Modifier
                                .size(48.dp), // fixed slot: recording cannot resize the composer
                            contentAlignment = Alignment.Center
                        ) {
                            // Continuous "breathing" ring while actively recording — this, plus the
                            // instant press-scale below, is what was missing: the button used to
                            // just flip color with zero tactile animation, which is why it felt
                            // "not native" compared to Telegram.
                            if (isRecording) {
                                val pulseTransition = rememberInfiniteTransition(label = "micPulse")
                                val pulseScale by pulseTransition.animateFloat(
                                    initialValue = 1f,
                                    targetValue = 1.55f,
                                    animationSpec = infiniteRepeatable(
                                        animation = tween(1100, easing = FastOutSlowInEasing),
                                        repeatMode = RepeatMode.Restart
                                    ),
                                    label = "micPulseScale"
                                )
                                val pulseAlpha by pulseTransition.animateFloat(
                                    initialValue = 0.35f,
                                    targetValue = 0f,
                                    animationSpec = infiniteRepeatable(
                                        animation = tween(1100, easing = FastOutSlowInEasing),
                                        repeatMode = RepeatMode.Restart
                                    ),
                                    label = "micPulseAlpha"
                                )
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .graphicsLayer { scaleX = pulseScale; scaleY = pulseScale; alpha = pulseAlpha }
                                        .clip(CircleShape)
                                        .background(Color(0xFFCC2222))
                                )
                            }

                        // Press-and-hold to record (WhatsApp/Telegram style): recording starts the
                        // instant you touch down — not after a full tap, and not only once a drag is
                        // recognized (detectDragGestures's onDragStart only fires after the finger has
                        // already moved past touch-slop, so a plain press-and-hold without moving used
                        // to never actually start a recording via that path; only the separate tap
                        // handler did, making this feel like tap-to-toggle instead of press-and-hold).
                        // A single low-level pointer loop here replaces both old handlers.
                        val micPressScale = remember { Animatable(1f) }
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .graphicsLayer { scaleX = micPressScale.value; scaleY = micPressScale.value }
                                .shadow(3.dp, CircleShape, clip = false)
                                .clip(CircleShape)
                                .background(
                                    if (isRecording) {
                                        Brush.verticalGradient(listOf(Color(0xFFFF7777), Color(0xFFC51D2A)))
                                    } else {
                                        Brush.verticalGradient(listOf(Color(0xFF72BCFF), Color(0xFF168BFA), Color(0xFF0872DE)))
                                    }
                                )
                                .border(
                                    0.8.dp,
                                    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.48f), Color.White.copy(alpha = 0.06f))),
                                    CircleShape
                                )
                                .offset { IntOffset(micDragOffsetX.value.roundToInt(), 0) }
                                .pointerInput(Unit) {
                                    // PointerInputScope is already a Density receiver, so keep
                                    // gesture thresholds local and avoid a composition-local lookup.
                                    val micCancelThresholdPx = 100.dp.toPx()
                                    val micMaxDragPx = 140.dp.toPx()
                                    val micLockThresholdPx = 150.dp.toPx()
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)

                                        // Instant tactile feedback the moment the finger touches down —
                                        // before the permission check or MediaRecorder init (which can
                                        // take 100-300ms on some devices) even run. This is what makes
                                        // the button feel responsive right away instead of lagging.
                                        scope.launch {
                                            micPressScale.animateTo(1.18f, animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessHigh))
                                        }

                                        val isGranted = androidx.core.content.ContextCompat.checkSelfPermission(
                                            context,
                                            android.Manifest.permission.RECORD_AUDIO
                                        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                                        if (!isGranted) {
                                            recordAudioPermissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
                                            scope.launch { micPressScale.animateTo(1f, animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy)) }
                                            return@awaitEachGesture
                                        }

                                        viewModel.startAudioRecording()
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        isArmedToCancelRecording = false
                                        var locked = false
                                        var releaseHandled = false
                                        try {
                                            while (true) {
                                                val event = awaitPointerEvent()
                                                val change = event.changes.firstOrNull { it.id == down.id } ?: break

                                                if (!change.pressed) {
                                                    // Released: cancel, submit, or leave a locked recording running.
                                                    if (isArmedToCancelRecording) {
                                                        viewModel.cancelAudioRecording()
                                                    } else if (!locked) {
                                                        viewModel.stopAndSubmitAudio()
                                                    }
                                                    releaseHandled = true
                                                    break
                                                }

                                                if (change.positionChanged()) {
                                                    val dragX = change.position.x - down.position.x
                                                    val dragY = change.position.y - down.position.y
                                                    change.consume()

                                                    if (!locked) {
                                                        val clampedX = dragX.coerceIn(-micMaxDragPx, 0f)
                                                        scope.launch { micDragOffsetX.snapTo(clampedX) }
                                                        val nowArmed = clampedX < -micCancelThresholdPx
                                                        if (nowArmed != isArmedToCancelRecording) {
                                                            isArmedToCancelRecording = nowArmed
                                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        }
                                                        if (dragY < -micLockThresholdPx) {
                                                            locked = true
                                                            viewModel.lockAudioRecording()
                                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        }
                                                    }
                                                }
                                            }
                                        } finally {
                                            // If the pointer sequence is cancelled (screen leaves, gesture
                                            // is interrupted, etc.), do not leave the microphone running.
                                            if (!releaseHandled) viewModel.cancelAudioRecording()
                                            isArmedToCancelRecording = false
                                            scope.launch {
                                                micDragOffsetX.animateTo(0f, tween(120))
                                                micPressScale.animateTo(
                                                    1f,
                                                    animationSpec = spring(
                                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                                        stiffness = Spring.StiffnessMedium
                                                    )
                                                )
                                            }
                                        }
                                    }
                                }
                                .clickable(enabled = isRecording && recordingLocked) {
                                    // Only reachable once locked (hands-free) — tapping then stops
                                    // and submits, since the press-release gesture above already
                                    // handles the normal (unlocked) start/stop/cancel flow.
                                    viewModel.stopAndSubmitAudio()
                                }
                                .testTag("mic_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Mic,
                                contentDescription = if (isRecording) "Ovoz yozilmoqda" else "Ovoz yozish",
                                tint = Color.White,
                                modifier = Modifier.size(25.dp)
                            )
                        }
                        }
                    }
                    }
                }
        }
        }
        }

        // IN-APP VIDEO PLAYER — plays downloaded videos inside PixGram (never hands off to an
        // external app), with play/pause, a seek bar, and a speed menu (0.25x/0.5x/1x/1.5x/2x).
        // Built on a raw MediaPlayer + TextureView rather than VideoView specifically because
        // VideoView doesn't expose the underlying MediaPlayer, so there's no way to call
        // setPlaybackParams() (needed for speed control) through it.
        inAppVideoPlayerPath?.let { videoPath ->
            val videoContext = LocalContext.current
            var mediaPlayer by remember(videoPath) { mutableStateOf<android.media.MediaPlayer?>(null) }
            var isVideoPlaying by remember(videoPath) { mutableStateOf(false) }
            var videoCurrentPosMs by remember(videoPath) { mutableStateOf(0) }
            var videoDurationMs by remember(videoPath) { mutableStateOf(1) }
            var playbackSpeed by remember(videoPath) { mutableStateOf(1f) }
            var showVideoSettingsMenu by remember { mutableStateOf(false) }
            var showSpeedMenu by remember { mutableStateOf(false) }
            var isSeeking by remember { mutableStateOf(false) }
            var seekPreviewMs by remember { mutableStateOf(0f) }

            DisposableEffect(videoPath) {
                onDispose {
                    try { mediaPlayer?.release() } catch (e: Exception) {}
                    mediaPlayer = null
                }
            }

            LaunchedEffect(mediaPlayer, isVideoPlaying, isSeeking) {
                while (isVideoPlaying && !isSeeking) {
                    videoCurrentPosMs = try { mediaPlayer?.currentPosition ?: 0 } catch (e: Exception) { 0 }
                    delay(200)
                }
            }

            fun formatMs(ms: Int): String {
                val totalSec = ms / 1000
                return "${totalSec / 60}:${(totalSec % 60).toString().padStart(2, '0')}"
            }

            Box(modifier = Modifier.fillMaxSize().background(Color.Black).zIndex(20f)) {
                AndroidView(
                    factory = { ctx ->
                        android.view.TextureView(ctx).apply {
                            surfaceTextureListener = object : android.view.TextureView.SurfaceTextureListener {
                                override fun onSurfaceTextureAvailable(surface: android.graphics.SurfaceTexture, width: Int, height: Int) {
                                    try {
                                        val mp = android.media.MediaPlayer()
                                        mp.setSurface(android.view.Surface(surface))
                                        mp.setDataSource(videoPath)
                                        mp.setOnPreparedListener { player ->
                                            videoDurationMs = player.duration.coerceAtLeast(1)
                                            player.start()
                                            isVideoPlaying = true
                                        }
                                        mp.setOnCompletionListener { isVideoPlaying = false }
                                        mp.prepareAsync()
                                        mediaPlayer = mp
                                    } catch (e: Exception) {
                                        android.widget.Toast.makeText(videoContext, "Videoni ochib bo'lmadi", android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                }
                                override fun onSurfaceTextureSizeChanged(surface: android.graphics.SurfaceTexture, width: Int, height: Int) {}
                                override fun onSurfaceTextureDestroyed(surface: android.graphics.SurfaceTexture): Boolean = true
                                override fun onSurfaceTextureUpdated(surface: android.graphics.SurfaceTexture) {}
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )

                // TOP BAR — back arrow + settings (Galereyaga saqlash / Tezlashtirish), replacing
                // a plain "save" icon with a settings menu that holds both actions.
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.4f))
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = {
                        try { mediaPlayer?.release() } catch (e: Exception) {}
                        mediaPlayer = null
                        inAppVideoPlayerPath = null
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Yopish", tint = Color.White)
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    Box {
                        IconButton(onClick = { showVideoSettingsMenu = true }) {
                            Icon(Icons.Default.Settings, contentDescription = "Sozlamalar", tint = Color.White)
                        }
                        DropdownMenu(
                            expanded = showVideoSettingsMenu,
                            onDismissRequest = { showVideoSettingsMenu = false },
                            containerColor = Color(0xE61F1F1F),
                            shadowElevation = 0.dp,
                            modifier = Modifier.iosGlassSurface(shape = RoundedCornerShape(18.dp), elevation = 0.dp)
                        ) {
                            DropdownMenuItem(
                                text = { Text("Galereyaga saqlash") },
                                leadingIcon = { Icon(Icons.Default.Download, contentDescription = null) },
                                onClick = {
                                    showVideoSettingsMenu = false
                                    try {
                                        val values = android.content.ContentValues().apply {
                                            put(android.provider.MediaStore.Video.Media.DISPLAY_NAME, java.io.File(videoPath).name)
                                            put(android.provider.MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                                            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                                                put(android.provider.MediaStore.Video.Media.RELATIVE_PATH, "Movies/PixGram")
                                            }
                                        }
                                        val resolver = videoContext.contentResolver
                                        val collection = android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                                        val uri = resolver.insert(collection, values)
                                        if (uri != null) {
                                            resolver.openOutputStream(uri)?.use { out ->
                                                java.io.File(videoPath).inputStream().use { it.copyTo(out) }
                                            }
                                            android.widget.Toast.makeText(videoContext, "Galereyaga saqlandi", android.widget.Toast.LENGTH_SHORT).show()
                                        }
                                    } catch (e: Exception) {
                                        android.widget.Toast.makeText(videoContext, "Saqlab bo'lmadi", android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Tezlashtirish (${playbackSpeed}x)") },
                                leadingIcon = { Icon(Icons.Default.Speed, contentDescription = null) },
                                onClick = {
                                    showVideoSettingsMenu = false
                                    showSpeedMenu = true
                                }
                            )
                        }
                        // Speed list: 0.25x and 0.5x above 1x, 1.5x and 2x below — matches the
                        // ordering asked for.
                        DropdownMenu(
                            expanded = showSpeedMenu,
                            onDismissRequest = { showSpeedMenu = false },
                            containerColor = Color(0xE61F1F1F),
                            shadowElevation = 0.dp,
                            modifier = Modifier.iosGlassSurface(shape = RoundedCornerShape(18.dp), elevation = 0.dp)
                        ) {
                            listOf(0.25f, 0.5f, 1f, 1.5f, 2f).forEach { speed ->
                                DropdownMenuItem(
                                    text = { Text("${speed}x" + if (speed == playbackSpeed) "  ✓" else "") },
                                    onClick = {
                                        playbackSpeed = speed
                                        try {
                                            mediaPlayer?.let { mp ->
                                                val wasPlaying = isVideoPlaying
                                                mp.playbackParams = mp.playbackParams.setSpeed(speed)
                                                if (wasPlaying && !mp.isPlaying) mp.start()
                                            }
                                        } catch (e: Exception) { /* some devices/formats reject certain speeds — ignore */ }
                                        showSpeedMenu = false
                                    }
                                )
                            }
                        }
                    }
                }

                // BOTTOM CONTROLS — play/pause, seek bar, elapsed/total time.
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f)))
                        )
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = {
                        val mp = mediaPlayer ?: return@IconButton
                        if (isVideoPlaying) { mp.pause(); isVideoPlaying = false } else { mp.start(); isVideoPlaying = true }
                    }) {
                        Icon(
                            if (isVideoPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = "Play/Pause",
                            tint = Color.White
                        )
                    }
                    Slider(
                        value = if (isSeeking) seekPreviewMs else videoCurrentPosMs.toFloat(),
                        valueRange = 0f..videoDurationMs.toFloat(),
                        onValueChange = {
                            isSeeking = true
                            seekPreviewMs = it
                        },
                        onValueChangeFinished = {
                            mediaPlayer?.seekTo(seekPreviewMs.toInt())
                            videoCurrentPosMs = seekPreviewMs.toInt()
                            isSeeking = false
                        },
                        colors = SliderDefaults.colors(thumbColor = PixGramONLINE, activeTrackColor = PixGramONLINE),
                        modifier = Modifier.weight(1f).padding(horizontal = 6.dp)
                    )
                    Text(
                        text = "${formatMs(if (isSeeking) seekPreviewMs.toInt() else videoCurrentPosMs)} / ${formatMs(videoDurationMs)}",
                        color = Color.White,
                        fontSize = 11.sp
                    )
                }
            }
        }

        // FULLSCREEN GALLERY VIEWER — supports single or multiple images, opens with a gentle
        // scale/fade-in "zoom closer" animation, shows the real photos (never a black placeholder),
        // and offers a bottom thumbnail strip to jump between the images in the group.
        if (fullscreenGallery != null) {
            val images = fullscreenGallery!!
            val pagerState = androidx.compose.foundation.pager.rememberPagerState(
                initialPage = fullscreenGalleryStartIndex.coerceIn(0, (images.size - 1).coerceAtLeast(0))
            ) { images.size }
            val galleryScope = rememberCoroutineScope()

            var isVisible by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { isVisible = true }
            val openAnim by animateFloatAsState(
                targetValue = if (isVisible) 1f else 0f,
                animationSpec = tween(220),
                label = "gallery_open_anim"
            )

            fun closeGallery() {
                isVisible = false
                galleryScope.launch {
                    kotlinx.coroutines.delay(160)
                    fullscreenGallery = null
                }
            }

            androidx.compose.ui.window.Dialog(
                onDismissRequest = { closeGallery() },
                properties = androidx.compose.ui.window.DialogProperties(
                    usePlatformDefaultWidth = false
                )
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                        .graphicsLayer {
                            alpha = openAnim
                            scaleX = 0.92f + 0.08f * openAnim
                            scaleY = 0.92f + 0.08f * openAnim
                        }
                ) {
                    val currentBase64 = images.getOrNull(pagerState.currentPage)
                    Column(
                        modifier = Modifier.fillMaxSize()
                    ) {
                    androidx.compose.foundation.pager.HorizontalPager(
                        state = pagerState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) { page ->
                        val base64 = images.getOrNull(page)
                        val bitmap = rememberDecodedImage(base64)

                        // Pinch-to-zoom + pan. Resets automatically whenever the pager moves to a
                        // different page (state is keyed on `page`).
                        var zoomScale by remember(page) { mutableStateOf(1f) }
                        var panX by remember(page) { mutableStateOf(0f) }
                        var panY by remember(page) { mutableStateOf(0f) }

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(page) {
                                    // Only intercept the gesture for pinch-zoom (2+ fingers) or for
                                    // panning around an already-zoomed image. With a single finger at
                                    // zoomScale == 1, we deliberately do NOT consume anything, so the
                                    // touch passes through to the parent HorizontalPager and swiping
                                    // left/right still moves to the next/previous photo.
                                    awaitEachGesture {
                                        awaitFirstDown(requireUnconsumed = false)
                                        do {
                                            val event = awaitPointerEvent()
                                            val pointerCount = event.changes.size
                                            if (pointerCount >= 2 || zoomScale > 1f) {
                                                val zoomChange = event.calculateZoom()
                                                val panChange = event.calculatePan()
                                                zoomScale = (zoomScale * zoomChange).coerceIn(1f, 5f)
                                                if (zoomScale > 1f) {
                                                    panX += panChange.x
                                                    panY += panChange.y
                                                } else {
                                                    panX = 0f
                                                    panY = 0f
                                                }
                                                event.changes.forEach { change ->
                                                    if (change.positionChanged()) change.consume()
                                                }
                                            }
                                        } while (event.changes.any { it.pressed })
                                    }
                                }
                                .pointerInput(page) {
                                    detectTapGestures(
                                        onDoubleTap = {
                                            zoomScale = if (zoomScale > 1f) 1f else 2.5f
                                            panX = 0f
                                            panY = 0f
                                        }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (bitmap != null) {
                                // Edge-to-edge: the image's width always spans the full screen width
                                // (its two vertical/parallel sides touch the screen's edges), matching
                                // how a full-format photo viewer should open — no side padding, no
                                // rounded corners like a chat bubble.
                                Image(
                                    bitmap = bitmap,
                                    contentDescription = "Fullscreen view",
                                    contentScale = ContentScale.FillWidth,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .graphicsLayer {
                                            scaleX = zoomScale
                                            scaleY = zoomScale
                                            translationX = panX
                                            translationY = panY
                                        }
                                )
                            } else {
                                CircularProgressIndicator(color = Color.White)
                            }
                        }
                    }

                    // Bottom thumbnail strip — only shown when there's more than one photo in the group
                    if (images.size > 1) {
                        androidx.compose.foundation.lazy.LazyRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(vertical = 12.dp, horizontal = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            itemsIndexed(images) { idx, thumbBase64 ->
                                val thumbBitmap = rememberDecodedImage(thumbBase64)
                                Box(
                                    modifier = Modifier
                                        .size(52.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFF1A1A1A))
                                        .border(
                                            width = if (idx == pagerState.currentPage) 2.dp else 0.dp,
                                            color = PixGramBADGE,
                                            shape = RoundedCornerShape(10.dp)
                                        )
                                        .clickable {
                                            galleryScope.launch { pagerState.animateScrollToPage(idx) }
                                        }
                                ) {
                                    if (thumbBitmap != null) {
                                        Image(
                                            bitmap = thumbBitmap,
                                            contentDescription = "Thumbnail",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }
                            }
                        }
                    }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(16.dp)
                            .align(Alignment.TopCenter),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { closeGallery() },
                            modifier = Modifier
                                .size(40.dp)
                                .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                        }

                        if (images.size > 1) {
                            Text(
                                text = "${pagerState.currentPage + 1} / ${images.size}",
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }

                        IconButton(
                            onClick = {
                                currentBase64?.let { imageBase64 ->
                                    scope.launch { saveBase64ImageToGallery(context, imageBase64) }
                                }
                            },
                            modifier = Modifier
                                .size(40.dp)
                                .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                        ) {
                            Icon(Icons.Default.Download, contentDescription = "Download to gallery", tint = Color.White)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ScreenProfileSettings(viewModel: MainViewModel) {
    val selectedLang by viewModel.selectedLanguage.collectAsState()
    val isNetworkLoading by viewModel.isNetworkLoading.collectAsState()
    
    val myName by viewModel.myName.collectAsState()
    val myUsername by viewModel.myUsername.collectAsState()
    val myPhone by viewModel.myPhone.collectAsState()
    val myBio by viewModel.myBio.collectAsState()
    val myAvatar by viewModel.myAvatar.collectAsState()

    var nameInput by remember { mutableStateOf(myName) }
    var usernameInput by remember { mutableStateOf(myUsername) }
    var bioInput by remember { mutableStateOf(myBio) }
    var avatarBase64State by remember { mutableStateOf(myAvatar ?: "") }

    LaunchedEffect(myName, myUsername, myBio, myAvatar) {
        nameInput = myName
        usernameInput = myUsername
        bioInput = myBio
        avatarBase64State = myAvatar ?: ""
    }

    val context = LocalContext.current
    var errorMsg by remember { mutableStateOf("") }
    var isAvatarProcessing by remember { mutableStateOf(false) }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) {
                isAvatarProcessing = true
                errorMsg = ""
                viewModel.compressAvatarForSettings(context, uri) { encoded ->
                    isAvatarProcessing = false
                    if (encoded.isNullOrEmpty()) {
                        errorMsg = "Rasmni tayyorlashda xatolik yuz berdi"
                    } else {
                        avatarBase64State = encoded
                    }
                }
            }
        }
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PixGramBG)
            .swipeToBack { viewModel.popScreen() }
    ) {
        // Topbar
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .iosGlassSurface(
                    shape = RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp),
                    elevation = 8.dp
                ),
            color = Color.Transparent,
            tonalElevation = 0.dp
        ) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { viewModel.popScreen() }) {
                    Icon(
                        Icons.Default.ChevronLeft,
                        contentDescription = "Back",
                        tint = PixGramBF,
                        modifier = Modifier.size(34.dp)
                    )
                }
                Text(
                    text = "Sozlamalar",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                if (isNetworkLoading) {
                    CircularProgressIndicator(
                        color = PixGramBADGE,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Profile Picture Circle
            val decoded = rememberDecodedImage(avatarBase64State)
            Box(
                modifier = Modifier
                    .size(100.dp)
                    .clip(CircleShape)
                    .border(2.dp, PixGramBADGE, CircleShape)
                    .background(PixGramCARD)
                    .clickable {
                        imagePickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                contentAlignment = Alignment.Center
            ) {
                if (decoded != null) {
                    Image(
                        bitmap = decoded,
                        contentDescription = "User Avatar",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    PixGramAvatarFallback(nameInput, Modifier.fillMaxSize())
                }
                if (isAvatarProcessing) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.42f)),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.White.copy(alpha = 0.035f))
                            .border(0.8.dp, Color.White.copy(alpha = 0.24f), CircleShape),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(bottom = 5.dp)
                                .iosClearGlassSurface(shape = RoundedCornerShape(10.dp), elevation = 0.dp)
                                .padding(horizontal = 9.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "O'zg.",
                                color = Color.White.copy(alpha = 0.94f),
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Phone display
            Text(
                text = "Telefon raqamingiz: $myPhone",
                color = PixGramTEXT_DIM,
                fontSize = 14.sp
            )

            val userId = remember(myPhone) { viewModel.getUserId(myPhone) }
            Text(
                text = "Foydalanuvchi ID: $userId",
                color = PixGramONLINE,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                modifier = Modifier.padding(top = 4.dp).testTag("settings_user_id")
            )

            Spacer(modifier = Modifier.height(20.dp))

            // Inputs card
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF171B22).copy(alpha = 0.90f), RoundedCornerShape(18.dp))
                    .border(0.9.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(18.dp)),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    val trimmedName = nameInput.trim()
                    val cleanUsername = usernameInput.trim().replace("@", "")

                    val isNameInputValid = trimmedName.length in 1..20
                    val isUsernameInputValid = cleanUsername.length in 5..15 &&
                            cleanUsername.firstOrNull()?.isLetter() == true &&
                            !cleanUsername.contains("__") &&
                            cleanUsername.all { it.isLetterOrDigit() || it == '_' }

                    Text("Ismingiz", color = PixGramTEXT_DIM, fontSize = 12.sp)
                    BasicTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
                        cursorBrush = SolidColor(PixGramBADGE),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 11.dp)
                            .testTag("settings_name_input")
                    )
                    if (!isNameInputValid && nameInput.isNotEmpty()) {
                        Text(
                            text = "Ism uzunligi 1-20 belgi bo'lishi lozim",
                            color = PixGramERROR_TEXT,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                    }

                    HorizontalDivider(color = IOSSeparator, thickness = 1.dp)
                    Spacer(modifier = Modifier.height(12.dp))

                    Text("Foydalanuvchi nomi (@)", color = PixGramTEXT_DIM, fontSize = 12.sp)
                    BasicTextField(
                        value = usernameInput,
                        onValueChange = { usernameInput = it },
                        textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
                        cursorBrush = SolidColor(PixGramBADGE),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 11.dp)
                            .testTag("settings_username_input")
                    )
                    if (!isUsernameInputValid && usernameInput.isNotEmpty()) {
                        Text(
                            text = "Foydalanuvchi nomi 5-15 belgi, harf, raqam va underscore bo'lishi, harfdan boshlanishi va double underscore bo'lmasligi lozim",
                            color = PixGramERROR_TEXT,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                    }

                    HorizontalDivider(color = IOSSeparator, thickness = 1.dp)
                    Spacer(modifier = Modifier.height(12.dp))

                    Text("Tarjimai hol (Bio)", color = PixGramTEXT_DIM, fontSize = 12.sp)
                    BasicTextField(
                        value = bioInput,
                        onValueChange = { bioInput = it },
                        textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
                        cursorBrush = SolidColor(PixGramBADGE),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 11.dp)
                            .testTag("settings_bio_input")
                    )
                }
            }

            if (errorMsg.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(text = errorMsg, color = PixGramERROR_TEXT, fontSize = 13.sp)
            }

            Spacer(modifier = Modifier.height(20.dp))

            val trimmedNameVal = nameInput.trim()
            val cleanUsernameVal = usernameInput.trim().replace("@", "")
            val isFormValid = trimmedNameVal.length in 1..20 &&
                    cleanUsernameVal.length in 5..15 &&
                    cleanUsernameVal.firstOrNull()?.isLetter() == true &&
                    !cleanUsernameVal.contains("__") &&
                    cleanUsernameVal.all { it.isLetterOrDigit() || it == '_' }

            // SAVE CHANGES
            Button(
                onClick = {
                    if (!isFormValid) {
                        errorMsg = "Kiritilgan ma'lumotlarda cheklov xatoligi bor!"
                    } else {
                        errorMsg = ""
                        viewModel.tempName.value = trimmedNameVal
                        viewModel.tempUsername.value = cleanUsernameVal
                        viewModel.tempBio.value = bioInput
                        viewModel.tempAvatarB64.value = avatarBase64State
                        viewModel.saveSettingsChanges { ok, msg ->
                            if (!ok) {
                                errorMsg = msg
                            } else {
                                viewModel.popScreen()
                            }
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.Transparent,
                    disabledContainerColor = Color.Transparent
                ),
                // Disabled both when the form itself isn't valid yet, AND while a previous save is
                // still in flight — this prevents double-tapping "Saqlash" and firing the request twice.
                enabled = isFormValid && !isNetworkLoading && !isAvatarProcessing,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .iosClearGlassSurface(shape = RoundedCornerShape(12.dp), elevation = 1.dp)
                    .testTag("settings_save_button"),
                shape = RoundedCornerShape(12.dp)
            ) {
                // While the username-availability check + server sync are actually running, show a
                // spinner in place of the label. Once everything is confirmed valid AND the server
                // has responded, the button either navigates back (success) or shows errorMsg (failure).
                if (isNetworkLoading) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp)
                    )
                } else {
                    Text(text = "SAQLASH", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // OTHER UTILITY SETTINGS TABS
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                modifier = Modifier.fillMaxWidth().iosGlassSurface(
                    shape = RoundedCornerShape(18.dp),
                    elevation = 2.dp
                ),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column {
                    // Safety and privacy link
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.pushScreen(AppScreen.SAFETY) }
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = "Security", tint = PixGramBADGE)
                        Spacer(modifier = Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Maxfiylik va Xavfsizlik", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text("Parol, 2FA sozlamalari", color = PixGramTEXT_DIM, fontSize = 12.sp)
                        }
                        Icon(Icons.Default.KeyboardArrowRight, contentDescription = "Go", tint = PixGramTEXT_DIM)
                    }

                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(IOSSeparator))

                    // Linked devices link
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.pushScreen(AppScreen.DEVICES) }
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Devices, contentDescription = "Devices", tint = PixGramBADGE)
                        Spacer(modifier = Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Faol seanslar (Devices)", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text("Bog'langan qurilmalar ro'yxati", color = PixGramTEXT_DIM, fontSize = 12.sp)
                        }
                        Icon(Icons.Default.KeyboardArrowRight, contentDescription = "Go", tint = PixGramTEXT_DIM)
                    }

                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(IOSSeparator))

                    // Keshni tozalash (Clear Cache) Link
                    var cacheClearedMessage by remember { mutableStateOf(false) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                viewModel.clearAppCache()
                                cacheClearedMessage = true
                            }
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = "Clear Cache", tint = PixGramBADGE)
                        Spacer(modifier = Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (cacheClearedMessage) "Kesh muvaffaqiyatli tozalandi!" else "Keshni tozalash (Clear Cache)",
                                color = if (cacheClearedMessage) PixGramONLINE else Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text("Vaqtinchalik yuklangan va ovozli fayllarni o'chirish", color = PixGramTEXT_DIM, fontSize = 12.sp)
                        }
                        if (cacheClearedMessage) {
                            Icon(Icons.Default.Check, contentDescription = "Done", tint = PixGramONLINE)
                        } else {
                            Icon(Icons.Default.KeyboardArrowRight, contentDescription = "Go", tint = PixGramTEXT_DIM)
                        }
                    }

                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(IOSSeparator))

                    // Hisobdan chiqish (Logout) Link — ro'yxatning eng oxirida
                    var showLogoutConfirmation by remember { mutableStateOf(false) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showLogoutConfirmation = true }
                            .padding(16.dp)
                            .testTag("settings_logout_button"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.ExitToApp, contentDescription = "Chiqish", tint = PixGramBADGE)
                        Spacer(modifier = Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Hisobdan chiqish", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text("PixGram seansidan chiqish", color = PixGramTEXT_DIM, fontSize = 12.sp)
                        }
                        Icon(Icons.Default.KeyboardArrowRight, contentDescription = "Go", tint = PixGramTEXT_DIM)
                    }

                    if (showLogoutConfirmation) {
                        androidx.compose.material3.AlertDialog(
                            onDismissRequest = { showLogoutConfirmation = false },
                            title = { Text("Hisobdan chiqasizmi?", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold) },
                            text = {
                                Text(
                                    "Hisobdan chiqsangiz, ushbu hisobning telefondagi chatlari va yozishmalari ham o'chib ketadi. Boshqa saqlangan hisoblaringizga bu ta'sir qilmaydi. Davom etasizmi?",
                                    color = PixGramTEXT_DIM,
                                    fontSize = 14.sp
                                )
                            },
                            containerColor = PixGramSIDEBAR_BG,
                            confirmButton = {
                                Button(
                                    onClick = {
                                        showLogoutConfirmation = false
                                        viewModel.logout()
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = PixGramERROR_TEXT)
                                ) {
                                    Text("Davom etish", color = Color.White, fontWeight = FontWeight.SemiBold)
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = { showLogoutConfirmation = false }) {
                                    Text("Bekor qilish", color = Color.White)
                                }
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
fun ScreenSecurityPrivacy(viewModel: MainViewModel) {
    val my2fa by viewModel.my2FA.collectAsState()
    val isPasscodeActive by viewModel.isPasscodeActive.collectAsState()

    var editing2FA by remember { mutableStateOf(false) }
    var password2FAInput by remember { mutableStateOf(my2fa) }
    
    var editingPasscode by remember { mutableStateOf(false) }
    var passcodeLockInput by remember { mutableStateOf("") }
    
    var localErrorStr by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PixGramBG)
            .swipeToBack { viewModel.popScreen() }
    ) {
        // Header
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .iosGlassSurface(
                    shape = RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp),
                    elevation = 8.dp
                ),
            color = Color.Transparent,
            tonalElevation = 0.dp
        ) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { viewModel.popScreen() }) {
                    Icon(
                        Icons.Default.ChevronLeft,
                        contentDescription = "Back",
                        tint = PixGramBF,
                        modifier = Modifier.size(34.dp)
                    )
                }
                Text(
                    text = "Xavfsizlik",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                "XAVFSIZLIK SOZLAMALARI",
                color = PixGramBADGE,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )

            // Passcode block
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                modifier = Modifier.fillMaxWidth().iosGlassSurface(
                    shape = RoundedCornerShape(18.dp),
                    elevation = 8.dp
                ),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Dastur Pin kodi (Passcode)", color = Color.White, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (isPasscodeActive) "PIN kod yoqilgan" else "PIN kod o'chirilgan",
                                color = PixGramTEXT_DIM,
                                fontSize = 12.sp
                            )
                        }
                        
                        Switch(
                            checked = isPasscodeActive,
                            onCheckedChange = { active ->
                                if (!active) {
                                    viewModel.setPasscode("")
                                } else {
                                    editingPasscode = true
                                    passcodeLockInput = ""
                                    localErrorStr = ""
                                }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = PixGramBADGE
                            )
                        )
                    }

                    if (editingPasscode) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("Yangi 4 xonali PIN kodni kiriting:", color = Color.White, fontSize = 13.sp)
                        Spacer(modifier = Modifier.height(8.dp))
                        BasicTextField(
                            value = passcodeLockInput,
                            onValueChange = {
                                if (it.length <= 4 && it.all { ch -> ch.isDigit() }) {
                                    passcodeLockInput = it
                                }
                            },
                            textStyle = TextStyle(color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold),
                            cursorBrush = SolidColor(PixGramBADGE),
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color.Black.copy(alpha = 0.2f), RoundedCornerShape(4.dp))
                                .padding(8.dp)
                                .testTag("passcode_setup_input")
                        )

                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            TextButton(onClick = { editingPasscode = false }) {
                                Text("Bekor qilish", color = PixGramTEXT_DIM)
                            }
                            Button(
                                onClick = {
                                    if (passcodeLockInput.length != 4) {
                                        localErrorStr = "PIN kod aniq 4ta raqamdan iborat bo'lishi shart!"
                                    } else {
                                        viewModel.setPasscode(passcodeLockInput)
                                        editingPasscode = false
                                        localErrorStr = ""
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = PixGramBTN)
                            ) {
                                Text("Saqlash", color = Color.White)
                            }
                        }
                    }
                }
            }

            // 2FA password block
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                modifier = Modifier.fillMaxWidth().iosGlassSurface(
                    shape = RoundedCornerShape(18.dp),
                    elevation = 8.dp
                ),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Ikki bosqichli tasdiqlash (2FA)", color = Color.White, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (my2fa.isNotEmpty()) "Lokal xavfsizlik paroli o'rnatilgan" else "O'rnatilmagan",
                                color = PixGramTEXT_DIM,
                                fontSize = 12.sp
                            )
                        }
                        
                        IconButton(onClick = { 
                            editing2FA = !editing2FA 
                            password2FAInput = my2fa
                            localErrorStr = ""
                        }) {
                            Icon(Icons.Default.Edit, contentDescription = "Pencil Edit", tint = PixGramBADGE)
                        }
                    }

                    if (editing2FA) {
                        var isPassVisible by remember { mutableStateOf(false) }
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("2FA Xavfsizlik parol (maks. 20 ta belgi):", color = Color.White, fontSize = 13.sp)
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color.Black.copy(alpha = 0.2f), RoundedCornerShape(4.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BasicTextField(
                                value = password2FAInput,
                                onValueChange = {
                                    if (it.length <= 20) {
                                        password2FAInput = it
                                    }
                                },
                                textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
                                cursorBrush = SolidColor(PixGramBADGE),
                                visualTransformation = if (isPassVisible) VisualTransformation.None else PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("twofa_setup_input")
                            )

                            IconButton(onClick = { isPassVisible = !isPassVisible }) {
                                Icon(
                                    imageVector = if (isPassVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                    contentDescription = "Toggle password visibility",
                                    tint = PixGramTEXT_DIM,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            TextButton(onClick = { editing2FA = false }) {
                                Text("Bekor qilish", color = PixGramTEXT_DIM)
                            }
                            Button(
                                onClick = {
                                    viewModel.set2FA(password2FAInput)
                                    editing2FA = false
                                    localErrorStr = ""
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = PixGramBTN)
                            ) {
                                Text("Saqlash", color = Color.White)
                            }
                        }
                    }
                }
            }

            if (localErrorStr.isNotEmpty()) {
                Text(
                    text = localErrorStr,
                    color = PixGramERROR_TEXT,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}

@Composable
fun ScreenLinkedDevices(viewModel: MainViewModel) {
    val items by viewModel.simulatedDevices.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PixGramBG)
            .swipeToBack { viewModel.popScreen() }
    ) {
        // Header
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .iosGlassSurface(
                    shape = RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp),
                    elevation = 8.dp
                ),
            color = Color.Transparent,
            tonalElevation = 0.dp
        ) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { viewModel.popScreen() }) {
                    Icon(
                        Icons.Default.ChevronLeft,
                        contentDescription = "Back",
                        tint = PixGramBF,
                        modifier = Modifier.size(34.dp)
                    )
                }
                Text(
                    text = "Faol Qurilmalar",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        val currentDevice = items.find { it.isCurrent } ?: items.firstOrNull()
        val otherDevices = items.filter { it != currentDevice }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    text = "UShBU QURILMA (ACTIVE)",
                    color = PixGramBADGE,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                        .iosGlassSurface(shape = RoundedCornerShape(18.dp), elevation = 8.dp),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.PhoneAndroid,
                            contentDescription = "Active device",
                            tint = PixGramONLINE,
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(modifier = Modifier.width(16.dp))
                        Column {
                            Text(currentDevice?.name ?: "Sizning qurilmangiz", color = Color.White, fontWeight = FontWeight.SemiBold)
                            Text("Online • IP: ${currentDevice?.ip ?: "Ulanish faol"}", color = PixGramTEXT_DIM, fontSize = 12.sp)
                        }
                    }
                }
                
                Spacer(modifier = Modifier.height(12.dp))
                
                Text(
                    text = "BOG'LANGAN BOSHQA QURILMALAR",
                    color = PixGramTEXT_DIM,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )

                if (otherDevices.isEmpty()) {
                    Text(
                        text = "Faol bog'langan boshqa qurilmalar topilmadi.",
                        color = PixGramTEXT_DIM,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                }
            }

            items(otherDevices) { dev ->
                var showShareMenu by remember { mutableStateOf(false) }
                Box {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                        modifier = Modifier
                            .fillMaxWidth()
                            .iosGlassSurface(shape = RoundedCornerShape(18.dp), elevation = 8.dp)
                            .clickable { showShareMenu = true },
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                if (dev.name.contains("Desktop") || dev.name.contains("Web") || dev.name.contains("iPad")) Icons.Default.Computer else Icons.Default.PhoneAndroid,
                                contentDescription = "Linked device type",
                                tint = PixGramTEXT_DIM,
                                modifier = Modifier.size(32.dp)
                            )
                            
                            Spacer(modifier = Modifier.width(12.dp))
                            
                            Column(modifier = Modifier.weight(1f)) {
                                Text(dev.name, color = Color.White, fontWeight = FontWeight.SemiBold)
                                Text("IP: ${dev.ip} • Aktiv", color = PixGramTEXT_DIM, fontSize = 11.sp)
                            }

                            IconButton(
                                onClick = { viewModel.terminateDevice(dev.id) },
                                modifier = Modifier.testTag("remove_device_${dev.id}")
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete", tint = PixGramERROR_TEXT)
                            }
                        }
                    }

                    // Tapping a linked device (e.g. one that hasn't picked up its chat history yet)
                    // surfaces this small menu so you can proactively push your chats to it, the
                    // same way you would if that device had sent a sync request itself.
                    androidx.compose.material3.DropdownMenu(
                        expanded = showShareMenu,
                        onDismissRequest = { showShareMenu = false },
                        containerColor = Color(0xE61F1F1F),
                        shadowElevation = 0.dp,
                        modifier = Modifier.iosGlassSurface(shape = RoundedCornerShape(18.dp), elevation = 0.dp)
                    ) {
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text("Chatlarni ulashish") },
                            leadingIcon = {
                                Icon(Icons.Default.Share, contentDescription = "Share chats")
                            },
                            onClick = {
                                showShareMenu = false
                                viewModel.requestShareChatsToDevice(dev)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ScreenPasscodeLock(viewModel: MainViewModel) {
    var errorStr by remember { mutableStateOf("") }
    var pinValue by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PixGramBG),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            Icons.Default.Lock,
            contentDescription = "App security",
            tint = PixGramBADGE,
            modifier = Modifier.size(64.dp)
        )

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            "PIXGRAM QULFLANGAN",
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold
        )

        Text(
            "Tasdiqlash uchun 4 xonali PIN kodni kiriting",
            color = PixGramTEXT_DIM,
            fontSize = 13.sp,
            modifier = Modifier.padding(top = 4.dp)
        )

        Spacer(modifier = Modifier.height(24.dp))

        // Large PIN Display Dots
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.padding(8.dp)
        ) {
            repeat(4) { index ->
                val filled = index < pinValue.length
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(if (filled) PixGramBADGE else PixGramCARD)
                        .border(1.dp, PixGramBORDER_SIDEBAR, CircleShape)
                )
            }
        }

        if (errorStr.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(errorStr, color = PixGramERROR_TEXT, fontSize = 14.sp)
        }

        Spacer(modifier = Modifier.height(30.dp))

        // Custom Numeric Pad
        val keys = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf("Bekor", "0", "O'chirish")
        )

        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            keys.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    row.forEach { digit ->
                        Box(
                            modifier = Modifier
                                .size(70.dp)
                                .iosGlassSurface(shape = CircleShape, elevation = 5.dp)
                                .clickable {
                                    when (digit) {
                                        "O'chirish" -> {
                                            if (pinValue.isNotEmpty()) {
                                                pinValue = pinValue.dropLast(1)
                                            }
                                        }
                                        "Bekor" -> {
                                            pinValue = ""
                                            errorStr = ""
                                        }
                                        else -> {
                                            if (pinValue.length < 4) {
                                                pinValue += digit
                                                if (pinValue.length == 4) {
                                                    val success = viewModel.unlockWithPasscode(pinValue)
                                                    if (!success) {
                                                        errorStr = "PIN kod noto'g'ri, qayta urining!"
                                                        pinValue = ""
                                                    } else {
                                                        errorStr = ""
                                                    }
                                                }
                                            }
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = digit,
                                color = Color.White,
                                fontSize = if (digit.length > 2) 11.sp else 20.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

// ────────────────────────────────────────────────────────
// NEW SCREENS — 2FA PROMPT, COMPLAINT, ADMIN PANEL & MANAGEMENT
// ────────────────────────────────────────────────────────

@Composable
fun ScreenTwoFactorPrompt(viewModel: MainViewModel) {
    val userInput by viewModel.loginTwoFactorInput.collectAsState()
    val errorStr by viewModel.loginTwoFactorError.collectAsState()
    val isNetworkLoading by viewModel.isNetworkLoading.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PixGramBG)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Column(
            modifier = Modifier.width(310.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                Icons.Default.Lock,
                contentDescription = "2FA Lock",
                tint = PixGramBADGE,
                modifier = Modifier.size(64.dp)
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Ikki bosqichli tasdiqlash",
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Hisobingiz ikki bosqichli parol bilan himoyalangan. Davom etish uchun parolingizni kiriting:",
                color = PixGramTEXT_DIM,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                lineHeight = 18.sp
            )

            Spacer(modifier = Modifier.height(24.dp))

            // Text input box
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                modifier = Modifier.fillMaxWidth().iosGlassSurface(
                    shape = RoundedCornerShape(18.dp),
                    elevation = 8.dp
                ),
                shape = RoundedCornerShape(18.dp)
            ) {
                var isPassVisible by remember { mutableStateOf(false) }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BasicTextField(
                        value = userInput,
                        onValueChange = { viewModel.setLogin2FAInput(it) },
                        textStyle = TextStyle(color = Color.White, fontSize = 16.sp, textAlign = TextAlign.Center),
                        cursorBrush = SolidColor(PixGramBADGE),
                        singleLine = true,
                        visualTransformation = if (isPassVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 16.dp)
                            .testTag("login_2fa_input")
                    )

                    IconButton(onClick = { isPassVisible = !isPassVisible }) {
                        Icon(
                            imageVector = if (isPassVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                            contentDescription = "Toggle password visibility",
                            tint = PixGramTEXT_DIM,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            if (errorStr.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = errorStr,
                    color = PixGramERROR_TEXT,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = {
                    viewModel.verifyTwoFactorPass { success ->
                        // state is handled internally or transitions to HOME
                    }
                },
                enabled = userInput.isNotEmpty() && !isNetworkLoading,
                colors = ButtonDefaults.buttonColors(containerColor = PixGramBTN),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("login_2fa_submit_button"),
                shape = RoundedCornerShape(12.dp)
            ) {
                if (isNetworkLoading) {
                    CircularProgressIndicator(color = Color.White, modifier = Modifier.size(24.dp))
                } else {
                    Text("TASDIQLASH", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            TextButton(onClick = { viewModel.popScreen() }) {
                Text("ORTGA QAYTISH", color = PixGramTEXT_DIM, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun ScreenComplaint(viewModel: MainViewModel) {
    val text by viewModel.complaintText.collectAsState()
    val isNetworkLoading by viewModel.isNetworkLoading.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PixGramBG)
            .swipeToBack { viewModel.popScreen() }
    ) {
        // Topbar
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .iosGlassSurface(
                    shape = RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp),
                    elevation = 8.dp
                ),
            color = Color.Transparent,
            tonalElevation = 0.dp
        ) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { viewModel.popScreen() }) {
                    Icon(Icons.Default.ChevronLeft, contentDescription = "Back", tint = PixGramBF, modifier = Modifier.size(34.dp))
                }
                Text(
                    text = "Shikoyat qilish",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Shikoyat mazmunini max 250 ta belgi ichida yozib qoldiring. Shikoyat asossiz bo'lmasligi kerak.",
                color = PixGramTEXT_DIM,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(bottom = 16.dp)
            )

            Card(
                colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                modifier = Modifier.fillMaxWidth().iosGlassSurface(
                    shape = RoundedCornerShape(18.dp),
                    elevation = 8.dp
                ),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    BasicTextField(
                        value = text,
                        onValueChange = { viewModel.setComplaintText(it) },
                        textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
                        cursorBrush = SolidColor(PixGramBADGE),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp)
                            .testTag("complaint_text_input")
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "${text.length}/250",
                        color = if (text.length > 250) PixGramERROR_TEXT else PixGramTEXT_DIM,
                        fontSize = 12.sp,
                        modifier = Modifier.align(Alignment.End)
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = { viewModel.submitComplaintText() },
                enabled = text.trim().isNotEmpty() && text.length <= 250 && !isNetworkLoading,
                colors = ButtonDefaults.buttonColors(containerColor = PixGramBTN),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("submit_complaint_button"),
                shape = RoundedCornerShape(12.dp)
            ) {
                if (isNetworkLoading) {
                    CircularProgressIndicator(color = Color.White, modifier = Modifier.size(24.dp))
                } else {
                    Text("YUBORISH", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
fun ScreenAdminPanel(viewModel: MainViewModel) {
    val adminUsers by viewModel.adminUsers.collectAsState()
    val allComplaints by viewModel.allComplaints.collectAsState()

    LaunchedEffect(Unit) {
        while (true) {
            viewModel.loadAdminRealData()
            delay(10000)
        }
    }

    val accountsCount = adminUsers.count { it.status == "active" || it.status == "afk" }
    val spamCount = adminUsers.count { it.status == "spam" }
    val afkCount = adminUsers.count { it.status == "afk" }
    val deletedCount = adminUsers.count { it.status == "deleted" }
    val complaintsCount = adminUsers.count { it.complaints.isNotEmpty() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PixGramBG)
            .swipeToBack { viewModel.popScreen() }
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Topbar (same style as the rest of the app)
            Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .iosGlassSurface(
                    shape = RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp),
                    elevation = 8.dp
                ),
            color = Color.Transparent,
            tonalElevation = 0.dp
        ) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { viewModel.popScreen() }) {
                        Icon(Icons.Default.ChevronLeft, contentDescription = "Back", tint = PixGramBF, modifier = Modifier.size(34.dp))
                    }
                    Text(
                        text = "Admin Panel",
                        color = Color.White,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Text(
                    text = "TIZIM STATISTIKASI VA BOSHQARUV",
                    color = PixGramONLINE,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.5.sp,
                    modifier = Modifier.padding(bottom = 4.dp)
                )

                // Grid Layout of Rows (Active & Spam)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Hisoblar (Accounts) - Green Neon Glass Box
                    Card(
                        modifier = Modifier
                            .weight(1f)
                            .height(110.dp)
                            .clickable {
                                viewModel.setAdminCategory("active")
                                viewModel.pushScreen(AppScreen.ADMIN_USER_LIST)
                            }
                            .testTag("admin_box_accounts")
                            .iosGlassSurface(shape = RoundedCornerShape(20.dp), elevation = 9.dp),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(16.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Hisoblar", color = Color(0xFF88FFAA), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF00FF66))
                                )
                            }
                            Text("$accountsCount ta", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    // Spam - Orange Neon Glass Box
                    Card(
                        modifier = Modifier
                            .weight(1f)
                            .height(110.dp)
                            .clickable {
                                viewModel.setAdminCategory("spam")
                                viewModel.pushScreen(AppScreen.ADMIN_USER_LIST)
                            }
                            .testTag("admin_box_spam")
                            .iosGlassSurface(shape = RoundedCornerShape(20.dp), elevation = 9.dp),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(16.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Spam", color = Color(0xFFFF9988), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFFFF5500))
                                )
                            }
                            Text("$spamCount ta", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // AFK - Grey Glass Box
                    Card(
                        modifier = Modifier
                            .weight(1f)
                            .height(110.dp)
                            .clickable {
                                viewModel.setAdminCategory("afk")
                                viewModel.pushScreen(AppScreen.ADMIN_USER_LIST)
                            }
                            .testTag("admin_box_afk")
                            .iosGlassSurface(shape = RoundedCornerShape(20.dp), elevation = 9.dp),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(16.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("AFK", color = Color(0xFFCCCCCC), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(Color.Gray)
                                )
                            }
                            Text("$afkCount ta", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    // Delete acc - Red Glass Box
                    Card(
                        modifier = Modifier
                            .weight(1f)
                            .height(110.dp)
                            .clickable {
                                viewModel.setAdminCategory("deleted")
                                viewModel.pushScreen(AppScreen.ADMIN_USER_LIST)
                            }
                            .testTag("admin_box_deleted")
                            .iosGlassSurface(shape = RoundedCornerShape(20.dp), elevation = 9.dp),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(16.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Deleted", color = Color(0xFFFF8888), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFFFA2E45))
                                )
                            }
                            Text("$deletedCount ta", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                // Box 5 - Complaints (Gold Glass Box, longer, full width)
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp)
                        .clickable {
                            viewModel.setAdminCategory("complaints")
                            viewModel.pushScreen(AppScreen.ADMIN_USER_LIST)
                        }
                        .testTag("admin_box_complaints")
                        .iosGlassSurface(shape = RoundedCornerShape(20.dp), elevation = 9.dp),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(16.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Shikoyatlar", color = Color(0xFFFFFF99), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFFFD700))
                            )
                        }
                        Text("$complaintsCount ta faol shikoyat", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun ScreenAdminUserList(viewModel: MainViewModel) {
    val category by viewModel.currentAdminCategory.collectAsState()
    val rawUsers by viewModel.adminUsers.collectAsState()
    val searchQuery by viewModel.adminSearchQuery.collectAsState()
    val selectedUser by viewModel.selectedAdminUser.collectAsState()

    LaunchedEffect(Unit) {
        while (true) {
            viewModel.loadAdminRealData()
            delay(10000)
        }
    }

    val filteredUsers = remember(category, rawUsers, searchQuery) {
        val baseList = if (searchQuery.trim().isNotEmpty()) {
            rawUsers
        } else {
            when (category) {
                "active" -> rawUsers.filter { it.status == "active" || it.status == "afk" }
                "complaints" -> rawUsers.filter { it.complaints.isNotEmpty() }
                else -> rawUsers.filter { it.status == category }
            }
        }
        if (searchQuery.trim().isEmpty()) {
            baseList
        } else {
            val q = searchQuery.trim()
            baseList.filter {
                it.id.toString().contains(q, ignoreCase = true) ||
                it.name.contains(q, ignoreCase = true) ||
                it.username.contains(q, ignoreCase = true) ||
                it.phone.contains(q)
            }
        }
    }

    var showSpamDialog by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PixGramBG)
            .swipeToBack { viewModel.popScreen() }
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Topbar (same style as the rest of the app)
            Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .iosGlassSurface(
                    shape = RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp),
                    elevation = 8.dp
                ),
            color = Color.Transparent,
            tonalElevation = 0.dp
        ) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { viewModel.popScreen() }) {
                        Icon(Icons.Default.ChevronLeft, contentDescription = "Back", tint = PixGramBF, modifier = Modifier.size(34.dp))
                    }
                    Text(
                        text = category.uppercase(Locale.getDefault()) + " Ro'yxat",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Column(modifier = Modifier.fillMaxSize()) {
                // Glass Search Input
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp)
                        .iosGlassSurface(shape = RoundedCornerShape(16.dp), elevation = 7.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Search, contentDescription = "Search", tint = PixGramTEXT_DIM)
                        Spacer(modifier = Modifier.width(10.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "Qidirish (ID, Ism, @username, +998...)",
                                    color = PixGramTEXT_DIM,
                                    fontSize = 14.sp
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { viewModel.setAdminSearchQuery(it) },
                                textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                                cursorBrush = SolidColor(PixGramBADGE),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("admin_list_search_input")
                            )
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(14.dp)
                ) {
                    items(filteredUsers, key = { it.phone }) { user ->
                        val isSelected = selectedUser?.phone == user.phone
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .iosGlassSurface(shape = RoundedCornerShape(16.dp), elevation = 7.dp)
                                .then(
                                    if (isSelected) Modifier.border(
                                        1.dp, PixGramONLINE.copy(alpha = 0.28f), RoundedCornerShape(16.dp)
                                    ) else Modifier
                                )
                                .clickable { viewModel.setSelectedAdminUser(user) },
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.05f))
                                        .border(BorderStroke(1.dp, Color.White.copy(alpha = 0.1f)), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    val decoded = rememberDecodedImage(user.avatar)
                                    if (decoded != null) {
                                        Image(bitmap = decoded, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                    } else {
                                        Icon(Icons.Default.Person, contentDescription = null, tint = Color.White)
                                    }
                                }

                                Spacer(modifier = Modifier.width(14.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(user.name, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "#${user.id}",
                                            color = PixGramBADGE,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier
                                                .background(PixGramBADGE.copy(alpha = 0.15f), RoundedCornerShape(6.dp))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    Text("@${user.username} | +${user.phone}", color = PixGramTEXT_DIM, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
                                    if (user.status == "spam") {
                                        Text("Spam muddati: ${user.spamDuration}", color = Color(0xFFFF5500), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 2.dp))
                                    }
                                }

                                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = PixGramTEXT_DIM)
                            }
                        }
                    }
                }

                // Quick option sheet bottom actions overlay (Frosted Glass Panel)
                if (selectedUser != null) {
                    val user = selectedUser!!
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .iosGlassSurface(
                                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                                elevation = 18.dp
                            ),
                        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                    ) {
                        Column(modifier = Modifier.padding(24.dp).navigationBarsPadding()) {
                            Text(
                                text = "Tanlangan: ${user.name} (+${user.phone})",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                modifier = Modifier.padding(bottom = 16.dp)
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (user.status == "spam") {
                                    Button(
                                        onClick = { viewModel.adminUnspamUser(user.phone) },
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00FF66)),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f).height(46.dp).testTag("action_unspam_user")
                                    ) {
                                        Text("Spamdan chiqarish", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                } else {
                                    Button(
                                        onClick = { showSpamDialog = true },
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF5500)),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f).height(46.dp).testTag("action_spam_user")
                                    ) {
                                        Text("Spam berish", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }

                                Button(
                                    onClick = { viewModel.adminDeleteUser(user.phone) },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFA2E45)),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f).height(46.dp).testTag("action_delete_user")
                                ) {
                                    Text("Hisobni o'chirish", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }

                            if (user.complaints.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Button(
                                    onClick = { viewModel.pushScreen(AppScreen.ADMIN_COMPLAINTS_DETAIL) },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.08f)),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.15f)),
                                    modifier = Modifier.fillMaxWidth().height(46.dp).testTag("action_view_complaints_detail")
                                ) {
                                    Text("Shikoyatlar tafsiloti (${user.complaints.size} ta)", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            TextButton(
                                onClick = { viewModel.setSelectedAdminUser(null) },
                                modifier = Modifier.align(Alignment.CenterHorizontally)
                            ) {
                                Text("Yopish", color = PixGramONLINE, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSpamDialog && selectedUser != null) {
        val user = selectedUser!!
        AlertDialog(
            onDismissRequest = { showSpamDialog = false },
            title = { Text("Spam muddatini tanlang", color = Color.White, fontWeight = FontWeight.SemiBold) },
            containerColor = Color(0xE61D1E23),
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier.border(BorderStroke(1.dp, Color.White.copy(alpha = 0.15f)), RoundedCornerShape(24.dp)),
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf("3 kun", "7 kun", "1 oy", "1 umr").forEach { dur ->
                        Button(
                            onClick = {
                                viewModel.adminSpamUser(user.phone, dur)
                                showSpamDialog = false
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.05f)),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.1f)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Text(dur, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSpamDialog = false }) {
                    Text("Bekor qilish", color = PixGramONLINE, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }
}

@Composable
fun ScreenAdminComplaintsDetail(viewModel: MainViewModel) {
    val selectedUser by viewModel.selectedAdminUser.collectAsState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PixGramBG)
            .swipeToBack { viewModel.popScreen() }
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Topbar (same style as the rest of the app)
            Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .iosGlassSurface(
                    shape = RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp),
                    elevation = 8.dp
                ),
            color = Color.Transparent,
            tonalElevation = 0.dp
        ) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { viewModel.popScreen() }) {
                        Icon(Icons.Default.ChevronLeft, contentDescription = "Back", tint = PixGramBF, modifier = Modifier.size(34.dp))
                    }
                    Text(
                        text = "Shikoyatlar: " + (selectedUser?.name ?: ""),
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (selectedUser != null) {
                val complaints = selectedUser!!.complaints
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(complaints) { complaint ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .iosGlassSurface(shape = RoundedCornerShape(20.dp), elevation = 8.dp)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Yozgan: ${complaint.reporterName}",
                                        color = PixGramONLINE,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp
                                    )
                                    val dateStr = remember(complaint.timestamp) {
                                        val df = SimpleDateFormat("dd.MM/HH:mm", Locale.getDefault())
                                        df.format(Date(complaint.timestamp))
                                    }
                                    Text(text = dateStr, color = PixGramTEXT_DIM, fontSize = 11.sp)
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                Text(
                                    text = complaint.text,
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    lineHeight = 19.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}


private data class PixGramStickerPack(
    val id: String,
    val title: String,
    val stickers: List<String>
)

private val PIXGRAM_STICKER_PACKS = listOf(
    PixGramStickerPack("reactions", "Reaksiyalar", listOf("😂", "🥹", "😭", "😅", "😮‍💨", "🙃", "😎", "🤔", "🤩", "🫡", "👀", "💯")),
    PixGramStickerPack("love", "Mehr", listOf("🫶", "💗", "❤️", "💘", "💌", "💕", "💞", "❤️‍🔥", "🥰", "😘", "🎀", "🌷")),
    PixGramStickerPack("animals", "Hayvonlar", listOf("🐱", "🐻", "🐼", "🐸", "🐰", "🦊", "🐣", "🐧", "🐨", "🐹", "🐯", "🦋")),
    PixGramStickerPack("nature", "Tabiat", listOf("☕", "🌙", "☁️", "🌻", "🌈", "✨", "💫", "🧸", "🍓", "🍒", "🌿", "🌼")),
    PixGramStickerPack("daily", "Kundalik", listOf("💻", "📚", "🧠", "💡", "🚀", "🎨", "✍️", "📌", "🗓️", "⏰", "🎧", "🎮")),
    PixGramStickerPack("celebrate", "Bayram", listOf("🎉", "🎂", "🎁", "🥳", "🎄", "🎈", "🏆", "🌟", "🎊", "🎆", "🎇", "🥇"))
)

private fun recentStickerPreferenceKey(ownerKey: String): String {
    val stableOwner = ownerKey.ifBlank { "guest" }
    return "recent_" + (stableOwner.hashCode() and Int.MAX_VALUE)
}

private fun readRecentPixGramStickers(context: android.content.Context, ownerKey: String): List<String> {
    val raw = context.getSharedPreferences(
        "pixgram_sticker_history",
        android.content.Context.MODE_PRIVATE
    ).getString(recentStickerPreferenceKey(ownerKey), "[]") ?: "[]"
    return runCatching {
        val values = org.json.JSONArray(raw)
        (0 until values.length())
            .mapNotNull { values.optString(it).takeIf { value -> value.isNotBlank() } }
            .distinct()
            .take(24)
    }.getOrDefault(emptyList())
}

private fun writeRecentPixGramStickers(
    context: android.content.Context,
    ownerKey: String,
    stickers: List<String>
) {
    context.getSharedPreferences(
        "pixgram_sticker_history",
        android.content.Context.MODE_PRIVATE
    ).edit()
        .putString(recentStickerPreferenceKey(ownerKey), org.json.JSONArray(stickers).toString())
        .apply()
}

@Composable
private fun StickerPickerSheet(
    ownerKey: String,
    onDismiss: () -> Unit,
    onStickerSelected: (String) -> Unit
) {
    val sheetShape = RoundedCornerShape(28.dp)

    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.BottomCenter
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.42f))
                    .clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null
                    ) { onDismiss() }
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 10.dp)
                    .heightIn(min = 220.dp, max = 300.dp)
                    .clip(sheetShape)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xF225252A), Color(0xF2151518))
                        )
                    )
                    .border(
                        0.9.dp,
                        Brush.verticalGradient(
                            listOf(Color.White.copy(alpha = 0.20f), Color.White.copy(alpha = 0.045f))
                        ),
                        sheetShape
                    )
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .width(38.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.25f))
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Stikerlar",
                        color = Color.White,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Yopish", tint = Color.White.copy(alpha = 0.78f))
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    "Sticker to‘plamlari keyinroq qo‘shiladi",
                    color = Color.White.copy(alpha = 0.66f),
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

// The message text field lives in its own composable so that reading the (fast-changing) input
// text only recomposes THIS tiny function — not the whole chat screen — on every keystroke.
@Composable
private fun ChatMessageField(viewModel: MainViewModel) {
    val inputText by viewModel.chatInputText.collectAsState()
    BasicTextField(
        value = inputText,
        onValueChange = { viewModel.setChatInputText(it) },
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 42.dp, max = 96.dp)
            .testTag("message_input"),
        textStyle = androidx.compose.ui.text.TextStyle(
            color = Color.White,
            fontFamily = FontFamily.SansSerif,
            fontSize = 16.sp,
            lineHeight = 22.sp
        ),
        cursorBrush = androidx.compose.ui.graphics.SolidColor(PixGramBF),
        maxLines = 4,
        decorationBox = { innerTextField ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 42.dp, max = 96.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (inputText.isEmpty()) {
                    Text(
                        text = "Text message",
                        style = TextStyle(
                            color = Color(0xFFB7B7B7),
                            fontFamily = FontFamily.SansSerif,
                            fontSize = 16.sp,
                            lineHeight = 22.sp,
                            fontWeight = FontWeight.Normal
                        ),
                        maxLines = 1
                    )
                }
                innerTextField()
            }
        }
    )
}
