package com.azhan.tempo.ui.log

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.azhan.tempo.core.Fmt
import com.azhan.tempo.core.LocalTempoAccent
import com.azhan.tempo.core.LocalTempoOnAccent
import com.azhan.tempo.core.MicroLabel
import com.azhan.tempo.core.TempoColors
import com.azhan.tempo.core.TempoTypography
import com.azhan.tempo.ui.components.IconTap
import com.azhan.tempo.ui.components.SectionLabel
import com.azhan.tempo.ui.components.TempoCard
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/**
 * Every mini-month is at least this tall and always draws six week rows.
 *
 * Without a floor the five-row months came out shorter than the six-row ones, so the
 * calendar's boxes were two different sizes. Six identical rows do the rest.
 */
private val MINI_MONTH_HEIGHT = 206.dp
private val MINI_DAY_SIZE = 22.dp
private val MINI_WEEK_HEIGHT = 22.dp

/** Six rows always covers any month, so the card geometry never changes. */
private const val WEEKS_PER_MONTH = 6

/**
 * Today wears a neutral grey, not the accent.
 *
 * Green means one thing only in this app — you trained that day — so today must never wear
 * it. If today does have a workout, the accent fill wins and the grey becomes a ring.
 */
private val TodayGrey = Color(0xFF3A4049)

/**
 * The year calendar: twelve mini-months in a two-column grid. Tapping one opens the month
 * detail. Nothing here guilt-trips the user — days with no workout are just quiet.
 */
@Composable
fun LogScreen(
    onOpenMonth: (year: Int, month: Int) -> Unit,
    vm: LogViewModel = viewModel()
) {
    val year by vm.year.collectAsState()
    val yearWorkouts by vm.yearWorkouts.collectAsState()
    val heat by vm.heat.collectAsState()
    val weeksOnTarget by vm.weeksOnTarget.collectAsState()

    // Re-read on every visit. A workout finished on the dashboard has to show up in the
    // calendar straight away, not only after the next app launch.
    LaunchedEffect(Unit) { vm.refreshYear() }

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            YearHeader(
                year = year,
                yearWorkouts = yearWorkouts,
                weeksOnTarget = weeksOnTarget,
                onPrevious = { vm.shiftYear(-1) },
                onNext = { vm.shiftYear(1) }
            )
        }

        items(count = 12) { index ->
            MiniMonthCard(
                year = year,
                month = index + 1,
                heat = heat,
                onClick = { onOpenMonth(year, index + 1) }
            )
        }
    }
}

@Composable
private fun YearHeader(
    year: Int,
    yearWorkouts: Int,
    weeksOnTarget: Int,
    onPrevious: () -> Unit,
    onNext: () -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconTap(
                icon = Icons.Default.ChevronLeft,
                contentDescription = "Previous year",
                onClick = onPrevious,
                tint = if (year > MIN_LOG_YEAR) TempoColors.TextMid else TempoColors.Hairline
            )
            AnimatedContent(
                targetState = year,
                transitionSpec = {
                    val dir = if (targetState > initialState) 1 else -1
                    (slideInHorizontally(tween(200)) { it / 5 * dir } + fadeIn(tween(180)))
                        .togetherWith(slideOutHorizontally(tween(160)) { -it / 5 * dir } + fadeOut(tween(140)))
                },
                modifier = Modifier.weight(1f),
                label = "log-year"
            ) { displayYear ->
                Text(
                    text = displayYear.toString(),
                    style = TempoTypography.displayLarge,
                    color = TempoColors.TextHi,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            IconTap(
                icon = Icons.Default.ChevronRight,
                contentDescription = "Next year",
                onClick = onNext,
                tint = if (year < MAX_LOG_YEAR) TempoColors.TextMid else TempoColors.Hairline
            )
        }

        Spacer(Modifier.height(6.dp))

        Text(
            text = "${Fmt.pluralWorkouts(yearWorkouts)} this year",
            style = TempoTypography.bodySmall,
            color = TempoColors.TextLow
        )

        if (weeksOnTarget > 0) {
            Spacer(Modifier.height(4.dp))
            SectionLabel(
                text = if (weeksOnTarget == 1) "1 week on target" else "$weeksOnTarget weeks on target"
            )
        }
    }
}

@Composable
private fun MiniMonthCard(
    year: Int,
    month: Int,
    heat: Map<Long, Int>,
    onClick: () -> Unit
) {
    val accent = LocalTempoAccent.current
    val onAccent = LocalTempoOnAccent.current
    val ym = remember(year, month) { YearMonth.of(year, month) }
    val today = remember { LocalDate.now() }

    val leadingBlanks = ym.atDay(1).dayOfWeek.value - 1 // Monday-first grid
    val dayCount = ym.lengthOfMonth()

    TempoCard(
        radius = 20.dp,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
        onClick = onClick,
        modifier = Modifier.heightIn(min = MINI_MONTH_HEIGHT)
    ) {
        SectionLabel(
            text = ym.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH),
            color = TempoColors.TextMid
        )

        Spacer(Modifier.height(10.dp))

        Row(Modifier.fillMaxWidth()) {
            listOf("M", "T", "W", "T", "F", "S", "S").forEach { letter ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(
                        text = letter,
                        style = MicroLabel.copy(fontSize = 8.sp, letterSpacing = 0.5.sp),
                        color = TempoColors.TextLow
                    )
                }
            }
        }

        Spacer(Modifier.height(4.dp))

        // Always six rows, whatever the month — that is what keeps the cards identical.
        repeat(WEEKS_PER_MONTH) { row ->
            Row(
                modifier = Modifier.fillMaxWidth().height(MINI_WEEK_HEIGHT),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(7) { column ->
                    val dayNumber = row * 7 + column - leadingBlanks + 1
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        if (dayNumber in 1..dayCount) {
                            val date = ym.atDay(dayNumber)
                            val trained = heat.containsKey(date.toEpochDay())
                            val isToday = date == today

                            Box(
                                modifier = Modifier
                                    .size(MINI_DAY_SIZE)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            trained -> accent
                                            isToday -> TodayGrey
                                            else -> Color.Transparent
                                        }
                                    )
                                    .then(
                                        if (isToday && trained) {
                                            // Trained today: the grey moves to an outline.
                                            Modifier.border(1.dp, TodayGrey, CircleShape)
                                        } else {
                                            Modifier
                                        }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = dayNumber.toString(),
                                    style = MicroLabel.copy(fontSize = 9.sp, letterSpacing = 0.sp),
                                    color = when {
                                        trained -> onAccent
                                        isToday -> TempoColors.TextHi
                                        else -> TempoColors.TextLow
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
