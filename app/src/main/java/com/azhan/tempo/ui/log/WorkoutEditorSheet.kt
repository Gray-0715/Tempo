package com.azhan.tempo.ui.log

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.azhan.tempo.core.Fmt
import com.azhan.tempo.core.LocalTempoAccent
import com.azhan.tempo.core.TempoColors
import com.azhan.tempo.core.TempoTypography
import com.azhan.tempo.data.SessionWithCount
import com.azhan.tempo.ui.components.GhostButton
import com.azhan.tempo.ui.components.SectionLabel
import com.azhan.tempo.ui.components.TempoCard
import com.azhan.tempo.ui.components.TempoChip
import com.azhan.tempo.ui.components.TempoField
import java.time.LocalDate
import java.time.YearMonth

/**
 * Adds a forgot-to-log workout, or edits an existing one.
 *
 * Times are typed in 12-hour form ("6:00 PM"), which is also what the app shows everywhere
 * else. Both fields are validated before SAVE lights up, and the end may not precede the
 * start. There is no set count: sets are a live counter during a workout, not part of the
 * saved log.
 */
@Composable
fun WorkoutEditorSheet(
    year: Int,
    month: Int,
    initial: SessionWithCount?,
    onDismiss: () -> Unit,
    onSave: (startMs: Long, endMs: Long) -> Unit
) {
    val accent = LocalTempoAccent.current
    val ym = remember(year, month) { YearMonth.of(year, month) }
    val today = remember { LocalDate.now() }
    val defaultDay = if (YearMonth.from(today) == ym) today.dayOfMonth else 1

    // A fresh entry defaults to the hour that just passed — usually what you forgot to log.
    val nowMs = remember { System.currentTimeMillis() }
    val defaultStart = remember { nowMs - 60L * 60L * 1000L }

    var day by remember {
        mutableIntStateOf(
            initial?.let { Fmt.date(it.session.startTime).dayOfMonth } ?: defaultDay
        )
    }
    var startText by remember {
        mutableStateOf(initial?.let { Fmt.clockField(it.session.startTime) } ?: Fmt.clockField(defaultStart))
    }
    var endText by remember {
        mutableStateOf(
            initial?.let { Fmt.clockField(it.session.endTime ?: it.session.startTime) }
                ?: Fmt.clockField(nowMs)
        )
    }

    val dayDate = ym.atDay(day.coerceIn(1, ym.lengthOfMonth()))
    val startMs = Fmt.parseClock(startText, dayDate)
    val endMs = Fmt.parseClock(endText, dayDate)

    val valid = startMs != null && endMs != null && endMs >= startMs

    Dialog(onDismissRequest = onDismiss) {
        TempoCard(radius = 24.dp, contentPadding = PaddingValues(20.dp)) {
            SectionLabel(if (initial == null) "Add workout" else "Edit workout")
            Spacer(Modifier.height(4.dp))
            Text(
                text = Fmt.monthTitle(year, month),
                style = TempoTypography.bodySmall,
                color = TempoColors.TextLow
            )

            Spacer(Modifier.height(18.dp))

            SectionLabel("Day")
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (d in 1..ym.lengthOfMonth()) {
                    TempoChip(
                        label = d.toString(),
                        selected = d == day,
                        onClick = { day = d }
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TempoField(
                    value = startText,
                    onValueChange = { startText = it.take(8) },
                    label = "Start",
                    keyboardType = KeyboardType.Text,
                    placeholder = "6:00 PM",
                    modifier = Modifier.weight(1f)
                )
                TempoField(
                    value = endText,
                    onValueChange = { endText = it.take(8) },
                    label = "End",
                    keyboardType = KeyboardType.Text,
                    placeholder = "7:00 PM",
                    modifier = Modifier.weight(1f)
                )
            }

            if (!valid) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Check the times \u2014 the end must not be before the start. " +
                        "AM/PM or a 24-hour clock both work.",
                    style = TempoTypography.bodySmall,
                    color = TempoColors.Danger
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
                    onClick = {
                        val s = startMs
                        val e = endMs
                        if (s != null && e != null && e >= s) onSave(s, e)
                    },
                    modifier = Modifier.weight(1f),
                    contentColor = if (valid) accent else TempoColors.TextLow
                )
            }
        }
    }
}
