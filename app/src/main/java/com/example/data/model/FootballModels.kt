package com.example.data.model

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@IgnoreExtraProperties
data class PlayerProfile(
  @DocumentId val id: String = "",
  val userId: String = "",
  val role: String = "player",
  val primaryTurfId: String = "",
  val contactPhone: String = "",
  val displayName: String = "Drako",
  val handle: String = "@drako427",
  val city: String = "Banjul",
  val position: String = "Forward",
  val favoriteTeamId: String = "brikama_warriors",
  val onboardingCompleted: Boolean = false,
  val matchesPlayed: Long = 24L,
  val wins: Long = 16L,
  val trophies: Long = 4L,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@IgnoreExtraProperties
data class TurfOpeningHours(
  val mode: String = MODE_CUSTOM, // "custom" | "24_7"
  val openTime: String = "08:00",
  val closeTime: String = "23:00",
) {
  fun is24Hours(): Boolean = mode == MODE_24_7

  fun normalized(): TurfOpeningHours {
    if (mode == MODE_24_7) {
      return TurfOpeningHours(mode = MODE_24_7, openTime = "00:00", closeTime = "24:00")
    }
    val timeRegex = Regex("^(([01][0-9]|2[0-3]):[0-5][0-9]|24:00)$")
    val cleanOpen = openTime.takeIf { it.matches(timeRegex) && it != "24:00" } ?: "08:00"
    val cleanCloseRaw = closeTime.takeIf { it.matches(timeRegex) } ?: "23:00"
    val cleanClose = if (cleanCloseRaw == "00:00" && cleanOpen != "00:00") "24:00" else cleanCloseRaw
    return TurfOpeningHours(mode = MODE_CUSTOM, openTime = cleanOpen, closeTime = cleanClose)
  }

  fun closesAfterMidnight(): Boolean {
    if (is24Hours()) return false
    val norm = normalized()
    val o = com.example.data.catalog.GambianSlotTimeHelper.parseHhMmToMinutes(norm.openTime) ?: (8 * 60)
    val c = com.example.data.catalog.GambianSlotTimeHelper.parseHhMmToMinutes(norm.closeTime) ?: (23 * 60)
    return c in 1 until o
  }

  companion object {
    const val MODE_CUSTOM = "custom"
    const val MODE_24_7 = "24_7"
  }
}

@IgnoreExtraProperties
data class TurfListing(
  @DocumentId val id: String = "",
  val ownerId: String = "",
  val name: String = "",
  val area: String = "",
  val city: String = "",
  val latitude: Double = 0.0,
  val longitude: Double = 0.0,
  val pricePerHour: Long = 400L,
  val primaryFormat: String = "7-a-side",
  val amenities: List<String> = emptyList(),
  val timeSlots: List<String> = emptyList(),
  val openTime: String = "08:00",
  val closeTime: String = "23:00",
  val openingHours: TurfOpeningHours? = null,
  val slotMinutes: Long = 60L,
  val maxBookingMinutes: Long = 180L,
  val photos: List<String> = emptyList(),
  val logoUrl: String = "",
  val description: String = "",
  val contactPhone: String = "",
  val verificationStatus: String = "pending",
  val isOpen: Boolean = true,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  fun hasValidCoordinates(): Boolean =
    com.example.data.catalog.GambianFootballCatalog.hasValidCoordinates(latitude, longitude)

  fun effectiveOpenTime(): String =
    openTime.takeIf { it.matches(Regex("^(([01][0-9]|2[0-3]):[0-5][0-9]|24:00)$")) } ?: "08:00"

  fun effectiveCloseTime(): String =
    closeTime.takeIf { it.matches(Regex("^(([01][0-9]|2[0-3]):[0-5][0-9]|24:00)$")) } ?: "23:00"

  fun effectiveOpeningHours(): TurfOpeningHours =
    openingHours?.normalized()
      ?: TurfOpeningHours(
        mode = TurfOpeningHours.MODE_CUSTOM,
        openTime = effectiveOpenTime(),
        closeTime = effectiveCloseTime(),
      ).normalized()

  fun effectiveSlotMinutes(): Long = if (slotMinutes == 90L) 90L else 60L

  fun effectiveMaxBookingMinutes(): Long =
    com.example.data.catalog.GambianSlotTimeHelper.normalizeMaxBookingMinutes(maxBookingMinutes)

  fun toTurfVenue(): TurfVenue =
    TurfVenue(
      id = id,
      name = name,
      area = area,
      city = city,
      distanceKm = 1.8,
      walkMinutes = 15,
      rating = 0.0,
      reviewCountLabel = "Verified venue",
      pricePerHour = pricePerHour.toInt(),
      isVerified = verificationStatus == "verified",
      isOpen = isOpen,
      primaryFormat = primaryFormat,
      amenities = amenities.ifEmpty { listOf(primaryFormat) },
      timeSlots =
        timeSlots.ifEmpty {
          listOf("16:00–17:00", "18:00–19:00", "20:00–21:00")
        },
      latitude = latitude,
      longitude = longitude,
      category = "All Turfs",
      description = description.ifBlank { "Verified synthetic football turf in $area." },
      photos = photos,
      logoUrl = logoUrl,
      openTime = effectiveOpenTime(),
      closeTime = effectiveCloseTime(),
      slotMinutes = effectiveSlotMinutes(),
      maxBookingMinutes = effectiveMaxBookingMinutes(),
      createdAtMillis = createdAt?.toDate()?.time ?: 0L,
    )
}

@IgnoreExtraProperties
data class BusyRange(
  val id: String = "",
  val kind: String = "player", // player | walk_in | block | tournament
  val status: String = "booked", // booked | in_progress | completed | blocked | cancelled | no_show
  val startMinute: Long = 0L,
  val endMinute: Long = 0L,
  val startAtMillis: Long = 0L,
  val endAtMillis: Long = 0L,
  val durationMinutes: Long = 0L,
  val startedAt: Timestamp? = null,
  val endsAt: Timestamp? = null,
  val delayedFromMillis: Long? = null,
) {
  fun effectiveStartMillis(): Long = startedAt?.toDate()?.time ?: startAtMillis

  fun effectiveEndMillis(): Long = endsAt?.toDate()?.time ?: endAtMillis

  fun effectiveStatus(nowMillis: Long = com.example.data.catalog.ServerClock.nowMillis()): String {
    if (status == "in_progress") {
      if (effectiveEndMillis() <= nowMillis) return "completed"
    }
    return status
  }

  fun isBlockingAvailability(nowMillis: Long = com.example.data.catalog.ServerClock.nowMillis()): Boolean {
    val eff = effectiveStatus(nowMillis)
    return eff == "booked" || eff == "in_progress" || eff == "blocked" || eff == "tournament"
  }
}

@IgnoreExtraProperties
data class TurfDaySchedule(
  @DocumentId val id: String = "",
  val date: String = "",
  val ranges: Map<String, BusyRange> = emptyMap(),
  val lastChangedRangeId: String = "",
  val secondaryChangedRangeId: String = "",
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  fun sortedActiveRanges(nowMillis: Long = com.example.data.catalog.ServerClock.nowMillis()): List<BusyRange> =
    ranges.values.filter { it.isBlockingAvailability(nowMillis) }.sortedBy { it.effectiveStartMillis() }
}

data class FreeWindow(
  val startMinute: Int,
  val endMinute: Int,
  val startAtMillis: Long,
  val endAtMillis: Long,
) {
  val durationMinutes: Int get() = (endMinute - startMinute).coerceAtLeast(0)
}

@IgnoreExtraProperties
data class TurfSlot(
  @DocumentId val id: String = "",
  val date: String = "",
  val startTime: String = "",
  val endTime: String = "",
  val status: String = "available",
  val bookingId: String? = null,
  val startedAt: Timestamp? = null,
  val endsAt: Timestamp? = null,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  fun effectiveStatus(nowMillis: Long = com.example.data.catalog.ServerClock.nowMillis()): String {
    if (status == "in_progress") {
      val endMs = endsAt?.toDate()?.time
      if (endMs != null && endMs <= nowMillis) {
        return "completed"
      }
    }
    return status
  }
}

@IgnoreExtraProperties
data class TurfVenueBooking(
  @DocumentId val id: String = "",
  val source: String = "walk_in",
  val customerName: String = "",
  val phone: String = "",
  val date: String = "",
  val startTime: String = "",
  val endTime: String = "",
  val hours: Double = 1.0,
  val totalPrice: Long = 0L,
  val paymentMethod: String = "cash",
  val paid: Boolean = true,
  val slotId: String = "",
  val slotIds: List<String> = emptyList(),
  val rangeId: String = "",
  val playerUserId: String = "",
  val startAtMillis: Long = 0L,
  val endAtMillis: Long = 0L,
  val originalStartAtMillis: Long? = null,
  val durationMinutes: Long = 60L,
  val wasDelayed: Boolean = false,
  val delayReason: String = "",
  val cancelledBy: String = "",
  val cancelReason: String = "",
  val turfId: String = "",
  val ownerId: String = "",
  val status: String = "confirmed",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  fun displayTeamName(): String = customerName.ifBlank { "Walk-in" }
}

@IgnoreExtraProperties
data class TurfBooking(
  @DocumentId val id: String = "",
  val userId: String = "",
  val turfId: String = "",
  val turfName: String = "",
  val turfLocation: String = "",
  val pricePerHour: Long = 0L,
  val totalPrice: Long = 0L,
  val dateLabel: String = "",
  val dateIso: String = "",
  val timeSlot: String = "",
  val startAtMillis: Long = 0L,
  val endAtMillis: Long = 0L,
  val originalStartAtMillis: Long? = null,
  val durationMinutes: Long = 60L,
  val rangeId: String = "",
  val wasDelayed: Boolean = false,
  val delayReason: String = "",
  val cancelledBy: String = "",
  val cancelReason: String = "",
  val pitchFormat: String = "7-a-side",
  val status: String = "confirmed",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@IgnoreExtraProperties
data class TournamentRegistration(
  @DocumentId val id: String = "",
  val userId: String = "",
  val tournamentId: String = "",
  val tournamentTitle: String = "",
  val teamName: String = "",
  val location: String = "",
  val dateRange: String = "",
  val prizePool: String = "",
  val status: String = "registered",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@androidx.annotation.Keep
@IgnoreExtraProperties
data class TurfTournament(
  @DocumentId val id: String = "",
  val ownerId: String = "",
  val turfId: String = "",
  val turfName: String = "",
  val turfArea: String = "",
  val name: String = "",
  val bannerPhoto: String = "",
  val format: String = "knockout", // knockout | league | groups_knockout
  val stage: String = "registration", // registration | league | groups | qualifiers_pending | knockout | completed
  val groupCount: Long? = null, // 1 | 2 | 4
  val advancePerGroup: Long? = null, // 1 | 2 | 3
  val groups: Map<String, List<String>> = emptyMap(),
  val groupQualifiers: Map<String, List<String>> = emptyMap(),
  val startDate: String = "",
  val endDate: String = "",
  val registrationDeadline: String = "",
  val maxTeams: Long = 16L,
  val entryFee: Long = 500L,
  val prizeText: String = "",
  val rules: String = "",
  val status: String = "draft",
  val approvedCount: Long = 0L,
  val pendingCount: Long = 0L,
  val registeredTeamsCount: Long = 0L,
  val approvedTeamNames: List<String> = emptyList(),
  val winnerTeamName: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  fun canEditFeeAndMaxTeams(): Boolean =
    approvedCount == 0L && pendingCount == 0L && registeredTeamsCount == 0L

  fun canEditFormatSetup(): Boolean =
    status in setOf("draft", "open", "closed")

  fun effectiveStage(): String =
    stage.ifBlank {
      when (status) {
        "completed" -> "completed"
        "ongoing" -> if (format == "league") "league" else "knockout"
        else -> "registration"
      }
    }

  fun isVisibleToPlayers(): Boolean = status in setOf("open", "ongoing", "completed")

  fun effectiveApprovedCount(): Long =
    if (approvedCount > 0L || pendingCount > 0L) approvedCount else registeredTeamsCount

  fun spotsLeft(): Long = (maxTeams - effectiveApprovedCount()).coerceAtLeast(0L)

  fun teamsCountLabel(): String = "${effectiveApprovedCount()} of $maxTeams teams"

  fun spotsTakenLabel(): String = "${effectiveApprovedCount()} of $maxTeams spots taken"

  fun spotsLeftLabel(): String {
    val left = spotsLeft()
    return "$left ${if (left == 1L) "spot" else "spots"} left"
  }

  companion object {
    fun computeRegistrationDecision(
      currentApprovedCount: Long,
      currentPendingCount: Long,
      currentApprovedNames: List<String>,
      maxTeams: Long,
      teamName: String,
      prevStatus: String,
      newStatus: String,
    ): RegistrationDecisionUpdate? {
      if (prevStatus == newStatus) return null
      var nextApproved = currentApprovedCount
      var nextPending = currentPendingCount
      when (prevStatus) {
        "pending" -> nextPending = (nextPending - 1L).coerceAtLeast(0L)
        "approved" -> nextApproved = (nextApproved - 1L).coerceAtLeast(0L)
      }
      when (newStatus) {
        "pending" -> nextPending += 1L
        "approved" -> {
          if (nextApproved >= maxTeams) {
            throw IllegalStateException("Cannot approve: all $maxTeams spots are already approved.")
          }
          nextApproved += 1L
        }
      }
      val nextApprovedNames =
        if (newStatus == "approved") {
          (currentApprovedNames + teamName).distinct().take(maxTeams.toInt())
        } else {
          currentApprovedNames.filterNot { it.equals(teamName, ignoreCase = true) }
        }
      return RegistrationDecisionUpdate(
        approvedCount = nextApproved,
        pendingCount = nextPending,
        approvedTeamNames = nextApprovedNames,
      )
    }
  }
}

data class RegistrationDecisionUpdate(
  val approvedCount: Long,
  val pendingCount: Long,
  val approvedTeamNames: List<String>,
)

@androidx.annotation.Keep
@IgnoreExtraProperties
data class TournamentMatch(
  @DocumentId val id: String = "",
  val round: Long = 1L,
  val matchNumber: Long = 1L,
  val stage: String = "knockout", // knockout | league | group
  val group: String? = null, // A | B | C | D
  val matchday: Long? = null, // 1..15 for league/group
  val homeTeam: String = "",
  val awayTeam: String = "",
  val status: String = "scheduled", // scheduled | live | completed
  val scheduledAtMillis: Long? = null,
  val durationMinutes: Long? = null,
  val homeScore: Long? = null,
  val awayScore: Long? = null,
  val decidedOnPenalties: Boolean = false,
  val penaltyWinner: String? = null,
  val walkover: Boolean = false,
  val winner: String? = null,
  val nextMatchId: String? = null,
  val slot: String? = null, // home | away
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  fun effectiveStage(): String = stage.ifBlank { "knockout" }
}

@androidx.annotation.Keep
@IgnoreExtraProperties
data class TeamTournamentRegistration(
  @DocumentId val id: String = "",
  val userId: String = "",
  val tournamentId: String = "",
  val turfId: String = "",
  val ownerId: String = "",
  val teamName: String = "",
  val captainName: String = "",
  val captainPhone: String = "",
  val status: String = "pending",
  val paid: Boolean = false,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@androidx.annotation.Keep
@IgnoreExtraProperties
data class Challenge(
  @DocumentId val id: String = "",
  val hostUserId: String = "",
  val hostTeamName: String = "",
  val hostCaptainName: String = "",
  val hostTeamVerified: Boolean = false,
  val format: String = "7-a-side",
  val whereType: String = "turf", // turf | area
  val turfId: String? = null,
  val turfName: String? = null,
  val turfVerified: Boolean = false,
  val area: String = "",
  val latitude: Double? = null,
  val longitude: Double? = null,
  val pitchPricePerHour: Long? = null,
  val feeRule: String = "loser_pays", // loser_pays | split | host_pays
  val scheduledAtMillis: Long = 0L,
  val scheduleLabel: String = "",
  val note: String? = null,
  val status: String = "open", // open | accepted | completed | cancelled
  val cancelledBy: String? = null,
  val acceptedByUserId: String? = null,
  val acceptedTeamName: String? = null,
  val acceptedCaptainName: String? = null,
  val acceptedAt: Timestamp? = null,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  fun feeRuleLabel(): String =
    when (feeRule) {
      "loser_pays" -> "Loser pays the pitch"
      "split" -> "Split the pitch"
      "host_pays" -> "Host pays"
      else -> "Split the pitch"
    }

  fun whereDisplayLabel(): String =
    if (whereType == "turf" && !turfName.isNullOrBlank()) turfName else area.ifBlank { "Open area" }

  fun isFutureOpen(nowMillis: Long): Boolean =
    status == "open" && scheduledAtMillis > nowMillis

  fun acceptedAtMillis(): Long? = acceptedAt?.toDate()?.time

  fun isRecentlyAcceptedVisible(nowMillis: Long): Boolean {
    if (status != "accepted") return false
    val acceptedMs = acceptedAtMillis() ?: return false
    val ageMs = nowMillis - acceptedMs
    return ageMs in -60_000L until FEED_ACCEPTED_VISIBILITY_MILLIS
  }

  fun isVisibleInPublicFeed(nowMillis: Long): Boolean =
    isFutureOpen(nowMillis) || isRecentlyAcceptedVisible(nowMillis)

  companion object {
    const val FEED_ACCEPTED_VISIBILITY_MILLIS: Long = 5 * 60_000L
    const val FEED_ACCEPTED_QUERY_WINDOW_MILLIS: Long = 10 * 60_000L
    const val CHALLENGE_FEED_LIMIT: Long = 50L
  }
}

@androidx.annotation.Keep
@IgnoreExtraProperties
data class ChallengeContact(
  @DocumentId val id: String = "",
  val userId: String = "",
  val teamName: String = "",
  val captainName: String = "",
  val phone: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
)

@IgnoreExtraProperties
data class PlayerFavorite(
  @DocumentId val id: String = "",
  val userId: String = "",
  val targetId: String = "",
  val targetType: String = "turf",
  @ServerTimestamp val createdAt: Timestamp? = null,
)

data class GeoPoint(
  val latitude: Double,
  val longitude: Double,
)

data class TurfVenue(
  val id: String,
  val name: String,
  val area: String,
  val city: String,
  val distanceKm: Double,
  val walkMinutes: Int,
  val rating: Double,
  val reviewCountLabel: String,
  val pricePerHour: Int,
  val isVerified: Boolean,
  val isOpen: Boolean,
  val primaryFormat: String,
  val amenities: List<String>,
  val timeSlots: List<String>,
  val latitude: Double,
  val longitude: Double,
  val category: String,
  val description: String,
  val photos: List<String> = emptyList(),
  val logoUrl: String = "",
  val openTime: String = "08:00",
  val closeTime: String = "23:00",
  val slotMinutes: Long = 60L,
  val maxBookingMinutes: Long = 180L,
  val createdAtMillis: Long = 0L,
)

data class OsmPitch(
  val id: String,
  val osmId: Long,
  val osmType: String,
  val name: String,
  val area: String,
  val latitude: Double,
  val longitude: Double,
  val surface: String,
  val isFloodlit: Boolean,
  val accessLabel: String,
)

data class OsmPlaceSuggestion(
  val id: String,
  val shortName: String,
  val displayName: String,
  val areaType: String,
  val latitude: Double,
  val longitude: Double,
)

data class Tournament(
  val id: String,
  val title: String,
  val category: String,
  val teamCount: Int,
  val prizePool: String,
  val dateRange: String,
  val location: String,
  val entryFee: String,
  val isFeatured: Boolean,
  val description: String,
)

data class TeamMatchResult(
  val opponent: String,
  val score: String,
  val outcome: String,
)

data class FootballTeam(
  val id: String,
  val name: String,
  val city: String,
  val memberCount: Int,
  val trophyCount: Int,
  val matchesPlayed: Int,
  val wins: Int,
  val draws: Int,
  val losses: Int,
  val motto: String,
  val bio: String,
  val isVerified: Boolean,
  val badgeTintHex: Long,
  val recentMatches: List<TeamMatchResult>,
  val achievements: List<String>,
)


data class HubNotification(
  val id: String,
  val title: String,
  val subtitle: String,
  val timeAgo: String,
  val isUnread: Boolean,
)
