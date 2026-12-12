package com.example.data.catalog

import com.example.data.model.TournamentMatch
import kotlin.random.Random

data class GeneratedMatchSeed(
  val id: String,
  val round: Int,
  val matchNumber: Int,
  val homeTeam: String,
  val awayTeam: String,
  val status: String,
  val stage: String = "knockout",
  val group: String? = null,
  val matchday: Int? = null,
  val winner: String? = null,
  val nextMatchId: String? = null,
  val slot: String? = null,
)

object KnockoutTournamentEngine {
  const val BYE_LABEL = "BYE"

  fun bracketSizeForTeamCount(teamCount: Int): Int =
    when {
      teamCount <= 2 -> 2
      teamCount <= 4 -> 4
      teamCount <= 8 -> 8
      else -> 16
    }

  fun totalRoundsForBracketSize(bracketSize: Int): Int =
    when (bracketSize) {
      2 -> 1
      4 -> 2
      8 -> 3
      else -> 4
    }

  fun roundTitle(round: Int, totalRounds: Int): String =
    when {
      round >= totalRounds -> "Final"
      round == totalRounds - 1 -> "Semi-finals"
      round == totalRounds - 2 -> "Quarter-finals"
      else -> "Round of 16"
    }

  fun roundShortCode(round: Int, totalRounds: Int): String =
    when {
      round >= totalRounds -> "F"
      round == totalRounds - 1 -> "SF"
      round == totalRounds - 2 -> "QF"
      else -> "R16"
    }

  fun totalRoundsFromMatches(matches: List<TournamentMatch>, fallbackMaxTeams: Long): Int {
    val maxRound = matches.maxOfOrNull { it.round.toInt() } ?: 0
    return if (maxRound > 0) maxRound else totalRoundsForBracketSize(fallbackMaxTeams.toInt())
  }

  fun matchId(round: Int, matchNumber: Int): String = "r${round}_m$matchNumber"

  /**
   * Builds a complete knockout bracket for 2..16 approved teams.
   * Round 1 pairs every team cleanly; any remaining slots become BYE so every BYE match
   * automatically marks its real team as winner and pre-fills the next round slot.
   */
  fun generateKnockoutBracket(
    approvedTeamNames: List<String>,
    shuffle: Boolean = false,
    random: Random = Random.Default,
  ): List<GeneratedMatchSeed> {
    val cleanTeams =
      approvedTeamNames
        .map { it.trim().take(80) }
        .filter { it.isNotEmpty() }
        .distinct()
        .take(16)
    require(cleanTeams.size >= 2) { "At least 2 approved teams are required to generate fixtures." }

    val orderedTeams = if (shuffle) cleanTeams.shuffled(random) else cleanTeams
    val bracketSize = bracketSizeForTeamCount(orderedTeams.size)
    val totalRounds = totalRoundsForBracketSize(bracketSize)
    val round1MatchCount = bracketSize / 2

    // Place the first `round1MatchCount` teams into home slots so every Round 1 match has >= 1 real team
    // (eliminating BYE vs BYE), then spread remaining teams across away slots.
    val homeSlots = Array(round1MatchCount) { idx -> orderedTeams[idx] }
    val awaySlots = Array(round1MatchCount) { BYE_LABEL }
    val extraTeams = orderedTeams.drop(round1MatchCount)
    extraTeams.forEachIndexed { idx, team ->
      awaySlots[idx] = team
    }

    // Track pre-filled team names for Round 2+ when Round 1 has BYE auto-advancements
    val prefilledSlots = mutableMapOf<Pair<String, String>, String>()
    val result = mutableListOf<GeneratedMatchSeed>()

    val r1Short = roundShortCode(1, totalRounds)
    for (m in 1..round1MatchCount) {
      val idx = m - 1
      val home = homeSlots[idx]
      val away = awaySlots[idx]
      val nextId = if (totalRounds > 1) matchId(2, (m + 1) / 2) else null
      val nextSlot = if (totalRounds > 1) (if (m % 2 == 1) "home" else "away") else null
      val isByeMatch = away == BYE_LABEL
      val winner = if (isByeMatch) home else null
      val status = if (isByeMatch) "completed" else "scheduled"
      if (isByeMatch && nextId != null && nextSlot != null) {
        prefilledSlots[nextId to nextSlot] = home
      }
      result +=
        GeneratedMatchSeed(
          id = matchId(1, m),
          round = 1,
          matchNumber = m,
          homeTeam = home,
          awayTeam = away,
          status = status,
          winner = winner,
          nextMatchId = nextId,
          slot = nextSlot,
        )
    }

    var matchesInRound = round1MatchCount / 2
    for (round in 2..totalRounds) {
      val prevRound = round - 1
      val prevShort = roundShortCode(prevRound, totalRounds)
      for (m in 1..matchesInRound) {
        val id = matchId(round, m)
        val homeSourceNum = m * 2 - 1
        val awaySourceNum = m * 2
        val homeLabel =
          prefilledSlots[id to "home"]
            ?: if (prevShort == r1Short && round == 2) "Winner $prevShort $homeSourceNum"
            else "Winner $prevShort $homeSourceNum"
        val awayLabel =
          prefilledSlots[id to "away"]
            ?: "Winner $prevShort $awaySourceNum"
        val nextId = if (round < totalRounds) matchId(round + 1, (m + 1) / 2) else null
        val nextSlot = if (round < totalRounds) (if (m % 2 == 1) "home" else "away") else null
        result +=
          GeneratedMatchSeed(
            id = id,
            round = round,
            matchNumber = m,
            homeTeam = homeLabel,
            awayTeam = awayLabel,
            status = "scheduled",
            winner = null,
            nextMatchId = nextId,
            slot = nextSlot,
          )
      }
      matchesInRound /= 2
    }

    return result
  }
}
