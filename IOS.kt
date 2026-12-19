package com.example.ui.theme

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import android.app.ActivityManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Canvas as GfxCanvas
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeChild
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ───────────────────────── Motion ─────────────────────────
// iOS push/pop feel: fast start, long soft landing. 0.32/0.72/0/1 is the curve UIKit's
// navigation push resolves to. Only the screen's x-translation animates (GPU-friendly),
// no fade — iOS pages are opaque and simply slide.

val IOSEasing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

const val IOS_PUSH_MS = 340
const val IOS_POP_MS = 300

val iosPushEnter: EnterTransition = slideInHorizontally(
    animationSpec = tween(IOS_PUSH_MS, easing = IOSEasing),
    initialOffsetX = { it }
)

val iosPushExit: ExitTransition = slideOutHorizontally(
    animationSpec = tween(IOS_POP_MS, easing = IOSEasing),
    targetOffsetX = { it }
)

// ───────────────────────── Performance mode ─────────────────────────
// Weak Android phones (low RAM / small heap / Android 8.1 and older) get a lighter UI automatically.
// The user can override it in Settings: 0 = auto, 1 = always light, 2 = always full.

val LocalLowEndDevice = staticCompositionLocalOf { false }

object IOSPerf {
    var mode by mutableIntStateOf(0)
    var loaded = false
}

private fun detectLowEnd(context: Context): Boolean {
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val lowRam = am?.isLowRamDevice == true
    val smallHeap = (am?.memoryClass ?: 256) <= 128
    val oldOs = Build.VERSION.SDK_INT <= 27
    return lowRam || smallHeap || oldOs
}

fun setPerfMode(context: Context, newMode: Int) {
    IOSPerf.mode = newMode
    context.getSharedPreferences("pixgram_ui", Context.MODE_PRIVATE)
        .edit()
        .putInt("perf_mode", newMode)
        .apply()
}

@Composable
fun rememberLiteMode(): Boolean {
    val context = LocalContext.current
    val auto = remember { detectLowEnd(context) }
    remember {
        if (!IOSPerf.loaded) {
            IOSPerf.mode = context.getSharedPreferences("pixgram_ui", Context.MODE_PRIVATE)
                .getInt("perf_mode", 0)
            IOSPerf.loaded = true
        }
        0
    }
    return when (IOSPerf.mode) {
        1 -> true
        2 -> false
        else -> auto
    }
}

// ───────────────────────── Press feedback ─────────────────────────
// iOS has no ripple. A tapped row/button gets a soft light overlay that appears almost
// instantly and fades out ~300ms after release. The tiny delay before it appears stops
// the highlight from flashing when the finger is just starting a scroll.

object IOSIndication : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        IOSIndicationNode(interactionSource)

    override fun hashCode(): Int = -1

    override fun equals(other: Any?): Boolean = other === this
}

private class IOSIndicationNode(
    private val interactionSource: InteractionSource
) : Modifier.Node(), DrawModifierNode {

    private val highlight = Animatable(0f)

    override fun onAttach() {
        coroutineScope.launch {
            var pressCount = 0
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> {
                        pressCount++
                        delay(45)
                        highlight.snapTo(1f)
                    }
                    is PressInteraction.Release -> {
                        if (pressCount > 0) pressCount--
                        if (pressCount == 0) highlight.animateTo(0f, tween(300))
                    }
                    is PressInteraction.Cancel -> {
                        if (pressCount > 0) pressCount--
                        if (pressCount == 0) highlight.animateTo(0f, tween(300))
                    }
                    else -> Unit
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        val a = highlight.value
        if (a > 0f) {
            drawRect(color = Color.White.copy(alpha = 0.10f * a))
        }
    }
}

// ───────────────────────── Components ─────────────────────────

// ───────────────────────── Real glass (backdrop blur) ─────────────────────────
// Built on Haze 1.0.x. The scrolling content is marked with Modifier.haze(state); any bar placed
// ABOVE it uses Modifier.iosGlass(state) and shows that content blurred, tinted and clipped to the
// bar's shape — the iPhone "frosted glass" look. Android 12+ uses a GPU RenderEffect; older versions
// automatically fall back to the translucent tint. Weak phones (light mode) skip the blur entirely.

// Dark acrylic, like the Windows-11 taskbar reference: a heavy near-black tint over a soft blur, so the
// content behind only "glows through", plus a thin light rim (see iosGlassCapsule).
val IOSGlassStyle = HazeStyle(
    backgroundColor = Color(0xFF070707),
    tint = HazeTint(Color(0xFF0A0A0B).copy(alpha = 0.64f)),
    blurRadius = 24.dp,
    noiseFactor = 0f,
    fallbackTint = HazeTint(Color(0xFF0E0E10).copy(alpha = 0.92f))
)

// Composer glass is intentionally clear: only the backdrop blur and a faint rim remain.
// The ambient shadow is drawn separately behind the composer, never inside its surface.
val IOSComposerGlassStyle = HazeStyle(
    backgroundColor = Color.Transparent,
    tint = HazeTint(Color.Transparent),
    blurRadius = 18.dp,
    noiseFactor = 0f,
    fallbackTint = HazeTint(Color.Transparent)
)

/**
 * The "acrylic capsule": glass + a faint top sheen + a 0.8dp light rim that is brightest on the top-left
 * edge. Used for every floating pill (tab bar, search fields, composer field). With a null [state]
 * (nothing scrolls under it) it is the same dark capsule with the rim, minus the blur.
 */
@Composable
fun Modifier.iosGlassCapsule(state: HazeState?, shape: Shape = CircleShape): Modifier =
    this
        .clip(shape) // also keeps the press highlight (a rectangle) inside the capsule's rounded ends
        .iosGlass(state, shape)
        .background(
            Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.07f), Color.Transparent)),
            shape
        )
        .border(
            width = 0.8.dp,
            brush = Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = 0.34f),
                    Color.White.copy(alpha = 0.07f),
                    Color.White.copy(alpha = 0.18f)
                )
            ),
            shape = shape
        )

@Composable
fun Modifier.iosGlass(state: HazeState?, shape: Shape = RectangleShape): Modifier {
    if (state == null || LocalLowEndDevice.current) {
        return this.background(Color(0xFF111114).copy(alpha = 0.94f), shape)
    }
    return this.clip(shape).hazeChild(state = state, style = IOSGlassStyle)
}

class IOSTab(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val testTag: String
)

/**
 * Floating "glass" tab bar (iOS 26 style). A translucent capsule hovers above the content; the
 * selected tab is marked by a longer glass capsule that SLIDES between tabs on a spring.
 *
 * The pill is drawn (not laid out): its left and right edges are two separate springs, the
 * leading edge fast and the trailing edge slow, so it stretches while travelling and then
 * settles — the liquid feel — without ever scaling (scaleX would smear the rounded ends).
 * Only draw-phase reads of the animated values: no recomposition per frame.
 *
 * Note: this is translucent tint + hairline highlight, not a true backdrop blur (Compose has no
 * built-in backdrop blur); content scrolls underneath the bar.
 */
@Composable
fun IOSTabBar(
    tabs: List<IOSTab>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null
) {
    val haptic = LocalHapticFeedback.current
    val lite = LocalLowEndDevice.current
    // Real backdrop blur only when a HazeState is supplied and the phone is not in light mode.
    val glass = hazeState != null && !lite
    val density = LocalDensity.current
    val pillInsetPx = with(density) { 5.dp.toPx() }
    val strokePx = with(density) { 0.8.dp.toPx() }
    val selectedIndex = tabs.indexOfFirst { it.id == selectedId }

    var rowWidthPx by remember { mutableFloatStateOf(0f) }
    var placed by remember { mutableStateOf(false) }
    val left = remember { Animatable(0f) }
    val right = remember { Animatable(0f) }

    LaunchedEffect(selectedIndex, rowWidthPx, tabs.size) {
        if (rowWidthPx <= 0f || selectedIndex < 0) return@LaunchedEffect
        val tabWidth = rowWidthPx / tabs.size
        val targetLeft = selectedIndex * tabWidth + pillInsetPx
        val targetRight = (selectedIndex + 1) * tabWidth - pillInsetPx
        if (!placed) {
            // First layout: put the pill in place without animating from 0.
            left.snapTo(targetLeft)
            right.snapTo(targetRight)
            placed = true
            return@LaunchedEffect
        }
        val movingRight = targetLeft > left.targetValue
        // Leading edge: fast. Trailing edge: slow. Damping 0.82 = a touch of life, no wobble.
        launch {
            left.animateTo(
                targetLeft,
                spring(dampingRatio = 0.82f, stiffness = if (movingRight) 240f else 700f)
            )
        }
        launch {
            right.animateTo(
                targetRight,
                spring(dampingRatio = 0.82f, stiffness = if (movingRight) 700f else 240f)
            )
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp)
            .height(64.dp)
            .then(
                if (lite || glass) Modifier else Modifier.shadow(
                    elevation = 14.dp,
                    shape = CircleShape,
                    ambientColor = Color.Black,
                    spotColor = Color.Black
                )
            )
            .clip(CircleShape)
            .then(
                if (glass) {
                    Modifier
                        .hazeChild(state = hazeState!!, style = IOSGlassStyle)
                        .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.07f), Color.Transparent)))
                } else {
                    Modifier.background(
                        if (lite) {
                            Brush.verticalGradient(listOf(Color(0xFF161618), Color(0xFF161618)))
                        } else {
                            Brush.verticalGradient(
                                listOf(
                                    Color(0xFF2C2C30).copy(alpha = 0.74f),
                                    Color(0xFF111113).copy(alpha = 0.90f)
                                )
                            )
                        }
                    )
                }
            )
            .border(
                width = 0.8.dp,
                brush = Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = 0.34f),
                        Color.White.copy(alpha = 0.07f),
                        Color.White.copy(alpha = 0.18f)
                    )
                ),
                shape = CircleShape
            )
    ) {
        // Sliding glass capsule (behind the icons).
        Box(
            modifier = Modifier
                .matchParentSize()
                .drawBehind {
                    val w = right.value - left.value
                    if (selectedIndex >= 0 && w > 0f) {
                        val h = size.height - pillInsetPx * 2f
                        val corner = CornerRadius(h / 2f, h / 2f)
                        val topLeft = Offset(left.value, pillInsetPx)
                        val pillSize = Size(w, h)
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                listOf(Color.White.copy(alpha = 0.24f), Color.White.copy(alpha = 0.10f))
                            ),
                            topLeft = topLeft,
                            size = pillSize,
                            cornerRadius = corner
                        )
                        // Bright rim on the top edge = light catching the glass.
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                listOf(Color.White.copy(alpha = 0.50f), Color.White.copy(alpha = 0.06f))
                            ),
                            topLeft = topLeft,
                            size = pillSize,
                            cornerRadius = corner,
                            style = Stroke(width = strokePx)
                        )
                    }
                }
        )
        Row(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { rowWidthPx = it.width.toFloat() }
        ) {
            tabs.forEach { tab ->
                IOSTabItem(
                    tab = tab,
                    selected = tab.id == selectedId,
                    onClick = {
                        // One light tick per tap, same frame as the visual (paired, never the only feedback).
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelect(tab.id)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
        }
    }
}

@Composable
private fun IOSTabItem(
    tab: IOSTab,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    // Feedback on press-down (instant), not on release.
    val press = animateFloatAsState(
        targetValue = if (pressed) 0.9f else 1f,
        animationSpec = tween(120, easing = IOSEasing),
        label = "iosTabPress"
    )
    val tint by animateColorAsState(
        targetValue = if (selected) PixGramBF else Color.White.copy(alpha = 0.62f),
        animationSpec = tween(180),
        label = "iosTabTint"
    )
    Column(
        modifier = modifier
            .testTag(tab.testTag)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Column(
            modifier = Modifier.graphicsLayer {
                scaleX = press.value
                scaleY = press.value
            },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = tab.icon,
                contentDescription = tab.label,
                tint = tint,
                modifier = Modifier.size(26.dp)
            )
            Text(
                text = tab.label,
                color = tint,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

/**
 * One layer of the navigation stack with iOS push behaviour:
 *  - the screen itself slides in/out (enter/exit),
 *  - when ANOTHER screen is pushed on top ([covered]), this one drifts left by 28% of its width and
 *    dims, then returns when the top screen is popped.
 *
 * Performance: the drift is a GPU layer translation and the dim is a SEPARATE black layer whose alpha
 * changes — the screen's own content is never redrawn while the transition runs. On weak phones the
 * parallax + dim are skipped entirely (plain slide).
 */
@Composable
fun IOSStackScreen(
    visible: Boolean,
    covered: Boolean,
    enter: EnterTransition = iosPushEnter,
    exit: ExitTransition = iosPushExit,
    content: @Composable () -> Unit
) {
    val lite = LocalLowEndDevice.current
    if (lite) {
        AnimatedVisibility(visible = visible, enter = enter, exit = exit) {
            Box(modifier = Modifier.fillMaxSize()) { content() }
        }
        return
    }
    val cover = animateFloatAsState(
        targetValue = if (covered) 1f else 0f,
        animationSpec = tween(IOS_PUSH_MS, easing = IOSEasing),
        label = "iosCover"
    )
    AnimatedVisibility(visible = visible, enter = enter, exit = exit) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { translationX = -size.width * 0.28f * cover.value }
        ) {
            content()
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer { alpha = 0.45f * cover.value }
                    .background(Color.Black)
            )
        }
    }
}

// ───────────────────────── Chat wallpaper ─────────────────────────
// Painted ONCE into a small bitmap (1/4 resolution — the glows are soft anyway) and then drawn as a
// single textured rectangle. Three full-screen gradient fills used to be re-executed on every frame
// while scrolling, which is exactly what weak GPUs choke on. Weak phones get a flat #070707.

private fun DrawScope.paintWallpaper() {
    drawRect(
        brush = Brush.verticalGradient(
            listOf(Color(0xFF070707), Color(0xFF08090D), Color(0xFF0B0812))
        )
    )
    val base = minOf(size.width, size.height)
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFF0A84FF).copy(alpha = 0.17f), Color.Transparent),
            center = Offset(size.width * 0.92f, size.height * 0.10f),
            radius = base * 1.0f
        )
    )
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFF8B5CF6).copy(alpha = 0.14f), Color.Transparent),
            center = Offset(size.width * 0.04f, size.height * 0.52f),
            radius = base * 1.05f
        )
    )
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFF2DD4BF).copy(alpha = 0.08f), Color.Transparent),
            center = Offset(size.width * 0.85f, size.height * 0.96f),
            radius = base * 0.9f
        )
    )
}

@Composable
fun Modifier.chatWallpaper(): Modifier {
    if (LocalLowEndDevice.current) return this.background(IOSChatBG)
    return this.drawWithCache {
        val w = (size.width / 4f).toInt().coerceAtLeast(2)
        val h = (size.height / 4f).toInt().coerceAtLeast(2)
        val bitmap = ImageBitmap(w, h)
        val canvas = GfxCanvas(bitmap)
        CanvasDrawScope().draw(this, layoutDirection, canvas, Size(w.toFloat(), h.toFloat())) {
            paintWallpaper()
        }
        val target = IntSize(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1))
        onDrawBehind {
            drawImage(image = bitmap, dstSize = target, filterQuality = FilterQuality.Low)
        }
    }
}

/** Sent-message bubble: iOS Messages' subtle top-light → bottom-deep blue. */
val IOSSentBubbleBrush: Brush = Brush.verticalGradient(
    listOf(Color(0xFF3A9BFF), Color(0xFF0A7BF5))
)

/** iOS-style search field that acts as a button (taps open the real search screen). */
@Composable
fun IOSSearchPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
            .iosGlassCapsule(null, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Default.Search,
            contentDescription = null,
            tint = PixGramTEXT_DIM,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = text,
            color = PixGramTEXT_DIM,
            fontSize = 17.sp,
            maxLines = 1
        )
    }
}

// ───────────────────────── Buttons, avatar, grouped lists ─────────────────────────

/** Full-width primary button: scales to 0.97 the instant it is pressed, one light tick, spinner state. */
@Composable
fun IOSPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    color: Color = PixGramBTN
) {
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale = animateFloatAsState(
        targetValue = if (pressed && enabled && !loading) 0.97f else 1f,
        animationSpec = tween(110, easing = IOSEasing),
        label = "iosBtnPress"
    )
    val fill by animateColorAsState(
        targetValue = if (enabled || loading) color else color.copy(alpha = 0.30f),
        animationSpec = tween(180),
        label = "iosBtnFill"
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .clip(RoundedCornerShape(14.dp))
            .background(fill)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled && !loading
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        if (loading) {
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 2.dp,
                modifier = Modifier.size(22.dp)
            )
        } else {
            Text(
                text = text,
                color = Color.White.copy(alpha = if (enabled) 1f else 0.6f),
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

private val avatarPalette = listOf(
    0xFF5B8DEF to 0xFF3A5FD0,
    0xFFA66CFF to 0xFF7A3FE0,
    0xFFFF7A9E to 0xFFE0456F,
    0xFFFFB04D to 0xFFE88A1A,
    0xFF3DD6A0 to 0xFF17A97A,
    0xFF4FC3F7 to 0xFF1E96D6
)

/**
 * Generated avatar for people without a photo: a soft gradient disc (the colour is derived from
 * the name, so it is stable), a faint "user" silhouette growing out of the bottom edge, and the
 * first letter of the name on top. Fills whatever size the caller gives it.
 */
@Composable
fun InitialAvatar(name: String, modifier: Modifier = Modifier) {
    val trimmed = name.trim()
    val letter = trimmed.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: ""
    val index = ((trimmed.hashCode() % avatarPalette.size) + avatarPalette.size) % avatarPalette.size
    val pair = avatarPalette[index]
    BoxWithConstraints(
        modifier = modifier
            .clip(CircleShape)
            .background(Brush.verticalGradient(listOf(Color(pair.first), Color(pair.second)))),
        contentAlignment = Alignment.Center
    ) {
        val diameter = minOf(maxWidth, maxHeight)
        Icon(
            imageVector = Icons.Default.Person,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.16f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .size(diameter * 0.86f)
                .offset(y = diameter * 0.16f)
        )
        if (letter.isNotEmpty()) {
            Text(
                text = letter,
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                fontSize = with(LocalDensity.current) { (diameter * 0.44f).toSp() }
            )
        } else {
            Icon(
                imageVector = Icons.Default.Person,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(diameter * 0.55f)
            )
        }
    }
}

/** iOS "inset grouped" container: rounded 14dp card that holds rows separated by hairlines. */
@Composable
fun IOSSection(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(PixGramCARD),
        content = content
    )
}

/** A settings row: coloured rounded-square icon, title (+ optional subtitle), chevron, inset divider. */
@Composable
fun IOSMenuRow(
    title: String,
    icon: ImageVector,
    iconColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    titleColor: Color = Color.White,
    showChevron: Boolean = true,
    showDivider: Boolean = true
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 54.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .background(iconColor, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, color = titleColor, fontSize = 17.sp, maxLines = 1)
                if (subtitle != null) {
                    Text(text = subtitle, color = PixGramTEXT_DIM, fontSize = 13.sp, maxLines = 2)
                }
            }
            if (showChevron) {
                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = null,
                    tint = Color(0xFF48484A),
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        if (showDivider) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 58.dp)
                    .height(0.5.dp)
                    .background(IOSSeparator)
            )
        }
    }
}

/** Top bar for pushed pages: blue chevron + "Orqaga" on the left, centred semibold title. */
@Composable
fun IOSNavBar(
    title: String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit = {}
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
    ) {
        if (onBack != null) {
            Row(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onBack
                    )
                    .padding(start = 6.dp, end = 12.dp)
                    .height(44.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.ChevronLeft,
                    contentDescription = "Orqaga",
                    tint = PixGramBF,
                    modifier = Modifier.size(32.dp)
                )
                Text(text = "Orqaga", color = PixGramBF, fontSize = 17.sp)
            }
        }
        Text(
            text = title,
            color = Color.White,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier.align(Alignment.Center)
        )
        Row(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = trailing
        )
    }
}
