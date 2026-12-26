package com.azhan.tempo.ui.library

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.VideoFrameDecoder
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import com.azhan.tempo.core.Fmt
import com.azhan.tempo.core.LocalTempoAccent
import com.azhan.tempo.core.TempoColors
import com.azhan.tempo.core.TempoTypography
import com.azhan.tempo.data.ExerciseEntity
import com.azhan.tempo.ui.components.EmptyBlock
import com.azhan.tempo.ui.components.GhostButton
import com.azhan.tempo.ui.components.IconTap
import com.azhan.tempo.ui.components.SectionLabel
import com.azhan.tempo.ui.components.TempoCard
import com.azhan.tempo.ui.components.TempoField
import kotlinx.coroutines.delay

/**
 * The tucked-away exercise library. Reached only from the small fitness icon on home —
 * deliberately not a bottom-nav destination, because it is not part of a workout.
 */
@Composable
fun LibraryScreen(
    onBack: () -> Unit,
    vm: LibraryViewModel = viewModel()
) {
    val context = LocalContext.current
    val accent = LocalTempoAccent.current
    val exercises by vm.exercises.collectAsState()
    val videoImageLoader = rememberVideoImageLoader(context)

    var showAdd by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<ExerciseEntity?>(null) }
    var deleting by remember { mutableStateOf<ExerciseEntity?>(null) }
    var playing by remember { mutableStateOf<ExerciseEntity?>(null) }

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconTap(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    onClick = onBack
                )
                Spacer(Modifier.width(4.dp))
                Column(Modifier.weight(1f)) {
                    SectionLabel("Library")
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "Exercises",
                        style = TempoTypography.titleMedium,
                        color = TempoColors.TextHi
                    )
                }
                // A plus, not a word.
                IconTap(
                    icon = Icons.Default.Add,
                    contentDescription = "Add exercise",
                    onClick = { showAdd = true },
                    tint = accent
                )
            }
        }

        if (exercises.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyBlock(
                    title = "Nothing here yet.",
                    subtitle = "Add a name and a video clip.",
                    action = {
                        GhostButton(
                            text = "Add exercise",
                            onClick = { showAdd = true },
                            contentColor = accent
                        )
                    }
                )
            }
        } else {
            items(exercises, key = { it.id }) { exercise ->
                ExerciseCard(
                    exercise = exercise,
                    imageLoader = videoImageLoader,
                    onPlay = { playing = exercise },
                    onEdit = { editing = exercise },
                    onDelete = { deleting = exercise }
                )
            }
        }
    }

    if (showAdd) {
        ExerciseDialog(
            title = "New exercise",
            initial = null,
            onDismiss = { showAdd = false },
            onSave = { name, uri ->
                showAdd = false
                vm.add(name, uri)
            }
        )
    }

    val editingNow = editing
    if (editingNow != null) {
        ExerciseDialog(
            title = "Edit exercise",
            initial = editingNow,
            onDismiss = { editing = null },
            onSave = { name, uri ->
                editing = null
                vm.update(editingNow, name, uri)
            }
        )
    }

    val deletingNow = deleting
    if (deletingNow != null) {
        DeleteExerciseDialog(
            name = deletingNow.name,
            onCancel = { deleting = null },
            onConfirm = {
                deleting = null
                vm.delete(deletingNow.id)
            }
        )
    }

    val nowPlaying = playing
    if (nowPlaying != null) {
        ExercisePlayerDialog(
            exercise = nowPlaying,
            onDismiss = { playing = null }
        )
    }
}

/* ------------------------------------------------------------------- the card */

@Composable
private fun ExerciseCard(
    exercise: ExerciseEntity,
    imageLoader: ImageLoader,
    onPlay: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val accent = LocalTempoAccent.current

    TempoCard(radius = 20.dp, contentPadding = PaddingValues(0.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(exercise.videoUri)
                    .videoFrameMillis(1_000L)
                    .build(),
                imageLoader = imageLoader,
                contentDescription = exercise.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(onClick = onPlay)
            )

            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(Color(0xB307080A)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        // Actions live in the strip under the clip, not floating over it — they used to
        // sit on top of the thumbnail and were easy to miss (and easy to hit by accident).
        //
        // The name gets a line of its own: sharing the row with two 48dp buttons left it
        // about 40dp wide, which is why "Lat Pullover" arrived as "Lat…".
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 4.dp)
        ) {
            Text(
                text = exercise.name,
                style = TempoTypography.bodyMedium,
                color = TempoColors.TextHi,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconTap(
                    icon = Icons.Default.Edit,
                    contentDescription = "Edit ${exercise.name}",
                    onClick = onEdit,
                    tint = TempoColors.TextMid,
                    size = 16.dp,
                    touchSize = 34.dp
                )
                IconTap(
                    icon = Icons.Default.Delete,
                    contentDescription = "Delete ${exercise.name}",
                    onClick = onDelete,
                    tint = TempoColors.TextMid,
                    size = 16.dp,
                    touchSize = 34.dp
                )
            }
        }
    }
}

@Composable
private fun rememberVideoImageLoader(context: Context): ImageLoader =
    remember(context) {
        ImageLoader.Builder(context)
            .components { add(VideoFrameDecoder.Factory()) }
            .build()
    }

/* ---------------------------------------------------------- add / edit dialog */

@Composable
private fun ExerciseDialog(
    title: String,
    initial: ExerciseEntity?,
    onDismiss: () -> Unit,
    onSave: (name: String, uri: Uri) -> Unit
) {
    val context = LocalContext.current
    val accent = LocalTempoAccent.current

    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var picked by remember {
        mutableStateOf(initial?.videoUri?.let { runCatching { Uri.parse(it) }.getOrNull() })
    }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            // Persist read access so the clip still resolves after a reboot.
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            picked = uri
        }
    }

    val canSave = name.isNotBlank() && picked != null

    Dialog(onDismissRequest = onDismiss) {
        TempoCard(radius = 24.dp) {
            SectionLabel(title)
            Spacer(Modifier.height(16.dp))

            TempoField(
                value = name,
                onValueChange = { name = it.take(48) },
                label = "Name",
                placeholder = "Bench press"
            )

            Spacer(Modifier.height(16.dp))

            SectionLabel("Video clip")
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                GhostButton(
                    text = if (picked == null) "Choose clip" else "Change clip",
                    onClick = { picker.launch(arrayOf("video/*")) },
                    contentColor = accent
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = if (picked == null) "No clip chosen" else "Clip ready",
                    style = TempoTypography.bodySmall,
                    color = if (picked == null) TempoColors.TextLow else TempoColors.TextMid,
                    maxLines = 1
                )
            }

            Spacer(Modifier.height(22.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GhostButton("Cancel", onDismiss, Modifier.weight(1f))
                GhostButton(
                    text = "Save",
                    onClick = { if (canSave) picked?.let { onSave(name.trim(), it) } },
                    modifier = Modifier.weight(1f),
                    contentColor = if (canSave) accent else TempoColors.TextLow
                )
            }
        }
    }
}

@Composable
private fun DeleteExerciseDialog(
    name: String,
    onCancel: () -> Unit,
    onConfirm: () -> Unit
) {
    Dialog(onDismissRequest = onCancel) {
        TempoCard(radius = 24.dp) {
            SectionLabel("Delete exercise")
            Spacer(Modifier.height(10.dp))
            Text(
                text = "\u201c$name\u201d and its clip will be removed from the library. " +
                    "Logged workouts are not affected.",
                style = TempoTypography.bodySmall,
                color = TempoColors.TextLow
            )
            Spacer(Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GhostButton("Cancel", onCancel, Modifier.weight(1f))
                GhostButton(
                    text = "Delete",
                    onClick = onConfirm,
                    modifier = Modifier.weight(1f),
                    contentColor = TempoColors.Danger
                )
            }
        }
    }
}

/* -------------------------------------------------------------- video player */

@Composable
private fun ExercisePlayerDialog(
    exercise: ExerciseEntity,
    onDismiss: () -> Unit
) {
    // Full screen means the whole screen: no card, no title, no padding — just the clip with
    // two small buttons floating over it. Portrait clips are the normal case here, and a 16:9
    // box wasted most of the display on one.
    var fullscreen by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        if (fullscreen) {
            // The dialog window can be taller than the display, so measure the overshoot and
            // keep the bar above the real bottom edge instead of half under the gesture bar.
            val screenHeight = LocalConfiguration.current.screenHeightDp.dp
            BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
                val overshoot = (maxHeight - screenHeight).coerceAtLeast(0.dp)
                VideoPlayer(
                    videoUri = exercise.videoUri,
                    modifier = Modifier.fillMaxSize(),
                    corner = 0.dp,
                    barPadding = 22.dp,
                    barBottomInset = overshoot + 16.dp
                )
                Row(
                    modifier = Modifier.align(Alignment.TopEnd).padding(top = 46.dp, end = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GlassIcon(Icons.Default.FullscreenExit, "Smaller") { fullscreen = false }
                    GlassIcon(Icons.Default.Close, "Close", onDismiss)
                }
            }
        } else {
            Box(
                modifier = Modifier.fillMaxSize().padding(20.dp),
                contentAlignment = Alignment.Center
            ) {
                TempoCard(radius = 24.dp, contentPadding = PaddingValues(16.dp)) {
                    ExercisePlayerHeader(
                        name = exercise.name,
                        onExpand = { fullscreen = true },
                        onClose = onDismiss
                    )
                    Spacer(Modifier.height(14.dp))
                    VideoPlayer(
                        videoUri = exercise.videoUri,
                        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
                        corner = 16.dp
                    )
                }
            }
        }
    }
}

@Composable
private fun ExercisePlayerHeader(
    name: String,
    onExpand: () -> Unit,
    onClose: () -> Unit
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            SectionLabel("Exercise")
            Spacer(Modifier.height(3.dp))
            Text(
                text = name,
                style = TempoTypography.titleMedium,
                color = TempoColors.TextHi,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconTap(
            icon = Icons.Default.Fullscreen,
            contentDescription = "Full screen",
            onClick = onExpand,
            tint = TempoColors.TextMid
        )
        IconTap(
            icon = Icons.Default.Close,
            contentDescription = "Close",
            onClick = onClose,
            tint = TempoColors.TextLow
        )
    }
}

/** An icon on a translucent disc, so it stays readable over a bright frame of video. */
@Composable
private fun GlassIcon(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(Color(0xA6101216))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = Color.White,
            modifier = Modifier.size(20.dp)
        )
    }
}

/** Holds the player so the gestures can drive it without recomposing. */
private class VideoHolder {
    var view: VideoView? = null
}

/**
 * The clip, with a hairline progress bar along the bottom and two ways to seek: slide a finger
 * across the picture, or slide along the bar itself.
 */
@Composable
private fun VideoPlayer(
    videoUri: String,
    modifier: Modifier = Modifier,
    corner: Dp = 16.dp,
    barPadding: Dp = 12.dp,
    barBottomInset: Dp = 0.dp
) {
    val accent = LocalTempoAccent.current
    val holder = remember { VideoHolder() }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var scrubMs by remember { mutableLongStateOf(-1L) }

    // The player only exposes its position by being asked, so ask — 5 times a second is
    // plenty for a progress bar.
    LaunchedEffect(videoUri) {
        while (true) {
            val player = holder.view
            val duration = player?.duration ?: 0
            if (player != null && duration > 0) {
                durationMs = duration.toLong()
                if (scrubMs < 0L) positionMs = player.currentPosition.toLong()
            }
            delay(200L)
        }
    }

    val shown = if (scrubMs >= 0L) scrubMs else positionMs
    val fraction = if (durationMs > 0L) {
        (shown.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(corner))
            .background(TempoColors.Ink)
    ) {
        AndroidView(
            factory = { ctx ->
                VideoView(ctx).apply {
                    holder.view = this
                    setVideoURI(Uri.parse(videoUri))
                    setOnPreparedListener { player ->
                        player.isLooping = true
                        player.setVolume(0f, 0f)
                        start()
                    }
                }
            },
            onRelease = { view ->
                runCatching { view.stopPlayback() }
                holder.view = null
            },
            modifier = Modifier.matchParentSize()
        )

        // A transparent layer over the clip so the drag is ours and not the view's.
        Box(
            modifier = Modifier
                .matchParentSize()
                .pointerInput(videoUri) {
                    var travelled = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { travelled = 0f },
                        onDragEnd = {
                            val player = holder.view
                            val duration = player?.duration ?: 0
                            if (player != null && duration > 0 && travelled != 0f) {
                                val delta = (travelled / size.width.toFloat() * duration).toLong()
                                player.seekTo(
                                    (player.currentPosition + delta)
                                        .coerceIn(0L, duration.toLong())
                                        .toInt()
                                )
                                positionMs = player.currentPosition.toLong()
                            }
                            travelled = 0f
                            scrubMs = -1L
                        }
                    ) { _, dragAmount ->
                        travelled += dragAmount
                        val player = holder.view
                        val duration = player?.duration ?: 0
                        if (player != null && duration > 0) {
                            val delta = (travelled / size.width.toFloat() * duration).toLong()
                            scrubMs = (player.currentPosition + delta)
                                .coerceIn(0L, duration.toLong())
                        }
                    }
                }
        )

        // The bar: hairline track, accent progress, a dot you can grab. It is wrapped in a
        // column so its own padding is measured from the edge it is aligned to.
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(
                    start = barPadding,
                    end = barPadding,
                    bottom = barPadding + barBottomInset
                )
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(16.dp)
                    .pointerInput(durationMs) {
                    detectTapGestures { offset ->
                        val player = holder.view
                        val duration = player?.duration ?: 0
                        if (player != null && duration > 0) {
                            player.seekTo(
                                ((offset.x / size.width.toFloat()) * duration)
                                    .toInt()
                                    .coerceIn(0, duration)
                            )
                            positionMs = player.currentPosition.toLong()
                        }
                    }
                }
                .pointerInput(durationMs) {
                    var travelled = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { travelled = 0f },
                        onDragEnd = {
                            val player = holder.view
                            val duration = player?.duration ?: 0
                            if (player != null && duration > 0) {
                                val delta = (travelled / size.width.toFloat() * duration).toLong()
                                player.seekTo(
                                    (player.currentPosition + delta)
                                        .coerceIn(0L, duration.toLong())
                                        .toInt()
                                )
                                positionMs = player.currentPosition.toLong()
                            }
                            travelled = 0f
                            scrubMs = -1L
                        }
                    ) { _, dragAmount ->
                        travelled += dragAmount
                        val player = holder.view
                        val duration = player?.duration ?: 0
                        if (player != null && duration > 0) {
                            val delta = (travelled / size.width.toFloat() * duration).toLong()
                            scrubMs = (player.currentPosition + delta)
                                .coerceIn(0L, duration.toLong())
                        }
                    }
                },
                contentAlignment = Alignment.CenterStart
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color(0x6BFFFFFF))
                )
                Box(
                    Modifier
                        .fillMaxWidth(fraction)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(accent)
                )
                Box(Modifier.fillMaxWidth(fraction), contentAlignment = Alignment.CenterEnd) {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(accent))
                }
            }
        }

        // Live position while scrubbing, so it is never blind.
        if (scrubMs >= 0L) {
            Text(
                text = Fmt.countdown(scrubMs),
                style = TempoTypography.titleMedium,
                color = TempoColors.TextHi,
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xCC07080A))
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            )
        }
    }
}
