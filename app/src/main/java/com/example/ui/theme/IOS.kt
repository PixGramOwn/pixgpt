package com.example.ui.theme

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch


// ───────────────────────── Dark glass material ─────────────────────────
//
// Compose does not expose a portable backdrop-sampling blur for arbitrary content. This surface
// uses a restrained translucent gradient, soft shadow, and a low-contrast highlight so text stays
// crisp without adding a costly full-screen blur on lower-end Android devices.
fun Modifier.iosGlassSurface(
    shape: Shape = RoundedCornerShape(18.dp),
    elevation: Dp = 3.dp
): Modifier = this
    .shadow(elevation = elevation, shape = shape, clip = false)
    .clip(shape)
    .background(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.105f),
                Color(0xFF777D89).copy(alpha = 0.10f),
                Color(0xFF181A20).copy(alpha = 0.28f)
            )
        ),
        shape = shape
    )
    .border(
        width = 0.7.dp,
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.22f),
                Color.White.copy(alpha = 0.035f)
            )
        ),
        shape = shape
    )

// Color-neutral Liquid Glass: keeps the underlying image/content visible and avoids the
// dark tinted fill used by the heavier legacy glass surface.
fun Modifier.iosClearGlassSurface(
    shape: Shape = RoundedCornerShape(18.dp),
    elevation: Dp = 1.dp
): Modifier = this
    .shadow(elevation = elevation, shape = shape, clip = false)
    .clip(shape)
    .background(
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.055f),
                Color.White.copy(alpha = 0.018f),
                Color.Transparent
            )
        ),
        shape = shape
    )
    .border(
        width = 0.7.dp,
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.24f),
                Color.White.copy(alpha = 0.055f)
            )
        ),
        shape = shape
    )

// ───────────────────────── Motion ─────────────────────────
// iOS push/pop feel: fast start, long soft landing. 0.32/0.72/0/1 is the curve UIKit's
// navigation push resolves to. Only the screen's x-translation animates (GPU-friendly),
// no fade — iOS pages are opaque and simply slide.

val IOSEasing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

const val IOS_PUSH_MS = 340
const val IOS_POP_MS = 300

// Pages arrive from a short distance rather than travelling a full screen width. A small
// scale settle and a restrained fade make the transition readable without feeling sluggish.
val iosPushEnter: EnterTransition =
    slideInHorizontally(
        animationSpec = tween(330, easing = IOSEasing),
        initialOffsetX = { (it * 0.18f).toInt() }
    ) +
        fadeIn(animationSpec = tween(170)) +
        scaleIn(
            initialScale = 0.985f,
            animationSpec = spring(dampingRatio = 1f, stiffness = 520f)
        )

val iosPushExit: ExitTransition =
    slideOutHorizontally(
        animationSpec = tween(190, easing = IOSEasing),
        targetOffsetX = { (it * 0.08f).toInt() }
    ) +
        fadeOut(animationSpec = tween(160)) +
        scaleOut(
            targetScale = 0.992f,
            animationSpec = tween(190, easing = IOSEasing)
        )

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
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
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
            .shadow(
                elevation = 5.dp,
                shape = CircleShape,
                ambientColor = Color.Black,
                spotColor = Color.Black
            )
            .clip(CircleShape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF3A3A3E).copy(alpha = 0.74f),
                        Color(0xFF1C1C1E).copy(alpha = 0.88f)
                    )
                )
            )
            .border(
                width = 0.8.dp,
                brush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.30f), Color.White.copy(alpha = 0.05f))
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
 *    dims, then returns when the top screen is popped. Only a GPU layer translation + a dim rect.
 */
@Composable
fun IOSStackScreen(
    visible: Boolean,
    covered: Boolean,
    enter: EnterTransition = iosPushEnter,
    exit: ExitTransition = iosPushExit,
    content: @Composable () -> Unit
) {
    val cover = animateFloatAsState(
        targetValue = if (covered) 1f else 0f,
        animationSpec = spring(dampingRatio = 1f, stiffness = 480f),
        label = "iosCover"
    )
    AnimatedVisibility(visible = visible, enter = enter, exit = exit) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { translationX = -size.width * 0.18f * cover.value }
                .drawWithContent {
                    drawContent()
                    val dim = 0.32f * cover.value
                    if (dim > 0f) drawRect(Color.Black.copy(alpha = dim))
                }
        ) {
            content()
        }
    }
}

// ───────────────────────── Chat wallpaper ─────────────────────────
// A static, drawn-once backdrop (no bitmap, no per-frame work): a deep midnight gradient with three
// soft colored glows. The message list scrolls over it.

fun Modifier.chatWallpaper(): Modifier = this.drawBehind {
    // Match the app's true-black #070707 surfaces; keep only a barely visible graphite lift.
    drawRect(
        brush = Brush.verticalGradient(
            listOf(Color(0xFF070707), Color(0xFF0B0B0B), Color(0xFF080808))
        )
    )
    val base = minOf(size.width, size.height)
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(Color.White.copy(alpha = 0.012f), Color.Transparent),
            center = Offset(size.width * 0.5f, size.height * 0.02f),
            radius = base * 0.9f
        )
    )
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
            .height(36.dp)
            .iosGlassSurface(shape = RoundedCornerShape(10.dp), elevation = 1.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Default.Search,
            contentDescription = null,
            tint = PixGramTEXT_DIM,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = text,
            color = PixGramTEXT_DIM,
            fontSize = 17.sp,
            maxLines = 1
        )
    }
}
