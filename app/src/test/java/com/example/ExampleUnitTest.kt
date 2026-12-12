package com.example

import com.example.data.catalog.GambianFootballCatalog
import com.example.data.catalog.GambianSlotTimeHelper
import com.example.data.model.TurfSlot
import com.google.firebase.Timestamp
import java.util.Date
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class ExampleUnitTest {
  @Test
  fun addition_isCorrect() {
    assertEquals(4, 2 + 2)
  }

  @Test
  fun gambianCoordinates_resolveAndComputeReasonableDistance() {
    val banjul = GambianFootballCatalog.resolveAreaPoint("Banjul")
    val serrekunda = GambianFootballCatalog.resolveAreaPoint("Serrekunda")
    val distKm =
      GambianFootballCatalog.haversineDistanceKm(
        banjul.latitude,
        banjul.longitude,
        serrekunda.latitude,
        serrekunda.longitude,
      )
    assertTrue("Expected Banjul-Serrekunda distance between 8 and 15 km, got $distKm", distKm in 8.0..15.0)
    assertTrue("All turfs should have valid Gambian coordinates", GambianFootballCatalog.turfs.all {
      it.latitude in 13.0..14.0 && it.longitude in -17.0..-16.0
    })
  }

  @Test
  fun slotGeneration_60And90Minutes_producesExpectedGmtWindowsAndSevenDays() {
    val days = GambianSlotTimeHelper.nextSevenDaysGmt()
    assertEquals(7, days.size)
    assertEquals("Today", days.first().primaryLabel)

    val hourSlots = GambianSlotTimeHelper.generateSlotWindows("08:00", "23:00", 60L)
    assertEquals(15, hourSlots.size)
    assertEquals("08:00", hourSlots.first().startTime)
    assertEquals("09:00", hourSlots.first().endTime)
    assertEquals("22:00", hourSlots.last().startTime)
    assertEquals("23:00", hourSlots.last().endTime)

    val ninetyMinSlots = GambianSlotTimeHelper.generateSlotWindows("08:00", "23:00", 90L)
    assertEquals(10, ninetyMinSlots.size)
    assertEquals("08:00", ninetyMinSlots.first().startTime)
    assertEquals("09:30", ninetyMinSlots.first().endTime)
    assertEquals("21:30", ninetyMinSlots.last().startTime)
    assertEquals("23:00", ninetyMinSlots.last().endTime)

    assertEquals("6:00 PM", GambianSlotTimeHelper.formatHhMmTo12Hour("18:00"))
    assertEquals("12:00 AM", GambianSlotTimeHelper.formatHhMmTo12Hour("24:00"))

    val midnightSlots = GambianSlotTimeHelper.generateSlotWindows("16:00", "24:00", 60L)
    assertEquals(8, midnightSlots.size)
    assertEquals("23:00", midnightSlots.last().startTime)
    assertEquals("24:00", midnightSlots.last().endTime)
    assertEquals(2.0, GambianSlotTimeHelper.hoursBetween("18:00", "20:00"), 0.01)
  }

  @Test
  fun turfSlot_effectiveStatus_marksExpiredInProgressAsCompleted() {
    val now = 1_700_000_000_000L
    val expiredSlot =
      TurfSlot(
        id = "2026-11-15_17:00",
        date = "2026-11-15",
        startTime = "17:00",
        endTime = "18:00",
        status = "in_progress",
        endsAt = Timestamp(Date(now - 5_000L)),
      )
    assertEquals("completed", expiredSlot.effectiveStatus(now))

    val activeSlot = expiredSlot.copy(endsAt = Timestamp(Date(now + 60_000L)))
    assertEquals("in_progress", activeSlot.effectiveStatus(now))
  }

  @Test
  fun multiSlotSession_groupsActiveBookingAndFindsCoveredSlots() {
    val now = 1_700_000_000_000L
    val slots =
      listOf(
        TurfSlot(id = "2026-11-15_16:00", date = "2026-11-15", startTime = "16:00", endTime = "17:00", status = "available"),
        TurfSlot(id = "2026-11-15_17:00", date = "2026-11-15", startTime = "17:00", endTime = "18:00", status = "in_progress", bookingId = "b1", endsAt = Timestamp(Date(now + 120_000L))),
        TurfSlot(id = "2026-11-15_18:00", date = "2026-11-15", startTime = "18:00", endTime = "19:00", status = "in_progress", bookingId = "b1", endsAt = Timestamp(Date(now + 120_000L))),
        TurfSlot(id = "2026-11-15_19:00", date = "2026-11-15", startTime = "19:00", endTime = "20:00", status = "available"),
      )

    val active = GambianSlotTimeHelper.findActiveSession(slots, now)
    assertNotNull(active)
    assertEquals("17:00", active?.startTime)
    assertEquals("19:00", active?.endTime)
    assertEquals(2, active?.slots?.size)

    val covered = GambianSlotTimeHelper.findCoveredSlotsForRange(slots, "17:00", "19:00")
    assertEquals(2, covered.size)
  }

  @Test
  fun liveStatusForTurf_computesFreeInUseFullyBookedAndClosedCorrectly() {
    val gmt = GambianSlotTimeHelper.gmtTimeZone
    val fmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).apply { timeZone = gmt }
    val today = "2026-11-17"
    val now1730 = fmt.parse("$today 17:30")!!.time

    // 1. Free now -> shows Free until next booked slot
    val freeSlots =
      listOf(
        TurfSlot(id = "${today}_16:00", date = today, startTime = "16:00", endTime = "17:00", status = "available"),
        TurfSlot(id = "${today}_17:00", date = today, startTime = "17:00", endTime = "18:00", status = "available"),
        TurfSlot(id = "${today}_18:00", date = today, startTime = "18:00", endTime = "19:00", status = "available"),
        TurfSlot(id = "${today}_19:00", date = today, startTime = "19:00", endTime = "20:00", status = "booked"),
      )
    val freeStatus =
      GambianSlotTimeHelper.computeLiveStatusForTurf(
        openTimeRaw = "16:00",
        closeTimeRaw = "24:00",
        slotMinutesRaw = 60L,
        isOpen = true,
        todaySlots = freeSlots,
        nowMillis = now1730,
      )
    assertEquals(com.example.data.catalog.LiveTurfBadgeState.FREE_NOW, freeStatus.state)
    assertEquals("Free until 7:00 PM", freeStatus.primaryDetail)

    // 2. In use with back-to-back booked slot skips to first genuinely free slot (9:00 PM)
    val inUseSlots =
      listOf(
        TurfSlot(
          id = "${today}_17:00",
          date = today,
          startTime = "17:00",
          endTime = "18:00",
          status = "in_progress",
          bookingId = "b_active",
          endsAt = Timestamp(Date(now1730 + 30 * 60_000L)),
        ),
        TurfSlot(
          id = "${today}_18:00",
          date = today,
          startTime = "18:00",
          endTime = "19:00",
          status = "in_progress",
          bookingId = "b_active",
          endsAt = Timestamp(Date(now1730 + 90 * 60_000L)),
        ),
        TurfSlot(id = "${today}_19:00", date = today, startTime = "19:00", endTime = "20:00", status = "booked"),
        TurfSlot(id = "${today}_20:00", date = today, startTime = "20:00", endTime = "21:00", status = "blocked"),
        TurfSlot(id = "${today}_21:00", date = today, startTime = "21:00", endTime = "22:00", status = "available"),
      )
    val inUseStatus =
      GambianSlotTimeHelper.computeLiveStatusForTurf(
        openTimeRaw = "16:00",
        closeTimeRaw = "24:00",
        slotMinutesRaw = 60L,
        isOpen = true,
        todaySlots = inUseSlots,
        nowMillis = now1730,
      )
    assertEquals(com.example.data.catalog.LiveTurfBadgeState.IN_USE, inUseStatus.state)
    assertEquals("Until 7:00 PM", inUseStatus.primaryDetail)
    assertEquals("Next free: 9:00 PM", inUseStatus.secondaryDetail)

    // 3. Fully booked today -> Next free: tomorrow 4:00 PM
    val allBooked =
      GambianSlotTimeHelper.generateSlotWindows("16:00", "24:00", 60L).map { w ->
        TurfSlot(id = "${today}_${w.startTime}", date = today, startTime = w.startTime, endTime = w.endTime, status = "booked")
      }
    val bookedOutStatus =
      GambianSlotTimeHelper.computeLiveStatusForTurf(
        openTimeRaw = "16:00",
        closeTimeRaw = "24:00",
        slotMinutesRaw = 60L,
        isOpen = true,
        todaySlots = allBooked,
        nowMillis = now1730,
      )
    assertEquals(com.example.data.catalog.LiveTurfBadgeState.FULLY_BOOKED, bookedOutStatus.state)
    assertEquals("Next free: tomorrow 4:00 PM", bookedOutStatus.primaryDetail)

    // 4. Closed outside opening hours
    val now1000 = fmt.parse("$today 10:00")!!.time
    val closedStatus =
      GambianSlotTimeHelper.computeLiveStatusForTurf(
        openTimeRaw = "16:00",
        closeTimeRaw = "24:00",
        slotMinutesRaw = 60L,
        isOpen = true,
        todaySlots = emptyList(),
        nowMillis = now1000,
      )
    assertEquals(com.example.data.catalog.LiveTurfBadgeState.CLOSED, closedStatus.state)
    assertEquals("Opens 4:00 PM", closedStatus.primaryDetail)
  }

  @Test
  fun mapCoordinateFilterAndDistanceFormatting_behaveAsExpected() {
    val defaultMissing = com.example.data.model.TurfListing(id = "t_missing", name = "No Pin")
    assertFalse(defaultMissing.hasValidCoordinates())

    val zeroZero = com.example.data.model.TurfListing(id = "t_zero", latitude = 0.0, longitude = 0.0)
    assertFalse(zeroZero.hasValidCoordinates())

    val invalidLat = com.example.data.model.TurfListing(id = "t_bad", latitude = 95.0, longitude = -16.6)
    assertFalse(invalidLat.hasValidCoordinates())

    val validPinned = com.example.data.model.TurfListing(id = "t_ok", latitude = 13.4383, longitude = -16.6781)
    assertTrue(validPinned.hasValidCoordinates())

    assertEquals("850 m", GambianFootballCatalog.formatDistanceLabel(0.85))
    assertEquals("1.5 km", GambianFootballCatalog.formatDistanceLabel(1.52))
    assertEquals("10.0 km", GambianFootballCatalog.formatDistanceLabel(10.0))

    assertEquals("Arch 22 Arena", com.example.ui.components.formatMapTurfLabel("Arch 22 Arena"))
    val longLabel = com.example.ui.components.formatMapTurfLabel("Serrekunda Championship Turf")
    assertTrue("Expected truncated label <= 18 chars, got ${longLabel.length}", longLabel.length <= 18)
    assertTrue(longLabel.endsWith("…"))
  }

  @Test
  fun realSessionTimer_1220StartOneHour_endsAt120AndHandlesOverlapsExtendAndAutoComplete() {
    val gmt = GambianSlotTimeHelper.gmtTimeZone
    val fmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).apply { timeZone = gmt }
    val today = "2026-11-17"
    val startedAt1220 = fmt.parse("$today 12:20:00")!!.time
    val endsAt1320 = startedAt1220 + 60L * 60L * 1000L // 1:20 PM
    val baseGrid =
      listOf(
        TurfSlot(id = "${today}_12:00", date = today, startTime = "12:00", endTime = "13:00", status = "available"),
        TurfSlot(id = "${today}_13:00", date = today, startTime = "13:00", endTime = "14:00", status = "available"),
        TurfSlot(id = "${today}_14:00", date = today, startTime = "14:00", endTime = "15:00", status = "available"),
        TurfSlot(id = "${today}_15:00", date = today, startTime = "15:00", endTime = "16:00", status = "available"),
      )

    // 1. Overlapping slots for [12:20, 13:20) include BOTH 12:00-13:00 and 13:00-14:00
    val overlapped =
      GambianSlotTimeHelper.findOverlappingSlotsForEpochRange(
        slots = baseGrid,
        startEpochMillis = startedAt1220,
        endEpochMillis = endsAt1320,
        fallbackDateIso = today,
      )
    assertEquals(listOf("12:00", "13:00"), overlapped.map { it.startTime })

    // 2. Countdown shows 1:00:00 and finish time is 1:20 PM (not 1:00 PM)
    assertEquals("1:00:00", GambianSlotTimeHelper.formatCountdownColon(endsAt1320 - startedAt1220))
    assertEquals("1:20 PM", GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(endsAt1320))

    // 3. Player side sees "Until 1:20 PM" and "Next free: 2:00 PM"
    val activeDaySlots =
      baseGrid.map { slot ->
        if (slot.startTime == "12:00" || slot.startTime == "13:00") {
          slot.copy(
            status = "in_progress",
            bookingId = "b_1220",
            startedAt = Timestamp(Date(startedAt1220)),
            endsAt = Timestamp(Date(endsAt1320)),
          )
        } else {
          slot
        }
      }
    val activeSession = GambianSlotTimeHelper.findActiveSession(activeDaySlots, startedAt1220)
    assertNotNull(activeSession)
    assertEquals(endsAt1320, activeSession!!.endsAtMillis)

    val playerStatus =
      GambianSlotTimeHelper.computeLiveStatusForTurf(
        openTimeRaw = "12:00",
        closeTimeRaw = "23:00",
        slotMinutesRaw = 60L,
        isOpen = true,
        todaySlots = activeDaySlots,
        nowMillis = startedAt1220,
      )
    assertEquals(com.example.data.catalog.LiveTurfBadgeState.IN_USE, playerStatus.state)
    assertEquals("Until 1:20 PM", playerStatus.primaryDetail)
    assertEquals("Next free: 2:00 PM", playerStatus.secondaryDetail)
    assertEquals(endsAt1320, playerStatus.endsAtMillis)

    // 4. Overlap warning offers Cap at 1:00 PM or Run full time when 13:00-14:00 is already booked
    val gridWith13Booked =
      baseGrid.map { slot ->
        if (slot.startTime == "13:00") slot.copy(status = "booked", bookingId = "b_next") else slot
      }
    val overlapCheck =
      GambianSlotTimeHelper.inspectSessionStartOverlap(
        daySlots = gridWith13Booked,
        dateIso = today,
        startEpochMillis = startedAt1220,
        durationMillis = 60L * 60L * 1000L,
        ownBookingId = null,
        nowMillis = startedAt1220,
      )
    assertFalse(overlapCheck.hasInProgressConflict)
    assertTrue(overlapCheck.hasBookedOrBlockedConflict)
    assertTrue(overlapCheck.canCapBeforeConflict)
    assertEquals("1:00 PM", overlapCheck.cappedEndLabel)
    assertEquals(listOf("12:00"), overlapCheck.cappedCoveredSlots.map { it.startTime })
    assertEquals(listOf("12:00", "13:00"), overlapCheck.fullCoveredSlots.map { it.startTime })

    // 5. Extend 30 min: 1:20 PM -> 1:50 PM (free within 13:00-14:00), then 1:50 PM -> 2:20 PM claims 14:00 unless booked
    val extend1 =
      GambianSlotTimeHelper.checkExtendSession(
        todaySlots = activeDaySlots,
        todayIso = today,
        activeSession = activeSession,
        extendMinutes = 30,
        closeTimeRaw = "23:00",
        nowMillis = startedAt1220,
      )
    assertTrue(extend1.canExtend)
    assertEquals("1:50 PM", GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(extend1.newEndsAtMillis))
    assertTrue(extend1.additionalSlotsToClaim.isEmpty())

    val extendedSession = activeSession.copy(endsAtMillis = extend1.newEndsAtMillis)
    val extend2Free =
      GambianSlotTimeHelper.checkExtendSession(
        todaySlots = activeDaySlots,
        todayIso = today,
        activeSession = extendedSession,
        extendMinutes = 30,
        closeTimeRaw = "23:00",
        nowMillis = startedAt1220,
      )
    assertTrue(extend2Free.canExtend)
    assertEquals("2:20 PM", GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(extend2Free.newEndsAtMillis))
    assertEquals(listOf("14:00"), extend2Free.additionalSlotsToClaim.map { it.startTime })

    val slotsWith14Booked =
      activeDaySlots.map { if (it.startTime == "14:00") it.copy(status = "booked", bookingId = "b_14") else it }
    val extend2Blocked =
      GambianSlotTimeHelper.checkExtendSession(
        todaySlots = slotsWith14Booked,
        todayIso = today,
        activeSession = extendedSession,
        extendMinutes = 30,
        closeTimeRaw = "23:00",
        nowMillis = startedAt1220,
      )
    assertFalse(extend2Blocked.canExtend)

    // 6. ServerClock auto-complete triggers strictly when server endsAt (1:20 PM) passes
    var fakeMonotonic = 10_000L
    try {
      com.example.data.catalog.ServerClock.setForTest(monotonic = { fakeMonotonic })
      com.example.data.catalog.ServerClock.sync(serverEpochMillis = startedAt1220, monotonicAtSampleMillis = fakeMonotonic)

      // 59m59s later -> not yet expired
      fakeMonotonic += 59L * 60L * 1000L + 59_000L
      assertTrue(
        GambianSlotTimeHelper.findExpiredInProgressSessions(
          activeDaySlots,
          com.example.data.catalog.ServerClock.nowMillis(),
        ).isEmpty()
      )

      // 1s more -> 1:20:00 PM -> expired & ready to auto-complete
      fakeMonotonic += 1_000L
      val expired =
        GambianSlotTimeHelper.findExpiredInProgressSessions(
          activeDaySlots,
          com.example.data.catalog.ServerClock.nowMillis(),
        )
      assertEquals(1, expired.size)
      assertEquals("b_1220", expired.first().bookingId)
    } finally {
      com.example.data.catalog.ServerClock.resetForTest()
    }
  }

  @Test
  fun turfTournament_visibilityLockSpotsAndDateHelpers_workAsExpected() {
    val gmt = GambianSlotTimeHelper.gmtTimeZone
    val fmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).apply { timeZone = gmt }
    val dec8Millis = fmt.parse("2026-12-08 10:00")!!.time

    // 1. Visibility: only open, ongoing, completed are visible to players; drafts stay hidden
    val base =
      com.example.data.model.TurfTournament(
        id = "tour_1",
        ownerId = "owner_1",
        turfId = "turf_1",
        turfName = "Gambia Sports Arena",
        turfArea = "Serrekunda",
        name = "Gambia Champions Cup",
        startDate = "2026-12-10",
        endDate = "2026-12-14",
        registrationDeadline = "2026-12-10",
        maxTeams = 16L,
        entryFee = 500L,
        prizeText = "D15,000",
        status = "draft",
        registeredTeamsCount = 0L,
      )
    assertFalse(base.isVisibleToPlayers())
    assertTrue(base.copy(status = "open").isVisibleToPlayers())
    assertTrue(base.copy(status = "ongoing").isVisibleToPlayers())
    assertTrue(base.copy(status = "completed").isVisibleToPlayers())
    assertFalse(base.copy(status = "closed").isVisibleToPlayers())
    assertFalse(base.copy(status = "cancelled").isVisibleToPlayers())

    // 2. Fee & maxTeams lock after any team registers (approved or pending)
    assertTrue(base.canEditFeeAndMaxTeams())
    assertEquals("knockout", base.format)
    val withPendingOnly = base.copy(status = "open", pendingCount = 5L, approvedCount = 0L, registeredTeamsCount = 0L)
    assertFalse(withPendingOnly.canEditFeeAndMaxTeams())
    assertEquals(16L, withPendingOnly.spotsLeft())
    assertEquals("0 of 16 teams", withPendingOnly.teamsCountLabel())

    val withApprovedAndPending = base.copy(status = "open", approvedCount = 12L, pendingCount = 6L)
    assertFalse(withApprovedAndPending.canEditFeeAndMaxTeams())

    // 3. Spot counts & labels (counted by approvedCount only)
    assertEquals(4L, withApprovedAndPending.spotsLeft())
    assertEquals("12 of 16 teams", withApprovedAndPending.teamsCountLabel())
    assertEquals("12 of 16 spots taken", withApprovedAndPending.spotsTakenLabel())
    assertEquals("4 spots left", withApprovedAndPending.spotsLeftLabel())
    assertEquals("1 spot left", base.copy(approvedCount = 15L).spotsLeftLabel())

    val matchModel =
      com.example.data.model.TournamentMatch(
        id = "qf_1",
        round = 1L,
        matchNumber = 1L,
        homeTeam = "Young Stars FC",
        awayTeam = "Real Banjul FC",
        nextMatchId = "sf_1",
        slot = "home",
      )
    assertEquals("scheduled", matchModel.status)
    assertFalse(matchModel.decidedOnPenalties)
    assertFalse(matchModel.walkover)

    // 3b. Atomic approve/reject state helper & card "X of Y teams" uses APPROVED teams only
    val fourTeamTour = base.copy(status = "open", maxTeams = 4L, approvedCount = 0L, pendingCount = 2L, registeredTeamsCount = 0L)
    assertEquals("0 of 4 teams", fourTeamTour.teamsCountLabel())
    assertEquals("0 of 4 spots taken", fourTeamTour.spotsTakenLabel())

    // Approve Team A (pending -> approved): pending 2 -> 1, approved 0 -> 1, added to approvedTeamNames
    val afterApproveA =
      com.example.data.model.TurfTournament.computeRegistrationDecision(
        currentApprovedCount = fourTeamTour.approvedCount,
        currentPendingCount = fourTeamTour.pendingCount,
        currentApprovedNames = fourTeamTour.approvedTeamNames,
        maxTeams = fourTeamTour.maxTeams,
        teamName = "Young Stars FC",
        prevStatus = "pending",
        newStatus = "approved",
      )!!
    assertEquals(1L, afterApproveA.approvedCount)
    assertEquals(1L, afterApproveA.pendingCount)
    assertEquals(listOf("Young Stars FC"), afterApproveA.approvedTeamNames)
    val tourAfterApproveA =
      fourTeamTour.copy(
        approvedCount = afterApproveA.approvedCount,
        pendingCount = afterApproveA.pendingCount,
        registeredTeamsCount = afterApproveA.approvedCount,
        approvedTeamNames = afterApproveA.approvedTeamNames,
      )
    assertEquals("1 of 4 teams", tourAfterApproveA.teamsCountLabel())
    assertEquals("1 of 4 spots taken", tourAfterApproveA.spotsTakenLabel())

    // Reject Team B from pending (pending -> rejected): pending 1 -> 0, approved stays 1
    val afterRejectPendingB =
      com.example.data.model.TurfTournament.computeRegistrationDecision(
        currentApprovedCount = tourAfterApproveA.approvedCount,
        currentPendingCount = tourAfterApproveA.pendingCount,
        currentApprovedNames = tourAfterApproveA.approvedTeamNames,
        maxTeams = tourAfterApproveA.maxTeams,
        teamName = "Real Banjul FC",
        prevStatus = "pending",
        newStatus = "rejected",
      )!!
    assertEquals(1L, afterRejectPendingB.approvedCount)
    assertEquals(0L, afterRejectPendingB.pendingCount)
    assertEquals(listOf("Young Stars FC"), afterRejectPendingB.approvedTeamNames)

    // Reject Team A after approval (approved -> rejected): approved 1 -> 0, pending stays 0, name removed
    val afterRejectApprovedA =
      com.example.data.model.TurfTournament.computeRegistrationDecision(
        currentApprovedCount = afterRejectPendingB.approvedCount,
        currentPendingCount = afterRejectPendingB.pendingCount,
        currentApprovedNames = afterRejectPendingB.approvedTeamNames,
        maxTeams = tourAfterApproveA.maxTeams,
        teamName = "Young Stars FC",
        prevStatus = "approved",
        newStatus = "rejected",
      )!!
    assertEquals(0L, afterRejectApprovedA.approvedCount)
    assertEquals(0L, afterRejectApprovedA.pendingCount)
    assertTrue(afterRejectApprovedA.approvedTeamNames.isEmpty())
    assertEquals("0 of 4 teams", fourTeamTour.copy(approvedCount = afterRejectApprovedA.approvedCount, pendingCount = afterRejectApprovedA.pendingCount).teamsCountLabel())

    // 4. Date range & deadline countdown formatting
    assertTrue(GambianSlotTimeHelper.isValidIsoDate("2026-12-10"))
    assertFalse(GambianSlotTimeHelper.isValidIsoDate("10-12-2026"))
    assertEquals("Dec 10 to Dec 14", GambianSlotTimeHelper.formatTournamentDateRange("2026-12-10", "2026-12-14"))
    assertEquals("Dec 10", GambianSlotTimeHelper.formatTournamentDateRange("2026-12-10", "2026-12-10"))
    assertEquals("Dec 14, 2026", GambianSlotTimeHelper.formatTournamentSingleDate("2026-12-14"))
    assertEquals("Registration closes in 2 days", GambianSlotTimeHelper.formatDeadlineCountdownLabel("2026-12-10", dec8Millis))
    assertEquals("Registration closes tomorrow", GambianSlotTimeHelper.formatDeadlineCountdownLabel("2026-12-09", dec8Millis))
    assertEquals("Registration closes today", GambianSlotTimeHelper.formatDeadlineCountdownLabel("2026-12-08", dec8Millis))
    assertEquals("Open", GambianSlotTimeHelper.tournamentStatusLabel("open"))
  }

  @Test
  fun flexibleAvailability_freeWindowsStartsDurationsAndWholeDalasiPricing_matchSpec() {
    val gmt = GambianSlotTimeHelper.gmtTimeZone
    val fmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).apply { timeZone = gmt }
    val day = "2026-11-20"
    val now1530 = fmt.parse("$day 15:30")!!.time
    val dayStart = GambianSlotTimeHelper.dayStartEpochMillisGmt(day)

    // Open 16:00 to 24:00, busy 17:00-19:00 and 21:00-22:00 -> free 16-17, 19-21, 22-24
    val busy17to19 =
      com.example.data.model.BusyRange(
        id = "r1",
        kind = "player",
        status = "booked",
        startMinute = 17 * 60L,
        endMinute = 19 * 60L,
        startAtMillis = dayStart + 17 * 60 * 60_000L,
        endAtMillis = dayStart + 19 * 60 * 60_000L,
        durationMinutes = 120L,
      )
    val busy21to22 =
      com.example.data.model.BusyRange(
        id = "r2",
        kind = "walk_in",
        status = "booked",
        startMinute = 21 * 60L,
        endMinute = 22 * 60L,
        startAtMillis = dayStart + 21 * 60 * 60_000L,
        endAtMillis = dayStart + 22 * 60 * 60_000L,
        durationMinutes = 60L,
      )

    val free =
      GambianSlotTimeHelper.calculateFreeWindows(
        dateIso = day,
        openTimeRaw = "16:00",
        closeTimeRaw = "24:00",
        activeRanges = listOf(busy17to19, busy21to22),
        nowMillis = now1530,
        trimToNow = true,
      )
    assertEquals(3, free.size)
    assertEquals(listOf(16 * 60 to 17 * 60, 19 * 60 to 21 * 60, 22 * 60 to 24 * 60), free.map { it.startMinute to it.endMinute })

    // Player starts: 30-min steps strictly in future with >= 60m left in window
    val starts = GambianSlotTimeHelper.generatePlayerStartMinutes(day, free, now1530)
    assertEquals(
      listOf(16 * 60, 19 * 60, 19 * 60 + 30, 20 * 60, 22 * 60, 22 * 60 + 30, 23 * 60),
      starts,
    )

    // Mid-window nowMillis trimming (e.g., 19:10 -> first valid player start is 19:30; owner start includes 19:10 + 19:30)
    val now1910 = fmt.parse("$day 19:10")!!.time
    val trimmedFree =
      GambianSlotTimeHelper.calculateFreeWindows(
        dateIso = day,
        openTimeRaw = "16:00",
        closeTimeRaw = "24:00",
        activeRanges = listOf(busy17to19, busy21to22),
        nowMillis = now1910,
        trimToNow = true,
      )
    val trimmedPlayerStarts = GambianSlotTimeHelper.generatePlayerStartMinutes(day, trimmedFree, now1910)
    assertEquals(listOf(19 * 60 + 30, 20 * 60, 22 * 60, 22 * 60 + 30, 23 * 60), trimmedPlayerStarts)

    val ownerStarts =
      GambianSlotTimeHelper.generateOwnerStartMinutes(
        dateIso = day,
        openTimeRaw = "16:00",
        closeTimeRaw = "24:00",
        activeRanges = listOf(busy17to19, busy21to22),
        nowMillis = now1910,
      )
    assertTrue(ownerStarts.contains(19 * 60 + 10))
    assertTrue(ownerStarts.contains(19 * 60 + 30))

    // Duration options capped by window & maxBookingMinutes (or unlimited when 0)
    val durFrom19 =
      GambianSlotTimeHelper.generateDurationOptionsMinutes(
        dateIso = day,
        startMinute = 19 * 60,
        freeWindows = free,
        closeTimeRaw = "24:00",
        maxBookingMinutesRaw = 180L,
      )
    assertEquals(listOf(60, 90, 120), durFrom19) // window 19-21 caps at 120m

    val fullDayFree =
      GambianSlotTimeHelper.calculateFreeWindows(
        dateIso = day,
        openTimeRaw = "16:00",
        closeTimeRaw = "24:00",
        activeRanges = emptyList(),
        nowMillis = now1530,
        trimToNow = true,
      )
    val cappedAt3h =
      GambianSlotTimeHelper.generateDurationOptionsMinutes(day, 16 * 60, fullDayFree, "24:00", 180L)
    assertEquals(listOf(60, 90, 120, 150, 180), cappedAt3h)

    val unlimitedUpToClose =
      GambianSlotTimeHelper.generateDurationOptionsMinutes(day, 21 * 60, fullDayFree, "24:00", 0L)
    assertEquals(listOf(60, 90, 120, 150, 180), unlimitedUpToClose)

    // Whole-dalasi pricing matching firestore.rules int((dur * rate + 30) / 60)
    assertEquals(675L, GambianSlotTimeHelper.calculatePriceDalasi(90, 450L))
    assertEquals(602L, GambianSlotTimeHelper.calculatePriceDalasi(90, 401L))
  }

  @Test
  fun flexibleOverlapAndExtend_enforcesCapOrSingleDelayAndBlocksCascading() {
    val gmt = GambianSlotTimeHelper.gmtTimeZone
    val fmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).apply { timeZone = gmt }
    val day = "2026-11-20"
    val dayStart = GambianSlotTimeHelper.dayStartEpochMillisGmt(day)
    val started1220 = fmt.parse("$day 12:20")!!.time
    val ends1320 = started1220 + 60L * 60_000L

    val next13to14 =
      com.example.data.model.BusyRange(
        id = "b_next",
        kind = "player",
        status = "booked",
        startMinute = 13 * 60L,
        endMinute = 14 * 60L,
        startAtMillis = dayStart + 13 * 60 * 60_000L,
        endAtMillis = dayStart + 14 * 60 * 60_000L,
        durationMinutes = 60L,
      )

    // 1. Single delay allowed when 14:00-15:00 is free
    val singleCheck =
      GambianSlotTimeHelper.inspectFlexibleStartOverlap(
        activeRanges = listOf(next13to14),
        dateIso = day,
        startMillis = started1220,
        durationMillis = 60L * 60_000L,
        closeTimeRaw = "23:00",
        nowMillis = started1220,
      )
    assertTrue(singleCheck.hasCollision)
    assertTrue(singleCheck.canCapBeforeCollision)
    assertEquals("1:00 PM", singleCheck.cappedEndLabel)
    assertTrue(singleCheck.canDelayWithoutCascade)
    assertEquals(ends1320, singleCheck.delayedNextStartMillis)
    assertEquals(ends1320 + 60L * 60_000L, singleCheck.delayedNextEndMillis)

    // 2. Cascading delay blocked when 14:00-15:00 is ALSO booked
    val third14to15 =
      com.example.data.model.BusyRange(
        id = "b_third",
        kind = "player",
        status = "booked",
        startMinute = 14 * 60L,
        endMinute = 15 * 60L,
        startAtMillis = dayStart + 14 * 60 * 60_000L,
        endAtMillis = dayStart + 15 * 60 * 60_000L,
        durationMinutes = 60L,
      )
    val cascadeBlocked =
      GambianSlotTimeHelper.inspectFlexibleStartOverlap(
        activeRanges = listOf(next13to14, third14to15),
        dateIso = day,
        startMillis = started1220,
        durationMillis = 60L * 60_000L,
        closeTimeRaw = "23:00",
        nowMillis = started1220,
      )
    assertTrue(cascadeBlocked.hasCollision)
    assertTrue(cascadeBlocked.canCapBeforeCollision)
    assertFalse(cascadeBlocked.canDelayWithoutCascade)
    assertNotNull(cascadeBlocked.delayBlockedReason)

    // 3. Extend 30m: active 12:20-13:20 with next booking at 13:30-14:30 -> extend proposes 13:50 & offers single delay
    val active1220 =
      com.example.data.model.BusyRange(
        id = "b_active",
        kind = "walk_in",
        status = "in_progress",
        startMinute = 12 * 60L + 20L,
        endMinute = 13 * 60L + 20L,
        startAtMillis = started1220,
        endAtMillis = ends1320,
        durationMinutes = 60L,
        startedAt = Timestamp(Date(started1220)),
        endsAt = Timestamp(Date(ends1320)),
      )
    val next1330 =
      com.example.data.model.BusyRange(
        id = "b_1330",
        kind = "player",
        status = "booked",
        startMinute = 13 * 60L + 30L,
        endMinute = 14 * 60L + 30L,
        startAtMillis = dayStart + (13 * 60 + 30) * 60_000L,
        endAtMillis = dayStart + (14 * 60 + 30) * 60_000L,
        durationMinutes = 60L,
      )
    val extendCheck =
      GambianSlotTimeHelper.checkFlexibleExtendSession(
        activeRanges = listOf(active1220, next1330),
        dateIso = day,
        activeRange = active1220,
        extendMinutes = 30,
        closeTimeRaw = "23:00",
        nowMillis = started1220,
      )
    assertFalse(extendCheck.canExtendDirectly)
    assertNotNull(extendCheck.collisionCheck)
    assertTrue(extendCheck.collisionCheck!!.canDelayWithoutCascade)
    assertEquals("1:50 PM", GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(extendCheck.collisionCheck!!.delayedNextStartMillis!!))

    // 4. Live schedule status when in use 12:20-1:20 PM & 1:20-2:20 PM booked -> Next free 2:20 PM
    val delayedFollow =
      next1330.copy(
        startMinute = 13 * 60L + 20L,
        endMinute = 14 * 60L + 20L,
        startAtMillis = ends1320,
        endAtMillis = ends1320 + 60L * 60_000L,
      )
    val sched =
      com.example.data.model.TurfDaySchedule(
        id = day,
        date = day,
        ranges = mapOf(active1220.id to active1220, delayedFollow.id to delayedFollow),
      )
    val liveStatus =
      GambianSlotTimeHelper.computeLiveStatusFromSchedule(
        openTimeRaw = "12:00",
        closeTimeRaw = "23:00",
        isOpen = true,
        dateIso = day,
        daySchedule = sched,
        nowMillis = started1220,
      )
    assertEquals(com.example.data.catalog.LiveTurfBadgeState.IN_USE, liveStatus.state)
    assertEquals("Until 1:20 PM", liveStatus.primaryDetail)
    assertEquals("Next free: 2:20 PM", liveStatus.secondaryDetail)
  }

  @Test
  fun todayTimeline_at920PmGmt_excludesMorningFreeAndTrimsNowTo1Hr40Min() {
    val gmt = GambianSlotTimeHelper.gmtTimeZone
    val fmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).apply { timeZone = gmt }
    val today = "2026-11-20"
    val tomorrow = "2026-11-21"
    val now2120 = fmt.parse("$today 21:20")!!.time // 9:20 PM GMT
    val dayStart = GambianSlotTimeHelper.dayStartEpochMillisGmt(today)

    // Busy booking 11:00 AM – 5:00 PM leaves 8:00 AM – 11:00 AM earlier in the day
    val busy11to17 =
      com.example.data.model.BusyRange(
        id = "b_morning",
        kind = "player",
        status = "booked",
        startMinute = 11 * 60L,
        endMinute = 17 * 60L,
        startAtMillis = dayStart + 11 * 60 * 60_000L,
        endAtMillis = dayStart + 17 * 60 * 60_000L,
        durationMinutes = 360L,
      )

    var fakeMonotonic = 50_000L
    try {
      com.example.data.catalog.ServerClock.setForTest(monotonic = { fakeMonotonic })
      com.example.data.catalog.ServerClock.sync(serverEpochMillis = now2120, monotonicAtSampleMillis = fakeMonotonic)

      // 1. Player timeline at 9:20 PM GMT: 8:00 AM - 11:00 AM is NOT shown as free; Now -> 11:00 PM is 1 hr 40 min
      val playerTimeline =
        GambianSlotTimeHelper.buildFlexibleDayTimeline(
          dateIso = today,
          openTimeRaw = "08:00",
          closeTimeRaw = "23:00",
          activeRanges = listOf(busy11to17),
          nowMillis = com.example.data.catalog.ServerClock.nowMillis(),
          isOpen = true,
          includePassedBusy = false,
        )
      assertEquals(com.example.data.catalog.DayOpenPhase.OPEN_NOW_TODAY, playerTimeline.phase)
      assertEquals("9:20 PM", playerTimeline.nowTime12)
      assertFalse(
        "8:00 AM to 11:00 AM must never appear as free at 9:20 PM",
        playerTimeline.entries.any { it.isFreeWindow && it.startTime == "08:00" },
      )
      assertEquals(1, playerTimeline.entries.size)
      val nowEntry = playerTimeline.entries.single()
      assertTrue(nowEntry.isFreeWindow)
      assertTrue(nowEntry.startsAtNow)
      assertEquals("23:00", nowEntry.endTime)
      assertEquals(100, nowEntry.durationMinutes)
      assertEquals("1 hr 40 min", GambianSlotTimeHelper.formatTimelineDurationLabel(nowEntry.durationMinutes))

      // 2. Owner timeline includes passed busy range greyed as "passed", still zero passed free windows
      val ownerTimeline =
        GambianSlotTimeHelper.buildFlexibleDayTimeline(
          dateIso = today,
          openTimeRaw = "08:00",
          closeTimeRaw = "23:00",
          activeRanges = listOf(busy11to17),
          nowMillis = com.example.data.catalog.ServerClock.nowMillis(),
          isOpen = true,
          includePassedBusy = true,
        )
      assertFalse(ownerTimeline.entries.any { it.isFreeWindow && it.startTime == "08:00" })
      val passedBusy = ownerTimeline.entries.first { it.id == "b_morning" }
      assertTrue(passedBusy.isPassed)
      assertEquals("passed", passedBusy.status)
      assertFalse(passedBusy.isFreeWindow)

      // 3. Advancing server clock by 1 minute updates Now -> 11:00 PM to 1 hr 39 min
      fakeMonotonic += 60_000L
      val nextMinTimeline =
        GambianSlotTimeHelper.buildFlexibleDayTimeline(
          dateIso = today,
          openTimeRaw = "08:00",
          closeTimeRaw = "23:00",
          activeRanges = listOf(busy11to17),
          nowMillis = com.example.data.catalog.ServerClock.nowMillis(),
          isOpen = true,
          includePassedBusy = false,
        )
      assertEquals(99, nextMinTimeline.entries.single().durationMinutes)
      assertEquals(
        "1 hr 39 min",
        GambianSlotTimeHelper.formatTimelineDurationLabel(nextMinTimeline.entries.single().durationMinutes),
      )

      // 4. Running session 9:00 PM - 10:00 PM shows as current in_progress, next free starts at 10:00 PM
      val running21to22 =
        com.example.data.model.BusyRange(
          id = "b_live",
          kind = "walk_in",
          status = "in_progress",
          startMinute = 21 * 60L,
          endMinute = 22 * 60L,
          startAtMillis = dayStart + 21 * 60 * 60_000L,
          endAtMillis = dayStart + 22 * 60 * 60_000L,
          durationMinutes = 60L,
          startedAt = Timestamp(Date(dayStart + 21 * 60 * 60_000L)),
          endsAt = Timestamp(Date(dayStart + 22 * 60 * 60_000L)),
        )
      val duringSession =
        GambianSlotTimeHelper.buildFlexibleDayTimeline(
          dateIso = today,
          openTimeRaw = "08:00",
          closeTimeRaw = "23:00",
          activeRanges = listOf(running21to22),
          nowMillis = now2120,
          isOpen = true,
          includePassedBusy = false,
        )
      assertEquals(2, duringSession.entries.size)
      assertEquals("in_progress", duringSession.entries[0].status)
      assertTrue(duringSession.entries[0].isCurrent)
      assertTrue(duringSession.entries[1].isFreeWindow)
      assertFalse(duringSession.entries[1].startsAtNow)
      assertEquals("22:00", duringSession.entries[1].startTime)
      assertEquals("23:00", duringSession.entries[1].endTime)

      // 5. Before opening (6:30 AM GMT): says "Opens at 8:00 AM" and shows today's windows
      val now0630 = fmt.parse("$today 06:30")!!.time
      val beforeOpen =
        GambianSlotTimeHelper.buildFlexibleDayTimeline(
          dateIso = today,
          openTimeRaw = "08:00",
          closeTimeRaw = "23:00",
          activeRanges = listOf(busy11to17),
          nowMillis = now0630,
          isOpen = true,
          includePassedBusy = false,
        )
      assertEquals(com.example.data.catalog.DayOpenPhase.BEFORE_OPEN_TODAY, beforeOpen.phase)
      assertEquals("Opens at 8:00 AM", beforeOpen.statusBannerText)
      assertEquals(listOf("08:00", "17:00"), beforeOpen.entries.filter { it.isFreeWindow }.map { it.startTime })

      val beforeOpenLive =
        GambianSlotTimeHelper.computeLiveStatusFromSchedule(
          openTimeRaw = "08:00",
          closeTimeRaw = "23:00",
          isOpen = true,
          dateIso = today,
          daySchedule = null,
          nowMillis = now0630,
        )
      assertEquals(com.example.data.catalog.LiveTurfBadgeState.CLOSED, beforeOpenLive.state)
      assertEquals("Opens at 8:00 AM", beforeOpenLive.primaryDetail)

      // 6. Closed for the day (11:15 PM GMT): shows "Closed for today" and zero free windows
      val now2315 = fmt.parse("$today 23:15")!!.time
      val closedToday =
        GambianSlotTimeHelper.buildFlexibleDayTimeline(
          dateIso = today,
          openTimeRaw = "08:00",
          closeTimeRaw = "23:00",
          activeRanges = listOf(busy11to17),
          nowMillis = now2315,
          isOpen = true,
          includePassedBusy = false,
        )
      assertEquals(com.example.data.catalog.DayOpenPhase.CLOSED_FOR_TODAY, closedToday.phase)
      assertEquals("Closed for today", closedToday.statusBannerText)
      assertTrue(closedToday.entries.none { it.isFreeWindow })

      val closedTodayLive =
        GambianSlotTimeHelper.computeLiveStatusFromSchedule(
          openTimeRaw = "08:00",
          closeTimeRaw = "23:00",
          isOpen = true,
          dateIso = today,
          daySchedule = null,
          nowMillis = now2315,
        )
      assertEquals(com.example.data.catalog.LiveTurfBadgeState.CLOSED, closedTodayLive.state)
      assertEquals("Closed for today", closedTodayLive.primaryDetail)

      // 7. Future date (tomorrow): shows full day 8:00 AM to 11:00 PM
      val tomorrowTimeline =
        GambianSlotTimeHelper.buildFlexibleDayTimeline(
          dateIso = tomorrow,
          openTimeRaw = "08:00",
          closeTimeRaw = "23:00",
          activeRanges = emptyList(),
          nowMillis = now2120,
          isOpen = true,
          includePassedBusy = false,
        )
      assertEquals(com.example.data.catalog.DayOpenPhase.FUTURE_OR_FULL_DAY, tomorrowTimeline.phase)
      assertEquals(1, tomorrowTimeline.entries.size)
      assertEquals("08:00", tomorrowTimeline.entries.single().startTime)
      assertEquals("23:00", tomorrowTimeline.entries.single().endTime)
      assertFalse(tomorrowTimeline.entries.single().startsAtNow)

      // 8. Placeholder 4.9 rating is hidden until real reviews exist
      val venue = com.example.data.model.TurfListing(id = "t1", name = "Test Turf").toTurfVenue()
      assertEquals(0.0, venue.rating, 0.0)
      assertEquals("Verified venue", venue.reviewCountLabel)
    } finally {
      com.example.data.catalog.ServerClock.resetForTest()
    }
  }

  @Test
  fun challengeMergedFeed_filtersPastOpenAndSortsSoonestOpenThenOngoingThenCompleted() {
    val gmt = GambianSlotTimeHelper.gmtTimeZone
    val fmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).apply { timeZone = gmt }
    val nowMillis = fmt.parse("2026-11-27 14:00")!!.time

    val cPastOpen =
      com.example.data.model.Challenge(
        id = "c_past",
        hostTeamName = "Past FC",
        status = "open",
        scheduledAtMillis = fmt.parse("2026-11-27 12:00")!!.time,
      )
    val cAcceptedRecent =
      com.example.data.model.Challenge(
        id = "c_acc_recent",
        hostTeamName = "Accepted FC",
        acceptedTeamName = "Real Banjul FC",
        status = "accepted",
        acceptedAt = com.google.firebase.Timestamp(java.util.Date(nowMillis - 2 * 60_000L)),
        scheduledAtMillis = fmt.parse("2026-11-27 16:00")!!.time,
      )
    val cAcceptedExpired =
      com.example.data.model.Challenge(
        id = "c_acc_expired",
        hostTeamName = "Old Accepted FC",
        acceptedTeamName = "Hawks FC",
        status = "accepted",
        acceptedAt = com.google.firebase.Timestamp(java.util.Date(nowMillis - 301_000L)),
        scheduledAtMillis = fmt.parse("2026-11-27 17:00")!!.time,
      )
    val cSoon =
      com.example.data.model.Challenge(
        id = "c_soon",
        hostTeamName = "Young Stars FC",
        area = "Serrekunda",
        whereType = "turf",
        turfName = "Paradise Turf",
        status = "open",
        scheduledAtMillis = fmt.parse("2026-11-27 18:00")!!.time,
      )
    val cLater =
      com.example.data.model.Challenge(
        id = "c_later",
        hostTeamName = "Bakau United",
        area = "Bakau",
        whereType = "area",
        status = "open",
        scheduledAtMillis = fmt.parse("2026-11-29 20:00")!!.time,
      )

    val tOpenMid =
      com.example.data.model.TurfTournament(
        id = "t_open",
        name = "Banjul Open Cup",
        turfName = "Box Bar Turf",
        turfArea = "Banjul",
        startDate = "2026-11-28",
        endDate = "2026-12-01",
        registrationDeadline = "2026-11-28",
        status = "open",
      )
    val tOngoing =
      com.example.data.model.TurfTournament(
        id = "t_ongoing",
        name = "Serrekunda League",
        turfName = "Gambia Sports Arena",
        turfArea = "Serrekunda",
        startDate = "2026-11-25",
        endDate = "2026-11-30",
        status = "ongoing",
      )
    val tCompleted =
      com.example.data.model.TurfTournament(
        id = "t_done",
        name = "Coast Trophy",
        turfName = "Coastal Turf",
        turfArea = "Fajara",
        startDate = "2026-11-10",
        endDate = "2026-11-15",
        status = "completed",
      )

    val allFeed =
      com.example.ui.screens.buildMergedTournamentsAndChallengesFeed(
        tournaments = listOf(tCompleted, tOngoing, tOpenMid),
        challenges = listOf(cPastOpen, cAcceptedExpired, cAcceptedRecent, cLater, cSoon),
        filter = "All",
        searchQuery = "",
        nowMillis = nowMillis,
      )
    assertEquals(
      listOf(
        "challenge_c_acc_recent",
        "challenge_c_soon",
        "tournament_t_open",
        "challenge_c_later",
        "tournament_t_ongoing",
        "tournament_t_done",
      ),
      allFeed.map { it.key },
    )

    // After 5 minutes have elapsed for cAcceptedRecent, it leaves the feed automatically
    val afterFiveMinutes = nowMillis + 4 * 60_000L
    val feedAfter5Min =
      com.example.ui.screens.buildMergedTournamentsAndChallengesFeed(
        tournaments = emptyList(),
        challenges = listOf(cAcceptedRecent, cSoon),
        filter = "Challenges",
        searchQuery = "",
        nowMillis = afterFiveMinutes,
      )
    assertEquals(listOf("challenge_c_soon"), feedAfter5Min.map { it.key })

    val challengesOnly =
      com.example.ui.screens.buildMergedTournamentsAndChallengesFeed(
        tournaments = listOf(tCompleted, tOngoing, tOpenMid),
        challenges = listOf(cPastOpen, cAcceptedExpired, cAcceptedRecent, cLater, cSoon),
        filter = "Challenges",
        searchQuery = "Paradise",
        nowMillis = nowMillis,
      )
    assertEquals(listOf("challenge_c_soon"), challengesOnly.map { it.key })

    val searchByAcceptedTeam =
      com.example.ui.screens.buildMergedTournamentsAndChallengesFeed(
        tournaments = emptyList(),
        challenges = listOf(cAcceptedRecent, cAcceptedExpired, cSoon),
        filter = "Challenges",
        searchQuery = "Real Banjul",
        nowMillis = nowMillis,
      )
    assertEquals(listOf("challenge_c_acc_recent"), searchByAcceptedTeam.map { it.key })

    val tournamentsOnly =
      com.example.ui.screens.buildMergedTournamentsAndChallengesFeed(
        tournaments = listOf(tCompleted, tOngoing, tOpenMid),
        challenges = listOf(cSoon, cAcceptedRecent),
        filter = "Tournaments",
        searchQuery = "",
        nowMillis = nowMillis,
      )
    assertEquals(listOf("tournament_t_open", "tournament_t_ongoing", "tournament_t_done"), tournamentsOnly.map { it.key })
  }

  @Test
  fun challengeTimeOptionsAndFeeRuleLabels_enforce30DayWindowAndCleanWording() {
    val gmt = GambianSlotTimeHelper.gmtTimeZone
    val fmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).apply { timeZone = gmt }
    val nowMillis = fmt.parse("2026-11-27 14:15")!!.time

    val thirtyDays = GambianSlotTimeHelper.nextThirtyDaysGmt(nowMillis)
    assertEquals(30, thirtyDays.size)
    assertEquals("Today", thirtyDays.first().primaryLabel)
    assertEquals("Tomorrow", thirtyDays[1].primaryLabel)

    val todayOptions = GambianSlotTimeHelper.challengeTimeOptionsForDateGmt("2026-11-27", nowMillis)
    assertTrue(todayOptions.all { it.epochMillis > nowMillis + 60_000L })
    assertEquals("14:30", GambianSlotTimeHelper.minutesToHhMm(todayOptions.first().minuteOfDay))

    // Day +30 exact upper boundary check
    val day31 = "2026-12-28"
    val overLimitOptions = GambianSlotTimeHelper.challengeTimeOptionsForDateGmt(day31, nowMillis)
    assertTrue(overLimitOptions.isEmpty())

    val cLoser = com.example.data.model.Challenge(feeRule = "loser_pays")
    val cSplit = com.example.data.model.Challenge(feeRule = "split")
    val cHost = com.example.data.model.Challenge(feeRule = "host_pays")
    val labels = listOf(cLoser.feeRuleLabel(), cSplit.feeRuleLabel(), cHost.feeRuleLabel())
    assertEquals(listOf("Loser pays the pitch", "Split the pitch", "Host pays"), labels)
    val forbidden = listOf("stake", "bet", "wager", "payout")
    labels.forEach { label ->
      forbidden.forEach { bad ->
        assertFalse("Fee rule label '$label' must not contain '$bad'", label.contains(bad, ignoreCase = true))
      }
    }
  }

  @Test
  fun knockoutTournamentEngine_generatesValidBracketsAndByeAdvancesFor2To16Teams() {
    val engine = com.example.data.catalog.KnockoutTournamentEngine

    // 1. 2 teams -> 1 Final directly
    val b2 = engine.generateKnockoutBracket(listOf("Team A", "Team B"))
    assertEquals(1, b2.size)
    assertEquals("r1_m1", b2.single().id)
    assertEquals(1, b2.single().round)
    assertEquals("Final", engine.roundTitle(1, 1))
    assertNull(b2.single().nextMatchId)
    assertNull(b2.single().slot)

    // 2. 3 teams -> bracketSize 4 (2 Semi-finals + 1 Final), 1 BYE match auto-completed & advancing to r2_m1 away
    val b3 = engine.generateKnockoutBracket(listOf("Team A", "Team B", "Team C"))
    assertEquals(3, b3.size)
    val r1m1_3 = b3.first { it.id == "r1_m1" }
    val r1m2_3 = b3.first { it.id == "r1_m2" }
    val final_3 = b3.first { it.id == "r2_m1" }
    assertEquals("scheduled", r1m1_3.status)
    assertEquals("r2_m1", r1m1_3.nextMatchId)
    assertEquals("home", r1m1_3.slot)
    assertEquals(engine.BYE_LABEL, r1m2_3.awayTeam)
    assertEquals("completed", r1m2_3.status)
    assertEquals("Team B", r1m2_3.winner)
    assertEquals("r2_m1", r1m2_3.nextMatchId)
    assertEquals("away", r1m2_3.slot)
    assertEquals("Winner SF 1", final_3.homeTeam)
    assertEquals("Team B", final_3.awayTeam)

    // 3. 4 teams -> 2 SF + 1 Final, no BYEs
    val b4 = engine.generateKnockoutBracket(listOf("T1", "T2", "T3", "T4"))
    assertEquals(3, b4.size)
    assertTrue(b4.none { it.awayTeam == engine.BYE_LABEL || it.homeTeam == engine.BYE_LABEL })
    assertEquals("Semi-finals", engine.roundTitle(1, 2))
    assertEquals("Final", engine.roundTitle(2, 2))

    // 4. 6 teams -> bracketSize 8 (4 QF + 2 SF + 1 Final = 7 matches), 2 BYEs auto-advancing cleanly, zero BYE vs BYE
    val b6 = engine.generateKnockoutBracket(listOf("T1", "T2", "T3", "T4", "T5", "T6"))
    assertEquals(7, b6.size)
    val qf6 = b6.filter { it.round == 1 }
    val sf6 = b6.filter { it.round == 2 }
    assertEquals(4, qf6.size)
    assertEquals(2, sf6.size)
    assertTrue(qf6.none { it.homeTeam == engine.BYE_LABEL })
    assertEquals(2, qf6.count { it.awayTeam == engine.BYE_LABEL && it.status == "completed" })
    assertEquals("Winner QF 1", sf6[0].homeTeam)
    assertEquals("Winner QF 2", sf6[0].awayTeam)
    assertEquals("T3", sf6[1].homeTeam)
    assertEquals("T4", sf6[1].awayTeam)

    // 5. 8 teams -> 4 QF + 2 SF + 1 Final = 7 matches
    val b8 = engine.generateKnockoutBracket((1..8).map { "Club $it" })
    assertEquals(7, b8.size)
    assertEquals("Quarter-finals", engine.roundTitle(1, 3))
    assertEquals("Semi-finals", engine.roundTitle(2, 3))
    assertEquals("Final", engine.roundTitle(3, 3))

    // 6. 16 teams -> 8 R16 + 4 QF + 2 SF + 1 Final = 15 matches
    val b16 = engine.generateKnockoutBracket((1..16).map { "FC $it" })
    assertEquals(15, b16.size)
    assertEquals("Round of 16", engine.roundTitle(1, 4))
    assertEquals("Quarter-finals", engine.roundTitle(2, 4))
    assertEquals("Semi-finals", engine.roundTitle(3, 4))
    assertEquals("Final", engine.roundTitle(4, 4))
  }

  @Test
  fun leagueAndGroupEngine_roundRobinStandingsTiesAndCrossGroupKnockout_behaveAsExpected() {
    val gEngine = com.example.data.catalog.LeagueAndGroupEngine
    val koEngine = com.example.data.catalog.KnockoutTournamentEngine

    // 1. Setup validation: min 3 per group, min advancePerGroup + 1, totalQualifiers >= 2
    assertFalse(gEngine.validateGroupsKnockoutSetup(approvedTeamCount = 4, groupCount = 1, advancePerGroup = 1).isValid)
    assertFalse(gEngine.validateGroupsKnockoutSetup(approvedTeamCount = 3, groupCount = 1, advancePerGroup = 3).isValid) // needs 3+1=4
    assertTrue(gEngine.validateGroupsKnockoutSetup(approvedTeamCount = 4, groupCount = 1, advancePerGroup = 3).isValid)
    assertFalse(gEngine.validateGroupsKnockoutSetup(approvedTeamCount = 5, groupCount = 2, advancePerGroup = 2).isValid) // needs 6
    assertTrue(gEngine.validateGroupsKnockoutSetup(approvedTeamCount = 6, groupCount = 2, advancePerGroup = 2).isValid)
    assertFalse(gEngine.validateGroupsKnockoutSetup(approvedTeamCount = 6, groupCount = 2, advancePerGroup = 3).isValid) // needs 8
    assertTrue(gEngine.validateGroupsKnockoutSetup(approvedTeamCount = 8, groupCount = 2, advancePerGroup = 3).isValid)
    assertTrue(gEngine.validateGroupsKnockoutSetup(approvedTeamCount = 16, groupCount = 4, advancePerGroup = 3).isValid)

    // 2. Round-robin schedule (odd 5 teams -> 5 matchdays, 10 matches; even 16 teams -> 15 matchdays, 120 matches)
    val rr5 = gEngine.generateRoundRobinMatches(listOf("T1", "T2", "T3", "T4", "T5"), stage = "league")
    assertEquals(10, rr5.size)
    assertEquals(5, rr5.mapNotNull { it.matchday }.distinct().size)

    val rr16 = gEngine.generateRoundRobinMatches((1..16).map { "Team $it" }, stage = "league")
    assertEquals(120, rr16.size)
    assertEquals(15, rr16.mapNotNull { it.matchday }.distinct().size)
    // Every pair plays exactly once
    val pairs16 = rr16.map { setOf(it.homeTeam, it.awayTeam) }.toSet()
    assertEquals(120, pairs16.size)

    // 3. Standings math: Win 3, Draw 1, Loss 0, Walkover 3-0; Pts -> GD -> GF sorting + cutoff tie detection
    val teams = listOf("Alpha", "Bravo", "Charlie", "Delta")
    val matches =
      listOf(
        com.example.data.model.TournamentMatch(
          id = "m1",
          stage = "group",
          group = "A",
          homeTeam = "Alpha",
          awayTeam = "Bravo",
          status = "completed",
          homeScore = 2L,
          awayScore = 0L,
          winner = "Alpha",
        ),
        com.example.data.model.TournamentMatch(
          id = "m2",
          stage = "group",
          group = "A",
          homeTeam = "Charlie",
          awayTeam = "Delta",
          status = "completed",
          homeScore = 1L,
          awayScore = 1L,
          winner = null,
        ),
        com.example.data.model.TournamentMatch(
          id = "m3",
          stage = "group",
          group = "A",
          homeTeam = "Bravo",
          awayTeam = "Delta",
          status = "completed",
          homeScore = 3L,
          awayScore = 0L,
          walkover = true,
          winner = "Bravo",
        ),
        com.example.data.model.TournamentMatch(
          id = "m4",
          stage = "group",
          group = "A",
          homeTeam = "Charlie",
          awayTeam = "Alpha",
          status = "completed",
          homeScore = 2L,
          awayScore = 0L,
          winner = "Charlie",
        ),
      )
    val table = gEngine.computeStandings(teams, matches, groupKey = "A")
    // Charlie: W1 D1 = 4 pts, GF 3, GA 1, GD +2
    // Alpha: W1 L1 = 3 pts, GF 2, GA 2, GD 0
    // Bravo: W1 L1 = 3 pts, GF 3, GA 2, GD +1 -> Bravo above Alpha on GD!
    // Delta: D1 L1 = 1 pt, GF 1, GA 4, GD -3
    assertEquals(listOf("Charlie", "Bravo", "Alpha", "Delta"), table.map { it.teamName })
    assertEquals(4, table[0].points)
    assertEquals(1, table[1].goalDifference)
    // No tie at cutoff 2 (Bravo 3/+1 vs Alpha 3/0)
    assertNull(gEngine.detectCutoffTie(table, cutoff = 2, scopeLabel = "Group A", groupKey = "A"))

    // Create exact tie on Pts, GD, GF between Bravo and Alpha at cutoff 2 -> owner must resolve
    val tiedTeams = listOf("Charlie", "Bravo", "Alpha", "Delta")
    val tiedMatches =
      listOf(
        com.example.data.model.TournamentMatch(id = "t1", stage = "group", group = "A", homeTeam = "Charlie", awayTeam = "Delta", status = "completed", homeScore = 2L, awayScore = 0L, winner = "Charlie"),
        com.example.data.model.TournamentMatch(id = "t2", stage = "group", group = "A", homeTeam = "Bravo", awayTeam = "Alpha", status = "completed", homeScore = 1L, awayScore = 1L, winner = null),
      )
    val tiedTable = gEngine.computeStandings(tiedTeams, tiedMatches, groupKey = "A")
    val tiePrompt = gEngine.detectCutoffTie(tiedTable, cutoff = 2, scopeLabel = "Group A", groupKey = "A")
    assertNotNull(tiePrompt)
    assertEquals(1, tiePrompt!!.slotsToPick)
    assertEquals(listOf("Charlie"), tiePrompt.lockedQualified.map { it.teamName })
    assertEquals(setOf("Alpha", "Bravo"), tiePrompt.tiedCandidates.map { it.teamName }.toSet())

    // 4. Cross-group & top-seed BYE pairings
    // 4a. 1 group, top 3 -> 1st gets BYE to Final, 2nd plays 3rd
    val ko1x3 = gEngine.generateKnockoutFromQualifiers(mapOf("A" to listOf("A1", "A2", "A3")))
    assertEquals(3, ko1x3.size)
    val sf1 = ko1x3.first { it.id == "ko_r1_m1" }
    val sfBye = ko1x3.first { it.id == "ko_r1_m2" }
    val final1x3 = ko1x3.first { it.id == "ko_r2_m1" }
    assertEquals("A2", sf1.homeTeam)
    assertEquals("A3", sf1.awayTeam)
    assertEquals("A1", sfBye.homeTeam)
    assertEquals(koEngine.BYE_LABEL, sfBye.awayTeam)
    assertEquals("completed", sfBye.status)
    assertEquals("A1", final1x3.awayTeam)

    // 4b. 2 groups, top 2 -> A1 vs B2, B1 vs A2 (never same group)
    val ko2x2 = gEngine.generateKnockoutFromQualifiers(mapOf("A" to listOf("A1", "A2"), "B" to listOf("B1", "B2")))
    assertEquals(3, ko2x2.size)
    assertEquals("A1" to "B2", ko2x2[0].homeTeam to ko2x2[0].awayTeam)
    assertEquals("B1" to "A2", ko2x2[1].homeTeam to ko2x2[1].awayTeam)

    // 4c. 2 groups, top 3 -> A1 and B1 get Round 1 BYEs; A2 vs B3 and B2 vs A3
    val ko2x3 = gEngine.generateKnockoutFromQualifiers(mapOf("A" to listOf("A1", "A2", "A3"), "B" to listOf("B1", "B2", "B3")))
    assertEquals(7, ko2x3.size)
    val byes2x3 = ko2x3.filter { it.round == 1 && it.awayTeam == koEngine.BYE_LABEL }
    assertEquals(setOf("A1", "B1"), byes2x3.map { it.homeTeam }.toSet())
    val realQf2x3 = ko2x3.filter { it.round == 1 && it.awayTeam != koEngine.BYE_LABEL }
    assertTrue(realQf2x3.all { it.homeTeam.first() != it.awayTeam.first() })

    // 4d. 4 groups, top 2 -> A1 vs B2, C1 vs D2, B1 vs A2, D1 vs C2
    val ko4x2 =
      gEngine.generateKnockoutFromQualifiers(
        mapOf(
          "A" to listOf("A1", "A2"),
          "B" to listOf("B1", "B2"),
          "C" to listOf("C1", "C2"),
          "D" to listOf("D1", "D2"),
        )
      )
    assertEquals(7, ko4x2.size)
    val r1_4x2 = ko4x2.filter { it.round == 1 }
    assertTrue(r1_4x2.all { it.homeTeam.first() != it.awayTeam.first() })

    // 4e. 4 groups, top 3 -> all 4 winners (A1, B1, C1, D1) get BYEs; remaining 8 cross-group
    val ko4x3 =
      gEngine.generateKnockoutFromQualifiers(
        mapOf(
          "A" to listOf("A1", "A2", "A3"),
          "B" to listOf("B1", "B2", "B3"),
          "C" to listOf("C1", "C2", "C3"),
          "D" to listOf("D1", "D2", "D3"),
        )
      )
    assertEquals(15, ko4x3.size)
    val byes4x3 = ko4x3.filter { it.round == 1 && it.awayTeam == koEngine.BYE_LABEL }
    assertEquals(setOf("A1", "B1", "C1", "D1"), byes4x3.map { it.homeTeam }.toSet())
    val realR16 = ko4x3.filter { it.round == 1 && it.awayTeam != koEngine.BYE_LABEL }
    assertTrue(realR16.all { it.homeTeam.first() != it.awayTeam.first() })

    // 5. Paid pre-check helper
    val regs =
      listOf(
        com.example.data.model.TeamTournamentRegistration(teamName = "Paid FC", status = "approved", paid = true),
        com.example.data.model.TeamTournamentRegistration(teamName = "Unpaid FC", status = "approved", paid = false),
        com.example.data.model.TeamTournamentRegistration(teamName = "Pending FC", status = "pending", paid = false),
      )
    assertEquals(listOf("Unpaid FC"), gEngine.findUnpaidApprovedTeams(regs))
  }

  @Test
  fun step3bMatchEvaluationAndMultiGroupQualifierResolution_behaveAsExpected() {
    val gEngine = com.example.data.catalog.LeagueAndGroupEngine

    // 1. Walkover always locks score to 3-0 regardless of numeric inputs
    val woHome =
      gEngine.evaluateMatchResult(
        homeTeam = "Young Stars",
        awayTeam = "Hawks",
        stage = "group",
        homeScore = 1,
        awayScore = 4,
        decidedOnPenalties = false,
        penaltyWinner = null,
        walkoverWinner = "Young Stars",
      )
    assertTrue(woHome.walkover)
    assertEquals(3, woHome.homeScore)
    assertEquals(0, woHome.awayScore)
    assertEquals("Young Stars", woHome.winner)
    assertFalse(woHome.decidedOnPenalties)

    val woAway =
      gEngine.evaluateMatchResult(
        homeTeam = "Young Stars",
        awayTeam = "Hawks",
        stage = "knockout",
        homeScore = 0,
        awayScore = 0,
        decidedOnPenalties = false,
        penaltyWinner = null,
        walkoverWinner = "Hawks",
      )
    assertTrue(woAway.walkover)
    assertEquals(0, woAway.homeScore)
    assertEquals(3, woAway.awayScore)
    assertEquals("Hawks", woAway.winner)

    // 2. Group/league draws keep winner null and reject penalties
    val grpDraw =
      gEngine.evaluateMatchResult(
        homeTeam = "Young Stars",
        awayTeam = "Hawks",
        stage = "group",
        homeScore = 2,
        awayScore = 2,
        decidedOnPenalties = false,
        penaltyWinner = null,
        walkoverWinner = null,
      )
    assertNull(grpDraw.winner)
    assertFalse(grpDraw.decidedOnPenalties)

    val grpPenRejected =
      runCatching {
        gEngine.evaluateMatchResult(
          homeTeam = "Young Stars",
          awayTeam = "Hawks",
          stage = "league",
          homeScore = 1,
          awayScore = 1,
          decidedOnPenalties = true,
          penaltyWinner = "Young Stars",
          walkoverWinner = null,
        )
      }
    assertTrue(grpPenRejected.isFailure)

    // 3. Knockout draw REQUIRES penalties and advances penaltyWinner
    val koDrawNeedsPen =
      runCatching {
        gEngine.evaluateMatchResult(
          homeTeam = "Young Stars",
          awayTeam = "Hawks",
          stage = "knockout",
          homeScore = 1,
          awayScore = 1,
          decidedOnPenalties = false,
          penaltyWinner = null,
          walkoverWinner = null,
        )
      }
    assertTrue(koDrawNeedsPen.isFailure)

    val koPenWin =
      gEngine.evaluateMatchResult(
        homeTeam = "Young Stars",
        awayTeam = "Hawks",
        stage = "knockout",
        homeScore = 1,
        awayScore = 1,
        decidedOnPenalties = true,
        penaltyWinner = "Hawks",
        walkoverWinner = null,
      )
    assertTrue(koPenWin.decidedOnPenalties)
    assertEquals("Hawks", koPenWin.penaltyWinner)
    assertEquals("Hawks", koPenWin.winner)

    // 4. Multi-group cutoff ties & qualifier resolution
    val groups =
      mapOf(
        "A" to listOf("A_Top", "A_Tie1", "A_Tie2"),
        "B" to listOf("B1", "B2", "B3"),
      )
    val groupMatches =
      listOf(
        // Group A: A_Top beats both? Actually let's make A_Top beat both (6 pts), A_Tie1 vs A_Tie2 1-1 draw + identical losses 0-2 -> exact tie!
        com.example.data.model.TournamentMatch(
          id = "ga1", stage = "group", group = "A", homeTeam = "A_Top", awayTeam = "A_Tie1",
          status = "completed", homeScore = 2, awayScore = 0, winner = "A_Top",
        ),
        com.example.data.model.TournamentMatch(
          id = "ga2", stage = "group", group = "A", homeTeam = "A_Top", awayTeam = "A_Tie2",
          status = "completed", homeScore = 2, awayScore = 0, winner = "A_Top",
        ),
        com.example.data.model.TournamentMatch(
          id = "ga3", stage = "group", group = "A", homeTeam = "A_Tie1", awayTeam = "A_Tie2",
          status = "completed", homeScore = 1, awayScore = 1, winner = null,
        ),
        // Group B: clean ordering B1 > B2 > B3
        com.example.data.model.TournamentMatch(
          id = "gb1", stage = "group", group = "B", homeTeam = "B1", awayTeam = "B2",
          status = "completed", homeScore = 1, awayScore = 0, winner = "B1",
        ),
        com.example.data.model.TournamentMatch(
          id = "gb2", stage = "group", group = "B", homeTeam = "B1", awayTeam = "B3",
          status = "completed", homeScore = 2, awayScore = 0, winner = "B1",
        ),
        com.example.data.model.TournamentMatch(
          id = "gb3", stage = "group", group = "B", homeTeam = "B2", awayTeam = "B3",
          status = "completed", homeScore = 3, awayScore = 0, walkover = true, winner = "B2",
        ),
      )

    val allStandings = gEngine.computeAllGroupStandings(groups, groupMatches)
    val ties = gEngine.detectAllGroupCutoffTies(allStandings, advancePerGroup = 2)
    assertEquals(1, ties.size)
    assertEquals("A", ties.single().groupKey)

    // Resolving without A decision fails; resolving with A decision succeeds and feeds cross-group bracket
    assertTrue(
      runCatching {
        gEngine.resolveQualifiersWithTieDecisions(allStandings, 2, emptyMap())
      }.isFailure
    )
    val resolvedQualifiers =
      gEngine.resolveQualifiersWithTieDecisions(
        standingsByGroup = allStandings,
        advancePerGroup = 2,
        tieDecisions = mapOf("A" to listOf("A_Tie2")),
      )
    assertEquals(listOf("A_Top", "A_Tie2"), resolvedQualifiers["A"])
    assertEquals(listOf("B1", "B2"), resolvedQualifiers["B"])

    val koBracket = gEngine.generateKnockoutFromQualifiers(resolvedQualifiers)
    assertEquals(3, koBracket.size)
    assertEquals("A_Top", koBracket[0].homeTeam)
    assertEquals("B2", koBracket[0].awayTeam)
    assertEquals("B1", koBracket[1].homeTeam)
    assertEquals("A_Tie2", koBracket[1].awayTeam)
  }

  @Test
  fun openingHours_bandsOvernightClosing24x7AndOutOfHoursBookingWarnings() {
    val gmt = GambianSlotTimeHelper.gmtTimeZone
    val fmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).apply { timeZone = gmt }
    val day = "2026-12-05"
    val dayStart = GambianSlotTimeHelper.dayStartEpochMillisGmt(day)

    // 1. After-midnight hours: 16:00 -> 02:00 (+1 day) yields [0..120, 960..1440]
    val overnight =
      com.example.data.model.TurfOpeningHours(
        mode = com.example.data.model.TurfOpeningHours.MODE_CUSTOM,
        openTime = "16:00",
        closeTime = "02:00",
      )
    assertTrue(overnight.closesAfterMidnight())
    assertEquals(listOf(0 to 120, 960 to 1440), GambianSlotTimeHelper.openMinuteBands(overnight))
    assertEquals("4:00 PM – 2:00 AM (+1 day)", GambianSlotTimeHelper.formatOpeningHoursLabel(overnight))

    // Daytime closed gap (02:00–16:00) is NEVER free; running past 02:00 closing is blocked
    assertFalse(GambianSlotTimeHelper.isRangeWithinOpeningHours(600, 660, overnight)) // 10:00–11:00
    assertFalse(GambianSlotTimeHelper.isRangeWithinOpeningHours(90, 150, overnight)) // 01:30–02:30 crosses 02:00 close
    assertFalse(GambianSlotTimeHelper.isRangeWithinOpeningHours(930, 990, overnight)) // 15:30–16:30 starts before 16:00 open
    assertTrue(GambianSlotTimeHelper.isRangeWithinOpeningHours(30, 90, overnight)) // 00:30–01:30
    assertTrue(GambianSlotTimeHelper.isRangeWithinOpeningHours(1320, 1440, overnight)) // 22:00–24:00

    val futureDayFree =
      GambianSlotTimeHelper.calculateFreeWindows(
        dateIso = day,
        openingHours = overnight,
        activeRanges = emptyList(),
        nowMillis = fmt.parse("2026-12-04 10:00")!!.time,
        trimToNow = false,
      )
    assertEquals(listOf(0 to 120, 960 to 1440), futureDayFree.map { it.startMinute to it.endMinute })

    val playerStarts =
      GambianSlotTimeHelper.generatePlayerStartMinutes(
        dateIso = day,
        freeWindows = futureDayFree,
        nowMillis = fmt.parse("2026-12-04 10:00")!!.time,
      )
    // Early band max start is 01:00 (60m before 02:00 close); nothing in 02:00..15:30; evening starts 16:00..23:00
    assertTrue(playerStarts.contains(60))
    assertFalse(playerStarts.contains(90))
    assertFalse(playerStarts.any { it in 120 until 960 })
    assertTrue(playerStarts.contains(960))
    assertFalse(playerStarts.contains(1410))

    // Duration options from 00:30 in overnight mode cap at 90 min (until 02:00 close)
    assertEquals(
      listOf(60, 90),
      GambianSlotTimeHelper.generateDurationOptionsMinutes(
        dateIso = day,
        startMinute = 30,
        freeWindows = futureDayFree,
        openingHours = overnight,
        maxBookingMinutesRaw = 180L,
      ),
    )

    // 2. 24/7 mode opens [0..1440] with no closed gaps
    val hours247 = com.example.data.model.TurfOpeningHours(mode = com.example.data.model.TurfOpeningHours.MODE_24_7).normalized()
    assertTrue(hours247.is24Hours())
    assertEquals(listOf(0 to 1440), GambianSlotTimeHelper.openMinuteBands(hours247))
    assertTrue(GambianSlotTimeHelper.isRangeWithinOpeningHours(180, 240, hours247))
    val live247 =
      GambianSlotTimeHelper.computeLiveStatusFromSchedule(
        openingHours = hours247,
        isOpen = true,
        dateIso = day,
        daySchedule = null,
        nowMillis = fmt.parse("$day 03:30")!!.time,
      )
    assertEquals(com.example.data.catalog.LiveTurfBadgeState.FREE_NOW, live247.state)
    assertEquals("Open 24/7", live247.primaryDetail)

    // 3. Out-of-hours existing bookings warning when owner tightens hours (without cancelling bookings)
    val nowMorning = fmt.parse("$day 00:30")!!.time
    val bInsideNight =
      com.example.data.model.TurfVenueBooking(
        id = "b_night",
        customerName = "Night Stars FC",
        date = day,
        startTime = "21:00",
        endTime = "22:00",
        startAtMillis = dayStart + 21 * 60 * 60_000L,
        endAtMillis = dayStart + 22 * 60 * 60_000L,
        status = "confirmed",
      )
    val bOutsideMidday =
      com.example.data.model.TurfVenueBooking(
        id = "b_day",
        customerName = "Midday United",
        date = day,
        startTime = "10:00",
        endTime = "11:00",
        startAtMillis = dayStart + 10 * 60 * 60_000L,
        endAtMillis = dayStart + 11 * 60 * 60_000L,
        status = "confirmed",
      )
    val bOutsideOverClosing =
      com.example.data.model.TurfVenueBooking(
        id = "b_edge",
        customerName = "Edge FC",
        date = day,
        startTime = "01:30",
        endTime = "02:30",
        startAtMillis = dayStart + 90 * 60_000L,
        endAtMillis = dayStart + 150 * 60_000L,
        status = "in_progress",
      )
    val bCancelledOutside =
      bOutsideMidday.copy(id = "b_cancelled", status = "cancelled")

    val outside =
      GambianSlotTimeHelper.findBookingsOutsideOpeningHours(
        bookings = listOf(bInsideNight, bOutsideMidday, bOutsideOverClosing, bCancelledOutside),
        newHours = overnight,
        nowMillis = nowMorning,
      )
    assertEquals(listOf("b_edge", "b_day"), outside.map { it.id })
    assertTrue(
      GambianSlotTimeHelper.findBookingsOutsideOpeningHours(
        bookings = listOf(bInsideNight, bOutsideMidday, bOutsideOverClosing),
        newHours = hours247,
        nowMillis = nowMorning,
      ).isEmpty(),
    )
  }

  @Test
  fun feedCardLiveStatus_usesOpeningHoursOverLegacyFieldsAndSupports24x7AndOvernight() {
    val gmt = GambianSlotTimeHelper.gmtTimeZone
    val fmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).apply { timeZone = gmt }
    val day = "2026-12-02"
    val now0013 = fmt.parse("$day 00:13")!!.time
    val now1000 = fmt.parse("$day 10:00")!!.time
    val dayStart = GambianSlotTimeHelper.dayStartEpochMillisGmt(day)

    // Turf still carries stale legacy openTime/closeTime/isOpen = false, while openingHours is 24/7
    val turf247 =
      com.example.data.model.TurfListing(
        id = "turf_wellingara",
        name = "wellingara turf",
        openTime = "08:00",
        closeTime = "23:00",
        isOpen = false,
        openingHours = com.example.data.model.TurfOpeningHours(mode = com.example.data.model.TurfOpeningHours.MODE_24_7),
      )

    val hours247 = turf247.effectiveOpeningHours()
    assertTrue(hours247.is24Hours())
    assertEquals("Open 24/7", GambianSlotTimeHelper.formatOpeningHoursLabel(hours247))

    val live247 =
      GambianSlotTimeHelper.computeLiveStatusFromSchedule(
        openingHours = hours247,
        isOpen = true,
        dateIso = day,
        daySchedule = null,
        nowMillis = now0013,
      )
    assertEquals(com.example.data.catalog.LiveTurfBadgeState.FREE_NOW, live247.state)
    assertEquals("Free now", live247.headerTag)
    assertEquals("Free now", live247.slideTag)
    assertEquals("Open 24/7", live247.primaryDetail)
    assertEquals("Hours: Open 24/7", live247.secondaryDetail)

    val timeline247 =
      GambianSlotTimeHelper.buildFlexibleDayTimeline(
        dateIso = day,
        openingHours = hours247,
        activeRanges = emptyList(),
        nowMillis = now0013,
        isOpen = true,
        includePassedBusy = false,
      )
    assertEquals(com.example.data.catalog.DayOpenPhase.OPEN_NOW_TODAY, timeline247.phase)
    assertNull(timeline247.statusBannerText)
    assertEquals(1, timeline247.entries.size)
    assertTrue(timeline247.entries.single().isFreeWindow)
    assertTrue(timeline247.entries.single().startsAtNow)
    assertEquals("24:00", timeline247.entries.single().endTime)

    // When 24/7 is blocked for the rest of today, no opening time (e.g. 12:00 AM) is displayed
    val fullDayBlock =
      com.example.data.model.BusyRange(
        id = "blk_all",
        kind = "block",
        status = "blocked",
        startMinute = 0L,
        endMinute = 24 * 60L,
        startAtMillis = dayStart,
        endAtMillis = dayStart + 24L * 60 * 60_000L,
        durationMinutes = 24 * 60L,
      )
    val bookedOut247 =
      GambianSlotTimeHelper.computeLiveStatusFromSchedule(
        openingHours = hours247,
        isOpen = true,
        dateIso = day,
        daySchedule = com.example.data.model.TurfDaySchedule(id = day, date = day, ranges = mapOf("blk_all" to fullDayBlock)),
        nowMillis = now0013,
      )
    assertEquals(com.example.data.catalog.LiveTurfBadgeState.FULLY_BOOKED, bookedOut247.state)
    assertEquals("Next free: tomorrow", bookedOut247.primaryDetail)

    // Overnight openingHours (4:00 PM - 2:00 AM) overrides legacy 8:00 AM - 11:00 PM and isOpen=false
    val turfOvernight =
      turf247.copy(
        openingHours =
          com.example.data.model.TurfOpeningHours(
            mode = com.example.data.model.TurfOpeningHours.MODE_CUSTOM,
            openTime = "16:00",
            closeTime = "02:00",
          ),
      )
    val overnightHours = turfOvernight.effectiveOpeningHours()
    val overnightAt0013 =
      GambianSlotTimeHelper.computeLiveStatusFromSchedule(
        openingHours = overnightHours,
        isOpen = true,
        dateIso = day,
        daySchedule = null,
        nowMillis = now0013,
      )
    assertEquals(com.example.data.catalog.LiveTurfBadgeState.FREE_NOW, overnightAt0013.state)
    assertEquals("Free until 2:00 AM", overnightAt0013.primaryDetail)
    assertEquals("2 open windows left today", overnightAt0013.secondaryDetail)

    val now1615 = fmt.parse("$day 16:15")!!.time
    val overnightAt1615 =
      GambianSlotTimeHelper.computeLiveStatusFromSchedule(
        openingHours = overnightHours,
        isOpen = true,
        dateIso = day,
        daySchedule = null,
        nowMillis = now1615,
      )
    assertEquals(com.example.data.catalog.LiveTurfBadgeState.FREE_NOW, overnightAt1615.state)
    assertEquals("Free until 12:00 AM", overnightAt1615.primaryDetail)
    assertEquals("Hours: 4:00 PM – 2:00 AM (+1 day) GMT", overnightAt1615.secondaryDetail)

    val overnightAt1000 =
      GambianSlotTimeHelper.computeLiveStatusFromSchedule(
        openingHours = overnightHours,
        isOpen = true,
        dateIso = day,
        daySchedule = null,
        nowMillis = now1000,
      )
    assertEquals(com.example.data.catalog.LiveTurfBadgeState.CLOSED, overnightAt1000.state)
    assertEquals("Opens at 4:00 PM", overnightAt1000.primaryDetail)
    assertEquals("Hours: 4:00 PM – 2:00 AM (+1 day) GMT", overnightAt1000.secondaryDetail)
  }

  @Test
  fun playerTournamentBracketAndScheduleDisplay_resolvesWinnersAndFormatsAllStates() {
    val gmt = GambianSlotTimeHelper.gmtTimeZone
    val fmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).apply { timeZone = gmt }
    val kickoffMs = fmt.parse("2026-12-03 17:00")!!.time
    val liveStartMs = fmt.parse("2026-12-03 18:00")!!.time
    val nowAtLive12 = liveStartMs + 12 * 60_000L

    val r1m1 =
      com.example.data.model.TournamentMatch(
        id = "r1_m1",
        round = 1L,
        matchNumber = 1L,
        stage = "knockout",
        homeTeam = "Bakau United",
        awayTeam = "Hawks FC",
        status = "completed",
        scheduledAtMillis = kickoffMs,
        durationMinutes = 60L,
        homeScore = 2L,
        awayScore = 2L,
        decidedOnPenalties = true,
        penaltyWinner = "Bakau United",
        winner = "Bakau United",
        nextMatchId = "r2_m1",
        slot = "home",
      )
    val r1m2 =
      com.example.data.model.TournamentMatch(
        id = "r1_m2",
        round = 1L,
        matchNumber = 2L,
        stage = "knockout",
        homeTeam = "Real Banjul FC",
        awayTeam = "Wallidan FC",
        status = "live",
        scheduledAtMillis = liveStartMs,
        durationMinutes = 60L,
        homeScore = 1L,
        awayScore = 0L,
        nextMatchId = "r2_m1",
        slot = "away",
        updatedAt = Timestamp(Date(liveStartMs)),
      )
    val r1m3Bye =
      com.example.data.model.TournamentMatch(
        id = "r1_m3",
        round = 1L,
        matchNumber = 3L,
        stage = "knockout",
        homeTeam = "Fortune FC",
        awayTeam = com.example.data.catalog.KnockoutTournamentEngine.BYE_LABEL,
        status = "completed",
        winner = "Fortune FC",
        nextMatchId = "r2_m2",
        slot = "home",
      )
    val r1m4Walkover =
      com.example.data.model.TournamentMatch(
        id = "r1_m4",
        round = 1L,
        matchNumber = 4L,
        stage = "knockout",
        homeTeam = "Brikama United",
        awayTeam = "Steve Biko FC",
        status = "completed",
        scheduledAtMillis = kickoffMs,
        homeScore = 0L,
        awayScore = 3L,
        walkover = true,
        winner = "Steve Biko FC",
        nextMatchId = "r2_m2",
        slot = "away",
      )
    val r2m1Pending =
      com.example.data.model.TournamentMatch(
        id = "r2_m1",
        round = 2L,
        matchNumber = 1L,
        stage = "knockout",
        homeTeam = "Winner QF 1",
        awayTeam = "",
        status = "scheduled",
      )
    val r2m2Pending =
      com.example.data.model.TournamentMatch(
        id = "r2_m2",
        round = 2L,
        matchNumber = 2L,
        stage = "knockout",
        homeTeam = "Fortune FC",
        awayTeam = "Winner QF 4",
        status = "scheduled",
        scheduledAtMillis = kickoffMs + 24 * 60 * 60_000L,
      )

    val resolved =
      com.example.ui.screens.resolveBracketDisplayMatches(
        listOf(r1m1, r1m2, r1m3Bye, r1m4Walkover, r2m1Pending, r2m2Pending),
      )
    val byId = resolved.associateBy { it.id }

    // Feeder winners advance into next-round slots; unfinished away feeder shows "TBD" (never blank)
    assertEquals("Bakau United", byId.getValue("r2_m1").homeTeam)
    assertEquals("TBD", byId.getValue("r2_m1").awayTeam)
    assertEquals("Fortune FC", byId.getValue("r2_m2").homeTeam)
    assertEquals("Steve Biko FC", byId.getValue("r2_m2").awayTeam)

    // Schedule/Bracket status, time, and score formatting
    assertEquals("Full time", com.example.ui.screens.formatPlayerMatchStatusLabel(byId.getValue("r1_m1"), nowAtLive12))
    assertEquals("2 - 2", com.example.ui.screens.formatPlayerMatchScoreText(byId.getValue("r1_m1")))
    assertEquals("Dec 3, 2026 • 5:00 PM GMT", com.example.ui.screens.formatPlayerMatchTimeLabel(byId.getValue("r1_m1")))

    assertEquals("LIVE 12'", com.example.ui.screens.formatPlayerMatchStatusLabel(byId.getValue("r1_m2"), nowAtLive12))
    assertEquals("1 - 0", com.example.ui.screens.formatPlayerMatchScoreText(byId.getValue("r1_m2")))

    assertEquals("Bye", com.example.ui.screens.formatPlayerMatchStatusLabel(byId.getValue("r1_m3"), nowAtLive12))
    assertEquals("BYE", com.example.ui.screens.formatPlayerMatchScoreText(byId.getValue("r1_m3")))
    assertEquals("Bye • Auto-advances", com.example.ui.screens.formatPlayerMatchTimeLabel(byId.getValue("r1_m3")))

    assertEquals("Full time", com.example.ui.screens.formatPlayerMatchStatusLabel(byId.getValue("r1_m4"), nowAtLive12))
    assertEquals("0 - 3", com.example.ui.screens.formatPlayerMatchScoreText(byId.getValue("r1_m4")))

    // Unplayed match without scheduledAtMillis still shows Scheduled & Time TBD
    assertEquals("Scheduled", com.example.ui.screens.formatPlayerMatchStatusLabel(byId.getValue("r2_m1"), nowAtLive12))
    assertEquals("Time TBD", com.example.ui.screens.formatPlayerMatchTimeLabel(byId.getValue("r2_m1")))
    assertEquals("VS", com.example.ui.screens.formatPlayerMatchScoreText(byId.getValue("r2_m1")))
  }

  @Test
  fun routeTrackingEngine_checksOffRouteArrivalCooldownAndSplitsProgress() {
    val start = com.example.data.catalog.GeoPoint(13.4400, -16.6800)
    val end = com.example.data.catalog.GeoPoint(13.4490, -16.6800)
    val route =
      com.example.data.catalog.ComputedRouteData(
        turfId = "turf_route_1",
        turfName = "Box Bar Turf",
        destination = end,
        mode = com.example.data.catalog.RouteTravelMode.WALK,
        points = listOf(start, end),
        totalDistanceMeters = com.example.data.catalog.RouteTrackingEngine.distanceMeters(start, end),
        totalDurationSeconds = 720.0,
      )

    // Midpoint on route: travelled + remaining split cleanly, not off-route, not arrived
    val midpoint = com.example.data.catalog.GeoPoint(13.4445, -16.6800)
    val midSnap = com.example.data.catalog.RouteTrackingEngine.evaluateProgress(midpoint, route)
    assertFalse(midSnap.isOffRoute)
    assertFalse(midSnap.hasArrived)
    assertTrue(midSnap.distanceFromRouteMeters < 1.0)
    assertTrue(midSnap.travelledPoints.size >= 2)
    assertTrue(midSnap.remainingPoints.size >= 2)
    assertTrue(midSnap.remainingDistanceMeters in 450.0..550.0)
    assertTrue(midSnap.remainingDurationSeconds in 320.0..400.0)

    // ~40m off line -> still within 60m threshold
    val nearLine = com.example.data.catalog.GeoPoint(13.4445, -16.6800 + 0.00037)
    val nearSnap = com.example.data.catalog.RouteTrackingEngine.evaluateProgress(nearLine, route)
    assertFalse(nearSnap.isOffRoute)

    // ~85m off line -> exceeds 60m threshold
    val farOffLine = com.example.data.catalog.GeoPoint(13.4445, -16.6800 + 0.00079)
    val offSnap = com.example.data.catalog.RouteTrackingEngine.evaluateProgress(farOffLine, route)
    assertTrue(offSnap.distanceFromRouteMeters > 60.0)
    assertTrue(offSnap.isOffRoute)

    // ~35m from destination -> within 40m arrival threshold
    val almostThere = com.example.data.catalog.GeoPoint(13.4487, -16.6800)
    val arrivedSnap = com.example.data.catalog.RouteTrackingEngine.evaluateProgress(almostThere, route)
    assertTrue(arrivedSnap.distanceToDestinationMeters <= 40.0)
    assertTrue(arrivedSnap.hasArrived)
    assertFalse(arrivedSnap.isOffRoute)
    assertEquals(0.0, arrivedSnap.remainingDistanceMeters, 0.001)

    // 30-second off-route recalculation cooldown
    assertTrue(com.example.data.catalog.RouteTrackingEngine.canRecalculateOffRoute(null, 100_000L))
    assertFalse(com.example.data.catalog.RouteTrackingEngine.canRecalculateOffRoute(100_000L, 129_999L))
    assertTrue(com.example.data.catalog.RouteTrackingEngine.canRecalculateOffRoute(100_000L, 130_000L))

    // Friendly distance + ETA formatting
    assertEquals(
      "2.4 km, 8 min on foot",
      com.example.data.catalog.RouteTrackingEngine.formatDistanceAndEta(
        2400.0,
        480.0,
        com.example.data.catalog.RouteTravelMode.WALK,
      ),
    )
    assertEquals(
      "850 m, 3 min by car",
      com.example.data.catalog.RouteTrackingEngine.formatDistanceAndEta(
        850.0,
        180.0,
        com.example.data.catalog.RouteTravelMode.DRIVE,
      ),
    )
  }

  @Test
  fun openRouteCoordinator_caches5MinutesAndPausesWithBackoffOn429() =
    kotlinx.coroutines.runBlocking {
      var nowMillis = 1_000_000L
      var fetchCalls = 0
      var nextThrows429 = false
      val start = com.example.data.catalog.GeoPoint(13.4400, -16.6800)
      val end = com.example.data.catalog.GeoPoint(13.4490, -16.6800)

      val coordinator =
        com.example.data.remote.OpenRouteCoordinator(
          clock = { nowMillis },
          fetcher = { s, e, mode, _ ->
            fetchCalls += 1
            if (nextThrows429) {
              throw retrofit2.HttpException(
                retrofit2.Response.error<String>(
                  429,
                  "rate_limited".toResponseBody(null),
                )
              )
            }
            com.example.data.remote.FetchedOrsRoute(
              points = listOf(s, e),
              totalDistanceMeters = 1000.0,
              totalDurationSeconds = if (mode == com.example.data.catalog.RouteTravelMode.WALK) 720.0 else 180.0,
            )
          },
        )

      // 1. Initial WALK fetch -> hits API once
      val walk1 =
        coordinator.getRoute(
          turfId = "t1",
          turfName = "Box Bar Turf",
          start = start,
          destination = end,
          mode = com.example.data.catalog.RouteTravelMode.WALK,
          apiKey = "test_key_value",
        )
      assertTrue(walk1.isSuccess)
      assertEquals(1, fetchCalls)

      // 2. Same start grid cell within 5 minutes -> served from cache without API call
      nowMillis += 2 * 60_000L
      val walkCached =
        coordinator.getRoute(
          turfId = "t1",
          turfName = "Box Bar Turf",
          start = com.example.data.catalog.GeoPoint(13.4401, -16.6801),
          destination = end,
          mode = com.example.data.catalog.RouteTravelMode.WALK,
          apiKey = "test_key_value",
        )
      assertTrue(walkCached.isSuccess)
      assertEquals(1, fetchCalls)

      // 3. Switching Walk -> Drive triggers separate request once and caches Drive too
      val drive1 =
        coordinator.getRoute(
          turfId = "t1",
          turfName = "Box Bar Turf",
          start = start,
          destination = end,
          mode = com.example.data.catalog.RouteTravelMode.DRIVE,
          apiKey = "test_key_value",
        )
      assertTrue(drive1.isSuccess)
      assertEquals(2, fetchCalls)

      // 4. After 5 minutes from initial fetch, cache expires and new request triggers 429 -> 60s pause
      nowMillis += 4 * 60_000L
      nextThrows429 = true
      val limited1 =
        coordinator.getRoute(
          turfId = "t1",
          turfName = "Box Bar Turf",
          start = com.example.data.catalog.GeoPoint(13.4420, -16.6820),
          destination = end,
          mode = com.example.data.catalog.RouteTravelMode.WALK,
          apiKey = "test_key_value",
        )
      assertTrue(limited1.isFailure)
      val err1 = limited1.exceptionOrNull() as? com.example.data.remote.OrsRateLimitedException
      assertNotNull(err1)
      assertEquals(60_000L, err1!!.retryAfterMs)
      assertTrue(coordinator.isRateLimitPaused(nowMillis))
      assertEquals(3, fetchCalls)

      // 5. While 60s pause is active, coordinator refuses to hit fetcher
      nowMillis += 30_000L
      val blockedDuringPause =
        coordinator.getRoute(
          turfId = "t2",
          turfName = "Coastal Turf",
          start = start,
          destination = end,
          mode = com.example.data.catalog.RouteTravelMode.WALK,
          apiKey = "test_key_value",
          ignoreCache = true,
        )
      assertTrue(blockedDuringPause.isFailure)
      assertEquals(3, fetchCalls)

      // 6. Repeated 429 after 60s expires doubles pause to 120s
      nowMillis += 31_000L
      assertFalse(coordinator.isRateLimitPaused(nowMillis))
      val limited2 =
        coordinator.getRoute(
          turfId = "t2",
          turfName = "Coastal Turf",
          start = start,
          destination = end,
          mode = com.example.data.catalog.RouteTravelMode.WALK,
          apiKey = "test_key_value",
          ignoreCache = true,
        )
      assertTrue(limited2.isFailure)
      val err2 = limited2.exceptionOrNull() as? com.example.data.remote.OrsRateLimitedException
      assertEquals(120_000L, err2!!.retryAfterMs)
      assertTrue(coordinator.isRateLimitPaused(nowMillis))
      assertEquals(4, fetchCalls)

      // 7. After 120s backoff passes and API recovers, pause resets cleanly
      nowMillis += 121_000L
      nextThrows429 = false
      val recovered =
        coordinator.getRoute(
          turfId = "t2",
          turfName = "Coastal Turf",
          start = start,
          destination = end,
          mode = com.example.data.catalog.RouteTravelMode.WALK,
          apiKey = "test_key_value",
          ignoreCache = true,
        )
      assertTrue(recovered.isSuccess)
      assertFalse(coordinator.isRateLimitPaused(nowMillis))
      assertEquals(5, fetchCalls)
    }

  @Test
  fun openRouteService_mapsFailureCausesSafelyWithoutLoggingKeyOrCoords() =
    kotlinx.coroutines.runBlocking {
      // Base URL configured in .env.example via Secrets plugin points to HeiGIT openrouteservice
      assertEquals(
        "https://api.heigit.org/openrouteservice/",
        com.example.data.remote.OpenRouteService.resolvedBaseUrl(),
      )
      assertEquals(
        "https://api.heigit.org/openrouteservice/",
        com.example.data.remote.OpenRouteService.resolvedBaseUrl("https://api.heigit.org/openrouteservice"),
      )

      val logs = mutableListOf<String>()
      var nextBehavior: () -> com.example.data.remote.FetchedOrsRoute = {
        throw java.io.IOException("timeout")
      }
      val fakeKey = "super_secret_ors_key_value_999"
      val start = com.example.data.catalog.GeoPoint(13.44123, -16.68987)
      val end = com.example.data.catalog.GeoPoint(13.45111, -16.67111)

      val coordinator =
        com.example.data.remote.OpenRouteCoordinator(
          logger = { logs += it },
          fetcher = { _, _, _, _ -> nextBehavior() },
        )

      // 1. Empty / placeholder key -> generic player message, logs cause safely
      val emptyKeyRes =
        coordinator.getRoute("t1", "Turf", start, end, com.example.data.catalog.RouteTravelMode.WALK, "")
      assertTrue(emptyKeyRes.isFailure)
      assertEquals(
        "Can't load the route right now",
        com.example.data.remote.OpenRouteService.friendlyMessage(emptyKeyRes.exceptionOrNull()),
      )
      assertTrue(logs.last().contains("empty"))

      // 2. HTTP 401 / 403 -> generic player message, logs auth status without key
      nextBehavior = {
        throw retrofit2.HttpException(
          retrofit2.Response.error<String>(403, "{\"error\":\"Forbidden\"}".toResponseBody(null))
        )
      }
      val authRes =
        coordinator.getRoute("t1", "Turf", start, end, com.example.data.catalog.RouteTravelMode.WALK, fakeKey, ignoreCache = true)
      assertEquals(
        "Can't load the route right now",
        com.example.data.remote.OpenRouteService.friendlyMessage(authRes.exceptionOrNull()),
      )
      assertTrue(logs.last().contains("403"))

      // 3. ORS error 2010 ("Could not find routable point" with echoed coords) -> specific friendly message, coords NOT logged
      nextBehavior = {
        throw retrofit2.HttpException(
          retrofit2.Response.error<String>(
            404,
            "{\"error\":{\"code\":2010,\"message\":\"Could not find routable point within a radius of 350.0 meters of specified coordinate -16.68987 13.44123.\"}}"
              .toResponseBody(null),
          )
        )
      }
      val noRoadRes =
        coordinator.getRoute("t1", "Turf", start, end, com.example.data.catalog.RouteTravelMode.WALK, fakeKey, ignoreCache = true)
      assertEquals(
        "No road route found near this spot",
        com.example.data.remote.OpenRouteService.friendlyMessage(noRoadRes.exceptionOrNull()),
      )

      // 4. No internet (IOException) -> specific friendly message
      nextBehavior = { throw java.io.IOException("Unable to resolve host") }
      val netRes =
        coordinator.getRoute("t1", "Turf", start, end, com.example.data.catalog.RouteTravelMode.WALK, fakeKey, ignoreCache = true)
      assertEquals(
        "No internet connection",
        com.example.data.remote.OpenRouteService.friendlyMessage(netRes.exceptionOrNull()),
      )

      // 5. Rate limit (HTTP 429) -> specific friendly message
      nextBehavior = {
        throw retrofit2.HttpException(
          retrofit2.Response.error<String>(429, "rate_limited".toResponseBody(null))
        )
      }
      val rateRes =
        coordinator.getRoute("t1", "Turf", start, end, com.example.data.catalog.RouteTravelMode.WALK, fakeKey, ignoreCache = true)
      assertEquals(
        "Route limit reached — try again in a minute",
        com.example.data.remote.OpenRouteService.friendlyMessage(rateRes.exceptionOrNull()),
      )

      // Privacy guarantee: no log ever contains the API key or coordinates
      assertTrue(
        logs.none { entry ->
          entry.contains(fakeKey) ||
            entry.contains("13.44123") ||
            entry.contains("-16.68987") ||
            entry.contains("13.45111") ||
            entry.contains("-16.67111")
        }
      )
    }

  @Test
  fun turfPreviewCardHeader_matchesActiveRouteAndLabelsStraightLineApprox() {
    // 1. No route active -> straight-line estimate labeled "approx."
    val idleHeader =
      com.example.ui.screens.buildTurfCardDistanceHeader(
        area = "Serrekunda",
        city = "Banjul",
        straightLineDistanceLabel = "1.8 km",
        straightLineWalkMinutes = 22,
        activeRoute = null,
        progress = null,
      )
    assertEquals("1.8 km approx. • Serrekunda", idleHeader.locationLine)
    assertEquals("22 min", idleHeader.durationLabel)
    assertEquals(com.example.data.catalog.RouteTravelMode.WALK, idleHeader.mode)
    assertTrue(idleHeader.isApprox)

    // 2. No location -> area only, no duration or approx.
    val noLocHeader =
      com.example.ui.screens.buildTurfCardDistanceHeader(
        area = "",
        city = "Banjul",
        straightLineDistanceLabel = null,
        straightLineWalkMinutes = null,
        activeRoute = null,
        progress = null,
      )
    assertEquals("Banjul", noLocHeader.locationLine)
    assertNull(noLocHeader.durationLabel)
    assertFalse(noLocHeader.isApprox)

    // 3. Active road route (DRIVE) with live progress -> exact same road distance/ETA & mode icon, no "approx."
    val driveRoute =
      com.example.data.catalog.ComputedRouteData(
        turfId = "t1",
        turfName = "Box Bar Turf",
        destination = com.example.data.catalog.GeoPoint(13.449, -16.680),
        mode = com.example.data.catalog.RouteTravelMode.DRIVE,
        points = emptyList(),
        totalDistanceMeters = 3200.0,
        totalDurationSeconds = 420.0,
        isStraightLineFallback = false,
      )
    val progress =
      com.example.data.catalog.RouteProgressSnapshot(
        travelledPoints = emptyList(),
        remainingPoints = emptyList(),
        remainingDistanceMeters = 2400.0,
        remainingDurationSeconds = 300.0,
        distanceFromRouteMeters = 5.0,
        distanceToDestinationMeters = 2400.0,
        hasArrived = false,
        isOffRoute = false,
      )
    val driveHeader =
      com.example.ui.screens.buildTurfCardDistanceHeader(
        area = "Serrekunda",
        city = "Banjul",
        straightLineDistanceLabel = "1.8 km",
        straightLineWalkMinutes = 22,
        activeRoute = driveRoute,
        progress = progress,
      )
    assertEquals("2.4 km • Serrekunda", driveHeader.locationLine)
    assertEquals("5 min", driveHeader.durationLabel)
    assertEquals(com.example.data.catalog.RouteTravelMode.DRIVE, driveHeader.mode)
    assertFalse(driveHeader.isApprox)

    // 4. Straight-line fallback route -> matches fallback distance/ETA and labels "approx."
    val fallbackRoute =
      driveRoute.copy(
        mode = com.example.data.catalog.RouteTravelMode.WALK,
        totalDistanceMeters = 850.0,
        totalDurationSeconds = 630.0,
        isStraightLineFallback = true,
      )
    val fallbackHeader =
      com.example.ui.screens.buildTurfCardDistanceHeader(
        area = "Serrekunda",
        city = "Banjul",
        straightLineDistanceLabel = "1.8 km",
        straightLineWalkMinutes = 22,
        activeRoute = fallbackRoute,
        progress = null,
      )
    assertEquals("850 m approx. • Serrekunda", fallbackHeader.locationLine)
    assertEquals("11 min", fallbackHeader.durationLabel)
    assertEquals(com.example.data.catalog.RouteTravelMode.WALK, fallbackHeader.mode)
    assertTrue(fallbackHeader.isApprox)
  }
}
