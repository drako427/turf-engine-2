package com.example.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.catalog.GambianSlotTimeHelper
import com.example.data.catalog.KnockoutTournamentEngine
import com.example.data.catalog.LeagueAndGroupEngine
import com.example.data.model.TournamentMatch
import com.example.data.model.TurfTournament
import com.example.ui.components.VerifiedBadge
import com.example.ui.theme.CrimsonGlow
import com.example.ui.theme.CrimsonRed
import com.example.ui.theme.EmeraldOpen
import com.example.ui.theme.GoldTrophy
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianCardElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.UiState

private val PlayerMatchVerifiedBlue = Color(0xFF38BDF8)
private val BracketSlotHeight = 144.dp
private val BracketCardWidth = 222.dp
private val BracketCardHeight = 128.dp
private val BracketConnectorWidth = 34.dp

internal fun isPlayerMatchBye(match: TournamentMatch): Boolean =
  match.homeTeam.equals(KnockoutTournamentEngine.BYE_LABEL, ignoreCase = true) ||
    match.awayTeam.equals(KnockoutTournamentEngine.BYE_LABEL, ignoreCase = true)

fun playerMatchElapsedMinutes(match: TournamentMatch, nowMillis: Long): Int {
  if (match.status != "live") return 0
  val startMs = match.updatedAt?.toDate()?.time ?: return 0
  return ((nowMillis - startMs).coerceAtLeast(0L) / 60_000L).toInt()
}

fun formatPlayerMatchStatusLabel(match: TournamentMatch, nowMillis: Long): String {
  val isBye = isPlayerMatchBye(match)
  return when (match.status) {
    "live" -> "LIVE ${playerMatchElapsedMinutes(match, nowMillis)}'"
    "completed" -> if (isBye) "Bye" else "Full time"
    else -> "Scheduled"
  }
}

fun formatPlayerMatchTimeLabel(match: TournamentMatch): String {
  val isBye = isPlayerMatchBye(match)
  if (isBye) return "Bye • Auto-advances"
  val scheduledAt = match.scheduledAtMillis ?: return "Time TBD"
  val dateIso = GambianSlotTimeHelper.todayIsoDateGmt(scheduledAt)
  val timeStr = GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(scheduledAt)
  return "${GambianSlotTimeHelper.formatTournamentSingleDate(dateIso)} • $timeStr GMT"
}

fun formatPlayerMatchScoreText(match: TournamentMatch): String {
  val isBye = isPlayerMatchBye(match)
  if (isBye) return "BYE"
  return when (match.status) {
    "live" -> "${match.homeScore ?: 0} - ${match.awayScore ?: 0}"
    "completed" -> {
      val (h, a) =
        if (match.walkover && (match.homeScore == null || match.awayScore == null)) {
          if (!match.winner.isNullOrBlank() && match.winner == match.awayTeam) 0L to 3L else 3L to 0L
        } else {
          (match.homeScore ?: 0L) to (match.awayScore ?: 0L)
        }
      "$h - $a"
    }
    else -> "VS"
  }
}

/**
 * Resolves downstream knockout bracket team slots whenever feeder matches are completed,
 * and replaces any empty/blank team names with `"TBD"` so player views never render blank teams.
 */
fun resolveBracketDisplayMatches(matches: List<TournamentMatch>): List<TournamentMatch> {
  if (matches.isEmpty()) return emptyList()
  val advancedByTargetAndSlot = mutableMapOf<Pair<String, String>, String>()
  matches.forEach { m ->
    val targetId = m.nextMatchId?.trim().orEmpty()
    val slot = m.slot?.trim()?.lowercase().orEmpty()
    val win = m.winner?.trim().orEmpty()
    if (m.status == "completed" && targetId.isNotEmpty() && (slot == "home" || slot == "away") && win.isNotEmpty()) {
      advancedByTargetAndSlot[targetId to slot] = win
    }
  }

  fun isPlaceholderOrBlank(name: String): Boolean {
    val trimmed = name.trim()
    return trimmed.isEmpty() ||
      trimmed.equals("TBD", ignoreCase = true) ||
      trimmed.startsWith("Winner ", ignoreCase = true)
  }

  return matches.map { match ->
    val fedHome = advancedByTargetAndSlot[match.id to "home"]
    val fedAway = advancedByTargetAndSlot[match.id to "away"]
    val resolvedHome =
      when {
        !fedHome.isNullOrBlank() && isPlaceholderOrBlank(match.homeTeam) -> fedHome
        match.homeTeam.isBlank() -> "TBD"
        else -> match.homeTeam
      }
    val resolvedAway =
      when {
        !fedAway.isNullOrBlank() && isPlaceholderOrBlank(match.awayTeam) -> fedAway
        match.awayTeam.isBlank() -> "TBD"
        else -> match.awayTeam
      }
    if (resolvedHome != match.homeTeam || resolvedAway != match.awayTeam) {
      match.copy(homeTeam = resolvedHome, awayTeam = resolvedAway)
    } else {
      match
    }
  }
}

internal fun formatPlayerMatchStageTitle(match: TournamentMatch, totalKnockoutRounds: Int): String =
  when (match.effectiveStage()) {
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

@Composable
fun PlayerTournamentBracketPane(
  tournament: TurfTournament,
  matchesState: UiState<List<TournamentMatch>>,
  nowMillis: Long,
  onSelectMatch: (TournamentMatch) -> Unit,
) {
  when (matchesState) {
    UiState.Loading -> {
      Box(
        modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp),
        contentAlignment = Alignment.Center,
      ) {
        CircularProgressIndicator(color = CrimsonRed)
      }
    }
    is UiState.Error -> {
      PlayerTournamentMessagePane(
        icon = Icons.Filled.AccountTree,
        title = "Unable to Load Bracket",
        message = matchesState.message,
      )
    }
    is UiState.Success -> {
      val resolvedMatches = remember(matchesState.data) {
        resolveBracketDisplayMatches(matchesState.data)
      }
      if (resolvedMatches.isEmpty()) {
        val emptyTitle =
          if (tournament.format == "league") "Standings Coming Soon" else "Bracket Coming Soon"
        val emptyMessage =
          if (tournament.format == "league") {
            "The ${tournament.maxTeams}-team league table will appear here once fixtures are drawn by ${tournament.turfName}."
          } else {
            "The ${tournament.maxTeams}-team tournament bracket will be published here once teams are finalized by ${tournament.turfName}."
          }
        PlayerTournamentMessagePane(
          icon = Icons.Filled.AccountTree,
          title = emptyTitle,
          message = emptyMessage,
        )
        return
      }

      val groupMatches = remember(resolvedMatches) {
        resolvedMatches.filter { it.effectiveStage() == "group" }
      }
      val leagueMatches = remember(resolvedMatches) {
        resolvedMatches.filter { it.effectiveStage() == "league" }
      }
      val knockoutMatches = remember(resolvedMatches) {
        resolvedMatches.filter { it.effectiveStage() == "knockout" }
      }

      Column(
        modifier = Modifier.fillMaxWidth().testTag("player_bracket_pane"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        if (tournament.winnerTeamName.isNotBlank()) {
          Surface(
            color = ObsidianCard,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, GoldTrophy.copy(alpha = 0.6f)),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
          ) {
            Row(
              modifier = Modifier.padding(14.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = Icons.Filled.EmojiEvents,
                contentDescription = "Tournament champion",
                tint = GoldTrophy,
              )
              Spacer(modifier = Modifier.width(10.dp))
              Column {
                Text(
                  text = "CHAMPION",
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                  color = GoldTrophy,
                )
                Text(
                  text = tournament.winnerTeamName,
                  style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                  color = TextPrimary,
                )
              }
            }
          }
        }

        // League standings
        if (tournament.format == "league" || (leagueMatches.isNotEmpty() && knockoutMatches.isEmpty() && groupMatches.isEmpty())) {
          val teams =
            tournament.approvedTeamNames.ifEmpty {
              leagueMatches.flatMap { listOf(it.homeTeam, it.awayTeam) }
                .filter { it.isNotBlank() && it != "TBD" }
                .distinct()
            }
          val rows = remember(teams, leagueMatches) {
            LeagueAndGroupEngine.computeStandings(teams, leagueMatches)
          }
          OwnerStandingsCard(
            title = "League Standings",
            rows = rows,
            championHighlight = true,
          )
        }

        // Group stage tables (Groups + Knockout)
        if (groupMatches.isNotEmpty() || tournament.format == "groups_knockout") {
          val activeGroups =
            remember(tournament.groups, groupMatches) {
              val fromTour = LeagueAndGroupEngine.GROUP_LABELS.filter { !tournament.groups[it].isNullOrEmpty() }
              fromTour.ifEmpty { groupMatches.mapNotNull { it.group }.distinct().sorted() }
            }
          val adv = tournament.advancePerGroup?.toInt() ?: 0
          activeGroups.forEach { groupKey ->
            val grpMatches = groupMatches.filter { it.group == groupKey }
            val members =
              tournament.groups[groupKey].orEmpty().ifEmpty {
                grpMatches.flatMap { listOf(it.homeTeam, it.awayTeam) }
                  .filter { it.isNotBlank() && it != "TBD" }
                  .distinct()
              }
            val rows = remember(members, grpMatches, groupKey) {
              LeagueAndGroupEngine.computeStandings(members, grpMatches, groupKey = groupKey)
            }
            OwnerStandingsCard(
              title = "Group $groupKey" + if (adv > 0) " (Top $adv advance)" else "",
              rows = rows,
              qualifyingSlots = adv,
            )
          }

          if (knockoutMatches.isEmpty()) {
            Surface(
              color = ObsidianCard,
              shape = RoundedCornerShape(14.dp),
              border = BorderStroke(1.dp, ObsidianBorder),
              modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            ) {
              Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Icon(
                  imageVector = Icons.Filled.AccountTree,
                  contentDescription = null,
                  tint = GoldTrophy,
                  modifier = Modifier.size(20.dp),
                )
                Text(
                  text = "Knockout bracket will appear once group stage qualifiers are confirmed.",
                  style = MaterialTheme.typography.bodySmall,
                  color = TextSecondary,
                )
              }
            }
          }
        }

        // Visual Knockout Bracket Tree
        if (knockoutMatches.isNotEmpty()) {
          if (groupMatches.isNotEmpty()) {
            Text(
              text = "Knockout Bracket",
              style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
              color = GoldTrophy,
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
            )
          }
          PlayerKnockoutBracketTree(
            knockoutMatches = knockoutMatches,
            maxTeams = tournament.maxTeams,
            nowMillis = nowMillis,
            onSelectMatch = onSelectMatch,
          )
        }
      }
    }
  }
}

@Composable
private fun PlayerKnockoutBracketTree(
  knockoutMatches: List<TournamentMatch>,
  maxTeams: Long,
  nowMillis: Long,
  onSelectMatch: (TournamentMatch) -> Unit,
) {
  val totalRounds = remember(knockoutMatches, maxTeams) {
    KnockoutTournamentEngine.totalRoundsFromMatches(knockoutMatches, maxTeams)
  }
  val byRound = remember(knockoutMatches) {
    knockoutMatches
      .groupBy { it.round.toInt().coerceAtLeast(1) }
      .toSortedMap()
  }
  val roundEntries = remember(byRound) { byRound.entries.toList() }
  val firstRoundSlots = roundEntries.firstOrNull()?.value?.size?.coerceAtLeast(1) ?: 1
  val treeBodyHeight = BracketSlotHeight * firstRoundSlots

  Row(
    modifier =
      Modifier.fillMaxWidth()
        .horizontalScroll(rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 4.dp)
        .testTag("player_knockout_bracket_tree"),
    verticalAlignment = Alignment.Top,
  ) {
    roundEntries.forEachIndexed { rIdx, (roundNum, roundMatchList) ->
      val sortedMatches = roundMatchList.sortedBy { it.matchNumber }
      val slotHeight = treeBodyHeight / sortedMatches.size.coerceAtLeast(1)
      val title = KnockoutTournamentEngine.roundTitle(roundNum, totalRounds)

      Column(modifier = Modifier.width(BracketCardWidth)) {
        Surface(
          color = ObsidianCardElevated,
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, if (roundNum >= totalRounds) GoldTrophy.copy(alpha = 0.45f) else ObsidianBorder),
          modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
        ) {
          Text(
            text = title,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = if (roundNum >= totalRounds) GoldTrophy else TextPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 10.dp),
          )
        }

        Column(modifier = Modifier.width(BracketCardWidth).height(treeBodyHeight)) {
          sortedMatches.forEach { match ->
            Box(
              modifier = Modifier.width(BracketCardWidth).height(slotHeight),
              contentAlignment = Alignment.Center,
            ) {
              PlayerBracketMatchCard(
                match = match,
                nowMillis = nowMillis,
                onClick = { onSelectMatch(match) },
              )
            }
          }
        }
      }

      if (rIdx < roundEntries.lastIndex) {
        val nextCount = (roundEntries[rIdx + 1].value.size).coerceAtLeast(1)
        Column(modifier = Modifier.width(BracketConnectorWidth)) {
          // Align top spacer with round header height
          Spacer(modifier = Modifier.height(42.dp))
          Canvas(modifier = Modifier.width(BracketConnectorWidth).height(treeBodyHeight)) {
            val w = size.width
            val midX = w * 0.5f
            val leftSlots = sortedMatches.size.coerceAtLeast(1)
            val slotH = size.height / leftSlots
            val pairCount = minOf(leftSlots / 2, nextCount)
            for (pairIdx in 0 until pairCount) {
              val topY = (pairIdx * 2 + 0.5f) * slotH
              val bottomY = (pairIdx * 2 + 1.5f) * slotH
              val midY = (topY + bottomY) * 0.5f
              val topCompleted = sortedMatches.getOrNull(pairIdx * 2)?.status == "completed"
              val bottomCompleted = sortedMatches.getOrNull(pairIdx * 2 + 1)?.status == "completed"
              val trunkColor =
                if (topCompleted && bottomCompleted) GoldTrophy.copy(alpha = 0.7f)
                else ObsidianBorder
              drawLine(
                color = if (topCompleted) GoldTrophy.copy(alpha = 0.7f) else ObsidianBorder,
                start = Offset(0f, topY),
                end = Offset(midX, topY),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round,
              )
              drawLine(
                color = if (bottomCompleted) GoldTrophy.copy(alpha = 0.7f) else ObsidianBorder,
                start = Offset(0f, bottomY),
                end = Offset(midX, bottomY),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round,
              )
              drawLine(
                color = trunkColor,
                start = Offset(midX, topY),
                end = Offset(midX, bottomY),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round,
              )
              drawLine(
                color = trunkColor,
                start = Offset(midX, midY),
                end = Offset(w, midY),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun PlayerBracketMatchCard(
  match: TournamentMatch,
  nowMillis: Long,
  onClick: () -> Unit,
) {
  val isBye = isPlayerMatchBye(match)
  val isLive = match.status == "live"
  val isCompleted = match.status == "completed"
  val statusLabel = formatPlayerMatchStatusLabel(match, nowMillis)
  val hasScore = isLive || (isCompleted && !isBye)
  val homeScoreText =
    if (hasScore) {
      if (match.walkover && match.homeScore == null) {
        if (match.winner == match.awayTeam) "0" else "3"
      } else "${match.homeScore ?: 0}"
    } else "-"
  val awayScoreText =
    if (hasScore) {
      if (match.walkover && match.awayScore == null) {
        if (match.winner == match.awayTeam) "3" else "0"
      } else "${match.awayScore ?: 0}"
    } else "-"

  val homeWon = isCompleted && !match.winner.isNullOrBlank() && match.winner == match.homeTeam
  val awayWon = isCompleted && !match.winner.isNullOrBlank() && match.winner == match.awayTeam

  Surface(
    color = ObsidianCard,
    shape = RoundedCornerShape(12.dp),
    border =
      BorderStroke(
        1.dp,
        when {
          isLive -> CrimsonRed.copy(alpha = 0.75f)
          isCompleted && !isBye -> GoldTrophy.copy(alpha = 0.35f)
          else -> ObsidianBorder
        },
      ),
    modifier =
      Modifier.width(BracketCardWidth)
        .height(BracketCardHeight)
        .clip(RoundedCornerShape(12.dp))
        .clickable(enabled = !isBye, onClick = onClick)
        .testTag("player_bracket_match_${match.id}"),
  ) {
    Column(
      modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        val metaText =
          when {
            isBye -> "Auto-advance"
            match.scheduledAtMillis != null -> {
              val dateIso = GambianSlotTimeHelper.todayIsoDateGmt(match.scheduledAtMillis)
              val t = GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(match.scheduledAtMillis)
              "${GambianSlotTimeHelper.formatTournamentSingleDate(dateIso).substringBefore(",")} • $t"
            }
            else -> "Time TBD"
          }
        Text(
          text = metaText,
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
          color = TextMuted,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(6.dp))
        PlayerMatchStatusBadge(
          match = match,
          label = statusLabel,
          compact = true,
        )
      }

      PlayerBracketTeamRow(
        teamName = match.homeTeam,
        scoreText = homeScoreText,
        isWinner = homeWon,
        isLive = isLive,
        isCompleted = isCompleted,
        isMuted = match.homeTeam == "TBD" || match.homeTeam.startsWith("Winner "),
      )

      HorizontalDivider(color = ObsidianBorder.copy(alpha = 0.45f), thickness = 0.5.dp)

      PlayerBracketTeamRow(
        teamName = match.awayTeam,
        scoreText = awayScoreText,
        isWinner = awayWon,
        isLive = isLive,
        isCompleted = isCompleted,
        isMuted = isBye || match.awayTeam == "TBD" || match.awayTeam.startsWith("Winner "),
      )

      val footerNote =
        when {
          match.walkover && !match.winner.isNullOrBlank() -> "W/O 3-0 • ${match.winner}"
          match.decidedOnPenalties && !match.penaltyWinner.isNullOrBlank() ->
            "Penalties • ${match.penaltyWinner}"
          else -> null
        }
      if (footerNote != null) {
        Text(
          text = footerNote,
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
          color = GoldTrophy,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
private fun PlayerBracketTeamRow(
  teamName: String,
  scoreText: String,
  isWinner: Boolean,
  isLive: Boolean,
  isCompleted: Boolean,
  isMuted: Boolean,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    MatchTeamCrest(teamName = teamName, sizeDp = 22)
    Text(
      text = teamName,
      style =
        MaterialTheme.typography.bodySmall.copy(
          fontWeight = if (isWinner) FontWeight.ExtraBold else FontWeight.SemiBold,
        ),
      color =
        when {
          isWinner -> GoldTrophy
          isMuted -> TextMuted
          else -> TextPrimary
        },
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f),
    )
    Text(
      text = scoreText,
      style =
        MaterialTheme.typography.labelMedium.copy(
          fontWeight = if (isWinner || isLive) FontWeight.ExtraBold else FontWeight.SemiBold,
        ),
      color =
        when {
          isLive -> CrimsonGlow
          isWinner -> GoldTrophy
          isCompleted -> TextPrimary
          else -> TextMuted
        },
    )
  }
}

@Composable
fun PlayerTournamentSchedulePane(
  tournament: TurfTournament,
  matchesState: UiState<List<TournamentMatch>>,
  nowMillis: Long,
  onSelectMatch: (TournamentMatch) -> Unit,
) {
  when (matchesState) {
    UiState.Loading -> {
      Box(
        modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp),
        contentAlignment = Alignment.Center,
      ) {
        CircularProgressIndicator(color = CrimsonRed)
      }
    }
    is UiState.Error -> {
      PlayerTournamentMessagePane(
        icon = Icons.Filled.CalendarMonth,
        title = "Unable to Load Schedule",
        message = matchesState.message,
      )
    }
    is UiState.Success -> {
      val resolvedMatches = remember(matchesState.data) {
        resolveBracketDisplayMatches(matchesState.data)
      }
      if (resolvedMatches.isEmpty()) {
        PlayerTournamentMessagePane(
          icon = Icons.Filled.CalendarMonth,
          title = "Match Schedule Coming Soon",
          message =
            "Kickoff dates (${
              GambianSlotTimeHelper.formatTournamentDateRange(tournament.startDate, tournament.endDate)
            }) and pitch times will be posted here.",
        )
        return
      }

      var selectedGroupFilter by remember(tournament.id) { mutableStateOf<String?>(null) }
      val groupMatches = remember(resolvedMatches) {
        resolvedMatches.filter { it.effectiveStage() == "group" }
      }
      val leagueMatches = remember(resolvedMatches) {
        resolvedMatches.filter { it.effectiveStage() == "league" }
      }
      val knockoutMatches = remember(resolvedMatches) {
        resolvedMatches.filter { it.effectiveStage() == "knockout" }
      }
      val groupKeys = remember(groupMatches) {
        groupMatches.mapNotNull { it.group }.distinct().sorted()
      }

      Column(
        modifier = Modifier.fillMaxWidth().testTag("player_schedule_pane"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        if (groupKeys.size > 1) {
          Row(
            modifier =
              Modifier.fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            (listOf<String?>(null) + groupKeys).forEach { key ->
              val active = selectedGroupFilter == key
              Surface(
                color = if (active) CrimsonRed.copy(alpha = 0.22f) else ObsidianCard,
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, if (active) CrimsonGlow else ObsidianBorder),
                modifier =
                  Modifier.height(36.dp)
                    .clip(RoundedCornerShape(50))
                    .clickable { selectedGroupFilter = key }
                    .testTag("player_schedule_group_filter_${key ?: "all"}"),
              ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp)) {
                  Text(
                    text = if (key == null) "All Groups" else "Group $key",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = if (active) CrimsonGlow else TextSecondary,
                  )
                }
              }
            }
          }
        }

        if (groupMatches.isNotEmpty()) {
          val groupedByGroup =
            groupMatches
              .filter { selectedGroupFilter == null || it.group == selectedGroupFilter }
              .groupBy { it.group ?: "A" }
              .toSortedMap()

          groupedByGroup.forEach { (groupKey, grpList) ->
            Text(
              text = "Group $groupKey",
              style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
              color = GoldTrophy,
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            val byMatchday = grpList.groupBy { (it.matchday ?: it.round).toInt() }.toSortedMap()
            byMatchday.forEach { (mdNum, mdMatches) ->
              Text(
                text = "Matchday $mdNum",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = TextSecondary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
              )
              mdMatches.sortedBy { it.matchNumber }.forEach { match ->
                PlayerScheduleMatchCard(
                  match = match,
                  nowMillis = nowMillis,
                  onClick = { onSelectMatch(match) },
                )
              }
            }
          }
        }

        if (leagueMatches.isNotEmpty()) {
          val byMatchday = leagueMatches.groupBy { (it.matchday ?: it.round).toInt() }.toSortedMap()
          byMatchday.forEach { (mdNum, mdMatches) ->
            Text(
              text = "Matchday $mdNum",
              style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
              color = TextPrimary,
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            mdMatches.sortedBy { it.matchNumber }.forEach { match ->
              PlayerScheduleMatchCard(
                match = match,
                nowMillis = nowMillis,
                onClick = { onSelectMatch(match) },
              )
            }
          }
        }

        if (knockoutMatches.isNotEmpty()) {
          if (groupMatches.isNotEmpty()) {
            Text(
              text = "Knockout Stage",
              style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
              color = GoldTrophy,
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
          }
          val totalRounds = KnockoutTournamentEngine.totalRoundsFromMatches(knockoutMatches, tournament.maxTeams)
          val byRound = knockoutMatches.groupBy { it.round.toInt() }.toSortedMap()
          byRound.forEach { (roundNum, roundMatches) ->
            Text(
              text = KnockoutTournamentEngine.roundTitle(roundNum, totalRounds),
              style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
              color = TextPrimary,
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            roundMatches.sortedBy { it.matchNumber }.forEach { match ->
              PlayerScheduleMatchCard(
                match = match,
                nowMillis = nowMillis,
                onClick = { onSelectMatch(match) },
              )
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayerScheduleMatchCard(
  match: TournamentMatch,
  nowMillis: Long,
  onClick: () -> Unit,
) {
  val isBye = isPlayerMatchBye(match)
  val isLive = match.status == "live"
  val isCompleted = match.status == "completed"
  val statusLabel = formatPlayerMatchStatusLabel(match, nowMillis)
  val scoreText = formatPlayerMatchScoreText(match)
  val timeText = formatPlayerMatchTimeLabel(match)

  Surface(
    color = ObsidianCard,
    shape = RoundedCornerShape(14.dp),
    border =
      BorderStroke(
        1.dp,
        when {
          isLive -> CrimsonRed.copy(alpha = 0.7f)
          isCompleted && !isBye -> GoldTrophy.copy(alpha = 0.28f)
          else -> ObsidianBorder
        },
      ),
    modifier =
      Modifier.fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 2.dp)
        .clip(RoundedCornerShape(14.dp))
        .clickable(enabled = !isBye, onClick = onClick)
        .testTag("player_schedule_match_${match.id}"),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      // Top metadata + status badge
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.weight(1f),
        ) {
          Icon(
            imageVector = Icons.Filled.CalendarToday,
            contentDescription = null,
            tint = TextMuted,
            modifier = Modifier.size(13.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          val prefixParts = buildList {
            if (!match.group.isNullOrBlank()) add("Group ${match.group}")
            if (match.matchday != null) add("MD ${match.matchday}")
          }
          val metaLine =
            if (prefixParts.isNotEmpty()) "${prefixParts.joinToString(" • ")} • $timeText"
            else timeText
          Text(
            text = metaLine,
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Spacer(modifier = Modifier.width(8.dp))
        PlayerMatchStatusBadge(match = match, label = statusLabel, compact = false)
      }

      // Teams & Score Row
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        MatchTeamCrest(teamName = match.homeTeam, sizeDp = 36)
        Text(
          text = match.homeTeam,
          style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
          color =
            when {
              isCompleted && !match.winner.isNullOrBlank() && match.winner == match.homeTeam -> GoldTrophy
              match.homeTeam == "TBD" || match.homeTeam.startsWith("Winner ") -> TextMuted
              else -> TextPrimary
            },
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )

        Surface(
          color = if (isLive) CrimsonRed.copy(alpha = 0.16f) else ObsidianCardElevated,
          shape = RoundedCornerShape(10.dp),
          border =
            BorderStroke(
              1.dp,
              when {
                isLive -> CrimsonRed.copy(alpha = 0.6f)
                isCompleted && !isBye -> GoldTrophy.copy(alpha = 0.35f)
                else -> ObsidianBorder
              },
            ),
        ) {
          Text(
            text = scoreText,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
            color =
              when {
                isLive -> CrimsonGlow
                isCompleted && !isBye -> TextPrimary
                else -> TextSecondary
              },
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
          )
        }

        Text(
          text = match.awayTeam,
          style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
          color =
            when {
              isCompleted && !match.winner.isNullOrBlank() && match.winner == match.awayTeam -> GoldTrophy
              isBye || match.awayTeam == "TBD" || match.awayTeam.startsWith("Winner ") -> TextMuted
              else -> TextPrimary
            },
          textAlign = TextAlign.End,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        MatchTeamCrest(teamName = match.awayTeam, sizeDp = 36)
      }

      // Winner, Penalty, and Walkover outcome badges
      if (isCompleted && !isBye) {
        FlowRow(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          if (!match.winner.isNullOrBlank()) {
            Surface(
              color = ObsidianCardElevated,
              shape = RoundedCornerShape(8.dp),
              border = BorderStroke(0.5.dp, GoldTrophy.copy(alpha = 0.45f)),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
              ) {
                Icon(
                  imageVector = Icons.Filled.EmojiEvents,
                  contentDescription = null,
                  tint = GoldTrophy,
                  modifier = Modifier.size(13.dp),
                )
                Text(
                  text = "Winner: ${match.winner}",
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                  color = GoldTrophy,
                )
              }
            }
          } else {
            Surface(
              color = ObsidianCardElevated,
              shape = RoundedCornerShape(8.dp),
              border = BorderStroke(0.5.dp, ObsidianBorder),
            ) {
              Text(
                text = "Draw • 1 pt each",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = TextSecondary,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
              )
            }
          }

          if (match.decidedOnPenalties) {
            Surface(
              color = ObsidianCardElevated,
              shape = RoundedCornerShape(8.dp),
              border = BorderStroke(0.5.dp, ObsidianBorder),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
              ) {
                Icon(
                  imageVector = Icons.Filled.SportsSoccer,
                  contentDescription = null,
                  tint = TextPrimary,
                  modifier = Modifier.size(13.dp),
                )
                Text(
                  text = "Won on penalties",
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                  color = TextPrimary,
                )
              }
            }
          }

          if (match.walkover) {
            Surface(
              color = ObsidianCardElevated,
              shape = RoundedCornerShape(8.dp),
              border = BorderStroke(0.5.dp, GoldTrophy.copy(alpha = 0.55f)),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
              ) {
                Icon(
                  imageVector = Icons.Filled.EmojiEvents,
                  contentDescription = null,
                  tint = GoldTrophy,
                  modifier = Modifier.size(13.dp),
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
    }
  }
}

@Composable
private fun PlayerMatchStatusBadge(
  match: TournamentMatch,
  label: String,
  compact: Boolean,
) {
  val isLive = match.status == "live"
  val isCompleted = match.status == "completed"
  val isBye = isPlayerMatchBye(match)
  val pulseAlpha =
    if (isLive) {
      val transition = rememberInfiniteTransition(label = "player_live_pulse")
      val animated by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.35f,
        animationSpec = infiniteRepeatable(tween(750), RepeatMode.Reverse),
        label = "player_live_dot_alpha",
      )
      animated
    } else 1f

  val bgColor =
    when {
      isLive -> CrimsonRed
      isCompleted -> ObsidianCardElevated
      match.scheduledAtMillis != null -> EmeraldOpen.copy(alpha = 0.16f)
      else -> ObsidianCardElevated
    }
  val textColor =
    when {
      isLive -> Color.White
      isCompleted -> TextSecondary
      match.scheduledAtMillis != null -> EmeraldOpen
      else -> TextSecondary
    }
  val borderStroke =
    when {
      isLive -> null
      isCompleted && !isBye -> BorderStroke(0.5.dp, ObsidianBorder)
      match.scheduledAtMillis != null -> BorderStroke(0.5.dp, EmeraldOpen.copy(alpha = 0.4f))
      else -> BorderStroke(0.5.dp, ObsidianBorder)
    }

  Surface(
    color = bgColor,
    shape = RoundedCornerShape(8.dp),
    border = borderStroke,
  ) {
    Row(
      modifier =
        Modifier.padding(
          horizontal = if (compact) 6.dp else 8.dp,
          vertical = if (compact) 2.dp else 4.dp,
        ),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      if (isLive) {
        Box(
          modifier =
            Modifier.size(if (compact) 6.dp else 7.dp)
              .alpha(pulseAlpha)
              .clip(CircleShape)
              .background(Color.White),
        )
      } else if (isCompleted && !isBye) {
        Icon(
          imageVector = Icons.Filled.Check,
          contentDescription = null,
          tint = TextSecondary,
          modifier = Modifier.size(if (compact) 10.dp else 12.dp),
        )
      }
      Text(
        text = label,
        style =
          MaterialTheme.typography.labelSmall.copy(
            fontSize = if (compact) 10.sp else 11.sp,
            fontWeight = FontWeight.Bold,
          ),
        color = textColor,
        maxLines = 1,
      )
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PlayerMatchDetailBottomSheet(
  tournament: TurfTournament,
  match: TournamentMatch,
  totalKnockoutRounds: Int,
  nowMillis: Long,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val isBye = isPlayerMatchBye(match)
  val isLive = match.status == "live"
  val isCompleted = match.status == "completed"
  val title = remember(match, totalKnockoutRounds) {
    formatPlayerMatchStageTitle(match, totalKnockoutRounds)
  }
  val statusLabel = formatPlayerMatchStatusLabel(match, nowMillis)
  val scoreText = formatPlayerMatchScoreText(match)
  val timeText = formatPlayerMatchTimeLabel(match)

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = ObsidianCardElevated,
    contentColor = TextPrimary,
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .padding(horizontal = 20.dp)
          .padding(bottom = 28.dp)
          .navigationBarsPadding()
          .testTag("player_match_detail_sheet"),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      Text(
        text = title,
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
            color =
              if (isCompleted && !match.winner.isNullOrBlank() && match.winner == match.homeTeam) GoldTrophy
              else TextPrimary,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }

        Text(
          text = if (isLive || (isCompleted && !isBye)) scoreText else "VS",
          style =
            if (isLive || (isCompleted && !isBye)) {
              MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold)
            } else {
              MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold)
            },
          color = if (isLive) CrimsonGlow else TextPrimary,
          modifier = Modifier.padding(horizontal = 12.dp),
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
            color =
              if (isCompleted && !match.winner.isNullOrBlank() && match.winner == match.awayTeam) GoldTrophy
              else TextPrimary,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        PlayerMatchStatusBadge(match = match, label = statusLabel, compact = false)
      }

      if (isCompleted && !isBye) {
        Column(
          modifier = Modifier.fillMaxWidth(),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Row(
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
                color = GoldTrophy,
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
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
              verticalArrangement = Arrangement.spacedBy(6.dp),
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
        }
      }

      Surface(
        color = ObsidianCard,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, ObsidianBorder),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Filled.Schedule,
              contentDescription = null,
              tint = TextSecondary,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = timeText + (match.durationMinutes?.let { " • $it min" } ?: ""),
              style = MaterialTheme.typography.bodyMedium,
              color = TextPrimary,
            )
          }
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Filled.LocationOn,
              contentDescription = null,
              tint = TextSecondary,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = tournament.turfName,
              style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
              color = TextPrimary,
            )
            Spacer(modifier = Modifier.width(5.dp))
            VerifiedBadge(tint = PlayerMatchVerifiedBlue, modifier = Modifier.size(14.dp))
            if (tournament.turfArea.isNotBlank()) {
              Text(
                text = " • ${tournament.turfArea}",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun PlayerTournamentMessagePane(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  title: String,
  message: String,
) {
  Column(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Icon(imageVector = icon, contentDescription = null, tint = TextMuted, modifier = Modifier.size(36.dp))
    Spacer(modifier = Modifier.height(10.dp))
    Text(
      text = title,
      style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
      color = TextPrimary,
    )
    Spacer(modifier = Modifier.height(6.dp))
    Text(
      text = message,
      style = MaterialTheme.typography.bodyMedium,
      color = TextSecondary,
      textAlign = TextAlign.Center,
    )
  }
}
