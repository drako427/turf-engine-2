package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.catalog.GambianSlotTimeHelper
import com.example.data.catalog.KnockoutTournamentEngine
import com.example.data.catalog.LeagueAndGroupEngine
import com.example.data.catalog.ServerClock
import com.example.data.catalog.TurfPhotoCompressor
import com.example.data.model.TeamTournamentRegistration
import com.example.data.model.TournamentMatch
import com.example.data.model.TurfDaySchedule
import com.example.data.model.TurfListing
import com.example.data.model.TurfTournament
import com.example.data.remote.AppErrorMapper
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
import com.example.ui.viewmodel.UiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow

private val VerifiedTurfBlue = Color(0xFF38BDF8)

@Composable
fun OwnerTournamentManageScreen(
  turf: TurfListing,
  tournament: TurfTournament,
  registrationsState: UiState<List<TeamTournamentRegistration>>,
  matchesState: UiState<List<TournamentMatch>>,
  liveScoreOverrides: Map<String, Pair<Int, Int>> = emptyMap(),
  liveGoalHistory: Map<String, List<Pair<Int, Int>>> = emptyMap(),
  isBusy: Boolean,
  observeDaySchedule: (String) -> Flow<TurfDaySchedule?>,
  onBack: () -> Unit,
  onEditClick: () -> Unit,
  onPublishDraft: () -> Unit,
  onGenerateFixtures: (format: String, groupCount: Int?, advancePerGroup: Int?) -> Unit,
  onShuffleDraw: () -> Unit,
  onCancelTournament: () -> Unit,
  onApproveRegistration: (TeamTournamentRegistration) -> Unit,
  onRejectRegistration: (TeamTournamentRegistration) -> Unit,
  onTogglePaid: (TeamTournamentRegistration, Boolean) -> Unit,
  onScheduleMatch: (
    matchId: String,
    dateIso: String,
    startMinute: Int,
    durationMinutes: Int,
    onResult: (Result<Unit>) -> Unit,
  ) -> Unit,
  onStartMatch: (
    matchId: String,
    onResult: (Result<Unit>) -> Unit,
  ) -> Unit,
  onAdjustLiveMatchScore: (
    matchId: String,
    snapshotHome: Int,
    snapshotAway: Int,
    deltaHome: Int,
    deltaAway: Int,
    onError: (String) -> Unit,
  ) -> Unit,
  onUndoLastLiveGoal: (
    matchId: String,
    onError: (String) -> Unit,
  ) -> Unit,
  onSaveMatchResult: (
    matchId: String,
    homeScore: Int,
    awayScore: Int,
    decidedOnPenalties: Boolean,
    penaltyWinner: String?,
    walkoverWinner: String?,
    onResult: (Result<Unit>) -> Unit,
  ) -> Unit,
  onConfirmGroupQualifiers: (
    tieDecisions: Map<String, List<String>>,
    onResult: (Result<Unit>) -> Unit,
  ) -> Unit,
  onResolveLeagueChampionTie: (
    championTeamName: String,
    onResult: (Result<Unit>) -> Unit,
  ) -> Unit,
) {
  BackHandler(onBack = onBack)

  val context = LocalContext.current
  var selectedSection by remember { mutableIntStateOf(0) } // 0=Teams, 1=Fixtures, 2=Table
  var selectedGroupFilter by remember(tournament.id) { mutableStateOf<String?>(null) }
  var showCancelConfirm by remember { mutableStateOf(false) }
  var showGenerateSetupSheet by remember { mutableStateOf(false) }
  var showShuffleConfirm by remember { mutableStateOf(false) }
  var selectedMatchId by remember(tournament.id) { mutableStateOf<String?>(null) }
  var matchSheetError by remember(tournament.id) { mutableStateOf<String?>(null) }

  val bannerBitmap =
    remember(tournament.bannerPhoto) {
      tournament.bannerPhoto
        .takeIf { it.isNotBlank() }
        ?.let { TurfPhotoCompressor.decodeDataUriToImageBitmap(it) }
    }
  val matches = (matchesState as? UiState.Success)?.data.orEmpty()
  val matchById = remember(matches) { matches.associateBy { it.id } }
  val knockoutMatchesForRounds = remember(matches) { matches.filter { it.effectiveStage() == "knockout" } }
  val totalKnockoutRounds =
    remember(knockoutMatchesForRounds, tournament.maxTeams) {
      KnockoutTournamentEngine.totalRoundsFromMatches(knockoutMatchesForRounds, tournament.maxTeams)
    }
  val hasLiveMatches = matches.any { it.status == "live" }
  var listNowMs by remember(tournament.id) { mutableLongStateOf(ServerClock.nowMillis()) }
  LaunchedEffect(hasLiveMatches) {
    while (hasLiveMatches) {
      listNowMs = ServerClock.nowMillis()
      delay(15_000L)
    }
  }
  val registrations = (registrationsState as? UiState.Success)?.data.orEmpty()
  val (statusBg, statusColor) = tournamentStatusColors(tournament.status)
  val approvedCount = tournament.effectiveApprovedCount()

  val activeStep =
    when (tournament.status) {
      "completed" -> 4
      "ongoing" -> {
        val hasScheduledOrPlayed =
          matches.any { it.scheduledAtMillis != null || it.status == "live" || it.status == "completed" }
        if (hasScheduledOrPlayed) 3 else 2
      }
      else -> 1
    }

  Column(modifier = Modifier.fillMaxSize().background(ObsidianBlack)) {
    // Top bar matching mockup ("Manage Tournament" + Edit icon)
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(onClick = onBack, modifier = Modifier.testTag("manage_tournament_back")) {
        Icon(
          imageVector = Icons.AutoMirrored.Filled.ArrowBack,
          contentDescription = "Back",
          tint = TextPrimary,
        )
      }
      Text(
        text = "Manage Tournament",
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        color = TextPrimary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
        textAlign = TextAlign.Center,
      )
      if (tournament.status != "completed" && tournament.status != "cancelled") {
        IconButton(onClick = onEditClick, modifier = Modifier.testTag("manage_tournament_edit")) {
          Icon(
            imageVector = Icons.Filled.Edit,
            contentDescription = "Edit tournament",
            tint = TextPrimary,
          )
        }
      } else {
        Spacer(modifier = Modifier.size(48.dp))
      }
    }

    LazyColumn(
      modifier = Modifier.weight(1f).fillMaxWidth(),
      contentPadding = PaddingValues(bottom = 24.dp),
    ) {
      // Hero Header + 4-Step Progress + 3 Stat Tiles + Tabs
      item {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Box(
              modifier =
                Modifier.size(66.dp)
                  .clip(CircleShape)
                  .border(2.dp, CrimsonRed, CircleShape)
                  .background(ObsidianCard),
            ) {
              if (bannerBitmap != null) {
                Image(
                  bitmap = bannerBitmap,
                  contentDescription = tournament.name,
                  contentScale = ContentScale.Crop,
                  modifier = Modifier.fillMaxSize().clip(CircleShape),
                )
              } else {
                Image(
                  painter = painterResource(id = R.drawable.img_trophy_cup),
                  contentDescription = tournament.name,
                  contentScale = ContentScale.Crop,
                  modifier = Modifier.fillMaxSize().clip(CircleShape),
                )
              }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                  text = tournament.name,
                  style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                  color = TextPrimary,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(modifier = Modifier.width(6.dp))
                VerifiedBadge(tint = VerifiedTurfBlue, modifier = Modifier.size(16.dp))
              }

              Surface(
                color = statusBg,
                shape = RoundedCornerShape(50),
                border = BorderStroke(0.5.dp, statusColor.copy(alpha = 0.4f)),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(statusColor))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text(
                    text = GambianSlotTimeHelper.tournamentStatusLabel(tournament.status),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                  )
                }
              }
            }
          }

          Spacer(modifier = Modifier.height(16.dp))

          // 4-Step Progress Bar (or Cancelled pill)
          if (tournament.status == "cancelled") {
            Surface(
              color = CrimsonRed.copy(alpha = 0.14f),
              shape = RoundedCornerShape(12.dp),
              border = BorderStroke(1.dp, CrimsonRed.copy(alpha = 0.4f)),
              modifier = Modifier.fillMaxWidth().testTag("manage_cancelled_banner"),
            ) {
              Text(
                text = "This tournament has been cancelled and removed from player feeds.",
                style = MaterialTheme.typography.bodySmall,
                color = CrimsonGlow,
                modifier = Modifier.padding(12.dp),
              )
            }
          } else {
            TournamentFourStepProgress(activeStep = activeStep)
          }

          if (tournament.winnerTeamName.isNotBlank()) {
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
              color = ObsidianCard,
              shape = RoundedCornerShape(12.dp),
              border = BorderStroke(1.dp, GoldTrophy.copy(alpha = 0.55f)),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(
                  imageVector = Icons.Filled.EmojiEvents,
                  contentDescription = null,
                  tint = GoldTrophy,
                  modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                  text = "Champion: ${tournament.winnerTeamName}",
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                  color = TextPrimary,
                )
              }
            }
          }

          Spacer(modifier = Modifier.height(16.dp))

          // 3 Summary Stat Tiles: Approved teams | Pending | Entry
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            ManageSummaryStatTile(
              icon = Icons.Filled.Groups,
              value = "$approvedCount/${tournament.maxTeams}",
              label = "Approved\nteams",
              tint = TextSecondary,
              modifier = Modifier.weight(1f).testTag("manage_stat_approved"),
            )
            ManageSummaryStatTile(
              icon = Icons.Filled.Schedule,
              value = "${tournament.pendingCount}",
              label = "Pending",
              tint = TextSecondary,
              modifier = Modifier.weight(1f).testTag("manage_stat_pending"),
            )
            ManageSummaryStatTile(
              icon = Icons.Filled.EmojiEvents,
              value = if (tournament.entryFee <= 0L) "Free" else "D${tournament.entryFee}",
              label = "Entry",
              tint = GoldTrophy,
              modifier = Modifier.weight(1f).testTag("manage_stat_entry"),
            )
          }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // 3 Section Tabs: Teams | Fixtures | Table
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
        ) {
          listOf("Teams", "Fixtures", "Table").forEachIndexed { idx, label ->
            val selected = selectedSection == idx
            Column(
              modifier =
                Modifier.weight(1f)
                  .clickable { selectedSection = idx }
                  .padding(top = 10.dp)
                  .testTag("manage_tab_$label"),
              horizontalAlignment = Alignment.CenterHorizontally,
            ) {
              Text(
                text = label,
                style =
                  MaterialTheme.typography.titleSmall.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                  ),
                color = if (selected) TextPrimary else TextMuted,
              )
              Spacer(modifier = Modifier.height(10.dp))
              Box(
                modifier =
                  Modifier.fillMaxWidth(0.75f)
                    .height(2.5.dp)
                    .background(if (selected) CrimsonRed else Color.Transparent)
              )
            }
          }
        }
        HorizontalDivider(color = ObsidianBorder.copy(alpha = 0.55f), thickness = 0.5.dp)
      }

      when (selectedSection) {
        0 -> {
          when (registrationsState) {
            UiState.Loading -> {
              item {
                Box(
                  modifier = Modifier.fillMaxWidth().padding(vertical = 36.dp),
                  contentAlignment = Alignment.Center,
                ) {
                  CircularProgressIndicator(color = CrimsonRed)
                }
              }
            }
            is UiState.Error -> {
              item {
                Text(
                  text = registrationsState.message,
                  color = CrimsonRed,
                  style = MaterialTheme.typography.bodyMedium,
                  modifier = Modifier.padding(18.dp),
                )
              }
            }
            is UiState.Success -> {
              val regs = registrationsState.data
              if (regs.isEmpty()) {
                item {
                  Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 38.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                  ) {
                    Icon(
                      imageVector = Icons.Filled.Groups,
                      contentDescription = null,
                      tint = TextMuted,
                      modifier = Modifier.size(38.dp),
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                      text = "No team registrations yet",
                      style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                      color = TextPrimary,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                      text =
                        if (tournament.status == "draft") "Publish this tournament so teams can register."
                        else "Teams that register from Tournaments or the home feed will appear here.",
                      style = MaterialTheme.typography.bodySmall,
                      color = TextSecondary,
                      textAlign = TextAlign.Center,
                    )
                  }
                }
              } else {
                items(regs, key = { it.id }) { reg ->
                  RegistrationManagementRow(
                    reg = reg,
                    isBusy = isBusy,
                    canModifyDecisions = tournament.status in listOf("open", "closed"),
                    onApprove = { onApproveRegistration(reg) },
                    onReject = { onRejectRegistration(reg) },
                    onTogglePaid = { onTogglePaid(reg, !reg.paid) },
                    onCall = {
                      val dialUri = Uri.parse("tel:${reg.captainPhone.trim()}")
                      val intent = Intent(Intent.ACTION_DIAL, dialUri)
                      runCatching { context.startActivity(intent) }.onFailure {
                        Toast.makeText(context, "Phone dialer unavailable", Toast.LENGTH_SHORT).show()
                      }
                    },
                    onWhatsApp = {
                      val waDigits = formatGambianWhatsAppDigits(reg.captainPhone)
                      val uri = Uri.parse("https://wa.me/$waDigits")
                      val intent = Intent(Intent.ACTION_VIEW, uri)
                      runCatching { context.startActivity(intent) }.onFailure {
                        Toast.makeText(context, "WhatsApp or browser unavailable", Toast.LENGTH_SHORT).show()
                      }
                    },
                  )
                  HorizontalDivider(color = ObsidianBorder.copy(alpha = 0.45f), thickness = 0.5.dp)
                }
              }
            }
          }
        }
        1 -> {
          item {
            OwnerFixturesTabHeader(
              tournament = tournament,
              matches = matches,
              isBusy = isBusy,
              selectedGroupFilter = selectedGroupFilter,
              onSelectGroupFilter = { selectedGroupFilter = it },
              onShuffleDrawClick = { showShuffleConfirm = true },
            )
          }

          when (matchesState) {
            UiState.Loading -> {
              item {
                Box(
                  modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                  contentAlignment = Alignment.Center,
                ) {
                  CircularProgressIndicator(color = CrimsonRed)
                }
              }
            }
            is UiState.Error -> {
              item {
                Text(
                  text = matchesState.message,
                  color = CrimsonRed,
                  style = MaterialTheme.typography.bodyMedium,
                  modifier = Modifier.padding(18.dp),
                )
              }
            }
            is UiState.Success -> {
              val matchList = matchesState.data
              if (matchList.isEmpty()) {
                item {
                  Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                  ) {
                    Icon(
                      imageVector = Icons.Filled.AccountTree,
                      contentDescription = null,
                      tint = TextMuted,
                      modifier = Modifier.size(38.dp),
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                      text = "No fixtures generated yet",
                      style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                      color = TextPrimary,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                      text =
                        if (approvedCount >= 2 && tournament.status in listOf("open", "closed")) {
                          "Choose Knockout, League, or Groups + Knockout to draw fixtures for $approvedCount approved team(s)."
                        } else {
                          "Approve at least 2 teams on the Teams tab, then open Generate Fixtures setup."
                        },
                      style = MaterialTheme.typography.bodySmall,
                      color = TextSecondary,
                      textAlign = TextAlign.Center,
                    )
                    if (approvedCount >= 2 && tournament.status in listOf("open", "closed")) {
                      Spacer(modifier = Modifier.height(14.dp))
                      Button(
                        onClick = { showGenerateSetupSheet = true },
                        enabled = !isBusy,
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonRed, contentColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("fixtures_tab_open_setup_button"),
                      ) {
                        Text("Set Up & Generate Fixtures", fontWeight = FontWeight.Bold)
                      }
                    }
                  }
                }
              } else {
                val groupMatches = matchList.filter { it.effectiveStage() == "group" }
                val leagueMatches = matchList.filter { it.effectiveStage() == "league" }
                val knockoutMatches = matchList.filter { it.effectiveStage() == "knockout" }

                if (
                  tournament.format == "groups_knockout" &&
                    tournament.effectiveStage() in setOf("groups", "qualifiers_pending") &&
                    groupMatches.isNotEmpty()
                ) {
                  item(key = "fixtures_qualifiers_confirm") {
                    GroupQualifiersConfirmationCard(
                      tournament = tournament,
                      groupMatches = groupMatches,
                      isBusy = isBusy,
                      onConfirmQualifiers = { tieDecisions ->
                        onConfirmGroupQualifiers(tieDecisions) {}
                      },
                    )
                  }
                }

                if (
                  tournament.format == "league" &&
                    tournament.status == "ongoing" &&
                    leagueMatches.isNotEmpty() &&
                    leagueMatches.all { it.status == "completed" }
                ) {
                  val teams =
                    tournament.approvedTeamNames.ifEmpty {
                      leagueMatches.flatMap { listOf(it.homeTeam, it.awayTeam) }.distinct()
                    }
                  val rows = LeagueAndGroupEngine.computeStandings(teams, leagueMatches)
                  val champTie = LeagueAndGroupEngine.detectCutoffTie(rows, 1, "League")
                  if (champTie != null) {
                    item(key = "fixtures_league_tiebreak") {
                      LeagueChampionTieCard(
                        tiedCandidates = champTie.tiedCandidates,
                        isBusy = isBusy,
                        onConfirmChampion = { champ ->
                          onResolveLeagueChampionTie(champ) {}
                        },
                      )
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
                    item(key = "group_header_$groupKey") {
                      Text(
                        text = "Group $groupKey",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = GoldTrophy,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                      )
                    }
                    val byMatchday =
                      grpList.groupBy { (it.matchday ?: it.round).toInt() }.toSortedMap()
                    byMatchday.forEach { (mdNum, mdMatches) ->
                      item(key = "grp_${groupKey}_md_$mdNum") {
                        Text(
                          text = "Matchday $mdNum",
                          style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                          color = TextSecondary,
                          modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp),
                        )
                      }
                      items(mdMatches.sortedBy { it.matchNumber }, key = { it.id }) { match ->
                        OwnerMatchPreviewCard(
                          match = match,
                          tournament = tournament,
                          nextMatch = match.nextMatchId?.let { matchById[it] },
                          liveScoreOverride = liveScoreOverrides[match.id],
                          nowMillis = listNowMs,
                          onClick = {
                            matchSheetError = null
                            selectedMatchId = match.id
                          },
                        )
                      }
                    }
                  }
                }

                if (leagueMatches.isNotEmpty()) {
                  val byMatchday =
                    leagueMatches.groupBy { (it.matchday ?: it.round).toInt() }.toSortedMap()
                  byMatchday.forEach { (mdNum, mdMatches) ->
                    item(key = "league_md_header_$mdNum") {
                      Text(
                        text = "Matchday $mdNum",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = TextPrimary,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                      )
                    }
                    items(mdMatches.sortedBy { it.matchNumber }, key = { it.id }) { match ->
                      OwnerMatchPreviewCard(
                        match = match,
                        tournament = tournament,
                        nextMatch = match.nextMatchId?.let { matchById[it] },
                        liveScoreOverride = liveScoreOverrides[match.id],
                        nowMillis = listNowMs,
                        onClick = {
                          matchSheetError = null
                          selectedMatchId = match.id
                        },
                      )
                    }
                  }
                }

                if (knockoutMatches.isNotEmpty()) {
                  if (groupMatches.isNotEmpty()) {
                    item(key = "ko_section_divider") {
                      Text(
                        text = "Knockout Stage",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = GoldTrophy,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                      )
                    }
                  }
                  val totalRounds =
                    KnockoutTournamentEngine.totalRoundsFromMatches(knockoutMatches, tournament.maxTeams)
                  val byRound = knockoutMatches.groupBy { it.round.toInt() }.toSortedMap()
                  byRound.forEach { (roundNum, roundMatches) ->
                    item(key = "round_header_$roundNum") {
                      Text(
                        text = KnockoutTournamentEngine.roundTitle(roundNum, totalRounds),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = TextPrimary,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                      )
                    }
                    items(roundMatches.sortedBy { it.matchNumber }, key = { it.id }) { match ->
                      OwnerMatchPreviewCard(
                        match = match,
                        tournament = tournament,
                        nextMatch = match.nextMatchId?.let { matchById[it] },
                        liveScoreOverride = liveScoreOverrides[match.id],
                        nowMillis = listNowMs,
                        onClick = {
                          matchSheetError = null
                          selectedMatchId = match.id
                        },
                      )
                    }
                  }
                }
              }
            }
          }
        }
        else -> {
          when (tournament.format) {
            "league" -> {
              val leagueMatches = matches.filter { it.effectiveStage() == "league" }
              val teams =
                tournament.approvedTeamNames.ifEmpty {
                  leagueMatches.flatMap { listOf(it.homeTeam, it.awayTeam) }.distinct()
                }
              if (teams.isEmpty() || leagueMatches.isEmpty()) {
                item {
                  Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 34.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                  ) {
                    Icon(
                      imageVector = Icons.Filled.FormatListNumbered,
                      contentDescription = null,
                      tint = GoldTrophy,
                      modifier = Modifier.size(38.dp),
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                      text = "League Table Waiting for Fixtures",
                      style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                      color = TextPrimary,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                      text = "Generate league fixtures to initialize the live standings table.",
                      style = MaterialTheme.typography.bodySmall,
                      color = TextSecondary,
                      textAlign = TextAlign.Center,
                    )
                  }
                }
              } else {
                val rows = LeagueAndGroupEngine.computeStandings(teams, leagueMatches)
                val champTie =
                  if (tournament.status == "ongoing" && leagueMatches.all { it.status == "completed" }) {
                    LeagueAndGroupEngine.detectCutoffTie(rows, 1, "League")
                  } else null
                if (champTie != null) {
                  item(key = "table_league_tiebreak") {
                    LeagueChampionTieCard(
                      tiedCandidates = champTie.tiedCandidates,
                      isBusy = isBusy,
                      onConfirmChampion = { champ ->
                        onResolveLeagueChampionTie(champ) {}
                      },
                    )
                  }
                }
                item(key = "league_standings_card") {
                  OwnerStandingsCard(
                    title = "League Standings",
                    rows = rows,
                    championHighlight = true,
                  )
                }
              }
            }
            "groups_knockout" -> {
              val activeGroups =
                LeagueAndGroupEngine.GROUP_LABELS.filter { !tournament.groups[it].isNullOrEmpty() }
              val allGroupMatches = matches.filter { it.effectiveStage() == "group" }
              val adv = tournament.advancePerGroup?.toInt() ?: 0
              if (activeGroups.isEmpty()) {
                item {
                  Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 34.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                  ) {
                    Icon(
                      imageVector = Icons.Filled.Groups,
                      contentDescription = null,
                      tint = GoldTrophy,
                      modifier = Modifier.size(38.dp),
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                      text = "Group Standings Waiting for Draw",
                      style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                      color = TextPrimary,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                      text = "Generate group-stage fixtures to view tables for each group.",
                      style = MaterialTheme.typography.bodySmall,
                      color = TextSecondary,
                      textAlign = TextAlign.Center,
                    )
                  }
                }
              } else {
                activeGroups.forEach { groupKey ->
                  item(key = "standings_group_$groupKey") {
                    val members = tournament.groups[groupKey].orEmpty()
                    val groupMatches = matches.filter { it.effectiveStage() == "group" && it.group == groupKey }
                    val rows = remember(members, groupMatches, groupKey) {
                      LeagueAndGroupEngine.computeStandings(members, groupMatches, groupKey = groupKey)
                    }
                    OwnerStandingsCard(
                      title = "Group $groupKey" + if (adv > 0) " (Top $adv advance)" else "",
                      rows = rows,
                      qualifyingSlots = adv,
                    )
                  }
                }
                if (
                  tournament.effectiveStage() in setOf("groups", "qualifiers_pending") &&
                    allGroupMatches.isNotEmpty()
                ) {
                  item(key = "table_qualifiers_confirm") {
                    GroupQualifiersConfirmationCard(
                      tournament = tournament,
                      groupMatches = allGroupMatches,
                      isBusy = isBusy,
                      onConfirmQualifiers = { tieDecisions ->
                        onConfirmGroupQualifiers(tieDecisions) { res ->
                          if (res.isSuccess) selectedSection = 1
                        }
                      },
                    )
                  }
                }
              }
            }
            else -> {
              item {
                Column(
                  modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 34.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                  Icon(
                    imageVector = Icons.Filled.FormatListNumbered,
                    contentDescription = null,
                    tint = GoldTrophy,
                    modifier = Modifier.size(38.dp),
                  )
                  Spacer(modifier = Modifier.height(10.dp))
                  Text(
                    text = "Knockout Elimination Format",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = TextPrimary,
                  )
                  Spacer(modifier = Modifier.height(6.dp))
                  Text(
                    text = "${tournament.name} uses Knockout format. View bracket matchups on the Fixtures tab, or switch to League / Groups + Knockout before generating fixtures.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    textAlign = TextAlign.Center,
                  )
                }
              }
            }
          }
        }
      }
    }

    // Bottom Pinned Action Bar
    if (tournament.status != "completed" && tournament.status != "cancelled") {
      HorizontalDivider(color = ObsidianBorder.copy(alpha = 0.6f), thickness = 0.5.dp)
      Column(
        modifier =
          Modifier.fillMaxWidth()
            .background(ObsidianBlack)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        when (tournament.status) {
          "draft" -> {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              OutlinedButton(
                onClick = { showCancelConfirm = true },
                enabled = !isBusy,
                border = BorderStroke(1.dp, CrimsonRed.copy(alpha = 0.6f)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.height(48.dp).testTag("manage_cancel_tournament_button"),
              ) {
                Text("Cancel", color = CrimsonGlow, fontWeight = FontWeight.SemiBold)
              }
              Button(
                onClick = onPublishDraft,
                enabled = !isBusy,
                colors = ButtonDefaults.buttonColors(containerColor = CrimsonRed, contentColor = Color.White),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f).height(48.dp).testTag("manage_publish_button"),
              ) {
                Text("Publish Tournament", fontWeight = FontWeight.Bold)
              }
            }
          }
          "open", "closed" -> {
            val canGenerate = approvedCount >= 2L
            if (!canGenerate) {
              Text(
                text = "Approve at least 2 teams before generating fixtures.",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                modifier = Modifier.align(Alignment.CenterHorizontally),
              )
            }
            Button(
              onClick = { showGenerateSetupSheet = true },
              enabled = !isBusy && canGenerate,
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = CrimsonRed,
                  contentColor = Color.White,
                  disabledContainerColor = ObsidianCardElevated,
                  disabledContentColor = TextMuted,
                ),
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.fillMaxWidth().height(48.dp).testTag("manage_generate_fixtures_button"),
            ) {
              Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text = "Close Registration and Generate Fixtures",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
              )
            }
            TextButton(
              onClick = { showCancelConfirm = true },
              enabled = !isBusy,
              modifier = Modifier.align(Alignment.CenterHorizontally).testTag("manage_cancel_tournament_button"),
            ) {
              Text("Cancel Tournament", color = CrimsonGlow, style = MaterialTheme.typography.labelMedium)
            }
          }
          "ongoing" -> {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              OutlinedButton(
                onClick = { showCancelConfirm = true },
                enabled = !isBusy,
                border = BorderStroke(1.dp, CrimsonRed.copy(alpha = 0.6f)),
                shape = RoundedCornerShape(14.dp),
                modifier =
                  Modifier.weight(1f).height(46.dp).testTag("manage_cancel_tournament_button"),
              ) {
                Text("Cancel Tournament", color = CrimsonGlow, fontWeight = FontWeight.SemiBold)
              }
              if (selectedSection != 1) {
                Button(
                  onClick = { selectedSection = 1 },
                  colors = ButtonDefaults.buttonColors(containerColor = CrimsonRed, contentColor = Color.White),
                  shape = RoundedCornerShape(14.dp),
                  modifier = Modifier.weight(1f).height(46.dp).testTag("manage_open_fixtures_button"),
                ) {
                  Text("View Fixtures", fontWeight = FontWeight.Bold)
                }
              }
            }
          }
        }
      }
    }
  }

  if (showGenerateSetupSheet) {
    GenerateFixturesSetupSheet(
      tournament = tournament,
      registrations = registrations,
      isBusy = isBusy,
      onDismiss = { showGenerateSetupSheet = false },
      onConfirmGenerate = { format, groupCount, advancePerGroup ->
        showGenerateSetupSheet = false
        onGenerateFixtures(format, groupCount, advancePerGroup)
        selectedSection = 1
      },
    )
  }

  val activeMatch = selectedMatchId?.let { matchById[it] }
  if (activeMatch != null) {
    val activeNextMatch = activeMatch.nextMatchId?.let { matchById[it] }
    val activeLocked = isTournamentMatchLocked(tournament, activeMatch, activeNextMatch)
    OwnerMatchDetailBottomSheet(
      turf = turf,
      tournament = tournament,
      match = activeMatch,
      totalKnockoutRounds = totalKnockoutRounds,
      isResultLocked = activeLocked,
      liveScoreOverride = liveScoreOverrides[activeMatch.id],
      goalHistory = liveGoalHistory[activeMatch.id].orEmpty(),
      isBusy = isBusy,
      externalError = matchSheetError,
      observeDaySchedule = observeDaySchedule,
      onClearError = { matchSheetError = null },
      onDismiss = {
        matchSheetError = null
        selectedMatchId = null
      },
      onSaveSchedule = { dateIso, startMinute, durationMinutes, onDone ->
        onScheduleMatch(activeMatch.id, dateIso, startMinute, durationMinutes) { res ->
          if (res.isSuccess) {
            matchSheetError = null
            onDone()
          } else {
            matchSheetError =
              AppErrorMapper.toUserMessage(
                error = res.exceptionOrNull(),
                logTag = "OwnerTournamentManage",
                context = "scheduleTournamentMatch",
              )
          }
        }
      },
      onStartMatch = {
        onStartMatch(activeMatch.id) { res ->
          if (res.isSuccess) {
            matchSheetError = null
          } else {
            matchSheetError =
              AppErrorMapper.toUserMessage(
                error = res.exceptionOrNull(),
                logTag = "OwnerTournamentManage",
                context = "startTournamentMatch",
              )
          }
        }
      },
      onAdjustLiveScore = { snapshotHome, snapshotAway, deltaHome, deltaAway ->
        onAdjustLiveMatchScore(
          activeMatch.id,
          snapshotHome,
          snapshotAway,
          deltaHome,
          deltaAway,
        ) { err ->
          matchSheetError = err
        }
      },
      onUndoLastGoal = {
        onUndoLastLiveGoal(activeMatch.id) { err ->
          matchSheetError = err
        }
      },
      onSaveResult = { homeScore, awayScore, decidedOnPenalties, penaltyWinner, walkoverWinner, onDone ->
        onSaveMatchResult(
          activeMatch.id,
          homeScore,
          awayScore,
          decidedOnPenalties,
          penaltyWinner,
          walkoverWinner,
        ) { res ->
          if (res.isSuccess) {
            matchSheetError = null
            onDone()
          } else {
            matchSheetError =
              AppErrorMapper.toUserMessage(
                error = res.exceptionOrNull(),
                logTag = "OwnerTournamentManage",
                context = "saveMatchResult",
              )
          }
        }
      },
    )
  }

  if (showShuffleConfirm) {
    AlertDialog(
      onDismissRequest = { showShuffleConfirm = false },
      containerColor = ObsidianCardElevated,
      title = { Text("Shuffle Draw?", color = TextPrimary) },
      text = {
        Text(
          "This re-randomizes the unscheduled matchups. Shuffle Draw locks permanently as soon as any match time is set.",
          color = TextSecondary,
        )
      },
      confirmButton = {
        Button(
          onClick = {
            showShuffleConfirm = false
            onShuffleDraw()
          },
          colors = ButtonDefaults.buttonColors(containerColor = CrimsonRed),
        ) {
          Text("Shuffle Draw", color = Color.White)
        }
      },
      dismissButton = {
        TextButton(onClick = { showShuffleConfirm = false }) {
          Text("Cancel", color = TextSecondary)
        }
      },
    )
  }

  if (showCancelConfirm) {
    AlertDialog(
      onDismissRequest = { showCancelConfirm = false },
      containerColor = ObsidianCardElevated,
      title = { Text("Cancel tournament?", color = TextPrimary) },
      text = {
        Text(
          "This marks ${tournament.name} as Cancelled, removes it from player feeds, and frees any reserved tournament pitch times.",
          color = TextSecondary,
        )
      },
      confirmButton = {
        Button(
          onClick = {
            showCancelConfirm = false
            onCancelTournament()
          },
          colors = ButtonDefaults.buttonColors(containerColor = CrimsonRed),
        ) {
          Text("Cancel Tournament", color = Color.White)
        }
      },
      dismissButton = {
        TextButton(onClick = { showCancelConfirm = false }) {
          Text("Keep Active", color = TextSecondary)
        }
      },
    )
  }
}

@Composable
private fun TournamentFourStepProgress(activeStep: Int) {
  val steps = listOf("Registration", "Fixtures", "Ongoing", "Completed")
  Column(modifier = Modifier.fillMaxWidth().testTag("manage_4step_progress")) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      steps.forEachIndexed { idx, _ ->
        val stepNum = idx + 1
        val isActive = stepNum == activeStep
        val isDone = stepNum < activeStep
        Box(
          modifier =
            Modifier.size(26.dp)
              .clip(CircleShape)
              .background(
                when {
                  isActive -> CrimsonRed
                  isDone -> EmeraldOpen
                  else -> ObsidianCard
                }
              )
              .border(
                width = 1.dp,
                color =
                  when {
                    isActive -> CrimsonGlow
                    isDone -> EmeraldOpen
                    else -> ObsidianBorder
                  },
                shape = CircleShape,
              ),
          contentAlignment = Alignment.Center,
        ) {
          if (isDone) {
            Icon(
              imageVector = Icons.Filled.Check,
              contentDescription = null,
              tint = Color.White,
              modifier = Modifier.size(14.dp),
            )
          } else {
            Text(
              text = "$stepNum",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
              color = if (isActive) Color.White else TextMuted,
            )
          }
        }
        if (idx < steps.lastIndex) {
          Box(
            modifier =
              Modifier.weight(1f)
                .height(2.dp)
                .background(if (stepNum < activeStep) CrimsonRed else ObsidianBorder)
          )
        }
      }
    }
    Spacer(modifier = Modifier.height(6.dp))
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      steps.forEachIndexed { idx, label ->
        val stepNum = idx + 1
        val isActive = stepNum == activeStep
        Text(
          text = label,
          style =
            MaterialTheme.typography.labelSmall.copy(
              fontSize = 11.sp,
              fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
            ),
          color = if (isActive) CrimsonGlow else TextMuted,
          textAlign = TextAlign.Center,
          modifier = Modifier.weight(1f),
        )
      }
    }
  }
}

@Composable
private fun ManageSummaryStatTile(
  icon: ImageVector,
  value: String,
  label: String,
  tint: Color,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = ObsidianCard,
    shape = RoundedCornerShape(14.dp),
    border = BorderStroke(1.dp, ObsidianBorder),
    modifier = modifier,
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = tint,
        modifier = Modifier.size(18.dp),
      )
      Text(
        text = value,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        color = TextPrimary,
      )
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(lineHeight = 14.sp),
        color = TextSecondary,
        textAlign = TextAlign.Center,
      )
    }
  }
}

private fun isTournamentMatchLocked(
  tournament: TurfTournament,
  match: TournamentMatch,
  nextMatch: TournamentMatch?,
): Boolean {
  if (tournament.status in listOf("completed", "cancelled")) return true
  val st = match.effectiveStage()
  if (st == "group" && tournament.effectiveStage() in listOf("knockout", "completed")) return true
  if (
    st == "knockout" &&
      match.status == "completed" &&
      nextMatch != null &&
      ((nextMatch.scheduledAtMillis ?: 0L) > 0L || nextMatch.status in listOf("live", "completed"))
  ) {
    return true
  }
  return false
}

@Composable
private fun OwnerMatchPreviewCard(
  match: TournamentMatch,
  tournament: TurfTournament,
  nextMatch: TournamentMatch?,
  liveScoreOverride: Pair<Int, Int>?,
  nowMillis: Long,
  onClick: () -> Unit,
) {
  val isBye =
    match.awayTeam == KnockoutTournamentEngine.BYE_LABEL ||
      match.homeTeam == KnockoutTournamentEngine.BYE_LABEL
  val isResultLocked = isTournamentMatchLocked(tournament, match, nextMatch)
  val liveElapsedMins =
    if (match.status == "live") {
      val startMs = match.updatedAt?.toDate()?.time ?: nowMillis
      ((nowMillis - startMs).coerceAtLeast(0L) / 60_000L).toInt()
    } else null

  val statusLabel =
    when (match.status) {
      "live" -> "LIVE ${liveElapsedMins ?: 0}'"
      "completed" -> if (isBye) "Bye" else "Full time"
      else -> if (match.scheduledAtMillis == null) "Time not set" else "Scheduled"
    }
  val (statusBg, statusColor) =
    when (match.status) {
      "live" -> Pair(CrimsonRed, Color.White)
      "completed" -> Pair(ObsidianCardElevated, TextSecondary)
      else ->
        if (match.scheduledAtMillis != null) Pair(EmeraldOpen.copy(alpha = 0.16f), EmeraldOpen)
        else Pair(ObsidianCardElevated, TextSecondary)
    }

  val displayedHomeScore =
    if (match.status == "live") liveScoreOverride?.first ?: (match.homeScore ?: 0L).toInt()
    else match.homeScore?.toInt()
  val displayedAwayScore =
    if (match.status == "live") liveScoreOverride?.second ?: (match.awayScore ?: 0L).toInt()
    else match.awayScore?.toInt()

  Surface(
    color = ObsidianCard,
    shape = RoundedCornerShape(14.dp),
    border =
      BorderStroke(
        1.dp,
        if (match.status == "live") CrimsonRed.copy(alpha = 0.65f) else ObsidianBorder,
      ),
    modifier =
      Modifier.fillMaxWidth()
        .padding(horizontal = 18.dp, vertical = 5.dp)
        .clip(RoundedCornerShape(14.dp))
        .clickable(enabled = !isBye, onClick = onClick)
        .testTag("owner_match_card_${match.id}"),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        MatchTeamCrest(teamName = match.homeTeam, sizeDp = 36)
        Text(
          text = match.homeTeam,
          style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
          color = TextPrimary,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        Text(
          text =
            if (displayedHomeScore != null && displayedAwayScore != null) {
              "$displayedHomeScore - $displayedAwayScore"
            } else {
              "VS"
            },
          style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
          color =
            when (match.status) {
              "live" -> CrimsonGlow
              "completed" -> GoldTrophy
              else -> TextSecondary
            },
        )
        Text(
          text = match.awayTeam,
          style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
          color = if (match.awayTeam == KnockoutTournamentEngine.BYE_LABEL) TextMuted else TextPrimary,
          textAlign = TextAlign.End,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        MatchTeamCrest(teamName = match.awayTeam, sizeDp = 36)
      }

      if (match.status == "completed" && !isBye) {
        val resultDetail =
          when {
            match.walkover && !match.winner.isNullOrBlank() -> "Walkover (3-0) • ${match.winner} wins"
            match.decidedOnPenalties && !match.penaltyWinner.isNullOrBlank() ->
              "Penalties • ${match.penaltyWinner} advances"
            !match.winner.isNullOrBlank() -> "Winner: ${match.winner}"
            else -> "Draw (1 pt each)"
          }
        Surface(
          color = ObsidianCardElevated,
          shape = RoundedCornerShape(8.dp),
          border = BorderStroke(0.5.dp, GoldTrophy.copy(alpha = 0.35f)),
        ) {
          Text(
            text = resultDetail,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = GoldTrophy,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
          Icon(
            imageVector = Icons.Filled.CalendarToday,
            contentDescription = null,
            tint = TextMuted,
            modifier = Modifier.size(13.dp),
          )
          Spacer(modifier = Modifier.width(5.dp))
          val prefixParts = buildList {
            if (!match.group.isNullOrBlank()) add("Group ${match.group}")
            if (match.matchday != null) add("MD ${match.matchday}")
          }
          val timeOrBye =
            match.scheduledAtMillis?.let { ms ->
              val dateIso = GambianSlotTimeHelper.todayIsoDateGmt(ms)
              val timeStr = GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(ms)
              "${GambianSlotTimeHelper.formatTournamentSingleDate(dateIso)} • $timeStr GMT"
            } ?: if (isBye) "Auto-advances" else "Time not set"
          val metaText =
            if (prefixParts.isNotEmpty()) "${prefixParts.joinToString(" • ")} • $timeOrBye"
            else timeOrBye
          Text(
            text = metaText,
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          if (isResultLocked && !isBye) {
            Icon(
              imageVector = Icons.Filled.Lock,
              contentDescription = "Result locked",
              tint = TextMuted,
              modifier = Modifier.size(14.dp),
            )
          }
          Surface(color = statusBg, shape = RoundedCornerShape(8.dp)) {
            Text(
              text = statusLabel,
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
              color = statusColor,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun TeamCrestBadge(teamName: String, sizeDp: Int = 42) {
  val initials =
    remember(teamName) {
      teamName
        .trim()
        .split(Regex("\\s+"))
        .filter { it.isNotBlank() }
        .take(2)
        .joinToString("") { it.first().uppercaseChar().toString() }
        .ifEmpty { "FC" }
    }
  Box(
    modifier =
      Modifier.size(sizeDp.dp)
        .clip(CircleShape)
        .border(1.5.dp, CrimsonRed.copy(alpha = 0.8f), CircleShape)
        .background(ObsidianCardElevated),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = initials,
      style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
      color = TextPrimary,
    )
  }
}

@Composable
private fun RegistrationManagementRow(
  reg: TeamTournamentRegistration,
  isBusy: Boolean,
  canModifyDecisions: Boolean,
  onApprove: () -> Unit,
  onReject: () -> Unit,
  onTogglePaid: () -> Unit,
  onCall: () -> Unit,
  onWhatsApp: () -> Unit,
) {
  Column(
    modifier =
      Modifier.fillMaxWidth()
        .padding(horizontal = 18.dp, vertical = 14.dp)
        .testTag("manage_reg_row_${reg.id}"),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      TeamCrestBadge(teamName = reg.teamName, sizeDp = 44)
      Spacer(modifier = Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = reg.teamName,
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
          color = TextPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = "Captain: ${reg.captainName}",
          style = MaterialTheme.typography.bodySmall,
          color = TextSecondary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      Spacer(modifier = Modifier.width(8.dp))

      when (reg.status) {
        "approved" -> {
          Surface(
            color = if (reg.paid) EmeraldSubtle else ObsidianCardElevated,
            shape = RoundedCornerShape(50),
            border = BorderStroke(1.dp, if (reg.paid) EmeraldOpen else ObsidianBorder),
            modifier =
              Modifier.clip(RoundedCornerShape(50))
                .clickable(enabled = !isBusy, onClick = onTogglePaid)
                .testTag("reg_paid_${reg.id}"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = if (reg.paid) Icons.Filled.CheckCircle else Icons.Filled.Check,
                contentDescription = "Toggle Paid",
                tint = if (reg.paid) EmeraldOpen else TextMuted,
                modifier = Modifier.size(14.dp),
              )
              Spacer(modifier = Modifier.width(4.dp))
              Text(
                text = if (reg.paid) "Paid" else "Paid?",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = if (reg.paid) EmeraldOpen else TextSecondary,
              )
            }
          }
        }
        "rejected" -> {
          Surface(
            color = CrimsonRed.copy(alpha = 0.14f),
            shape = RoundedCornerShape(50),
          ) {
            Text(
              text = "Rejected",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
              color = CrimsonGlow,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            )
          }
        }
        else -> {
          if (canModifyDecisions) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              Button(
                onClick = onApprove,
                enabled = !isBusy,
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldOpen, contentColor = Color.White),
                shape = RoundedCornerShape(50),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.height(34.dp).testTag("reg_approve_${reg.id}"),
              ) {
                Text(
                  text = "Approve",
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                )
              }
              OutlinedButton(
                onClick = onReject,
                enabled = !isBusy,
                border = BorderStroke(1.dp, CrimsonRed.copy(alpha = 0.7f)),
                shape = RoundedCornerShape(50),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.height(34.dp).testTag("reg_reject_${reg.id}"),
              ) {
                Text(
                  text = "Reject",
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                  color = CrimsonGlow,
                )
              }
            }
          } else {
            Surface(color = Color(0xFF422607), shape = RoundedCornerShape(50)) {
              Text(
                text = "Pending",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = Color(0xFFF59E0B),
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
              )
            }
          }
        }
      }
    }

    // Contact & payment utility row
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      OutlinedButton(
        onClick = onCall,
        border = BorderStroke(1.dp, ObsidianBorder),
        shape = RoundedCornerShape(10.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        modifier = Modifier.height(34.dp).testTag("reg_call_${reg.id}"),
      ) {
        Icon(imageVector = Icons.Filled.Call, contentDescription = "Call captain", tint = TextPrimary, modifier = Modifier.size(14.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text("Call", style = MaterialTheme.typography.labelSmall, color = TextPrimary)
      }

      OutlinedButton(
        onClick = onWhatsApp,
        border = BorderStroke(1.dp, EmeraldOpen.copy(alpha = 0.55f)),
        shape = RoundedCornerShape(10.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        modifier = Modifier.height(34.dp).testTag("reg_whatsapp_${reg.id}"),
      ) {
        Icon(imageVector = Icons.Filled.Chat, contentDescription = "WhatsApp captain", tint = EmeraldOpen, modifier = Modifier.size(14.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text("WhatsApp", style = MaterialTheme.typography.labelSmall, color = EmeraldOpen)
      }

      Spacer(modifier = Modifier.weight(1f))

      if (reg.status == "pending") {
        Surface(
          color = if (reg.paid) EmeraldSubtle else ObsidianCardElevated,
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, if (reg.paid) EmeraldOpen else ObsidianBorder),
          modifier =
            Modifier.height(34.dp)
              .clip(RoundedCornerShape(10.dp))
              .clickable(enabled = !isBusy, onClick = onTogglePaid)
              .testTag("reg_paid_${reg.id}"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = if (reg.paid) "Paid ✓" else "Paid?",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
              color = if (reg.paid) EmeraldOpen else TextSecondary,
            )
          }
        }
      } else if (reg.status == "approved" && canModifyDecisions) {
        TextButton(
          onClick = onReject,
          enabled = !isBusy,
          contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
          modifier = Modifier.height(34.dp).testTag("reg_reject_${reg.id}"),
        ) {
          Text("Remove", style = MaterialTheme.typography.labelSmall, color = CrimsonGlow)
        }
      } else if (reg.status == "rejected" && canModifyDecisions) {
        TextButton(
          onClick = onApprove,
          enabled = !isBusy,
          contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
          modifier = Modifier.height(34.dp).testTag("reg_approve_${reg.id}"),
        ) {
          Text("Approve", style = MaterialTheme.typography.labelSmall, color = EmeraldOpen)
        }
      }
    }
  }
}

private fun formatGambianWhatsAppDigits(rawPhone: String): String {
  val digits = rawPhone.filter { it.isDigit() }
  return if (digits.length == 7) "220$digits" else digits
}
