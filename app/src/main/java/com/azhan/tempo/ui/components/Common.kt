package com.azhan.tempo.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FloatExponentialDecaySpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import coil.compose.AsyncImage
import com.azhan.tempo.core.LocalTempoAccent
import com.azhan.tempo.core.LocalTempoOnAccent
import com.azhan.tempo.core.MicroLabel
import com.azhan.tempo.core.TempoColors
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Wide-tracked label used on the big accent CTAs. */
val CtaLabel = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = FontWeight.SemiBold,
    fontSize = 15.sp,
    letterSpacing = 2.8.sp
)

/**
 * Subtle tactile press scale using graphicsLayer so surrounding layout bounds never shift.
 */
@Composable
fun rememberPressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.965f
): Float {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = 0.72f,
            stiffness = Spring.StiffnessMedium
        ),
        label = "press-scale"
    )
    return scale
}

/**
 * Minimal Tempo brand mark: a precision chronometer arc enclosing an architectural T.
 */
@Composable
fun TempoLogoMark(
    modifier: Modifier = Modifier,
    accent: Color = LocalTempoAccent.current
) {
    Canvas(modifier.size(20.dp)) {
        val stroke = 2.dp.toPx()
        val inset = stroke / 2f
        val arcSize = Size(size.width - stroke, size.height - stroke)
        // Subtle dark track
        drawArc(
            color = TempoColors.Hairline,
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = arcSize,
            style = Stroke(width = stroke)
        )
        // Active open cadence arc
        drawArc(
            color = accent,
            startAngle = -65f,
            sweepAngle = 250f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = arcSize,
            style = Stroke(width = stroke, cap = StrokeCap.Round)
        )
        // Crisp geometric T inside
        val cx = size.width / 2f
        val topY = size.height * 0.36f
        val barHalf = size.width * 0.19f
        val botY = size.height * 0.68f
        drawLine(
            color = TempoColors.TextHi,
            start = Offset(cx - barHalf, topY),
            end = Offset(cx + barHalf, topY),
            strokeWidth = 1.9.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawLine(
            color = TempoColors.TextHi,
            start = Offset(cx, topY),
            end = Offset(cx, botY),
            strokeWidth = 1.9.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}

/* ------------------------------------------------------------------ surfaces */

/**
 * The one card primitive. Charcoal fill, subtle anodized top-edge sheen, 1px hairline,
 * generous radius. Everything visually "card-like" in Tempo is one of these.
 */
@Composable
fun TempoCard(
    modifier: Modifier = Modifier,
    radius: Dp = 22.dp,
    fill: Color = TempoColors.Card,
    borderColor: Color = TempoColors.Hairline,
    contentPadding: PaddingValues = PaddingValues(20.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(radius)
    val interaction = remember { MutableInteractionSource() }
    val scale = if (onClick != null) rememberPressScale(interaction, pressedScale = 0.982f) else 1f
    val borderBrush = remember(borderColor) {
        Brush.verticalGradient(
            colors = listOf(
                borderColor.copy(alpha = (borderColor.alpha * 1.25f).coerceAtMost(1f)),
                borderColor.copy(alpha = borderColor.alpha * 0.72f)
            )
        )
    }
    Column(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(fill)
            .border(1.dp, borderBrush, shape)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = interaction,
                        indication = androidx.compose.material3.ripple(color = TempoColors.TextHi.copy(alpha = 0.12f)),
                        onClick = onClick
                    )
                } else {
                    Modifier
                }
            )
            .padding(contentPadding),
        content = content
    )
}

@Composable
fun HairlineDivider(modifier: Modifier = Modifier, color: Color = TempoColors.Hairline) {
    Box(modifier.fillMaxWidth().height(1.dp).background(color))
}

/* -------------------------------------------------------------------- labels */

@Composable
fun SectionLabel(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = TempoColors.TextLow
) {
    Text(
        text = text.uppercase(Locale.ENGLISH),
        style = MicroLabel,
        color = color,
        modifier = modifier
    )
}

/* ------------------------------------------------------------------- buttons */

/** The primary action. There is only ever one of these on screen. */
@Composable
fun AccentButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 76.dp,
    enabled: Boolean = true,
    fill: Color = LocalTempoAccent.current
) {
    val interaction = remember { MutableInteractionSource() }
    val scale = rememberPressScale(interaction, pressedScale = 0.97f)
    val bg by animateColorAsState(
        targetValue = if (enabled) fill else fill.copy(alpha = 0.3f),
        animationSpec = tween(180),
        label = "accent-btn-bg"
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(20.dp))
            .background(bg)
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = androidx.compose.material3.ripple(color = LocalTempoOnAccent.current.copy(alpha = 0.18f)),
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text.uppercase(Locale.ENGLISH),
            style = CtaLabel,
            color = LocalTempoOnAccent.current
        )
    }
}

/** Quiet secondary action. Hairline outline, muted label. */
@Composable
fun GhostButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentColor: Color = TempoColors.TextMid,
    bordered: Boolean = true
) {
    val shape = RoundedCornerShape(16.dp)
    val interaction = remember { MutableInteractionSource() }
    val scale = rememberPressScale(interaction, pressedScale = 0.965f)
    val labelColor by animateColorAsState(
        targetValue = contentColor,
        animationSpec = tween(160),
        label = "ghost-btn-color"
    )
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .then(if (bordered) Modifier.border(1.dp, TempoColors.Hairline, shape) else Modifier)
            .clickable(
                interactionSource = interaction,
                indication = androidx.compose.material3.ripple(color = labelColor.copy(alpha = 0.16f)),
                onClick = onClick
            )
            .padding(horizontal = 18.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text.uppercase(Locale.ENGLISH),
            style = MicroLabel,
            color = labelColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Plain text button with no chrome at all — used for UNDO and small inline actions. */
@Composable
fun TextAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = TempoColors.TextLow
) {
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text.uppercase(Locale.ENGLISH), style = MicroLabel, color = color)
    }
}

/** Square icon tap target, guaranteed to clear 44dp. */
@Composable
fun IconTap(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = TempoColors.TextMid,
    size: Dp = 22.dp,
    /** The touch target. 48dp everywhere except in tight corners, e.g. inside a grid card. */
    touchSize: Dp = 48.dp
) {
    Box(
        modifier = modifier
            .size(touchSize)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(imageVector = icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(size))
    }
}

/** Icon with a text label beneath — used in the Spotify strip and the bottom nav. */
@Composable
fun IconTapNamed(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = TempoColors.TextMid,
    iconSize: Dp = 26.dp
) {
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .width(56.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(imageVector = icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(iconSize))
    }
}

/** Round icon-only control. Play / pause / reset live on these. */
@Composable
fun IconRoundButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 68.dp,
    iconSize: Dp = 30.dp,
    filled: Boolean = false
) {
    val accent = LocalTempoAccent.current
    val interaction = remember { MutableInteractionSource() }
    val scale = rememberPressScale(interaction, pressedScale = 0.92f)
    val bg by animateColorAsState(
        targetValue = if (filled) accent else TempoColors.Card,
        animationSpec = tween(180),
        label = "round-btn-bg"
    )
    val border by animateColorAsState(
        targetValue = if (filled) accent else TempoColors.Hairline,
        animationSpec = tween(180),
        label = "round-btn-border"
    )
    val tint by animateColorAsState(
        targetValue = if (filled) LocalTempoOnAccent.current else TempoColors.TextHi,
        animationSpec = tween(180),
        label = "round-btn-tint"
    )
    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, border, CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = androidx.compose.material3.ripple(color = tint.copy(alpha = 0.18f)),
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
    }
}

/* --------------------------------------------------------------------- chips */

@Composable
fun TempoChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = LocalTempoAccent.current
) {
    val shape = RoundedCornerShape(14.dp)
    val interaction = remember { MutableInteractionSource() }
    val scale = rememberPressScale(interaction, pressedScale = 0.95f)
    val bg by animateColorAsState(
        targetValue = if (selected) accent.copy(alpha = 0.14f) else TempoColors.Card,
        animationSpec = tween(180),
        label = "chip-bg"
    )
    val border by animateColorAsState(
        targetValue = if (selected) accent.copy(alpha = 0.58f) else TempoColors.Hairline,
        animationSpec = tween(180),
        label = "chip-border"
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) accent else TempoColors.TextMid,
        animationSpec = tween(180),
        label = "chip-text"
    )
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(bg)
            .border(width = 1.dp, color = border, shape = shape)
            .clickable(
                interactionSource = interaction,
                indication = androidx.compose.material3.ripple(color = accent.copy(alpha = 0.16f)),
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MicroLabel,
            color = textColor,
            maxLines = 1
        )
    }
}

/** Small round day chip used by the rest-day picker. */
@Composable
fun DayChip(
    letter: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = LocalTempoAccent.current
) {
    val interaction = remember { MutableInteractionSource() }
    val scale = rememberPressScale(interaction, pressedScale = 0.90f)
    val bg by animateColorAsState(
        targetValue = if (selected) accent.copy(alpha = 0.16f) else TempoColors.CardHi,
        animationSpec = tween(180),
        label = "day-bg"
    )
    val border by animateColorAsState(
        targetValue = if (selected) accent.copy(alpha = 0.62f) else TempoColors.Hairline,
        animationSpec = tween(180),
        label = "day-border"
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) accent else TempoColors.TextLow,
        animationSpec = tween(180),
        label = "day-text"
    )
    Box(
        modifier = modifier
            .size(44.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(bg)
            .border(width = 1.dp, color = border, shape = CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = androidx.compose.material3.ripple(color = accent.copy(alpha = 0.18f)),
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = letter,
            style = MicroLabel,
            color = textColor
        )
    }
}

/* ------------------------------------------------------------------ stat pill */

@Composable
fun StatPill(
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(TempoColors.CardHi)
            .border(1.dp, TempoColors.Hairline, RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Text(
            text = value,
            style = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Light,
                fontSize = 22.sp,
                letterSpacing = (-0.6).sp,
                fontFeatureSettings = "tnum"
            ),
            color = TempoColors.TextHi,
            maxLines = 1
        )
        Spacer(Modifier.height(3.dp))
        SectionLabel(label)
    }
}

/* ------------------------------------------------------------------ toggles */

/** Minimal segmented control with a gliding spring indicator: TIMER | STOPWATCH, etc. */
@Composable
fun SegmentedTextToggle(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = LocalTempoAccent.current,
    labelStyle: TextStyle = MicroLabel
) {
    val count = options.size.coerceAtLeast(1)
    val clamped = selectedIndex.coerceIn(0, count - 1)
    val slotWidth = 104.dp
    val indicatorOffset by animateDpAsState(
        targetValue = slotWidth * clamped,
        animationSpec = spring(
            dampingRatio = 0.82f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "segment-slide"
    )

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(TempoColors.Card)
            .border(1.dp, TempoColors.Hairline, RoundedCornerShape(14.dp))
            .padding(3.dp)
    ) {
        // Gliding accent pill behind the active label
        Box(
            modifier = Modifier
                .offset { IntOffset(indicatorOffset.roundToPx(), 0) }
                .width(slotWidth)
                .height(40.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(accent.copy(alpha = 0.15f))
                .border(1.dp, accent.copy(alpha = 0.28f), RoundedCornerShape(11.dp))
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
            options.forEachIndexed { index, label ->
                val selected = index == clamped
                val color by animateColorAsState(
                    targetValue = if (selected) accent else TempoColors.TextLow,
                    animationSpec = tween(180),
                    label = "segment-label-$index"
                )
                Box(
                    modifier = Modifier
                        .width(slotWidth)
                        .height(40.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .clickable { onSelect(index) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label.uppercase(Locale.ENGLISH),
                        style = labelStyle,
                        color = color,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/* -------------------------------------------------------------------- fields */

/** Dark, hairline, label-above field used by the workout editor and Library dialogs. */
@Composable
fun TempoField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true,
    placeholder: String? = null
) {
    Column(modifier) {
        SectionLabel(label)
        Spacer(Modifier.height(8.dp))
        androidx.compose.foundation.text.BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = keyboardType),
            textStyle = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontSize = 17.sp,
                color = TempoColors.TextHi,
                fontFeatureSettings = "tnum"
            ),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(LocalTempoAccent.current),
            visualTransformation = VisualTransformation.None,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(TempoColors.CardHi)
                .border(1.dp, TempoColors.Hairline, RoundedCornerShape(14.dp))
                .padding(horizontal = 14.dp, vertical = 14.dp),
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty() && placeholder != null) {
                        Text(
                            text = placeholder,
                            style = TextStyle(fontSize = 17.sp, color = TempoColors.TextLow)
                        )
                    }
                    inner()
                }
            }
        )
    }
}

/* --------------------------------------------------------------------- misc */

/**
 * A gallery-style zoomable image surface.
 *
 * Pinch zooming is anchored at the fingers instead of the frame centre, panning
 * is clamped to the image edges and carries fling inertia on release, and
 * double-tap animates smoothly into the tapped spot (or back to fit). The image
 * is drawn with a graphics layer, so zooming never re-decodes the bitmap.
 *
 * A plain one-finger drag at fit scale is deliberately left unhandled, so the
 * surrounding dialog stays free to gesture-dismiss at 1x.
 */
@Composable
fun ZoomableImage(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    maxScale: Float = 8f,
    onScaleChanged: (Float) -> Unit = {}
) {
    val scope = rememberCoroutineScope()

    var scale by remember(model) { mutableFloatStateOf(1f) }
    var offset by remember(model) { mutableStateOf(Offset.Zero) }
    var viewport by remember { mutableStateOf(Size.Zero) }
    var imageSize by remember(model) { mutableStateOf(Size.Zero) }

    // The running double-tap / fling animation, dropped the moment a finger lands
    // and killed outright when the model changes.
    var animJob by remember { mutableStateOf<Job?>(null) }
    DisposableEffect(model) { onDispose { animJob?.cancel() } }

    val maxZoom = max(1f, maxScale)

    /** Largest pan that still keeps the scaled image's edges on screen. */
    fun maxOffsetFor(currentScale: Float): Offset {
        if (imageSize.width <= 0f || imageSize.height <= 0f || viewport.width <= 0f || viewport.height <= 0f) {
            return Offset.Zero
        }
        val fit = min(viewport.width / imageSize.width, viewport.height / imageSize.height)
        return Offset(
            max(0f, (imageSize.width * fit * currentScale - viewport.width) / 2f),
            max(0f, (imageSize.height * fit * currentScale - viewport.height) / 2f)
        )
    }

    fun clampOffset(value: Offset, currentScale: Float): Offset {
        val max = maxOffsetFor(currentScale)
        return Offset(value.x.coerceIn(-max.x, max.x), value.y.coerceIn(-max.y, max.y))
    }

    /** Scale/pan update that keeps the content under [anchor] glued to it. */
    fun anchoredOffset(anchor: Offset, newScale: Float, startScale: Float, startOffset: Offset): Offset {
        val k = if (startScale > 0f) newScale / startScale else 1f
        val centre = Offset(viewport.width / 2f, viewport.height / 2f)
        return Offset(
            anchor.x - centre.x - (anchor.x - centre.x - startOffset.x) * k,
            anchor.y - centre.y - (anchor.y - centre.y - startOffset.y) * k
        )
    }

    Box(
        modifier = modifier
            .onSizeChanged {
                viewport = it.toSize()
                offset = clampOffset(offset, scale)
            }
            .clipToBounds(),
        contentAlignment = Alignment.Center
    ) {
        AsyncImage(
            model = model,
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            onSuccess = { state ->
                val drawable = state.result.drawable
                imageSize = Size(drawable.intrinsicWidth.toFloat(), drawable.intrinsicHeight.toFloat())
            },
            modifier = Modifier
                .fillMaxSize()
                // pointerInput stays OUTSIDE the graphics layer: inside it every event
                // would be inverse-mapped into zoomed content space and the math below
                // (which lives in viewport pixels) would drift by a factor of scale.
                .pointerInput(model) {
                    detectGalleryGestures(
                        onGestureStart = { animJob?.cancel() },
                        onGesture = gesture@{ pan, zoom, centroid ->
                            val zooming = abs(zoom - 1f) > 0.003f
                            if (!zooming && scale <= 1.001f) return@gesture false

                            animJob?.cancel()
                            val startScale = scale
                            val newScale = (startScale * zoom).coerceIn(1f, maxZoom)
                            offset = clampOffset(anchoredOffset(centroid, newScale, startScale, offset) + pan, newScale)
                            scale = newScale
                            onScaleChanged(scale)
                            true
                        },
                        onGestureEnd = { velocity ->
                            if (scale <= 1.001f) return@detectGalleryGestures
                            animJob?.cancel()
                            animJob = scope.launch {
                                val decay = FloatExponentialDecaySpec(1.2f)
                                coroutineScope {
                                    if (velocity.x != 0f) {
                                        launch {
                                            animateDecay(offset.x, velocity.x, decay) { value, _ ->
                                                val max = maxOffsetFor(scale).x
                                                offset = offset.copy(x = value.coerceIn(-max, max))
                                            }
                                        }
                                    }
                                    if (velocity.y != 0f) {
                                        launch {
                                            animateDecay(offset.y, velocity.y, decay) { value, _ ->
                                                val max = maxOffsetFor(scale).y
                                                offset = offset.copy(y = value.coerceIn(-max, max))
                                            }
                                        }
                                    }
                                }
                            }
                        },
                        onDoubleTap = { tap ->
                            animJob?.cancel()
                            val startScale = scale
                            val startOffset = offset
                            val targetScale = if (startScale > 1.05f) 1f else min(2.5f, maxZoom)
                            animJob = scope.launch {
                                animate(0f, 1f, animationSpec = tween(280, easing = FastOutSlowInEasing)) { t, _ ->
                                    val newScale = startScale + (targetScale - startScale) * t
                                    scale = newScale
                                    offset = clampOffset(anchoredOffset(tap, newScale, startScale, startOffset), newScale)
                                    onScaleChanged(newScale)
                                }
                            }
                        }
                    )
                }
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                }
        )
    }
}

/**
 * One detector for pan + fling, pinch and double-tap so the gestures hand over
 * cleanly instead of fighting over the pointer stream.
 *
 * [onGestureStart] fires the moment a finger lands, so any running fling or
 * double-tap animation can be dropped before the new gesture is interpreted.
 * [onGesture] reports whether the move was handled; when it wasn't (a plain drag
 * at fit scale) nothing is consumed and the event stays free for a parent.
 */
private suspend fun PointerInputScope.detectGalleryGestures(
    onGestureStart: () -> Unit = {},
    onGesture: (pan: Offset, zoom: Float, centroid: Offset) -> Boolean,
    onGestureEnd: (velocity: Velocity) -> Unit,
    onDoubleTap: (tap: Offset) -> Unit
) {
    val velocityTracker = VelocityTracker()
    var lastTapTime = 0L
    var lastTapPosition = Offset.Zero

    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        onGestureStart()
        velocityTracker.resetTracking()
        velocityTracker.addPosition(down.uptimeMillis, down.position)

        val tapStart = down.position
        var lastEventTime = down.uptimeMillis
        var pastTouchSlop = false
        var handled = false
        var sawMultiplePointers = false
        var cancelled = false
        var totalPan = Offset.Zero
        var totalZoom = 1f

        do {
            val event = awaitPointerEvent()
            cancelled = event.changes.any { it.isConsumed }
            if (!cancelled) {
                if (event.changes.count { it.pressed } > 1) sawMultiplePointers = true
                lastEventTime = event.changes.maxOf { it.uptimeMillis }

                val zoom = event.calculateZoom()
                val pan = event.calculatePan()
                val centroid = event.calculateCentroid()

                totalPan += pan
                totalZoom *= zoom

                if (!pastTouchSlop) {
                    // Accumulated motion since the down, not per-event deltas: slow
                    // drags and slow pinches have to cross the slop too.
                    pastTouchSlop = totalPan.getDistance() > viewConfiguration.touchSlop ||
                        abs(totalZoom - 1f) * event.calculateCentroidSize() > viewConfiguration.touchSlop
                }
                if (pastTouchSlop) {
                    velocityTracker.addPosition(lastEventTime, centroid)
                    if (onGesture(pan, zoom, centroid)) {
                        handled = true
                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                }
            }
        } while (!cancelled && event.changes.any { it.pressed })

        if (cancelled) {
            lastTapTime = 0L
            return@awaitEachGesture
        }

        if (handled) {
            val maxFling = viewConfiguration.maximumFlingVelocity
            onGestureEnd(velocityTracker.calculateVelocity(Velocity(maxFling, maxFling)))
        } else if (!pastTouchSlop && !sawMultiplePointers) {
            // A clean tap: a double-tap when it lands near the previous one.
            if (lastTapTime != 0L &&
                lastEventTime - lastTapTime < viewConfiguration.doubleTapTimeoutMillis &&
                (tapStart - lastTapPosition).getDistance() < viewConfiguration.touchSlop * 2f
            ) {
                lastTapTime = 0L
                onDoubleTap(tapStart)
            } else {
                lastTapTime = lastEventTime
                lastTapPosition = tapStart
            }
        } else {
            // A drag or multi-touch was no tap — don't leave stale double-tap state
            // behind for the next tap to pair up with.
            lastTapTime = 0L
        }
    }
}

/** Subtle empty state. Never scolds the user, never uses the word "missed". */
@Composable
fun EmptyBlock(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(text = title, style = com.azhan.tempo.core.TempoTypography.titleMedium, color = TempoColors.TextMid)
        Spacer(Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = com.azhan.tempo.core.TempoTypography.bodySmall,
            color = TempoColors.TextLow,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        if (action != null) {
            Spacer(Modifier.height(18.dp))
            action()
        }
    }
}

/** Row used across Settings: label on the left, control on the right. */
@Composable
fun SettingRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: @Composable (() -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = com.azhan.tempo.core.TempoTypography.titleMedium,
                color = TempoColors.TextHi
            )
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = com.azhan.tempo.core.TempoTypography.bodySmall,
                    color = TempoColors.TextLow
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            CompositionLocalProvider(LocalContentColor provides TempoColors.TextMid) {
                trailing()
            }
        }
    }
}
