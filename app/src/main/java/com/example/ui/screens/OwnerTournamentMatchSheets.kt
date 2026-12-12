package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.catalog.CutoffTiePrompt
import com.example.data.catalog.GambianSlotTimeHelper
import com.example.data.catalog.KnockoutTournamentEngine
import com.example.data.catalog.LeagueAndGroupEngine
import com.example.data.catalog.ServerClock
import com.example.data.catalog.StandingsRow
import com.example.data.model.TournamentMatch
import com.example.data.model.TurfDaySchedule
import com.example.data.model.TurfListing
import com.example.data.model.TurfTournament
import com.example.ui.components.VerifiedBadge
import com.example.ui.theme.CrimsonGlow
import com.example.ui.theme.CrimsonRed
import com.example.ui.theme.EmeraldOpen
import com.example.ui.theme.EmeraldSubtle
import com.example.ui.theme.GoldTrophy
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianCardElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow

private val MatchVerifiedBlue = Color(0xFF38BDF8)

private val CrestPalettes =
  listOf(
    Pair(Color(0xFF991B1B), Color(0xFFFCA5A5)),
    Pair(Color(0xFF1E3A8A), Color(0xFF93C5FD)),
    Pair(Color(0xFF065F46), Color(0xFF6EE7B7)),
    Pair(Color(0xFF78350F), Color(0xFFFCD34D)),
    Pair(Color(0xFF4C1D95), Color(0xFFC4B5FD)),
    Pair(Color(0xFF0F766E), Color(0xFF5EEAD4)),
  )

@Composable
fun MatchTeamCrest(
  teamName: String,
  sizeDp: Int = 60,
  modifier: Modifier = Modifier,
) {
  val isPlaceholder =
    teamName == KnockoutTournamentEngine.BYE_LABEL || teamName.startsWith("Winner ")
  val palette =
    remember(teamName) {
      val idx = abs(teamName.hashCode()) % CrestPalettes.size
      CrestPalettes[idx]
    }
  val primaryColor = if (isPlaceholder) ObsidianCardElevated else palette.first
  val accentColor = if (isPlaceholder) ObsidianBorder else palette.second
  val initials =
    remember(teamName) {
      val words =
        teamName
          .trim()
          .split(Regex("\\s+"))
          .filter { it.isNotBlank() && it.uppercase() != "FC" }
      when {
        isPlaceholder -> "?"
        words.isEmpty() -> "FC"
        words.size == 1 -> words.first().take(3).uppercase()
        else -> words.take(2).joinToString("") { it.first().uppercaseChar().toString() }
      }
    }

  Box(
    modifier = modifier.size(sizeDp.dp),
    contentAlignment = Alignment.Center,
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val w = size.width
      val h = size.height
      val shieldPath =
        Path().apply {
          moveTo(w * 0.5f, h * 0.05f)
          lineTo(w * 0.88f, h * 0.16f)
          cubicTo(w * 0.89f, h * 0.56f, w * 0.72f, h * 0.82f, w * 0.5f, h * 0.95f)
          cubicTo(w * 0.28f, h * 0.82f, w * 0.11f, h * 0.56f, w * 0.12f, h * 0.16f)
          close()
        }
      drawPath(
        path = shieldPath,
        brush =
          Brush.verticalGradient(
            colors = listOf(primaryColor, primaryColor.copy(alpha = 0.72f)),
          ),
      )
      drawPath(
        path = shieldPath,
        color = accentColor.copy(alpha = 0.9f),
        style = Stroke(width = w * 0.055f),
      )
      drawLine(
        color = accentColor.copy(alpha = 0.28f),
        start = Offset(w * 0.2f, h * 0.34f),
        end = Offset(w * 0.8f, h * 0.34f),
        strokeWidth = w * 0.03f,
      )
    }
    Text(
      text = initials,
      style =
        MaterialTheme.typography.labelLarge.copy(
          fontSize = (sizeDp * 0.26f).sp,
          fontWeight = FontWeight.ExtraBold,
          letterSpacing = 0.5.sp,
        ),
      color = if (isPlaceholder) TextMuted else Color.White,
      maxLines = 1,
    )
  }
}

private fun formatMatchSheetTitle(match: TournamentMatch, totalKnockoutRounds: Int): String {
  return when (match.effectiveStage()) {
    "group" -> "Group ${match.group ?: "A"} • Matchday ${match.matchday ?: match.round}"
    "league" -> "League • Matchday ${match.matchday ?: match.round}"
    else -> {
      val roundName = KnockoutTournamentEngine.roundTitle(match.round.toInt(), totalKnockoutRounds)
      when (roundName) {
        "Final" -> "Final"
        "Semi-finals" -> "Semi-final ${match.matchNumber}"
        "Quarter-finals" -> "Quarter-final ${match.matchNumber}"
        else -> "$roundName • Match ${match.matchNumber}"
      }
    }
  }
}

private fun formatScheduledRelativeLine(scheduledAtMillis: Long, nowMillis: Long): String {
  val dateIso = GambianSlotTimeHelper.todayIsoDateGmt(scheduledAtMillis)
  val todayIso = GambianSlotTimeHelper.todayIsoDateGmt(nowMillis)
  val tomorrowIso = GambianSlotTimeHelper.addDaysIsoGmt(1, nowMillis)
  val dayPart =
    when (dateIso) {
      todayIso -> "Today"
      tomorrowIso -> "Tomorrow"
      else -> GambianSlotTimeHelper.formatTournamentSingleDate(dateIso)
    }
  val timePart = GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(scheduledAtMillis)
  return "$dayPart, $timePart, GMT"
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OwnerMatchDetailBottomSheet(
  turf: TurfListing,
  tournament: TurfTournament,
  match: TournamentMatch,
  totalKnockoutRounds: Int,
  isResultLocked: Boolean,
  liveScoreOverride: Pair<Int, Int>?,
  goalHistory: List<Pair<Int, Int>>,
  isBusy: Boolean,
  externalError: String?,
  observeDaySchedule: (String) -> Flow<TurfDaySchedule?>,
  onClearError: () -> Unit,
  onDismiss: () -> Unit,
  onSaveSchedule: (dateIso: String, startMinute: Int, durationMinutes: Int, onDone: () -> Unit) -> Unit,
  onStartMatch: () -> Unit,
  onAdjustLiveScore: (snapshotHome: Int, snapshotAway: Int, deltaHome: Int, deltaAway: Int) -> Unit,
  onUndoLastGoal: () -> Unit,
  onSaveResult: (
    homeScore: Int,
    awayScore: Int,
    decidedOnPenalties: Boolean,
    penaltyWinner: String?,
    walkoverWinner: String?,
    onDone: () -> Unit,
  ) -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val ownRangeId = "tour_${tournament.id}_${match.id}"
  val stage = match.effectiveStage()
  val isKnockout = stage == "knockout"
  val isBye =
    match.awayTeam == KnockoutTournamentEngine.BYE_LABEL ||
      match.homeTeam == KnockoutTournamentEngine.BYE_LABEL
  val teamsReady =
    !isBye && !match.homeTeam.startsWith("Winner ") && !match.awayTeam.startsWith("Winner ")

  var isRescheduling by remember(match.id) { mutableStateOf(false) }
  var isEditingResult by remember(match.id) { mutableStateOf(false) }
  var isWalkoverMode by remember(match.id) { mutableStateOf(false) }

  // Reset inline sub-modes if match status transitions externally (e.g. scheduled -> live -> completed)
  LaunchedEffect(match.status) {
    if (match.status == "live") {
      isRescheduling = false
      isEditingResult = false
      isWalkoverMode = false
    } else if (match.status == "completed") {
      isRescheduling = false
      isWalkoverMode = false
    }
  }

  var nowMs by remember(match.id) { mutableLongStateOf(ServerClock.nowMillis()) }
  LaunchedEffect(match.id, match.status, match.scheduledAtMillis) {
    while (true) {
      nowMs = ServerClock.nowMillis()
      delay(5_000L)
    }
  }

  val sheetTitle = remember(match.id, match.round, match.matchNumber, match.stage, match.group, match.matchday, totalKnockoutRounds) {
    formatMatchSheetTitle(match, totalKnockoutRounds)
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = ObsidianCardElevated,
    contentColor = TextPrimary,
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp)
          .padding(bottom = 24.dp)
          .navigationBarsPadding()
          .testTag("owner_match_detail_sheet"),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      // Common Header: Round / Stage title + Crests & Team names flanking VS
      Text(
        text = sheetTitle,
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        color = TextPrimary,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
      )

      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(
          modifier = Modifier.weight(1f),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          MatchTeamCrest(teamName = match.homeTeam, sizeDp = 62)
          Text(
            text = match.homeTeam,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = TextPrimary,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }

        Text(
          text = "VS",
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
          color = TextPrimary,
          modifier = Modifier.padding(horizontal = 10.dp),
        )

        Column(
          modifier = Modifier.weight(1f),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          MatchTeamCrest(teamName = match.awayTeam, sizeDp = 62)
          Text(
            text = match.awayTeam,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = TextPrimary,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      if (isWalkoverMode && teamsReady && !isResultLocked && tournament.status == "ongoing") {
        // Walkover inline mode (award 3-0 to team that showed up)
        var walkoverWinner by remember(match.id) {
          mutableStateOf(
            if (match.walkover && (match.winner == match.homeTeam || match.winner == match.awayTeam)) {
              match.winner!!
            } else {
              match.homeTeam
            }
          )
        }

        Surface(
          color = ObsidianCard,
          shape = RoundedCornerShape(16.dp),
          border = BorderStroke(1.dp, CrimsonGlow.copy(alpha = 0.55f)),
          modifier = Modifier.fillMaxWidth().testTag("match_walkover_panel"),
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Text(
              text = "Walkover (3 - 0)",
              style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
              color = TextPrimary,
            )
            Text(
              text = "Choose the team that showed up. The official score will lock to 3 - 0.",
              style = MaterialTheme.typography.bodySmall,
              color = TextSecondary,
            )
            listOf(match.homeTeam, match.awayTeam).forEach { team ->
              val selected = walkoverWinner == team
              val previewScore = if (team == match.homeTeam) "3 - 0" else "0 - 3"
              Surface(
                color = if (selected) CrimsonRed.copy(alpha = 0.22f) else ObsidianCardElevated,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, if (selected) CrimsonRed else ObsidianBorder),
                modifier =
                  Modifier.fillMaxWidth()
                    .height(50.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = !isBusy) {
                      walkoverWinner = team
                      onClearError()
                    }
                    .testTag("walkover_pick_${if (team == match.homeTeam) "home" else "away"}"),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 14.dp),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text = team,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                  )
                  Text(
                    text = previewScore,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                    color = if (selected) GoldTrophy else TextMuted,
                  )
                }
              }
            }

            if (!externalError.isNullOrBlank()) {
              MatchErrorBanner(message = externalError)
            }

            val finalHome = if (walkoverWinner == match.homeTeam) 3 else 0
            val finalAway = if (walkoverWinner == match.awayTeam) 3 else 0
            Button(
              onClick = {
                onSaveResult(finalHome, finalAway, false, null, walkoverWinner) {
                  isWalkoverMode = false
                  isEditingResult = false
                }
              },
              enabled = !isBusy,
              colors = ButtonDefaults.buttonColors(containerColor = CrimsonRed, contentColor = Color.White),
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.fillMaxWidth().height(50.dp).testTag("walkover_confirm_button"),
            ) {
              Text(
                text = if (isBusy) "Saving..." else "Confirm Walkover (3 - 0)",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
              )
            }
            TextButton(
              onClick = {
                isWalkoverMode = false
                onClearError()
              },
              enabled = !isBusy,
              modifier = Modifier.align(Alignment.CenterHorizontally).testTag("walkover_back_button"),
            ) {
              Text("Back", color = TextSecondary)
            }
          }
        }
      } else {
        when {
          // =========================================================================
          // STATE 1: NOT SCHEDULED (or Rescheduling via Change time)
          // =========================================================================
          (match.status == "scheduled" && match.scheduledAtMillis == null) || isRescheduling -> {
            val dateOptions =
              remember(tournament.startDate, tournament.endDate, match.scheduledAtMillis) {
                buildTournamentDateOptions(
                  startDateIso = tournament.startDate,
                  endDateIso = tournament.endDate,
                  existingScheduledMs = match.scheduledAtMillis,
                  nowMillis = nowMs,
                )
              }

            val initialDate =
              remember(match.id, match.scheduledAtMillis, dateOptions) {
                val currentIso =
                  match.scheduledAtMillis
                    ?.takeIf { it > 0L }
                    ?.let { GambianSlotTimeHelper.todayIsoDateGmt(it) }
                when {
                  currentIso != null && dateOptions.any { it.first == currentIso } -> currentIso
                  tournament.startDate.isNotBlank() &&
                    dateOptions.any { it.first == tournament.startDate } -> tournament.startDate
                  else -> dateOptions.first().first
                }
              }

            var selectedDateIso by remember(match.id, isRescheduling) { mutableStateOf(initialDate) }
            var selectedDuration by remember(match.id, isRescheduling) {
              mutableIntStateOf(
                (match.durationMinutes?.toInt() ?: 60).takeIf { it in listOf(60, 90, 120) } ?: 60
              )
            }
            var showDateDropdown by remember { mutableStateOf(false) }
            var showTimePicker by remember { mutableStateOf(false) }

            val openingHours = remember(turf.id, turf.openingHours, turf.openTime, turf.closeTime) {
              turf.effectiveOpeningHours()
            }
            val openBands = remember(openingHours) {
              GambianSlotTimeHelper.openMinuteBands(openingHours)
            }

            val daySchedule by
              remember(turf.id, selectedDateIso) {
                observeDaySchedule(selectedDateIso)
              }.collectAsStateWithLifecycle(initialValue = null)

            val otherBlockingRanges =
              remember(daySchedule, ownRangeId, nowMs) {
                daySchedule?.ranges?.values.orEmpty().filter { r ->
                  r.id != ownRangeId && r.isBlockingAvailability(nowMs)
                }
              }

            val freeWindows =
              remember(selectedDateIso, openingHours, otherBlockingRanges, selectedDuration, nowMs) {
                GambianSlotTimeHelper.calculateFreeWindows(
                  dateIso = selectedDateIso,
                  openingHours = openingHours,
                  activeRanges = otherBlockingRanges,
                  nowMillis = nowMs,
                  trimToNow = true,
                ).filter { (it.endMinute - it.startMinute) >= selectedDuration }
              }

            val dayStartMs = remember(selectedDateIso) { GambianSlotTimeHelper.dayStartEpochMillisGmt(selectedDateIso) }

            val candidateStartMinutes =
              remember(selectedDateIso, openBands, selectedDuration, nowMs) {
                val out = mutableListOf<Int>()
                for ((bStart, bEnd) in openBands) {
                  var m = ((bStart + 29) / 30) * 30
                  while (m + selectedDuration <= bEnd) {
                    if (dayStartMs + m * 60_000L > nowMs) {
                      out += m
                    }
                    m += 30
                  }
                }
                out
              }

            val freeQuickStartMinutes =
              remember(freeWindows, candidateStartMinutes, selectedDuration) {
                val quick = linkedSetOf<Int>()
                freeWindows.forEach { window ->
                  val firstAligned =
                    candidateStartMinutes.firstOrNull { m ->
                      m >= window.startMinute && m + selectedDuration <= window.endMinute
                    }
                  if (firstAligned != null) quick += firstAligned
                  val midAligned =
                    candidateStartMinutes.firstOrNull { m ->
                      m >= window.startMinute + 60 && m + selectedDuration <= window.endMinute && m != firstAligned
                    }
                  if (midAligned != null) quick += midAligned
                }
                if (quick.size < 4) {
                  candidateStartMinutes.forEach { m ->
                    if (quick.size < 6 && freeWindows.any { w -> m >= w.startMinute && m + selectedDuration <= w.endMinute }) {
                      quick += m
                    }
                  }
                }
                quick.toList().sorted()
              }

            val existingStartMin =
              remember(match.id, selectedDateIso, candidateStartMinutes) {
                val currentMatchDate =
                  match.scheduledAtMillis?.takeIf { it > 0L }?.let { GambianSlotTimeHelper.todayIsoDateGmt(it) }
                if (currentMatchDate == selectedDateIso && match.scheduledAtMillis != null) {
                  GambianSlotTimeHelper.minuteOfDayGmt(selectedDateIso, match.scheduledAtMillis)
                    .takeIf { it in candidateStartMinutes }
                } else null
              }

            var selectedStartMinute by remember(match.id, selectedDateIso, isRescheduling) {
              mutableStateOf<Int?>(existingStartMin)
            }

            // Status pill: "Time not set"
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
              Surface(
                color = ObsidianCard,
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier = Modifier.testTag("match_status_pill_unscheduled"),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Icon(
                    imageVector = Icons.Filled.Schedule,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(14.dp),
                  )
                  Text(
                    text = if (isRescheduling) "Change match time" else "Time not set",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = TextSecondary,
                  )
                }
              }
            }

            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Filled.CalendarToday,
                contentDescription = null,
                tint = TextSecondary,
                modifier = Modifier.size(16.dp),
              )
              Text(
                text = "Schedule this match",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = TextPrimary,
              )
            }

            val selectedDateLabel =
              dateOptions.firstOrNull { it.first == selectedDateIso }?.second
                ?: GambianSlotTimeHelper.formatTournamentSingleDate(selectedDateIso)

            // Date selector row
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Surface(
                color = ObsidianCard,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, if (showDateDropdown) CrimsonRed else ObsidianBorder),
                modifier =
                  Modifier.fillMaxWidth()
                    .height(50.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = !isBusy) {
                      showDateDropdown = !showDateDropdown
                      if (showDateDropdown) showTimePicker = false
                      onClearError()
                    }
                    .testTag("match_date_picker_row"),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 14.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Icon(
                    imageVector = Icons.Filled.CalendarToday,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(17.dp),
                  )
                  Spacer(modifier = Modifier.width(10.dp))
                  Text(
                    text = "Date",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = TextPrimary,
                    modifier = Modifier.weight(1f),
                  )
                  Text(
                    text = selectedDateLabel,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = TextSecondary,
                  )
                  Spacer(modifier = Modifier.width(4.dp))
                  Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Choose date",
                    tint = TextSecondary,
                    modifier = Modifier.size(18.dp),
                  )
                }
              }

              AnimatedVisibility(visible = showDateDropdown) {
                Row(
                  modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  dateOptions.forEach { (iso, label) ->
                    val selected = selectedDateIso == iso
                    Surface(
                      color = if (selected) CrimsonRed else ObsidianCard,
                      shape = RoundedCornerShape(10.dp),
                      border = BorderStroke(1.dp, if (selected) CrimsonGlow else ObsidianBorder),
                      modifier =
                        Modifier.height(48.dp)
                          .clip(RoundedCornerShape(10.dp))
                          .clickable(enabled = !isBusy) {
                            selectedDateIso = iso
                            showDateDropdown = false
                            onClearError()
                          }
                          .testTag("schedule_date_$iso"),
                    ) {
                      Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp)) {
                        Text(
                          text = label,
                          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                          color = if (selected) Color.White else TextPrimary,
                        )
                      }
                    }
                  }
                }
              }

              // Kick-off time selector row
              val kickoffDisplay =
                selectedStartMinute?.let {
                  GambianSlotTimeHelper.formatHhMmTo12Hour(GambianSlotTimeHelper.minutesToHhMm(it))
                } ?: "Select time"

              Surface(
                color = ObsidianCard,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, if (showTimePicker) CrimsonRed else ObsidianBorder),
                modifier =
                  Modifier.fillMaxWidth()
                    .height(50.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = !isBusy) {
                      showTimePicker = !showTimePicker
                      if (showTimePicker) showDateDropdown = false
                      onClearError()
                    }
                    .testTag("match_time_picker_row"),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 14.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Icon(
                    imageVector = Icons.Filled.Schedule,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(17.dp),
                  )
                  Spacer(modifier = Modifier.width(10.dp))
                  Text(
                    text = "Kick-off time",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = TextPrimary,
                    modifier = Modifier.weight(1f),
                  )
                  Text(
                    text = kickoffDisplay,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = if (selectedStartMinute != null) TextPrimary else TextSecondary,
                  )
                  Spacer(modifier = Modifier.width(4.dp))
                  Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Choose kick-off time",
                    tint = TextSecondary,
                    modifier = Modifier.size(18.dp),
                  )
                }
              }

              AnimatedVisibility(visible = showTimePicker) {
                if (candidateStartMinutes.isEmpty()) {
                  Text(
                    text = "No remaining kick-off times fit $selectedDuration min on this date.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    modifier = Modifier.padding(vertical = 4.dp),
                  )
                } else {
                  FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    candidateStartMinutes.forEach { startMin ->
                      val sMs = dayStartMs + startMin * 60_000L
                      val eMs = sMs + selectedDuration * 60_000L
                      val isClashing =
                        otherBlockingRanges.any { r ->
                          r.effectiveStartMillis() < eMs && r.effectiveEndMillis() > sMs
                        }
                      val isSelected = selectedStartMinute == startMin
                      val label =
                        GambianSlotTimeHelper.formatHhMmTo12Hour(GambianSlotTimeHelper.minutesToHhMm(startMin))
                      Surface(
                        color =
                          when {
                            isSelected && isClashing -> Color(0xFF4A181D)
                            isSelected -> CrimsonRed
                            isClashing -> Color(0xFF2B1C1E)
                            else -> ObsidianCard
                          },
                        shape = RoundedCornerShape(10.dp),
                        border =
                          BorderStroke(
                            1.dp,
                            when {
                              isSelected && isClashing -> GoldTrophy
                              isSelected -> CrimsonGlow
                              isClashing -> CrimsonRed.copy(alpha = 0.45f)
                              else -> ObsidianBorder
                            },
                          ),
                        modifier =
                          Modifier.height(48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = !isBusy) {
                              selectedStartMinute = startMin
                              showTimePicker = false
                              onClearError()
                            }
                            .testTag("schedule_start_$startMin"),
                      ) {
                        Column(
                          modifier = Modifier.padding(horizontal = 12.dp),
                          horizontalAlignment = Alignment.CenterHorizontally,
                          verticalArrangement = Arrangement.Center,
                        ) {
                          Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color =
                              when {
                                isSelected -> Color.White
                                isClashing -> CrimsonGlow
                                else -> TextPrimary
                              },
                          )
                          if (isClashing) {
                            Text(
                              text = "Busy",
                              style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                              color = GoldTrophy,
                            )
                          }
                        }
                      }
                    }
                  }
                }
              }
            }

            // Duration chips: 60 min | 90 min | 120 min
            Text(
              text = "Duration",
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
              color = TextPrimary,
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              listOf(60, 90, 120).forEach { mins ->
                val selected = selectedDuration == mins
                Surface(
                  color = if (selected) CrimsonRed.copy(alpha = 0.14f) else ObsidianCard,
                  shape = RoundedCornerShape(12.dp),
                  border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) CrimsonRed else ObsidianBorder),
                  modifier =
                    Modifier.weight(1f)
                      .height(48.dp)
                      .clip(RoundedCornerShape(12.dp))
                      .clickable(enabled = !isBusy) {
                        selectedDuration = mins
                        onClearError()
                      }
                      .testTag("schedule_duration_$mins"),
                ) {
                  Box(contentAlignment = Alignment.Center) {
                    Text(
                      text = "$mins min",
                      style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                      color = TextPrimary,
                    )
                  }
                }
              }
            }

            // Info note matching mockup
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Filled.Info,
                contentDescription = null,
                tint = TextSecondary,
                modifier = Modifier.size(16.dp),
              )
              Text(
                text = "Reserving this time blocks the pitch for other bookings.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
              )
            }

            // Row of free-time chips from day_schedules
            Row(
              modifier =
                Modifier.fillMaxWidth()
                  .horizontalScroll(rememberScrollState())
                  .testTag("schedule_free_chips_row"),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = null,
                tint = EmeraldOpen,
                modifier = Modifier.size(16.dp),
              )
              Text(
                text = "Free:",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = TextPrimary,
              )
              if (freeQuickStartMinutes.isEmpty()) {
                Text(
                  text = "No open $selectedDuration min slots on $selectedDateLabel",
                  style = MaterialTheme.typography.labelSmall,
                  color = TextMuted,
                )
              } else {
                freeQuickStartMinutes.forEach { freeMin ->
                  val chipLabel =
                    GambianSlotTimeHelper.formatHhMmTo12Hour(GambianSlotTimeHelper.minutesToHhMm(freeMin))
                  val isChipSelected = selectedStartMinute == freeMin
                  Surface(
                    color = if (isChipSelected) EmeraldOpen else EmeraldSubtle.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, EmeraldOpen.copy(alpha = if (isChipSelected) 1f else 0.45f)),
                    modifier =
                      Modifier.height(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = !isBusy) {
                          selectedStartMinute = freeMin
                          showTimePicker = false
                          onClearError()
                        }
                        .testTag("schedule_free_chip_$freeMin"),
                  ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                      Text(
                        text = chipLabel,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (isChipSelected) Color.Black else Color.White,
                      )
                    }
                  }
                }
              }
            }

            // Inline preview warning if match runs past closing time or clashes with another booking
            val selectedWithinHours =
              remember(selectedStartMinute, selectedDuration, openingHours) {
                val s = selectedStartMinute ?: return@remember false
                GambianSlotTimeHelper.isRangeWithinOpeningHours(s, s + selectedDuration, openingHours)
              }
            val pastClosingError =
              remember(selectedStartMinute, selectedDuration, selectedWithinHours, openingHours) {
                if (selectedStartMinute != null && !selectedWithinHours) {
                  "Match would run past closing time (${GambianSlotTimeHelper.formatOpeningHoursLabel(openingHours)} GMT). Pick an earlier kick-off or shorter duration."
                } else null
              }

            val previewClashBanner =
              remember(selectedStartMinute, selectedDuration, dayStartMs, otherBlockingRanges, freeWindows, selectedDateLabel, selectedWithinHours) {
                if (!selectedWithinHours) return@remember null
                selectedStartMinute?.let { startMin ->
                  val sMs = dayStartMs + startMin * 60_000L
                  val eMs = sMs + selectedDuration * 60_000L
                  val clash =
                    otherBlockingRanges.firstOrNull { r ->
                      r.effectiveStartMillis() < eMs && r.effectiveEndMillis() > sMs
                    }
                  clash?.let {
                    val kindLabel =
                      when (it.kind) {
                        "player" -> "a player booking"
                        "walk_in" -> "a walk-in session"
                        "block" -> "a blocked slot"
                        "tournament" -> "another tournament match"
                        else -> "an existing booking"
                      }
                    val cStart = GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(it.effectiveStartMillis())
                    val cEnd = GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(it.effectiveEndMillis())
                    val freeSummary =
                      if (freeWindows.isEmpty()) {
                        "No free ${selectedDuration}-min windows remain on $selectedDateLabel."
                      } else {
                        val nearby =
                          freeWindows.take(4).joinToString(", ") { w ->
                            "${GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(w.startAtMillis)}–${GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(w.endAtMillis)}"
                          }
                        "Free windows on $selectedDateLabel: $nearby."
                      }
                    "Clashes with $kindLabel ($cStart–$cEnd GMT). $freeSummary"
                  }
                }
              }

            val scheduleBanner = externalError ?: pastClosingError ?: previewClashBanner
            if (!scheduleBanner.isNullOrBlank()) {
              MatchErrorBanner(message = scheduleBanner)
            }

            val startToSubmit = selectedStartMinute
            Button(
              onClick = {
                if (startToSubmit != null && selectedWithinHours) {
                  onSaveSchedule(selectedDateIso, startToSubmit, selectedDuration) {
                    isRescheduling = false
                  }
                } else {
                  showTimePicker = true
                }
              },
              enabled = !isBusy && candidateStartMinutes.isNotEmpty() && startToSubmit != null && selectedWithinHours,
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = CrimsonRed,
                  contentColor = Color.White,
                  disabledContainerColor = ObsidianCard,
                  disabledContentColor = TextMuted,
                ),
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.fillMaxWidth().height(52.dp).testTag("match_reserve_pitch_button"),
            ) {
              Text(
                text = if (isBusy) "Reserving..." else "Reserve pitch",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
              )
            }

            if (isRescheduling) {
              TextButton(
                onClick = {
                  isRescheduling = false
                  onClearError()
                },
                enabled = !isBusy,
                modifier = Modifier.align(Alignment.CenterHorizontally).testTag("match_cancel_reschedule_button"),
              ) {
                Text("Keep current time", color = TextSecondary)
              }
            } else if (teamsReady && tournament.status == "ongoing") {
              WalkoverFooterLink(
                enabled = !isBusy,
                onClick = {
                  onClearError()
                  isWalkoverMode = true
                },
              )
            }
          }

          // =========================================================================
          // STATE 2: SCHEDULED (with T-15m live countdown Start match button)
          // =========================================================================
          match.status == "scheduled" && match.scheduledAtMillis != null -> {
            val scheduledAtMs = match.scheduledAtMillis
            val canStartNow =
              !isBusy &&
                teamsReady &&
                tournament.status == "ongoing" &&
                nowMs >= scheduledAtMs - 15 * 60_000L

            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
              Surface(
                color = EmeraldOpen.copy(alpha = 0.18f),
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, EmeraldOpen.copy(alpha = 0.55f)),
                modifier = Modifier.testTag("match_status_pill_scheduled"),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = EmeraldOpen,
                    modifier = Modifier.size(15.dp),
                  )
                  Text(
                    text = "Scheduled",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = EmeraldOpen,
                  )
                }
              }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Icon(
                  imageVector = Icons.Filled.CalendarToday,
                  contentDescription = null,
                  tint = TextSecondary,
                  modifier = Modifier.size(18.dp),
                )
                Text(
                  text = formatScheduledRelativeLine(scheduledAtMs, nowMs),
                  style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                  color = TextPrimary,
                )
              }
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Icon(
                  imageVector = Icons.Filled.LocationOn,
                  contentDescription = null,
                  tint = TextSecondary,
                  modifier = Modifier.size(18.dp),
                )
                Text(
                  text = turf.name,
                  style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                  color = TextPrimary,
                )
                if (turf.verificationStatus == "verified") {
                  VerifiedBadge(tint = MatchVerifiedBlue, modifier = Modifier.size(16.dp))
                }
              }
            }

            if (tournament.status == "ongoing") {
              OutlinedButton(
                onClick = {
                  onClearError()
                  isRescheduling = true
                },
                enabled = !isBusy,
                border = BorderStroke(1.dp, ObsidianBorder),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("match_change_time_button"),
              ) {
                Text(
                  text = "Change time",
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                  color = TextPrimary,
                )
              }
            }

            if (!externalError.isNullOrBlank()) {
              MatchErrorBanner(message = externalError)
            }

            Column(
              modifier = Modifier.fillMaxWidth(),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Button(
                onClick = onStartMatch,
                enabled = canStartNow,
                colors =
                  ButtonDefaults.buttonColors(
                    containerColor = CrimsonRed,
                    contentColor = Color.White,
                    disabledContainerColor = ObsidianCard,
                    disabledContentColor = TextMuted,
                  ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().height(52.dp).testTag("match_start_button"),
              ) {
                Text(
                  text = if (isBusy) "Starting..." else "Start match",
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                )
              }

              if (!canStartNow) {
                Text(
                  text =
                    when {
                      !teamsReady -> "Waiting for both teams to advance"
                      tournament.status != "ongoing" -> "Tournament is not active"
                      else -> "Available at kick-off time"
                    },
                  style = MaterialTheme.typography.labelMedium,
                  color = TextSecondary,
                  textAlign = TextAlign.Center,
                )
              }
            }

            if (teamsReady && tournament.status == "ongoing") {
              WalkoverFooterLink(
                enabled = !isBusy,
                onClick = {
                  onClearError()
                  isWalkoverMode = true
                },
              )
            }
          }

          // =========================================================================
          // STATE 3: LIVE
          // =========================================================================
          match.status == "live" -> {
            val snapshotHome = (match.homeScore ?: 0L).toInt().coerceIn(0, 99)
            val snapshotAway = (match.awayScore ?: 0L).toInt().coerceIn(0, 99)
            val liveHome = liveScoreOverride?.first ?: snapshotHome
            val liveAway = liveScoreOverride?.second ?: snapshotAway
            val liveStartMs = match.updatedAt?.toDate()?.time ?: nowMs
            val elapsedMinutes = ((nowMs - liveStartMs).coerceAtLeast(0L) / 60_000L).toInt()

            var selectedPenaltyWinner by remember(match.id) { mutableStateOf<String?>(null) }

            val pulseTransition = rememberInfiniteTransition(label = "liveDotPulse")
            val dotAlpha by
              pulseTransition.animateFloat(
                initialValue = 1f,
                targetValue = 0.25f,
                animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
                label = "liveDotAlpha",
              )

            // Pulsing LIVE pill + elapsed minutes
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.Center,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Surface(
                color = CrimsonRed,
                shape = RoundedCornerShape(50),
                modifier = Modifier.testTag("match_status_pill_live"),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Box(
                    modifier =
                      Modifier.size(7.dp)
                        .alpha(dotAlpha)
                        .clip(CircleShape)
                        .background(Color.White)
                  )
                  Text(
                    text = "LIVE",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                    color = Color.White,
                  )
                }
              }
              Spacer(modifier = Modifier.width(10.dp))
              Text(
                text = "${elapsedMinutes}'",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                color = TextPrimary,
                modifier = Modifier.testTag("match_live_minutes"),
              )
            }

            // Side-by-side team scoreboxes (- 0 +)
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              LiveScoreBox(
                teamName = match.homeTeam,
                score = liveHome,
                enabled = !isBusy,
                onMinus = {
                  selectedPenaltyWinner = null
                  onClearError()
                  onAdjustLiveScore(snapshotHome, snapshotAway, -1, 0)
                },
                onPlus = {
                  selectedPenaltyWinner = null
                  onClearError()
                  onAdjustLiveScore(snapshotHome, snapshotAway, +1, 0)
                },
                minusTag = "live_home_minus",
                plusTag = "live_home_plus",
                scoreTag = "live_home_score",
                modifier = Modifier.weight(1f),
              )
              LiveScoreBox(
                teamName = match.awayTeam,
                score = liveAway,
                enabled = !isBusy,
                onMinus = {
                  selectedPenaltyWinner = null
                  onClearError()
                  onAdjustLiveScore(snapshotHome, snapshotAway, 0, -1)
                },
                onPlus = {
                  selectedPenaltyWinner = null
                  onClearError()
                  onAdjustLiveScore(snapshotHome, snapshotAway, 0, +1)
                },
                minusTag = "live_away_minus",
                plusTag = "live_away_plus",
                scoreTag = "live_away_score",
                modifier = Modifier.weight(1f),
              )
            }

            // Undo last goal
            OutlinedButton(
              onClick = {
                selectedPenaltyWinner = null
                onClearError()
                onUndoLastGoal()
              },
              enabled = !isBusy && goalHistory.isNotEmpty(),
              border = BorderStroke(1.dp, if (goalHistory.isNotEmpty()) ObsidianBorder else ObsidianBorder.copy(alpha = 0.4f)),
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.fillMaxWidth().height(50.dp).testTag("live_undo_goal_button"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.Undo,
                contentDescription = null,
                tint = if (goalHistory.isNotEmpty()) TextPrimary else TextMuted,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = "Undo last goal",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (goalHistory.isNotEmpty()) TextPrimary else TextMuted,
              )
            }

            val needsPenalties = isKnockout && liveHome == liveAway
            if (needsPenalties) {
              Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Icon(
                    imageVector = Icons.Filled.Info,
                    contentDescription = null,
                    tint = GoldTrophy,
                    modifier = Modifier.size(16.dp),
                  )
                  Text(
                    text = "Draw: penalties needed",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = TextPrimary,
                  )
                }

                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  listOf(match.homeTeam, match.awayTeam).forEach { team ->
                    val picked = selectedPenaltyWinner == team
                    Surface(
                      color = if (picked) GoldTrophy.copy(alpha = 0.18f) else ObsidianCard,
                      shape = RoundedCornerShape(12.dp),
                      border = BorderStroke(1.dp, if (picked) GoldTrophy else ObsidianBorder),
                      modifier =
                        Modifier.weight(1f)
                          .height(48.dp)
                          .clip(RoundedCornerShape(12.dp))
                          .clickable(enabled = !isBusy) {
                            selectedPenaltyWinner = team
                            onClearError()
                          }
                          .testTag("live_penalty_pick_${if (team == match.homeTeam) "home" else "away"}"),
                    ) {
                      Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                        Text(
                          text = team,
                          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                          color = if (picked) GoldTrophy else TextPrimary,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                        )
                      }
                    }
                  }
                }
              }
            }

            if (!externalError.isNullOrBlank()) {
              MatchErrorBanner(message = externalError)
            }

            Button(
              onClick = {
                onSaveResult(
                  liveHome,
                  liveAway,
                  needsPenalties,
                  if (needsPenalties) selectedPenaltyWinner else null,
                  null,
                ) {}
              },
              enabled = !isBusy && (!needsPenalties || selectedPenaltyWinner != null),
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = CrimsonRed,
                  contentColor = Color.White,
                  disabledContainerColor = ObsidianCard,
                  disabledContentColor = TextMuted,
                ),
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.fillMaxWidth().height(52.dp).testTag("match_finish_button"),
            ) {
              Text(
                text = if (isBusy) "Finishing..." else "Finish match",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
              )
            }

            WalkoverFooterLink(
              enabled = !isBusy,
              onClick = {
                onClearError()
                isWalkoverMode = true
              },
            )
          }

          // =========================================================================
          // STATE 4: FULL TIME (Completed + optional inline Edit Result)
          // =========================================================================
          else -> {
            if (isEditingResult && !isResultLocked && tournament.status == "ongoing") {
              InlineEditResultPanel(
                match = match,
                isKnockout = isKnockout,
                isBusy = isBusy,
                externalError = externalError,
                onClearError = onClearError,
                onCancelEdit = {
                  isEditingResult = false
                  onClearError()
                },
                onSaveEditedResult = { h, a, pen, penWinner ->
                  onSaveResult(h, a, pen, penWinner, null) {
                    isEditingResult = false
                  }
                },
              )
            } else {
              // Grey "Full time" pill
              Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Surface(
                  color = ObsidianCard,
                  shape = RoundedCornerShape(50),
                  border = BorderStroke(1.dp, ObsidianBorder),
                  modifier = Modifier.testTag("match_status_pill_fulltime"),
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    Icon(
                      imageVector = Icons.Filled.Check,
                      contentDescription = null,
                      tint = TextSecondary,
                      modifier = Modifier.size(14.dp),
                    )
                    Text(
                      text = "Full time",
                      style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                      color = TextSecondary,
                    )
                  }
                }
              }

              // Large bold scoreline
              Text(
                text = "${match.homeScore ?: 0} - ${match.awayScore ?: 0}",
                style =
                  MaterialTheme.typography.displaySmall.copy(
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 36.sp,
                  ),
                color = TextPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().testTag("match_fulltime_score"),
              )

              // Winner trophy row or draw summary
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                if (!match.winner.isNullOrBlank()) {
                  Icon(
                    imageVector = Icons.Filled.EmojiEvents,
                    contentDescription = null,
                    tint = GoldTrophy,
                    modifier = Modifier.size(20.dp),
                  )
                  Spacer(modifier = Modifier.width(8.dp))
                  Text(
                    text = "Winner: ${match.winner}",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = TextPrimary,
                  )
                } else {
                  Text(
                    text = "Draw • 1 pt each",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = TextSecondary,
                  )
                }
              }

              if (match.decidedOnPenalties || match.walkover) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.Center,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  if (match.decidedOnPenalties) {
                    Surface(
                      color = ObsidianCard,
                      shape = RoundedCornerShape(10.dp),
                      border = BorderStroke(1.dp, ObsidianBorder),
                    ) {
                      Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                      ) {
                        Icon(
                          imageVector = Icons.Filled.SportsSoccer,
                          contentDescription = null,
                          tint = TextPrimary,
                          modifier = Modifier.size(14.dp),
                        )
                        Text(
                          text = "Won on penalties",
                          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                          color = TextPrimary,
                        )
                      }
                    }
                  }
                  if (match.decidedOnPenalties && match.walkover) {
                    Spacer(modifier = Modifier.width(8.dp))
                  }
                  if (match.walkover) {
                    Surface(
                      color = ObsidianCard,
                      shape = RoundedCornerShape(10.dp),
                      border = BorderStroke(1.dp, GoldTrophy.copy(alpha = 0.5f)),
                    ) {
                      Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                      ) {
                        Icon(
                          imageVector = Icons.Filled.EmojiEvents,
                          contentDescription = null,
                          tint = GoldTrophy,
                          modifier = Modifier.size(14.dp),
                        )
                        Text(
                          text = "Walkover 3-0",
                          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                          color = TextPrimary,
                        )
                      }
                    }
                  }
                }
              }

              if (!isResultLocked && tournament.status == "ongoing") {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                  TextButton(
                    onClick = {
                      onClearError()
                      isEditingResult = true
                    },
                    enabled = !isBusy,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("match_edit_result_button"),
                  ) {
                    Icon(
                      imageVector = Icons.Filled.Edit,
                      contentDescription = null,
                      tint = CrimsonRed,
                      modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                      text = "Edit result",
                      style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                      color = CrimsonRed,
                    )
                  }
                }
              }

              val lockNote =
                when {
                  !isResultLocked && isKnockout -> "Result locked once the next round is scheduled."
                  isResultLocked && isKnockout -> "Result locked once the next round is scheduled."
                  isResultLocked && stage == "group" -> "Group results locked once knockout is generated."
                  isResultLocked -> "Tournament completed — result is locked."
                  else -> null
                }

              if (lockNote != null) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.Center,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = "Lock notice",
                    tint = TextSecondary,
                    modifier = Modifier.size(16.dp),
                  )
                  Spacer(modifier = Modifier.width(8.dp))
                  Text(
                    text = lockNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    textAlign = TextAlign.Center,
                  )
                }
              }

              if (!isResultLocked && tournament.status == "ongoing" && teamsReady) {
                WalkoverFooterLink(
                  enabled = !isBusy,
                  onClick = {
                    onClearError()
                    isWalkoverMode = true
                  },
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun LiveScoreBox(
  teamName: String,
  score: Int,
  enabled: Boolean,
  onMinus: () -> Unit,
  onPlus: () -> Unit,
  minusTag: String,
  plusTag: String,
  scoreTag: String,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier,
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Text(
      text = teamName,
      style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
      color = TextPrimary,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      textAlign = TextAlign.Center,
    )
    Surface(
      color = ObsidianCard,
      shape = RoundedCornerShape(14.dp),
      border = BorderStroke(1.dp, ObsidianBorder),
      modifier = Modifier.fillMaxWidth().height(54.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxSize(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        IconButton(
          onClick = onMinus,
          enabled = enabled && score > 0,
          modifier = Modifier.size(48.dp).testTag(minusTag),
        ) {
          Icon(
            imageVector = Icons.Filled.Remove,
            contentDescription = "Decrease $teamName score",
            tint = if (enabled && score > 0) TextSecondary else TextMuted,
          )
        }
        Text(
          text = "$score",
          style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
          color = TextPrimary,
          textAlign = TextAlign.Center,
          modifier = Modifier.weight(1f).testTag(scoreTag),
        )
        IconButton(
          onClick = onPlus,
          enabled = enabled && score < 99,
          modifier = Modifier.size(48.dp).testTag(plusTag),
        ) {
          Icon(
            imageVector = Icons.Filled.Add,
            contentDescription = "Increase $teamName score",
            tint = if (enabled && score < 99) TextPrimary else TextMuted,
          )
        }
      }
    }
  }
}

@Composable
private fun InlineEditResultPanel(
  match: TournamentMatch,
  isKnockout: Boolean,
  isBusy: Boolean,
  externalError: String?,
  onClearError: () -> Unit,
  onCancelEdit: () -> Unit,
  onSaveEditedResult: (
    homeScore: Int,
    awayScore: Int,
    decidedOnPenalties: Boolean,
    penaltyWinner: String?,
  ) -> Unit,
) {
  var homeScore by remember(match.id) { mutableIntStateOf((match.homeScore ?: 0L).toInt().coerceIn(0, 99)) }
  var awayScore by remember(match.id) { mutableIntStateOf((match.awayScore ?: 0L).toInt().coerceIn(0, 99)) }
  var decidedOnPenalties by remember(match.id) { mutableStateOf(match.decidedOnPenalties) }
  var penaltyWinner by remember(match.id) {
    mutableStateOf(
      if (match.penaltyWinner == match.homeTeam || match.penaltyWinner == match.awayTeam) {
        match.penaltyWinner!!
      } else {
        match.homeTeam
      }
    )
  }

  val isDraw = homeScore == awayScore
  val needsPenalties = isKnockout && isDraw

  Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.testTag("match_edit_result_panel")) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      LiveScoreBox(
        teamName = match.homeTeam,
        score = homeScore,
        enabled = !isBusy,
        onMinus = {
          if (homeScore > 0) homeScore -= 1
          if (homeScore != awayScore) decidedOnPenalties = false
          onClearError()
        },
        onPlus = {
          if (homeScore < 99) homeScore += 1
          if (homeScore != awayScore) decidedOnPenalties = false
          onClearError()
        },
        minusTag = "edit_home_minus",
        plusTag = "edit_home_plus",
        scoreTag = "edit_home_score",
        modifier = Modifier.weight(1f),
      )
      LiveScoreBox(
        teamName = match.awayTeam,
        score = awayScore,
        enabled = !isBusy,
        onMinus = {
          if (awayScore > 0) awayScore -= 1
          if (homeScore != awayScore) decidedOnPenalties = false
          onClearError()
        },
        onPlus = {
          if (awayScore < 99) awayScore += 1
          if (homeScore != awayScore) decidedOnPenalties = false
          onClearError()
        },
        minusTag = "edit_away_minus",
        plusTag = "edit_away_plus",
        scoreTag = "edit_away_score",
        modifier = Modifier.weight(1f),
      )
    }

    if (needsPenalties) {
      Surface(
        color = ObsidianCard,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, GoldTrophy.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "Draw: penalties needed",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
              color = GoldTrophy,
            )
            Switch(
              checked = decidedOnPenalties,
              onCheckedChange = { decidedOnPenalties = it },
              enabled = !isBusy,
              colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = CrimsonRed),
            )
          }
          if (decidedOnPenalties) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              listOf(match.homeTeam, match.awayTeam).forEach { team ->
                val picked = penaltyWinner == team
                Surface(
                  color = if (picked) GoldTrophy.copy(alpha = 0.18f) else ObsidianCardElevated,
                  shape = RoundedCornerShape(10.dp),
                  border = BorderStroke(1.dp, if (picked) GoldTrophy else ObsidianBorder),
                  modifier =
                    Modifier.weight(1f)
                      .height(48.dp)
                      .clip(RoundedCornerShape(10.dp))
                      .clickable(enabled = !isBusy) { penaltyWinner = team },
                ) {
                  Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                    Text(
                      text = team,
                      style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                      color = if (picked) GoldTrophy else TextPrimary,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                }
              }
            }
          }
        }
      }
    }

    if (!externalError.isNullOrBlank()) {
      MatchErrorBanner(message = externalError)
    }

    val validToSave = !needsPenalties || decidedOnPenalties
    Button(
      onClick = {
        onSaveEditedResult(
          homeScore,
          awayScore,
          needsPenalties && decidedOnPenalties,
          if (needsPenalties && decidedOnPenalties) penaltyWinner else null,
        )
      },
      enabled = !isBusy && validToSave,
      colors = ButtonDefaults.buttonColors(containerColor = CrimsonRed, contentColor = Color.White),
      shape = RoundedCornerShape(14.dp),
      modifier = Modifier.fillMaxWidth().height(50.dp).testTag("edit_result_save_button"),
    ) {
      Text(
        text = if (isBusy) "Saving..." else "Save result",
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
      )
    }
    TextButton(
      onClick = onCancelEdit,
      enabled = !isBusy,
      modifier = Modifier.align(Alignment.CenterHorizontally),
    ) {
      Text("Cancel", color = TextSecondary)
    }
  }
}

@Composable
private fun WalkoverFooterLink(
  enabled: Boolean,
  onClick: () -> Unit,
) {
  Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
    TextButton(
      onClick = onClick,
      enabled = enabled,
      contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
      modifier = Modifier.heightIn(min = 48.dp).testTag("match_walkover_link"),
    ) {
      Icon(
        imageVector = Icons.Filled.Block,
        contentDescription = null,
        tint = TextSecondary,
        modifier = Modifier.size(16.dp),
      )
      Spacer(modifier = Modifier.width(8.dp))
      Text(
        text = "Walkover (team did not show up)",
        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
        color = TextPrimary,
      )
    }
  }
}

@Composable
private fun MatchErrorBanner(message: String) {
  Surface(
    color = CrimsonRed.copy(alpha = 0.16f),
    shape = RoundedCornerShape(12.dp),
    border = BorderStroke(1.dp, CrimsonRed.copy(alpha = 0.6f)),
    modifier = Modifier.fillMaxWidth().testTag("match_sheet_error_banner"),
  ) {
    Row(
      modifier = Modifier.padding(12.dp),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      verticalAlignment = Alignment.Top,
    ) {
      Icon(
        imageVector = Icons.Filled.Warning,
        contentDescription = null,
        tint = GoldTrophy,
        modifier = Modifier.size(18.dp),
      )
      Text(
        text = message,
        style = MaterialTheme.typography.bodySmall,
        color = TextPrimary,
      )
    }
  }
}


@Composable
fun GroupQualifiersConfirmationCard(
  tournament: TurfTournament,
  groupMatches: List<TournamentMatch>,
  isBusy: Boolean,
  onConfirmQualifiers: (tieDecisions: Map<String, List<String>>) -> Unit,
) {
  val advancePerGroup = (tournament.advancePerGroup ?: 2L).toInt()
  val completedCount = groupMatches.count { it.status == "completed" }
  val totalCount = groupMatches.size
  val allCompleted = totalCount > 0 && completedCount == totalCount

  val standingsByGroup =
    remember(tournament.groups, groupMatches) {
      LeagueAndGroupEngine.computeAllGroupStandings(tournament.groups, groupMatches)
    }

  val tiePrompts =
    remember(allCompleted, standingsByGroup, advancePerGroup) {
      if (allCompleted) {
        LeagueAndGroupEngine.detectAllGroupCutoffTies(standingsByGroup, advancePerGroup)
      } else {
        emptyList()
      }
    }

  var tieDecisions by
    remember(standingsByGroup, advancePerGroup) {
      mutableStateOf<Map<String, List<String>>>(emptyMap())
    }

  val allTiesResolved =
    remember(tiePrompts, tieDecisions) {
      tiePrompts.all { prompt ->
        val key = prompt.groupKey ?: return@all false
        val picked = tieDecisions[key].orEmpty().distinct()
        val valid = prompt.tiedCandidates.map { it.teamName }.toSet()
        picked.size == prompt.slotsToPick && picked.all { it in valid }
      }
    }

  val canConfirm = allCompleted && allTiesResolved && !isBusy

  val previewQualifiers =
    remember(allCompleted, allTiesResolved, standingsByGroup, advancePerGroup, tieDecisions) {
      if (allCompleted && allTiesResolved) {
        runCatching {
          LeagueAndGroupEngine.resolveQualifiersWithTieDecisions(
            standingsByGroup = standingsByGroup,
            advancePerGroup = advancePerGroup,
            tieDecisions = tieDecisions,
          )
        }.getOrNull()
      } else {
        null
      }
    }

  Surface(
    color = ObsidianCard,
    shape = RoundedCornerShape(16.dp),
    border =
      BorderStroke(
        1.dp,
        if (canConfirm) EmeraldOpen.copy(alpha = 0.7f) else GoldTrophy.copy(alpha = 0.45f),
      ),
    modifier =
      Modifier.fillMaxWidth()
        .padding(horizontal = 18.dp, vertical = 8.dp)
        .testTag("group_qualifiers_confirm_card"),
  ) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(
            imageVector = Icons.Filled.EmojiEvents,
            contentDescription = null,
            tint = GoldTrophy,
            modifier = Modifier.size(20.dp),
          )
          Text(
            text = "Knockout Qualification",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = TextPrimary,
          )
        }
        Surface(
          color = if (allCompleted) EmeraldSubtle else ObsidianCardElevated,
          shape = RoundedCornerShape(50),
        ) {
          Text(
            text = "$completedCount/$totalCount played",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = if (allCompleted) EmeraldOpen else TextSecondary,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          )
        }
      }

      if (!allCompleted) {
        Text(
          text = "Complete all $totalCount group matches to review the final table and generate the knockout bracket.",
          style = MaterialTheme.typography.bodySmall,
          color = TextSecondary,
        )
      } else {
        // Tiebreaker prompts for any group tied on Pts, GD, GF at the cutoff line
        tiePrompts.forEach { prompt ->
          val gKey = prompt.groupKey ?: return@forEach
          val currentPicked = tieDecisions[gKey].orEmpty()
          Surface(
            color = Color(0xFF3B2406),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, GoldTrophy.copy(alpha = 0.65f)),
            modifier = Modifier.fillMaxWidth().testTag("tie_prompt_$gKey"),
          ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Text(
                text = "Tie in ${prompt.scopeLabel} at the qualification line",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = GoldTrophy,
              )
              Text(
                text =
                  "Level on Points, GD, and GF. Tap ${prompt.slotsToPick} team${if (prompt.slotsToPick == 1) "" else "s"} to advance (${currentPicked.size}/${prompt.slotsToPick} picked):",
                style = MaterialTheme.typography.bodySmall,
                color = TextPrimary,
              )
              prompt.tiedCandidates.forEach { row ->
                val isPicked = row.teamName in currentPicked
                Surface(
                  color = if (isPicked) EmeraldSubtle else ObsidianCard,
                  shape = RoundedCornerShape(10.dp),
                  border = BorderStroke(1.dp, if (isPicked) EmeraldOpen else ObsidianBorder),
                  modifier =
                    Modifier.fillMaxWidth()
                      .height(48.dp)
                      .clip(RoundedCornerShape(10.dp))
                      .clickable(enabled = !isBusy) {
                        val updated =
                          if (isPicked) {
                            currentPicked - row.teamName
                          } else if (prompt.slotsToPick == 1) {
                            listOf(row.teamName)
                          } else if (currentPicked.size < prompt.slotsToPick) {
                            currentPicked + row.teamName
                          } else {
                            currentPicked.drop(1) + row.teamName
                          }
                        tieDecisions = tieDecisions + (gKey to updated)
                      }
                      .testTag("tie_pick_${gKey}_${row.teamName}"),
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                  ) {
                    Text(
                      text = row.teamName,
                      style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                      color = TextPrimary,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                      val gdText = if (row.goalDifference > 0) "+${row.goalDifference}" else "${row.goalDifference}"
                      Text(
                        text = "${row.points} pts • GD $gdText • GF ${row.goalsFor}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                      )
                      if (isPicked) {
                        Icon(
                          imageVector = Icons.Filled.CheckCircle,
                          contentDescription = "Selected to advance",
                          tint = EmeraldOpen,
                          modifier = Modifier.size(18.dp),
                        )
                      }
                    }
                  }
                }
              }
            }
          }
        }

        if (previewQualifiers != null) {
          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
              text = "Confirmed Advancing Teams",
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
              color = EmeraldOpen,
            )
            LeagueAndGroupEngine.GROUP_LABELS.forEach { gKey ->
              val q = previewQualifiers[gKey] ?: return@forEach
              Text(
                text = "Group $gKey: ${q.mapIndexed { i, n -> "${i + 1}. $n" }.joinToString("  •  ")}",
                style = MaterialTheme.typography.bodySmall,
                color = TextPrimary,
              )
            }
            Text(
              text = "Group match results lock once you confirm and generate the knockout bracket.",
              style = MaterialTheme.typography.labelSmall,
              color = TextMuted,
            )
          }
        }
      }

      Button(
        onClick = { onConfirmQualifiers(tieDecisions) },
        enabled = canConfirm,
        colors =
          ButtonDefaults.buttonColors(
            containerColor = CrimsonRed,
            contentColor = Color.White,
            disabledContainerColor = ObsidianCardElevated,
            disabledContentColor = TextMuted,
          ),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("confirm_qualifiers_button"),
      ) {
        Icon(imageVector = Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(
          text = if (isBusy) "Generating Knockout..." else "Confirm Qualifiers & Generate Knockout",
          style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
        )
      }
    }
  }
}

@Composable
fun LeagueChampionTieCard(
  tiedCandidates: List<StandingsRow>,
  isBusy: Boolean,
  onConfirmChampion: (String) -> Unit,
) {
  var selectedTeam by
    remember(tiedCandidates) {
      mutableStateOf(tiedCandidates.firstOrNull()?.teamName.orEmpty())
    }

  Surface(
    color = Color(0xFF3B2406),
    shape = RoundedCornerShape(16.dp),
    border = BorderStroke(1.dp, GoldTrophy.copy(alpha = 0.7f)),
    modifier =
      Modifier.fillMaxWidth()
        .padding(horizontal = 18.dp, vertical = 8.dp)
        .testTag("league_champion_tie_card"),
  ) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          imageVector = Icons.Filled.EmojiEvents,
          contentDescription = null,
          tint = GoldTrophy,
          modifier = Modifier.size(20.dp),
        )
        Text(
          text = "Title Race Tied — Decide Champion",
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
          color = GoldTrophy,
        )
      }
      Text(
        text = "All league matches are completed and the top teams are level on Points, Goal Difference, and Goals Scored. Choose the champion:",
        style = MaterialTheme.typography.bodySmall,
        color = TextPrimary,
      )
      tiedCandidates.forEach { row ->
        val selected = selectedTeam == row.teamName
        Surface(
          color = if (selected) EmeraldSubtle else ObsidianCard,
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, if (selected) EmeraldOpen else ObsidianBorder),
          modifier =
            Modifier.fillMaxWidth()
              .height(48.dp)
              .clip(RoundedCornerShape(10.dp))
              .clickable(enabled = !isBusy) { selectedTeam = row.teamName }
              .testTag("league_tie_pick_${row.teamName}"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = row.teamName,
              style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
              color = TextPrimary,
            )
            val gdText = if (row.goalDifference > 0) "+${row.goalDifference}" else "${row.goalDifference}"
            Text(
              text = "${row.points} pts • GD $gdText • GF ${row.goalsFor}",
              style = MaterialTheme.typography.labelSmall,
              color = if (selected) EmeraldOpen else TextSecondary,
            )
          }
        }
      }
      Button(
        onClick = { onConfirmChampion(selectedTeam) },
        enabled = !isBusy && selectedTeam.isNotBlank(),
        colors = ButtonDefaults.buttonColors(containerColor = CrimsonRed, contentColor = Color.White),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("confirm_league_champion_button"),
      ) {
        Text("Confirm Champion", fontWeight = FontWeight.Bold)
      }
    }
  }
}

private fun buildTournamentDateOptions(
  startDateIso: String,
  endDateIso: String,
  existingScheduledMs: Long?,
  nowMillis: Long,
): List<Pair<String, String>> {
  val tz = GambianSlotTimeHelper.gmtTimeZone
  val isoFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = tz }
  val labelFmt = SimpleDateFormat("EEE, MMM d", Locale.US).apply { timeZone = tz }
  val todayIso = GambianSlotTimeHelper.todayIsoDateGmt(nowMillis)
  val tomorrowCal = Calendar.getInstance(tz).apply {
    timeInMillis = nowMillis
    add(Calendar.DAY_OF_MONTH, 1)
  }
  val tomorrowIso = isoFmt.format(tomorrowCal.time)

  val collected = linkedSetOf<String>()
  // Always include existing scheduled date if still valid/upcoming
  existingScheduledMs?.takeIf { it > 0L }?.let { ms ->
    val iso = GambianSlotTimeHelper.todayIsoDateGmt(ms)
    if (iso >= todayIso) collected += iso
  }

  // Include tournament dates if valid and >= today
  if (GambianSlotTimeHelper.isValidIsoDate(startDateIso) && GambianSlotTimeHelper.isValidIsoDate(endDateIso)) {
    val startMs = runCatching { isoFmt.parse(startDateIso)?.time }.getOrNull()
    val endMs = runCatching { isoFmt.parse(endDateIso)?.time }.getOrNull()
    if (startMs != null && endMs != null && endMs >= startMs) {
      val cal = Calendar.getInstance(tz).apply { timeInMillis = startMs }
      var guard = 0
      while (cal.timeInMillis <= endMs && guard < 31) {
        val iso = isoFmt.format(cal.time)
        if (iso >= todayIso) collected += iso
        cal.add(Calendar.DAY_OF_MONTH, 1)
        guard += 1
      }
    }
  }

  // Also ensure upcoming 14 days from today are always available
  val upcomingCal = Calendar.getInstance(tz).apply { timeInMillis = nowMillis }
  repeat(14) {
    collected += isoFmt.format(upcomingCal.time)
    upcomingCal.add(Calendar.DAY_OF_MONTH, 1)
  }

  return collected.sorted().map { iso ->
    val label =
      when (iso) {
        todayIso -> "Today"
        tomorrowIso -> "Tomorrow"
        else -> runCatching { isoFmt.parse(iso)?.let { labelFmt.format(it) } }.getOrNull() ?: iso
      }
    iso to label
  }
}
