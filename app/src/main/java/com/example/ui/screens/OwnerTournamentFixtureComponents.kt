package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.catalog.KnockoutTournamentEngine
import com.example.data.catalog.LeagueAndGroupEngine
import com.example.data.catalog.StandingsRow
import com.example.data.model.TeamTournamentRegistration
import com.example.data.model.TournamentMatch
import com.example.data.model.TurfTournament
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GenerateFixturesSetupSheet(
  tournament: TurfTournament,
  registrations: List<TeamTournamentRegistration>,
  isBusy: Boolean,
  onDismiss: () -> Unit,
  onConfirmGenerate: (format: String, groupCount: Int?, advancePerGroup: Int?) -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val approvedCount = tournament.effectiveApprovedCount().toInt()

  var selectedFormat by remember(tournament.id, tournament.format) {
    mutableStateOf(
      tournament.format.takeIf { it in listOf("knockout", "league", "groups_knockout") }
        ?: "knockout"
    )
  }
  var selectedGroups by remember(tournament.id, tournament.groupCount) {
    mutableIntStateOf(tournament.groupCount?.toInt()?.takeIf { it in listOf(1, 2, 4) } ?: 2)
  }
  var selectedAdvance by remember(tournament.id, tournament.advancePerGroup) {
    mutableIntStateOf(tournament.advancePerGroup?.toInt()?.takeIf { it in listOf(1, 2, 3) } ?: 2)
  }

  val unpaidApprovedTeams = remember(registrations) {
    LeagueAndGroupEngine.findUnpaidApprovedTeams(registrations)
  }

  val groupValidation =
    remember(approvedCount, selectedGroups, selectedAdvance) {
      LeagueAndGroupEngine.validateGroupsKnockoutSetup(
        approvedTeamCount = approvedCount,
        groupCount = selectedGroups,
        advancePerGroup = selectedAdvance,
      )
    }

  val isValidSetup =
    when (selectedFormat) {
      "groups_knockout" -> groupValidation.isValid
      else -> approvedCount >= 2
    }

  val liveSummaryText =
    when (selectedFormat) {
      "knockout" -> {
        if (approvedCount < 2) {
          "Approve at least 2 teams before generating a knockout bracket."
        } else {
          val bracketSize = KnockoutTournamentEngine.bracketSizeForTeamCount(approvedCount)
          val totalRounds = KnockoutTournamentEngine.totalRoundsForBracketSize(bracketSize)
          val startTitle = KnockoutTournamentEngine.roundTitle(1, totalRounds)
          val byeCount = bracketSize - approvedCount
          val stageChain = if (totalRounds == 1) "Final" else "$startTitle → Final"
          val byeText = if (byeCount > 0) " • $byeCount Round 1 BYE(s)" else ""
          "$approvedCount teams • Single-elimination → $stageChain$byeText"
        }
      }
      "league" -> {
        if (approvedCount < 2) {
          "Approve at least 2 teams before generating a league schedule."
        } else {
          val matchdays = if (approvedCount % 2 == 0) approvedCount - 1 else approvedCount
          val totalMatches = (approvedCount * (approvedCount - 1)) / 2
          "$approvedCount teams • Single round-robin • $matchdays matchdays • $totalMatches matches • Table decides champion"
        }
      }
      else -> {
        if (groupValidation.isValid) {
          groupValidation.stageSummary
        } else {
          groupValidation.errorReason ?: "Adjust groups or advancing count."
        }
      }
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
          .padding(bottom = 22.dp)
          .navigationBarsPadding()
          .testTag("generate_fixtures_sheet"),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          text = "Generate Fixtures Setup",
          style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
          color = TextPrimary,
        )
        Text(
          text =
            "Closes registration for ${tournament.name} ($approvedCount approved team${if (approvedCount == 1) "" else "s"}) and moves it to Ongoing.",
          style = MaterialTheme.typography.bodySmall,
          color = TextSecondary,
        )
      }

      // 1. Format picker
      Text(
        text = "Tournament Format",
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
        color = TextPrimary,
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        val formatOptions =
          listOf(
            Triple("knockout", "Knockout", Icons.Filled.AccountTree),
            Triple("league", "League", Icons.Filled.FormatListNumbered),
            Triple("groups_knockout", "Groups + KO", Icons.Filled.Groups),
          )
        formatOptions.forEach { (key, label, icon) ->
          val selected = selectedFormat == key
          Surface(
            color = if (selected) CrimsonRed else ObsidianCard,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, if (selected) CrimsonGlow else ObsidianBorder),
            modifier =
              Modifier.weight(1f)
                .height(52.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(enabled = !isBusy) { selectedFormat = key }
                .testTag("setup_format_$key"),
          ) {
            Column(
              modifier = Modifier.padding(horizontal = 6.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.Center,
            ) {
              Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) Color.White else TextSecondary,
                modifier = Modifier.size(16.dp),
              )
              Spacer(modifier = Modifier.height(3.dp))
              Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = if (selected) Color.White else TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }

      // 2. Groups + Knockout configuration
      if (selectedFormat == "groups_knockout") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text = "Number of Groups",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = TextPrimary,
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            listOf(1, 2, 4).forEach { count ->
              val selected = selectedGroups == count
              Surface(
                color = if (selected) CrimsonRed else ObsidianCard,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, if (selected) CrimsonGlow else ObsidianBorder),
                modifier =
                  Modifier.weight(1f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = !isBusy) { selectedGroups = count }
                    .testTag("setup_groups_$count"),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Text(
                    text = if (count == 1) "1 Group" else "$count Groups",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = if (selected) Color.White else TextPrimary,
                  )
                }
              }
            }
          }

          Text(
            text = "Teams Advancing per Group",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = TextPrimary,
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            listOf(1, 2, 3).forEach { adv ->
              val selected = selectedAdvance == adv
              Surface(
                color = if (selected) CrimsonRed else ObsidianCard,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, if (selected) CrimsonGlow else ObsidianBorder),
                modifier =
                  Modifier.weight(1f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = !isBusy) { selectedAdvance = adv }
                    .testTag("setup_advance_$adv"),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Text(
                    text = "Top $adv",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = if (selected) Color.White else TextPrimary,
                  )
                }
              }
            }
          }
        }
      }

      // 3. Live Stage Summary Card
      Surface(
        color =
          if (isValidSetup) EmeraldSubtle.copy(alpha = 0.7f)
          else CrimsonRed.copy(alpha = 0.14f),
        shape = RoundedCornerShape(14.dp),
        border =
          BorderStroke(
            1.dp,
            if (isValidSetup) EmeraldOpen.copy(alpha = 0.55f) else CrimsonRed.copy(alpha = 0.5f),
          ),
        modifier = Modifier.fillMaxWidth().testTag("setup_stage_summary"),
      ) {
        Row(
          modifier = Modifier.padding(14.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Icon(
            imageVector = Icons.Filled.EmojiEvents,
            contentDescription = null,
            tint = if (isValidSetup) EmeraldOpen else CrimsonGlow,
            modifier = Modifier.size(20.dp),
          )
          Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
              text = if (isValidSetup) "Stage Preview" else "Setup Requirement",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
              color = if (isValidSetup) EmeraldOpen else CrimsonGlow,
            )
            Text(
              text = liveSummaryText,
              style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
              color = TextPrimary,
            )
          }
        }
      }

      // 4. Non-blocking unpaid-teams warning
      if (unpaidApprovedTeams.isNotEmpty()) {
        Surface(
          color = Color(0xFF3B2406),
          shape = RoundedCornerShape(14.dp),
          border = BorderStroke(1.dp, GoldTrophy.copy(alpha = 0.55f)),
          modifier = Modifier.fillMaxWidth().testTag("setup_unpaid_warning"),
        ) {
          Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(
              imageVector = Icons.Filled.Warning,
              contentDescription = null,
              tint = GoldTrophy,
              modifier = Modifier.size(18.dp).padding(top = 2.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
              Text(
                text =
                  "${unpaidApprovedTeams.size} approved team${if (unpaidApprovedTeams.size == 1) "" else "s"} not marked Paid",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = GoldTrophy,
              )
              Text(
                text =
                  "${unpaidApprovedTeams.joinToString(", ")}. You can still generate fixtures now and mark Paid anytime.",
                style = MaterialTheme.typography.bodySmall,
                color = TextPrimary.copy(alpha = 0.9f),
              )
            }
          }
        }
      }

      // 5. Actions
      Button(
        onClick = {
          onConfirmGenerate(
            selectedFormat,
            if (selectedFormat == "groups_knockout") selectedGroups else null,
            if (selectedFormat == "groups_knockout") selectedAdvance else null,
          )
        },
        enabled = !isBusy && isValidSetup,
        colors =
          ButtonDefaults.buttonColors(
            containerColor = CrimsonRed,
            contentColor = Color.White,
            disabledContainerColor = ObsidianCard,
            disabledContentColor = TextMuted,
          ),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().height(50.dp).testTag("setup_confirm_generate_button"),
      ) {
        Icon(imageVector = Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(
          text = if (isBusy) "Generating..." else "Close Registration & Generate Fixtures",
          style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
        )
      }

      TextButton(
        onClick = onDismiss,
        enabled = !isBusy,
        modifier = Modifier.align(Alignment.CenterHorizontally).testTag("setup_cancel_button"),
      ) {
        Text("Keep Registration Open", color = TextSecondary)
      }
    }
  }
}

@Composable
fun OwnerFixturesTabHeader(
  tournament: TurfTournament,
  matches: List<TournamentMatch>,
  isBusy: Boolean,
  selectedGroupFilter: String?,
  onSelectGroupFilter: (String?) -> Unit,
  onShuffleDrawClick: () -> Unit,
) {
  val formatLabel =
    when (tournament.format) {
      "league" -> "League"
      "groups_knockout" -> "Groups + Knockout"
      else -> "Knockout"
    }
  val stageLabel =
    when (tournament.effectiveStage()) {
      "league" -> "Round-Robin"
      "groups" -> "Group Stage"
      "qualifiers_pending" -> "Confirm Qualifiers"
      "knockout" -> "Knockout Bracket"
      "completed" -> "Completed"
      else -> "Not Generated"
    }
  val canShuffleDraw =
    tournament.status == "ongoing" &&
      matches.isNotEmpty() &&
      (tournament.format != "groups_knockout" || tournament.effectiveStage() == "groups") &&
      matches.none { m ->
        m.scheduledAtMillis != null ||
          m.status == "live" ||
          (m.status == "completed" && m.awayTeam != KnockoutTournamentEngine.BYE_LABEL)
      }

  Column(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Surface(
          color = CrimsonRed,
          shape = RoundedCornerShape(50),
        ) {
          Text(
            text = formatLabel,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = Color.White,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
          )
        }
        Surface(
          color = ObsidianCard,
          shape = RoundedCornerShape(50),
          border = BorderStroke(1.dp, ObsidianBorder),
        ) {
          Text(
            text = stageLabel,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = TextSecondary,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
          )
        }
      }

      if (canShuffleDraw) {
        OutlinedButton(
          onClick = onShuffleDrawClick,
          enabled = !isBusy,
          border = BorderStroke(1.dp, CrimsonGlow.copy(alpha = 0.7f)),
          shape = RoundedCornerShape(50),
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
          modifier = Modifier.height(38.dp).testTag("fixtures_shuffle_draw_button"),
        ) {
          Icon(
            imageVector = Icons.Filled.Shuffle,
            contentDescription = "Shuffle Draw",
            tint = CrimsonGlow,
            modifier = Modifier.size(16.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = "Shuffle Draw",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = CrimsonGlow,
          )
        }
      }
    }

    val groupKeys = remember(matches) {
      matches.mapNotNull { it.group }.distinct().sorted()
    }
    if (groupKeys.size > 1) {
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        val chips = listOf<String?>(null) + groupKeys
        chips.forEach { key ->
          val active = selectedGroupFilter == key
          Surface(
            color = if (active) CrimsonRed.copy(alpha = 0.22f) else ObsidianCard,
            shape = RoundedCornerShape(50),
            border = BorderStroke(1.dp, if (active) CrimsonGlow else ObsidianBorder),
            modifier =
              Modifier.height(34.dp)
                .clip(RoundedCornerShape(50))
                .clickable { onSelectGroupFilter(key) }
                .testTag("fixtures_group_filter_${key ?: "all"}"),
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
  }
}

@Composable
fun OwnerStandingsCard(
  title: String,
  rows: List<StandingsRow>,
  qualifyingSlots: Int = 0,
  championHighlight: Boolean = false,
) {
  Surface(
    color = ObsidianCard,
    shape = RoundedCornerShape(14.dp),
    border = BorderStroke(1.dp, ObsidianBorder),
    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(
        text = title,
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
        color = TextPrimary,
      )
      Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("#", style = MaterialTheme.typography.labelSmall, color = TextMuted, modifier = Modifier.width(22.dp))
        Text("Team", style = MaterialTheme.typography.labelSmall, color = TextMuted, modifier = Modifier.weight(1f))
        listOf("P", "W", "D", "L", "GD", "Pts").forEach { col ->
          Text(
            text = col,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = if (col == "Pts") GoldTrophy else TextMuted,
            textAlign = TextAlign.End,
            modifier = Modifier.width(28.dp),
          )
        }
      }
      HorizontalDivider(color = ObsidianBorder.copy(alpha = 0.6f), thickness = 0.5.dp)
      rows.forEachIndexed { idx, row ->
        val pos = idx + 1
        val isQualifier = qualifyingSlots > 0 && pos <= qualifyingSlots
        val isChampSpot = championHighlight && pos == 1
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .clip(RoundedCornerShape(8.dp))
              .background(
                when {
                  isChampSpot -> GoldTrophy.copy(alpha = 0.1f)
                  isQualifier -> EmeraldSubtle.copy(alpha = 0.45f)
                  else -> Color.Transparent
                }
              )
              .padding(vertical = 6.dp, horizontal = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(
            modifier =
              Modifier.width(20.dp)
                .height(20.dp)
                .clip(CircleShape)
                .background(
                  when {
                    isChampSpot -> GoldTrophy.copy(alpha = 0.25f)
                    isQualifier -> EmeraldOpen.copy(alpha = 0.25f)
                    else -> Color.Transparent
                  }
                ),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text = "$pos",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
              color =
                when {
                  isChampSpot -> GoldTrophy
                  isQualifier -> EmeraldOpen
                  else -> TextSecondary
                },
            )
          }
          Spacer(modifier = Modifier.width(2.dp))
          Text(
            text = row.teamName,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
          val gdLabel = if (row.goalDifference > 0) "+${row.goalDifference}" else "${row.goalDifference}"
          listOf(
            "${row.played}",
            "${row.won}",
            "${row.drawn}",
            "${row.lost}",
            gdLabel,
            "${row.points}",
          ).forEachIndexed { colIdx, valStr ->
            Text(
              text = valStr,
              style =
                MaterialTheme.typography.labelSmall.copy(
                  fontSize = 11.sp,
                  fontWeight = if (colIdx == 5) FontWeight.Bold else FontWeight.Normal,
                ),
              color = if (colIdx == 5) GoldTrophy else TextSecondary,
              textAlign = TextAlign.End,
              modifier = Modifier.width(28.dp),
            )
          }
        }
      }
    }
  }
}
