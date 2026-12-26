package com.azhan.tempo.ui.log

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.viewmodel.compose.viewModel
import com.azhan.tempo.core.Fmt
import com.azhan.tempo.core.LocalTempoAccent
import com.azhan.tempo.core.LocalTempoOnAccent
import com.azhan.tempo.core.MicroLabel
import com.azhan.tempo.core.TempoColors
import com.azhan.tempo.core.TempoTypography
import com.azhan.tempo.data.MonthStats
import com.azhan.tempo.data.SessionWithCount
import com.azhan.tempo.data.durationMs
import com.azhan.tempo.ui.components.EmptyBlock
import com.azhan.tempo.ui.components.GhostButton
import com.azhan.tempo.ui.components.HairlineDivider
import com.azhan.tempo.ui.components.IconTap
import com.azhan.tempo.ui.components.SectionLabel
import com.azhan.tempo.ui.components.StatPill
import com.azhan.tempo.ui.components.TempoCard

@Composable
fun MonthDetailScreen(
    year: Int,
    month: Int,
    onBack: () -> Unit,
    vm: LogViewModel = viewModel()
) {
    val accent = LocalTempoAccent.current
    val detail by vm.monthDetail.collectAsState()
    val plannedDays by vm.plannedDays.collectAsState()
    val settings by vm.settings.collectAsState()

    LaunchedEffect(year, month) { vm.loadMonth(year, month) }

    var showEditor by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<SessionWithCount?>(null) }
    var deleting by remember { mutableStateOf<SessionWithCount?>(null) }

    val data = detail
    val sessions = data?.sessions.orEmpty()
    val stats = data?.stats ?: MonthStats()

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 8.dp,
                bottom = 120.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconTap(
                            icon = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            onClick = onBack
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = Fmt.monthTitle(year, month),
                            style = TempoTypography.titleMedium,
                            color = TempoColors.TextHi
                        )
                    }
                    Spacer(Modifier.height(16.dp))

                    TempoCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            StatPill(
                                value = stats.workouts.toString(),
                                label = "Workouts",
                                modifier = Modifier.weight(1f)
                            )
                            StatPill(
                                value = if (stats.workouts == 0) "\u2014" else Fmt.durationShort(stats.totalMs),
                                label = "Total time",
                                modifier = Modifier.weight(1f)
                            )
                            StatPill(
                                value = if (stats.workouts == 0) "\u2014" else Fmt.durationShort(stats.longestMs),
                                label = "Longest",
                                modifier = Modifier.weight(1f)
                            )
                        }

                        val busiest = stats.mostActiveDay
                        if (busiest != null && stats.mostActiveDayCount > 1) {
                            Spacer(Modifier.height(16.dp))
                            HairlineDivider()
                            Spacer(Modifier.height(14.dp))
                            SectionLabel("Most active day")
                            Spacer(Modifier.height(5.dp))
                            Text(
                                text = "${busiest.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() }} " +
                                    "\u00b7 ${Fmt.pluralWorkouts(stats.mostActiveDayCount)}",
                                style = TempoTypography.bodyMedium,
                                color = TempoColors.TextMid
                            )
                        }

                        val targetDays = plannedDays.coerceAtLeast(settings.monthlyGoal).coerceAtLeast(1)
                        val goalProgress = (stats.workouts.toFloat() / targetDays.toFloat()).coerceIn(0f, 1f)

                        Spacer(Modifier.height(16.dp))
                        HairlineDivider()
                        Spacer(Modifier.height(14.dp))
                        SectionLabel("Planned")
                        Spacer(Modifier.height(5.dp))
                        Text(
                            text = "${stats.workouts} of $targetDays " +
                                "training days \u00b7 rest days excluded",
                            style = TempoTypography.bodySmall,
                            color = TempoColors.TextLow
                        )
                        Spacer(Modifier.height(10.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(TempoColors.Hairline)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(goalProgress)
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(accent)
                            )
                        }
                    }

                    Spacer(Modifier.height(20.dp))
                    SectionLabel("Sessions")
                    Spacer(Modifier.height(6.dp))
                }
            }

            if (sessions.isEmpty()) {
                item {
                    EmptyBlock(
                        title = "No workout logged this month.",
                        subtitle = "Tap + to add one manually."
                    )
                }
            } else {
                items(sessions, key = { it.session.id }) { row ->
                    SessionRow(
                        row = row,
                        onEdit = {
                            editing = row
                            showEditor = true
                        },
                        onDelete = { deleting = row }
                    )
                }
            }
        }

        // Manual-entry FAB. The only way to add a workout by hand, and it stays out of the way.
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(20.dp)
                .size(60.dp)
                .clip(CircleShape)
                .background(accent)
                .clickable {
                    editing = null
                    showEditor = true
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = "Add workout",
                tint = LocalTempoOnAccent.current
            )
        }
    }

    if (showEditor) {
        WorkoutEditorSheet(
            year = year,
            month = month,
            initial = editing,
            onDismiss = {
                showEditor = false
                editing = null
            },
            onSave = { startMs, endMs ->
                val target = editing
                showEditor = false
                editing = null
                if (target == null) {
                    vm.addManualWorkout(year, month, startMs, endMs)
                } else {
                    vm.moveWorkout(year, month, target.session.id, startMs, endMs)
                }
            }
        )
    }

    val pending = deleting
    if (pending != null) {
        DeleteWorkoutDialog(
            onCancel = { deleting = null },
            onConfirm = {
                deleting = null
                vm.deleteWorkout(year, month, pending.session.id)
            }
        )
    }
}

@Composable
private fun SessionRow(
    row: SessionWithCount,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val session = row.session
    val end = session.endTime ?: session.startTime

    TempoCard(radius = 18.dp, contentPadding = PaddingValues(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = Fmt.shortDate(session.startTime),
                        style = TempoTypography.titleMedium,
                        color = TempoColors.TextHi
                    )
                    if (session.manual) {
                        Spacer(Modifier.width(8.dp))
                        ManualBadge()
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = Fmt.clockRange(session.startTime, end),
                    style = TempoTypography.bodySmall,
                    color = TempoColors.TextLow
                )
            }

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = Fmt.durationShort(session.durationMs),
                    style = TempoTypography.titleMedium,
                    color = TempoColors.TextHi
                )
            }

            Spacer(Modifier.width(4.dp))
            IconTap(Icons.Default.Edit, "Edit workout", onEdit, tint = TempoColors.TextLow, size = 18.dp)
            IconTap(Icons.Default.Delete, "Delete workout", onDelete, tint = TempoColors.TextLow, size = 18.dp)
        }
    }
}

@Composable
private fun ManualBadge() {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(TempoColors.CardHi)
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = "MANUAL",
            style = MicroLabel.copy(fontSize = 8.sp, letterSpacing = 1.sp),
            color = TempoColors.TextLow
        )
    }
}

@Composable
private fun DeleteWorkoutDialog(onCancel: () -> Unit, onConfirm: () -> Unit) {
    Dialog(onDismissRequest = onCancel) {
        TempoCard(radius = 24.dp) {
            SectionLabel("Delete workout")
            Spacer(Modifier.height(10.dp))
            Text(
                text = "This removes the session and its sets. It cannot be undone.",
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
