package com.azhan.tempo.ui.settings

import android.app.Activity
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.azhan.tempo.TempoApp
import com.azhan.tempo.core.Fmt
import com.azhan.tempo.core.Haptics
import com.azhan.tempo.core.LocalTempoAccent
import com.azhan.tempo.core.LocalTempoOnAccent
import com.azhan.tempo.core.TempoColors
import com.azhan.tempo.core.TempoTypography
import com.azhan.tempo.data.TempoPrefs
import com.azhan.tempo.timer.LiveUpdates
import com.azhan.tempo.timer.TempoAlarmAudio
import com.azhan.tempo.ui.components.DayChip
import com.azhan.tempo.ui.components.GhostButton
import com.azhan.tempo.ui.components.HairlineDivider
import com.azhan.tempo.ui.components.IconTap
import com.azhan.tempo.ui.components.SectionLabel
import com.azhan.tempo.ui.components.TempoCard
import com.azhan.tempo.ui.components.TextAction
import kotlinx.coroutines.launch

/**
 * Settings. Grouped, quiet, and never more than one tap deep.
 *
 * The prefs store is read directly here rather than through a ViewModel — it is a single
 * DataStore flow and every write is fire-and-forget.
 */
@Composable
fun SettingsScreen(onBack: (() -> Unit)? = null) {
    val context = LocalContext.current
    val accent = LocalTempoAccent.current
    val prefs = remember(context) { (context.applicationContext as TempoApp).container.prefs }
    val scope = rememberCoroutineScope()

    val settings by prefs.flow.collectAsState(initial = TempoPrefs())

    val previewAudio = remember { TempoAlarmAudio() }
    var previewing by remember { mutableStateOf(false) }
    var showSoundDialog by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose { previewAudio.stop() }
    }

    // Re-check the full-screen-intent grant whenever the user comes back from system settings.
    var resumeTick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumeTick++ }

    val canUseFullScreenIntent = remember(resumeTick) { hasFullScreenIntent(context) }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            scope.launch { prefs.setScheduleImageUri(uri.toString()) }
        }
    }

    val audioFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val title = queryDisplayName(context, uri) ?: "Custom audio"
            scope.launch { prefs.setTimerSoundChoice(uri.toString(), title) }
        }
    }

    val ringtonePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val picked: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            if (picked != null) {
                val title = runCatching {
                    RingtoneManager.getRingtone(context, picked)?.getTitle(context)
                }.getOrNull() ?: "System tone"
                scope.launch { prefs.setTimerSoundChoice(picked.toString(), title) }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
    ) {
        Spacer(Modifier.height(6.dp))

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) {
                IconTap(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    onClick = onBack
                )
            }
            Text(
                text = "Settings",
                style = TempoTypography.headlineMedium,
                color = TempoColors.TextHi
            )
        }

        Spacer(Modifier.height(24.dp))

        // ------------------------------------------------------------ permission

        if (!canUseFullScreenIntent) {
            TempoCard(borderColor = accent.copy(alpha = 0.45f)) {
                SectionLabel("Action needed", color = accent)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Allow full-screen alarms",
                    style = TempoTypography.titleMedium,
                    color = TempoColors.TextHi
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Android 14 and newer needs your permission before Tempo can wake the " +
                        "screen when a rest finishes.",
                    style = TempoTypography.bodySmall,
                    color = TempoColors.TextLow
                )
                Spacer(Modifier.height(16.dp))
                GhostButton(
                    text = "Open alarm settings",
                    onClick = { openFullScreenIntentSettings(context) },
                    contentColor = accent
                )
            }
            Spacer(Modifier.height(20.dp))
        }

        // ----------------------------------------------------------- timer alerts

        SettingsGroup("Timer alerts") {
            ToggleRow(
                title = "Timer sound",
                subtitle = "Play a chime or song when your rest ends",
                checked = settings.timerSound,
                onCheckedChange = { enabled ->
                    if (!enabled && previewing) {
                        previewAudio.stop()
                        previewing = false
                    }
                    scope.launch { prefs.setTimerSound(enabled) }
                }
            )

            AnimatedVisibility(
                visible = settings.timerSound,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column {
                    HairlineDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "Alert tone",
                                style = TempoTypography.titleMedium,
                                color = TempoColors.TextHi
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = settings.timerSoundName ?: "Tempo Chime",
                                style = TempoTypography.bodySmall,
                                color = accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        IconTap(
                            icon = if (previewing) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            contentDescription = if (previewing) "Stop preview" else "Preview sound",
                            onClick = {
                                Haptics.tick()
                                if (previewing) {
                                    previewAudio.stop()
                                    previewing = false
                                } else {
                                    previewing = true
                                    previewAudio.preview(context, settings.timerSoundUri) {
                                        previewing = false
                                    }
                                }
                            },
                            tint = if (previewing) accent else TempoColors.TextMid,
                            size = 20.dp
                        )
                        Spacer(Modifier.width(4.dp))
                        GhostButton(
                            text = "Choose",
                            onClick = {
                                if (previewing) {
                                    previewAudio.stop()
                                    previewing = false
                                }
                                showSoundDialog = true
                            },
                            contentColor = accent
                        )
                    }
                }
            }

            HairlineDivider()
            ToggleRow(
                title = "Timer vibration",
                subtitle = "Vibrate when your rest ends",
                checked = settings.timerVibrate,
                onCheckedChange = { scope.launch { prefs.setTimerVibrate(it) } }
            )
            HairlineDivider()
            ToggleRow(
                title = "Insistent alarm",
                subtitle = "Keep repeating sound and vibration until stopped",
                checked = settings.insistentAlarm,
                onCheckedChange = { scope.launch { prefs.setInsistentAlarm(it) } }
            )
        }

        // --------------------------------------------------------------- workout

        SettingsGroup("Workout") {
            ToggleRow(
                title = "Keep screen awake",
                subtitle = "Screen stays on while a session or timer runs",
                checked = settings.keepAwake,
                onCheckedChange = { scope.launch { prefs.setKeepAwake(it) } }
            )
            HairlineDivider()
            ToggleRow(
                title = "Haptics",
                subtitle = "Light tactile buzz on buttons, chips and Synapse",
                checked = settings.haptics,
                onCheckedChange = { scope.launch { prefs.setHaptics(it) } }
            )
        }

        // -------------------------------------------------------------- schedule

        SectionLabel("Schedule")
        Spacer(Modifier.height(10.dp))
        TempoCard(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().height(56.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Schedule image",
                        style = TempoTypography.titleMedium,
                        color = TempoColors.TextHi
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (settings.scheduleImageUri == null) {
                            "No image chosen"
                        } else {
                            "Shown on the home screen"
                        },
                        style = TempoTypography.bodySmall,
                        color = TempoColors.TextLow
                    )
                }
                GhostButton(
                    text = "Change",
                    onClick = { imagePicker.launch(arrayOf("image/*")) },
                    contentColor = accent
                )
            }

            if (settings.scheduleImageUri != null) {
                HairlineDivider()
                Box(Modifier.padding(vertical = 6.dp)) {
                    TextAction(
                        text = "Remove image",
                        onClick = { scope.launch { prefs.setScheduleImageUri(null) } },
                        color = TempoColors.Danger
                    )
                }
            }
        }
        Spacer(Modifier.height(20.dp))

        // -------------------------------------------------------------- tracking

        SectionLabel("Tracking")
        Spacer(Modifier.height(12.dp))
        Text(
            text = "Rest days",
            style = TempoTypography.titleMedium,
            color = TempoColors.TextHi
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Rest days are simply ignored when Tempo looks at your month. " +
                "Blank days are just blank.",
            style = TempoTypography.bodySmall,
            color = TempoColors.TextLow
        )
        Spacer(Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            for (index in 0 until 7) {
                DayChip(
                    letter = Fmt.weekdayLetter(index),
                    selected = settings.isRestDayIndex(index),
                    onClick = {
                        Haptics.tick()
                        scope.launch {
                            prefs.setRestDayMask(settings.withRestDay(index, !settings.isRestDayIndex(index)))
                        }
                    }
                )
            }
        }

        Spacer(Modifier.height(18.dp))

        TempoCard(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Monthly goal",
                        style = TempoTypography.titleMedium,
                        color = TempoColors.TextHi
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "${settings.monthlyGoal} workouts per month \u00b7 " +
                            "${settings.weeklyGoal} per week",
                        style = TempoTypography.bodySmall,
                        color = TempoColors.TextLow
                    )
                }
                IconTap(
                    icon = Icons.Default.Remove,
                    contentDescription = "Decrease monthly goal",
                    onClick = {
                        Haptics.tick()
                        scope.launch { prefs.setMonthlyGoal(settings.monthlyGoal - 1) }
                    },
                    tint = TempoColors.TextMid,
                    size = 18.dp
                )
                Text(
                    text = settings.monthlyGoal.toString(),
                    style = TempoTypography.titleMedium.copy(fontSize = 17.sp),
                    color = TempoColors.TextHi,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(34.dp)
                )
                IconTap(
                    icon = Icons.Default.Add,
                    contentDescription = "Increase monthly goal",
                    onClick = {
                        Haptics.tick()
                        scope.launch { prefs.setMonthlyGoal(settings.monthlyGoal + 1) }
                    },
                    tint = TempoColors.TextMid,
                    size = 18.dp
                )
            }
        }

        Spacer(Modifier.height(20.dp))

        // ------------------------------------------------------------ appearance

        SettingsGroup("Appearance") {
            ToggleRow(
                title = "Dynamic accent",
                subtitle = "Take the accent from your wallpaper. Surfaces stay near-black.",
                checked = settings.dynamicAccent,
                onCheckedChange = { scope.launch { prefs.setDynamicAccent(it) } }
            )
            HairlineDivider()
            AccentPreview()
        }

        // ------------------------------------------------------------ status bar

        SettingsGroup("Status bar") {
            LiveUpdateRow()
        }

        // ----------------------------------------------------------------- about

        SectionLabel("About")
        Spacer(Modifier.height(10.dp))
        TempoCard {
            Text(
                text = "Tempo",
                style = TempoTypography.titleMedium,
                color = TempoColors.TextHi
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "A quiet place to train. Version 1.1",
                style = TempoTypography.bodySmall,
                color = TempoColors.TextLow
            )
            Spacer(Modifier.height(14.dp))
            HairlineDivider()
            Spacer(Modifier.height(14.dp))
            Text(
                text = "For reliable timers on Samsung devices, set Battery to Unrestricted " +
                    "for Tempo and remove it from Sleeping apps.",
                style = TempoTypography.bodySmall,
                color = TempoColors.TextLow
            )
        }

        Spacer(Modifier.height(30.dp))

        // Keep the last card clear of the gesture bar / Samsung 3-button nav.
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
    }

    if (showSoundDialog) {
        TimerSoundDialog(
            isBuiltInSelected = settings.timerSoundUri == null,
            onSelectBuiltIn = {
                showSoundDialog = false
                scope.launch { prefs.setTimerSoundChoice(null, null) }
            },
            onPickSystemTone = {
                showSoundDialog = false
                val existing = settings.timerSoundUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
                val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                    putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM or RingtoneManager.TYPE_NOTIFICATION)
                    putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                    putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                    putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Choose timer alert")
                    if (existing != null) putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, existing)
                }
                runCatching { ringtonePicker.launch(intent) }
            },
            onPickAudioFile = {
                showSoundDialog = false
                audioFilePicker.launch(arrayOf("audio/*"))
            },
            onDismiss = { showSoundDialog = false }
        )
    }
}

@Composable
private fun TimerSoundDialog(
    isBuiltInSelected: Boolean,
    onSelectBuiltIn: () -> Unit,
    onPickSystemTone: () -> Unit,
    onPickAudioFile: () -> Unit,
    onDismiss: () -> Unit
) {
    val accent = LocalTempoAccent.current

    Dialog(onDismissRequest = onDismiss) {
        TempoCard(radius = 24.dp) {
            SectionLabel("Alert tone")
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Pick Tempo's built-in chime, a system alarm, or any song on your phone.",
                style = TempoTypography.bodySmall,
                color = TempoColors.TextLow
            )
            Spacer(Modifier.height(16.dp))

            SoundOptionRow(
                icon = Icons.Rounded.GraphicEq,
                title = "Tempo Chime",
                subtitle = "Crisp ascending bell (default)",
                selected = isBuiltInSelected,
                accent = accent,
                onClick = onSelectBuiltIn
            )
            Spacer(Modifier.height(10.dp))
            SoundOptionRow(
                icon = Icons.Rounded.NotificationsActive,
                title = "System ringtone",
                subtitle = "Pick from phone alarms & tones",
                selected = false,
                accent = accent,
                onClick = onPickSystemTone
            )
            Spacer(Modifier.height(10.dp))
            SoundOptionRow(
                icon = Icons.Rounded.AudioFile,
                title = "Audio file or song",
                subtitle = "Choose MP3, M4A, or WAV from storage",
                selected = false,
                accent = accent,
                onClick = onPickAudioFile
            )

            Spacer(Modifier.height(18.dp))
            GhostButton("Close", onDismiss, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun SoundOptionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) accent.copy(alpha = 0.12f) else TempoColors.CardHi)
            .border(
                width = 1.dp,
                color = if (selected) accent.copy(alpha = 0.55f) else TempoColors.Hairline,
                shape = shape
            )
            .clickable {
                Haptics.tick()
                onClick()
            }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) accent else TempoColors.TextMid,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = TempoTypography.titleMedium,
                color = TempoColors.TextHi
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = TempoTypography.bodySmall,
                color = TempoColors.TextLow
            )
        }
        if (selected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = "Selected",
                tint = accent,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) {
            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) {
                val raw = c.getString(idx)
                raw?.substringBeforeLast('.')?.takeIf { it.isNotBlank() } ?: raw
            } else null
        } else null
    }
}.getOrNull()

/**
 * Shows the accent that is actually in force right now. The toggle used to look like it
 * did nothing because the big CTA and the chips kept their hardcoded lime — this makes the
 * change impossible to miss.
 */
@Composable
private fun AccentPreview() {
    val accent = LocalTempoAccent.current
    val onAccent = LocalTempoOnAccent.current

    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = "Accent in use",
                style = TempoTypography.titleMedium,
                color = TempoColors.TextHi
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "Buttons, chips and highlights all follow this colour.",
                style = TempoTypography.bodySmall,
                color = TempoColors.TextLow
            )
        }
        Spacer(Modifier.width(12.dp))
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(accent),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Aa",
                style = TempoTypography.titleMedium,
                color = onAccent
            )
        }
    }
}

/* ---------------------------------------------------------------- building blocks */

@Composable
private fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    SectionLabel(title)
    Spacer(Modifier.height(10.dp))
    TempoCard(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp)) {
        content()
    }
    Spacer(Modifier.height(20.dp))
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val accent = LocalTempoAccent.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = TempoTypography.titleMedium,
                color = TempoColors.TextHi
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = TempoTypography.bodySmall,
                color = TempoColors.TextLow
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = {
                Haptics.tick()
                onCheckedChange(it)
            },
            colors = SwitchDefaults.colors(
                checkedThumbColor = LocalTempoOnAccent.current,
                checkedTrackColor = accent,
                checkedBorderColor = accent,
                checkedIconColor = LocalTempoOnAccent.current,
                uncheckedThumbColor = TempoColors.TextLow,
                uncheckedTrackColor = TempoColors.CardHi,
                uncheckedBorderColor = TempoColors.Hairline,
                uncheckedIconColor = TempoColors.CardHi
            )
        )
    }
}

/**
 * Reports on the status-bar pill (Android's Live Updates, Samsung's Now Bar).
 *
 * The system does the promoting, so all this row can do is be honest about whether it can
 * happen and point at the switch when the user has turned it off.
 */
@Composable
private fun LiveUpdateRow() {
    val context = LocalContext.current
    val accent = LocalTempoAccent.current
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }

    val status = remember(tick) { liveUpdateStatus(context) }

    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = "Live countdown",
                style = TempoTypography.titleMedium,
                color = TempoColors.TextHi
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = status.message,
                style = TempoTypography.bodySmall,
                color = if (status.actionable) TempoColors.Danger else TempoColors.TextLow
            )
        }
        if (status.actionable) {
            Spacer(Modifier.width(12.dp))
            GhostButton(
                text = "Settings",
                onClick = { openNotificationSettings(context) },
                contentColor = accent
            )
        }
    }
}

/** What the status-bar pill is doing, in one sentence. */
private data class LiveUpdateStatus(val message: String, val actionable: Boolean)

private fun liveUpdateStatus(context: Context): LiveUpdateStatus {
    if (!LiveUpdates.supported) {
        return LiveUpdateStatus(
            message = "Needs Android 16 or newer. The ongoing timer notification still works.",
            actionable = false
        )
    }

    val manager = context.getSystemService(NotificationManager::class.java)
    return if (LiveUpdates.enabledInSystem(manager)) {
        LiveUpdateStatus(
            message = "On. A running rest shows as a chip in the status bar; tap it to " +
                "pause or stop without opening Tempo.",
            actionable = false
        )
    } else {
        LiveUpdateStatus(
            message = "This phone's Android build does not promote app notifications, so no " +
                "status-bar chip — the floating timer below is the stand-in. Expand the " +
                "notification for pause / +30s / stop.",
            actionable = false
        )
    }
}

private fun openNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

/* ------------------------------------------------------------------- platform */

private fun hasFullScreenIntent(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return true
    val manager = context.getSystemService(NotificationManager::class.java) ?: return true
    return manager.canUseFullScreenIntent()
}

private fun openFullScreenIntentSettings(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT)
                .setData(Uri.fromParts("package", context.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
