package com.example.data.catalog

import com.example.data.model.TeamTournamentRegistration
import com.example.data.model.TournamentMatch
import kotlin.random.Random

data class StandingsRow(
  val teamName: String,
  val group: String? = null,
  val played: Int = 0,
  val won: Int = 0,
  val drawn: Int = 0,
  val lost: Int = 0,
  val goalsFor: Int = 0,
  val goalsAgainst: Int = 0,
  val points: Int = 0,
) {
  val goalDifference: Int get() = goalsFor - goalsAgainst
}

data class CutoffTiePrompt(
  val scopeLabel: String, // e.g., "Group A" or "League"
  val groupKey: String?,
  val slotsToPick: Int,
  val lockedQualified: List<StandingsRow>,
  val tiedCandidates: List<StandingsRow>,
)

data class GroupSetupValidation(
  val isValid: Boolean,
  val minTeamsRequired: Int,
  val totalQualifiers: Int,
  val bracketSize: Int,
  val byeCount: Int,
  val errorReason: String? = null,
  val stageSummary: String = "",
)

data class QualifierSeedEntry(
  val teamName: String,
  val groupKey: String,
  val groupRank: Int, // 1 = winner, 2 = runner-up, 3 = third-place
  val standing: StandingsRow?,
)

object LeagueAndGroupEngine {
  val GROUP_LABELS = listOf("A", "B", "C", "D")
  private const val REST_BYE_MARKER = "__ROUND_ROBIN_BYE__"

  fun findUnpaidApprovedTeams(registrations: List<TeamTournamentRegistration>): List<String> =
    registrations
      .filter { it.status == "approved" && !it.paid }
      .map { it.teamName }

  fun validateGroupsKnockoutSetup(
    approvedTeamCount: Int,
    groupCount: Int,
    advancePerGroup: Int,
  ): GroupSetupValidation {
    if (groupCount !in setOf(1, 2, 4)) {
      return GroupSetupValidation(
        isValid = false,
        minTeamsRequired = 3,
        totalQualifiers = 0,
        bracketSize = 0,
        byeCount = 0,
        errorReason = "Choose 1, 2, or 4 groups.",
      )
    }
    if (advancePerGroup !in setOf(1, 2, 3)) {
      return GroupSetupValidation(
        isValid = false,
        minTeamsRequired = 3,
        totalQualifiers = 0,
        bracketSize = 0,
        byeCount = 0,
        errorReason = "Choose 1, 2, or 3 advancing teams per group.",
      )
    }
    val totalQualifiers = groupCount * advancePerGroup
    if (totalQualifiers < 2) {
      return GroupSetupValidation(
        isValid = false,
        minTeamsRequired = maxOf(3, advancePerGroup + 1),
        totalQualifiers = totalQualifiers,
        bracketSize = 0,
        byeCount = 0,
        errorReason = "At least 2 teams must advance to the knockout stage (pick Top 2 or Top 3 for 1 group).",
      )
    }

    val minPerGroup = maxOf(3, advancePerGroup + 1)
    val minTeamsRequired = groupCount * minPerGroup
    if (approvedTeamCount < minTeamsRequired) {
      return GroupSetupValidation(
        isValid = false,
        minTeamsRequired = minTeamsRequired,
        totalQualifiers = totalQualifiers,
        bracketSize = KnockoutTournamentEngine.bracketSizeForTeamCount(totalQualifiers),
        byeCount = KnockoutTournamentEngine.bracketSizeForTeamCount(totalQualifiers) - totalQualifiers,
        errorReason =
          "Need at least $minTeamsRequired approved teams for $groupCount group(s) with top $advancePerGroup advancing (at least $minPerGroup teams per group).",
      )
    }

    val bracketSize = KnockoutTournamentEngine.bracketSizeForTeamCount(totalQualifiers)
    val byeCount = bracketSize - totalQualifiers
    val totalRounds = KnockoutTournamentEngine.totalRoundsForBracketSize(bracketSize)
    val startStageTitle = KnockoutTournamentEngine.roundTitle(1, totalRounds)
    val stageText =
      if (totalRounds == 1) "Final"
      else "$startStageTitle → Final"
    val byeNote = if (byeCount > 0) " ($byeCount top-seed BYE)" else ""
    val summary =
      "$groupCount ${if (groupCount == 1) "group" else "groups"} • Top $advancePerGroup advance ($totalQualifiers teams) → $stageText$byeNote"

    return GroupSetupValidation(
      isValid = true,
      minTeamsRequired = minTeamsRequired,
      totalQualifiers = totalQualifiers,
      bracketSize = bracketSize,
      byeCount = byeCount,
      errorReason = null,
      stageSummary = summary,
    )
  }

  fun assignBalancedGroups(
    approvedTeamNames: List<String>,
    groupCount: Int,
    advancePerGroup: Int,
    shuffle: Boolean = false,
    random: Random = Random.Default,
  ): Map<String, List<String>> {
    val cleanTeams =
      approvedTeamNames
        .map { it.trim().take(80) }
        .filter { it.isNotEmpty() }
        .distinct()
        .take(16)
    val validation = validateGroupsKnockoutSetup(cleanTeams.size, groupCount, advancePerGroup)
    require(validation.isValid) { validation.errorReason ?: "Invalid group setup." }

    val ordered = if (shuffle) cleanTeams.shuffled(random) else cleanTeams
    val activeKeys = GROUP_LABELS.take(groupCount)
    val buckets = activeKeys.associateWith { mutableListOf<String>() }
    ordered.forEachIndexed { index, team ->
      val key = activeKeys[index % groupCount]
      buckets.getValue(key).add(team)
    }
    return buckets.mapValues { it.value.toList() }
  }

  /**
   * Generates single round-robin matches using the circle method for either a full league
   * (`stage = "league"`, `group = null`) or one group (`stage = "group"`, `group = "A".."D"`).
   */
  fun generateRoundRobinMatches(
    teamNames: List<String>,
    stage: String,
    group: String? = null,
    shuffle: Boolean = false,
    random: Random = Random.Default,
    startingMatchNumberByRound: Map<Int, Int> = emptyMap(),
  ): List<GeneratedMatchSeed> {
    require(stage in setOf("league", "group")) { "Stage must be league or group." }
    val cleanTeams =
      teamNames
        .map { it.trim().take(80) }
        .filter { it.isNotEmpty() }
        .distinct()
        .take(16)
    require(cleanTeams.size >= 2) { "At least 2 teams are required for a round-robin schedule." }

    val ordered = if (shuffle) cleanTeams.shuffled(random) else cleanTeams
    val working = ordered.toMutableList()
    if (working.size % 2 == 1) {
      working.add(REST_BYE_MARKER)
    }

    val n = working.size
    val totalMatchdays = n - 1
    val matchesPerDay = n / 2
    val fixed = working.first()
    val rotating = working.drop(1).toMutableList()

    val prefix =
      if (stage == "group" && !group.isNullOrBlank()) "grp_${group.lowercase()}" else "lg"
    val results = mutableListOf<GeneratedMatchSeed>()

    for (md in 1..totalMatchdays) {
      val currentList = listOf(fixed) + rotating
      var seqInRound = startingMatchNumberByRound[md] ?: 0
      var localMatchIdx = 0
      for (i in 0 until matchesPerDay) {
        val t1 = currentList[i]
        val t2 = currentList[n - 1 - i]
        if (t1 == REST_BYE_MARKER || t2 == REST_BYE_MARKER) continue
        localMatchIdx += 1
        seqInRound += 1
        // Alternate home/away each matchday on fixed-slot pair so home games stay balanced
        val swap = (md % 2 == 0) && i == 0
        val home = if (swap) t2 else t1
        val away = if (swap) t1 else t2
        results +=
          GeneratedMatchSeed(
            id = "${prefix}_md${md}_m${localMatchIdx}",
            round = md,
            matchNumber = seqInRound,
            homeTeam = home,
            awayTeam = away,
            status = "scheduled",
            stage = stage,
            group = if (stage == "group") group else null,
            matchday = md,
          )
      }
      // Rotate right by 1
      val last = rotating.removeAt(rotating.lastIndex)
      rotating.add(0, last)
    }
    return results
  }

  /**
   * Generates all group-stage matches across groups A..D, keeping `matchNumber` unique within each
   * matchday (`round`) so Firestore's (round ASC, matchNumber ASC) query sorts deterministically.
   */
  fun generateAllGroupStageMatches(
    groups: Map<String, List<String>>,
  ): List<GeneratedMatchSeed> {
    val all = mutableListOf<GeneratedMatchSeed>()
    val countByRound = mutableMapOf<Int, Int>()
    GROUP_LABELS.forEach { groupKey ->
      val members = groups[groupKey].orEmpty()
      if (members.size >= 2) {
        val groupMatches =
          generateRoundRobinMatches(
            teamNames = members,
            stage = "group",
            group = groupKey,
            shuffle = false,
            startingMatchNumberByRound = countByRound,
          )
        groupMatches.forEach { m ->
          countByRound[m.round] = maxOf(countByRound[m.round] ?: 0, m.matchNumber)
        }
        all += groupMatches
      }
    }
    return all.sortedWith(compareBy<GeneratedMatchSeed> { it.round }.thenBy { it.matchNumber })
  }

  /**
   * Computes standings purely from completed matches (`win = 3`, `draw = 1`, `loss = 0`,
   * walkovers treated as `3-0`), sorted strictly by Points DESC -> GD DESC -> GF DESC.
   */
  fun computeStandings(
    teamNames: List<String>,
    matches: List<TournamentMatch>,
    groupKey: String? = null,
  ): List<StandingsRow> {
    val stats = linkedMapOf<String, StandingsRow>()
    teamNames.forEach { name ->
      val trimmed = name.trim()
      if (trimmed.isNotEmpty()) {
        stats[trimmed] = StandingsRow(teamName = trimmed, group = groupKey)
      }
    }

    matches
      .filter { it.status == "completed" && (groupKey == null || it.group == groupKey) }
      .forEach { m ->
        val homeName = m.homeTeam.trim()
        val awayName = m.awayTeam.trim()
        val (hGoals, aGoals) =
          if (m.walkover && (m.homeScore == null || m.awayScore == null)) {
            if (m.winner == awayName) 0 to 3 else 3 to 0
          } else {
            (m.homeScore ?: 0L).toInt() to (m.awayScore ?: 0L).toInt()
          }

        val hPrev = stats[homeName] ?: StandingsRow(teamName = homeName, group = groupKey)
        val aPrev = stats[awayName] ?: StandingsRow(teamName = awayName, group = groupKey)

        val hPts = when {
          hGoals > aGoals -> 3
          hGoals == aGoals -> 1
          else -> 0
        }
        val aPts = when {
          aGoals > hGoals -> 3
          aGoals == hGoals -> 1
          else -> 0
        }

        stats[homeName] =
          hPrev.copy(
            played = hPrev.played + 1,
            won = hPrev.won + if (hGoals > aGoals) 1 else 0,
            drawn = hPrev.drawn + if (hGoals == aGoals) 1 else 0,
            lost = hPrev.lost + if (hGoals < aGoals) 1 else 0,
            goalsFor = hPrev.goalsFor + hGoals,
            goalsAgainst = hPrev.goalsAgainst + aGoals,
            points = hPrev.points + hPts,
          )
        stats[awayName] =
          aPrev.copy(
            played = aPrev.played + 1,
            won = aPrev.won + if (aGoals > hGoals) 1 else 0,
            drawn = aPrev.drawn + if (aGoals == hGoals) 1 else 0,
            lost = aPrev.lost + if (aGoals < hGoals) 1 else 0,
            goalsFor = aPrev.goalsFor + aGoals,
            goalsAgainst = aPrev.goalsAgainst + hGoals,
            points = aPrev.points + aPts,
          )
      }

    return stats.values.sortedWith(
      compareByDescending<StandingsRow> { it.points }
        .thenByDescending { it.goalDifference }
        .thenByDescending { it.goalsFor }
        .thenBy { it.teamName.lowercase() }
    )
  }

  private fun isTiedOnTableCriteria(a: StandingsRow, b: StandingsRow): Boolean =
    a.points == b.points && a.goalDifference == b.goalDifference && a.goalsFor == b.goalsFor

  /**
   * Checks if teams are tied on (Pts, GD, GF) across the `cutoff` line
   * (e.g., `cutoff = advancePerGroup` for a group, or `cutoff = 1` for a league champion).
   */
  fun detectCutoffTie(
    standings: List<StandingsRow>,
    cutoff: Int,
    scopeLabel: String,
    groupKey: String? = null,
  ): CutoffTiePrompt? {
    if (cutoff <= 0 || standings.size <= cutoff) return null
    val lastIn = standings[cutoff - 1]
    val firstOut = standings[cutoff]
    if (!isTiedOnTableCriteria(lastIn, firstOut)) return null

    val lockedBefore = standings.takeWhile { !isTiedOnTableCriteria(it, lastIn) }
    val tiedCluster = standings.filter { isTiedOnTableCriteria(it, lastIn) }
    val slotsToPick = cutoff - lockedBefore.size
    if (slotsToPick <= 0 || tiedCluster.size <= slotsToPick) return null

    return CutoffTiePrompt(
      scopeLabel = scopeLabel,
      groupKey = groupKey,
      slotsToPick = slotsToPick,
      lockedQualified = lockedBefore,
      tiedCandidates = tiedCluster,
    )
  }

  /**
   * Builds knockout fixtures from confirmed group qualifiers (`groupKey -> ordered [1st, 2nd, 3rd]`),
   * ensuring top seeds receive BYEs when bracket size is not a power of 2 and group winners meet
   * runners-up from different groups wherever multiple groups exist.
   */
  fun generateKnockoutFromQualifiers(
    groupQualifiers: Map<String, List<String>>,
    standingsByGroup: Map<String, List<StandingsRow>> = emptyMap(),
    idPrefix: String = "ko_",
  ): List<GeneratedMatchSeed> {
    val activeGroups = GROUP_LABELS.filter { !groupQualifiers[it].isNullOrEmpty() }
    require(activeGroups.isNotEmpty()) { "No qualified teams provided." }

    val advancePerGroup = groupQualifiers[activeGroups.first()]!!.size
    val totalQualifiers = activeGroups.sumOf { groupQualifiers[it]?.size ?: 0 }
    require(totalQualifiers >= 2) { "At least 2 qualified teams are required for knockout." }

    fun standingOf(groupKey: String, teamName: String): StandingsRow? =
      standingsByGroup[groupKey]?.firstOrNull { it.teamName == teamName }

    fun team(groupKey: String, rankIdx: Int): String =
      groupQualifiers[groupKey]?.getOrNull(rankIdx)
        ?: error("Missing rank ${rankIdx + 1} qualifier for group $groupKey")

    // Exact cross-group Round 1 pairings (plus BYE slots for top seeds) for every supported setup:
    val round1Pairs: List<Pair<String, String>> =
      when {
        // 1 group, Top 2 -> Final: A1 vs A2
        activeGroups.size == 1 && totalQualifiers == 2 -> {
          val g = activeGroups[0]
          listOf(team(g, 0) to team(g, 1))
        }
        // 1 group, Top 3 -> 1st gets BYE to Final, 2nd plays 3rd in Semi-final
        activeGroups.size == 1 && totalQualifiers == 3 -> {
          val g = activeGroups[0]
          listOf(
            team(g, 1) to team(g, 2),
            team(g, 0) to KnockoutTournamentEngine.BYE_LABEL,
          )
        }
        // 2 groups, Top 1 -> Final: A1 vs B1
        activeGroups.size == 2 && advancePerGroup == 1 -> {
          listOf(team("A", 0) to team("B", 0))
        }
        // 2 groups, Top 2 -> Semi-finals: A1 vs B2, B1 vs A2
        activeGroups.size == 2 && advancePerGroup == 2 -> {
          listOf(
            team("A", 0) to team("B", 1),
            team("B", 0) to team("A", 1),
          )
        }
        // 2 groups, Top 3 (6 teams, bracket 8) -> A1 & B1 get Round 1 BYEs; A2 vs B3 and B2 vs A3
        activeGroups.size == 2 && advancePerGroup == 3 -> {
          listOf(
            team("A", 0) to KnockoutTournamentEngine.BYE_LABEL,
            team("B", 1) to team("A", 2),
            team("B", 0) to KnockoutTournamentEngine.BYE_LABEL,
            team("A", 1) to team("B", 2),
          )
        }
        // 4 groups, Top 1 -> Semi-finals: A1 vs B1, C1 vs D1
        activeGroups.size == 4 && advancePerGroup == 1 -> {
          listOf(
            team("A", 0) to team("B", 0),
            team("C", 0) to team("D", 0),
          )
        }
        // 4 groups, Top 2 (8 teams) -> Quarter-finals: A1 vs B2, C1 vs D2, B1 vs A2, D1 vs C2
        activeGroups.size == 4 && advancePerGroup == 2 -> {
          listOf(
            team("A", 0) to team("B", 1),
            team("C", 0) to team("D", 1),
            team("B", 0) to team("A", 1),
            team("D", 0) to team("C", 1),
          )
        }
        // 4 groups, Top 3 (12 teams, bracket 16) -> 4 group winners get BYEs; cross-group R16
        activeGroups.size == 4 && advancePerGroup == 3 -> {
          listOf(
            team("A", 0) to KnockoutTournamentEngine.BYE_LABEL,
            team("B", 1) to team("C", 2),
            team("C", 0) to KnockoutTournamentEngine.BYE_LABEL,
            team("D", 1) to team("A", 2),
            team("B", 0) to KnockoutTournamentEngine.BYE_LABEL,
            team("A", 1) to team("D", 2),
            team("D", 0) to KnockoutTournamentEngine.BYE_LABEL,
            team("C", 1) to team("B", 2),
          )
        }
        else -> {
          // Safe fallback ranked across groups by Pts -> GD -> GF
          val ranked =
            activeGroups
              .flatMap { g ->
                groupQualifiers[g].orEmpty().mapIndexed { idx, name ->
                  QualifierSeedEntry(name, g, idx + 1, standingOf(g, name))
                }
              }
              .sortedWith(
                compareBy<QualifierSeedEntry> { it.groupRank }
                  .thenByDescending { it.standing?.points ?: 0 }
                  .thenByDescending { it.standing?.goalDifference ?: 0 }
                  .thenByDescending { it.standing?.goalsFor ?: 0 }
              )
          val bracketSize = KnockoutTournamentEngine.bracketSizeForTeamCount(ranked.size)
          val r1Matches = bracketSize / 2
          val homes = ranked.take(r1Matches).map { it.teamName }
          val aways =
            ranked.drop(r1Matches).map { it.teamName } +
              List(bracketSize - ranked.size) { KnockoutTournamentEngine.BYE_LABEL }
          homes.zip(aways)
        }
      }

    val bracketSize = round1Pairs.size * 2
    val totalRounds = KnockoutTournamentEngine.totalRoundsForBracketSize(bracketSize)
    val result = mutableListOf<GeneratedMatchSeed>()
    val prefilledSlots = mutableMapOf<Pair<String, String>, String>()

    fun prefixedId(round: Int, matchNumber: Int): String = "${idPrefix}${KnockoutTournamentEngine.matchId(round, matchNumber)}"

    for (m in 1..round1Pairs.size) {
      val (home, away) = round1Pairs[m - 1]
      val nextId = if (totalRounds > 1) prefixedId(2, (m + 1) / 2) else null
      val nextSlot = if (totalRounds > 1) (if (m % 2 == 1) "home" else "away") else null
      val isBye = away == KnockoutTournamentEngine.BYE_LABEL
      val winner = if (isBye) home else null
      val status = if (isBye) "completed" else "scheduled"
      if (isBye && nextId != null && nextSlot != null) {
        prefilledSlots[nextId to nextSlot] = home
      }
      result +=
        GeneratedMatchSeed(
          id = prefixedId(1, m),
          round = 1,
          matchNumber = m,
          homeTeam = home,
          awayTeam = away,
          status = status,
          stage = "knockout",
          group = null,
          matchday = null,
          winner = winner,
          nextMatchId = nextId,
          slot = nextSlot,
        )
    }

    var matchesInRound = round1Pairs.size / 2
    for (round in 2..totalRounds) {
      val prevShort = KnockoutTournamentEngine.roundShortCode(round - 1, totalRounds)
      for (m in 1..matchesInRound) {
        val id = prefixedId(round, m)
        val homeSourceNum = m * 2 - 1
        val awaySourceNum = m * 2
        val homeLabel = prefilledSlots[id to "home"] ?: "Winner $prevShort $homeSourceNum"
        val awayLabel = prefilledSlots[id to "away"] ?: "Winner $prevShort $awaySourceNum"
        val nextId = if (round < totalRounds) prefixedId(round + 1, (m + 1) / 2) else null
        val nextSlot = if (round < totalRounds) (if (m % 2 == 1) "home" else "away") else null
        result +=
          GeneratedMatchSeed(
            id = id,
            round = round,
            matchNumber = m,
            homeTeam = homeLabel,
            awayTeam = awayLabel,
            status = "scheduled",
            stage = "knockout",
            group = null,
            matchday = null,
            winner = null,
            nextMatchId = nextId,
            slot = nextSlot,
          )
      }
      matchesInRound /= 2
    }

    return result
  }

  fun computeAllGroupStandings(
    groups: Map<String, List<String>>,
    matches: List<TournamentMatch>,
  ): Map<String, List<StandingsRow>> {
    val groupMatches = matches.filter { it.effectiveStage() == "group" }
    val out = linkedMapOf<String, List<StandingsRow>>()
    GROUP_LABELS.forEach { key ->
      val members = groups[key].orEmpty()
      if (members.isNotEmpty()) {
        out[key] = computeStandings(members, groupMatches, groupKey = key)
      }
    }
    return out
  }

  fun detectAllGroupCutoffTies(
    standingsByGroup: Map<String, List<StandingsRow>>,
    advancePerGroup: Int,
  ): List<CutoffTiePrompt> =
    GROUP_LABELS.mapNotNull { key ->
      val rows = standingsByGroup[key] ?: return@mapNotNull null
      detectCutoffTie(
        standings = rows,
        cutoff = advancePerGroup,
        scopeLabel = "Group $key",
        groupKey = key,
      )
    }

  fun resolveQualifiersWithTieDecisions(
    standingsByGroup: Map<String, List<StandingsRow>>,
    advancePerGroup: Int,
    tieDecisions: Map<String, List<String>>,
  ): Map<String, List<String>> {
    val resolved = linkedMapOf<String, List<String>>()
    GROUP_LABELS.forEach { key ->
      val rows = standingsByGroup[key] ?: return@forEach
      val tie = detectCutoffTie(rows, advancePerGroup, "Group $key", key)
      if (tie == null) {
        resolved[key] = rows.take(advancePerGroup).map { it.teamName }
      } else {
        val candidateNames = tie.tiedCandidates.map { it.teamName }.toSet()
        val picked = tieDecisions[key].orEmpty().distinct()
        require(picked.size == tie.slotsToPick && picked.all { it in candidateNames }) {
          "Please resolve the qualification tie in Group $key by picking ${tie.slotsToPick} team(s)."
        }
        resolved[key] = tie.lockedQualified.map { it.teamName } + picked
      }
    }
    return resolved
  }

  data class MatchResultEvaluation(
    val homeScore: Int,
    val awayScore: Int,
    val decidedOnPenalties: Boolean,
    val penaltyWinner: String?,
    val walkover: Boolean,
    val winner: String?,
  )

  fun evaluateMatchResult(
    homeTeam: String,
    awayTeam: String,
    stage: String,
    homeScore: Int,
    awayScore: Int,
    decidedOnPenalties: Boolean,
    penaltyWinner: String?,
    walkoverWinner: String?,
  ): MatchResultEvaluation {
    if (!walkoverWinner.isNullOrBlank()) {
      val trimmedWinner = walkoverWinner.trim()
      val isHome = trimmedWinner == homeTeam
      val isAway = trimmedWinner == awayTeam
      require(isHome || isAway) { "Select which team won by walkover." }
      return MatchResultEvaluation(
        homeScore = if (isHome) 3 else 0,
        awayScore = if (isAway) 3 else 0,
        decidedOnPenalties = false,
        penaltyWinner = null,
        walkover = true,
        winner = trimmedWinner,
      )
    }

    require(homeScore in 0..99 && awayScore in 0..99) {
      "Scores must be between 0 and 99."
    }

    if (homeScore == awayScore) {
      if (stage == "knockout") {
        require(decidedOnPenalties) {
          "Knockout draws go to penalties. Toggle 'Decided on penalties' and pick the winner."
        }
        val cleanPenWinner = penaltyWinner?.trim().orEmpty()
        require(cleanPenWinner == homeTeam || cleanPenWinner == awayTeam) {
          "Select the penalty shootout winner."
        }
        return MatchResultEvaluation(
          homeScore = homeScore,
          awayScore = awayScore,
          decidedOnPenalties = true,
          penaltyWinner = cleanPenWinner,
          walkover = false,
          winner = cleanPenWinner,
        )
      } else {
        require(!decidedOnPenalties) {
          "Draws in group and league matches are awarded 1 point each (no penalties)."
        }
        return MatchResultEvaluation(
          homeScore = homeScore,
          awayScore = awayScore,
          decidedOnPenalties = false,
          penaltyWinner = null,
          walkover = false,
          winner = null,
        )
      }
    }

    require(!decidedOnPenalties) {
      "Penalties only apply when the match ends in a draw."
    }
    val winner = if (homeScore > awayScore) homeTeam else awayTeam
    return MatchResultEvaluation(
      homeScore = homeScore,
      awayScore = awayScore,
      decidedOnPenalties = false,
      penaltyWinner = null,
      walkover = false,
      winner = winner,
    )
  }
}
