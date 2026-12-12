package com.example.data.catalog

import android.os.SystemClock
import com.example.data.model.TurfSlot
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Anchors device monotonic uptime to Firestore server time so timers and auto-completion
 * remain immune to inaccurate or tampered phone wall-clock settings.
 */
object ServerClock {
  @Volatile private var anchorServerMillis: Long? = null
  @Volatile private var anchorMonotonicMillis: Long = 0L
  @Volatile private var testTimeOverrideMillis: Long? = null

  private fun defaultMonotonicMillis(): Long {
    return try {
      SystemClock.elapsedRealtime()
    } catch (_: Throwable) {
      System.currentTimeMillis()
    }
  }

  @Volatile private var monotonicProvider: () -> Long = ::defaultMonotonicMillis

  fun isSynced(): Boolean = anchorServerMillis != null

  fun sync(
    serverEpochMillis: Long,
    monotonicAtSampleMillis: Long = monotonicProvider(),
  ) {
    anchorServerMillis = serverEpochMillis
    anchorMonotonicMillis = monotonicAtSampleMillis
  }

  fun nowMillis(): Long {
    testTimeOverrideMillis?.let { return it }
    val anchor = anchorServerMillis ?: return System.currentTimeMillis()
    val elapsed = (monotonicProvider() - anchorMonotonicMillis).coerceAtLeast(0L)
    return anchor + elapsed
  }

  internal fun setForTest(
    monotonic: () -> Long,
    overrideNow: Long? = null,
  ) {
    monotonicProvider = monotonic
    testTimeOverrideMillis = overrideNow
  }

  internal fun resetForTest() {
    anchorServerMillis = null
    anchorMonotonicMillis = 0L
    testTimeOverrideMillis = null
    monotonicProvider = ::defaultMonotonicMillis
  }
}

data class GmtDayOption(
  val isoDate: String,
  val primaryLabel: String,
  val secondaryLabel: String,
)

data class SlotWindow(
  val startTime: String,
  val endTime: String,
)

data class ActiveSlotSession(
  val bookingId: String?,
  val slots: List<TurfSlot>,
  val startTime: String,
  val endTime: String,
  val endsAtMillis: Long,
  val startedAtMillis: Long? = null,
)

data class SessionOverlapCheck(
  val inProgressConflict: TurfSlot?,
  val conflictingSlots: List<TurfSlot>,
  val fullCoveredSlots: List<TurfSlot>,
  val cappedCoveredSlots: List<TurfSlot>,
  val nextConflictStartMillis: Long?,
  val cappedEndLabel: String?,
) {
  val hasInProgressConflict: Boolean get() = inProgressConflict != null
  val hasBookedOrBlockedConflict: Boolean get() = conflictingSlots.isNotEmpty()
  val canCapBeforeConflict: Boolean get() = cappedCoveredSlots.isNotEmpty() && nextConflictStartMillis != null
}

data class SessionExtendCheck(
  val canExtend: Boolean,
  val newEndsAtMillis: Long,
  val additionalSlotsToClaim: List<TurfSlot>,
  val reason: String? = null,
)

object GambianSlotTimeHelper {
  const val DEFAULT_OPEN_TIME = "08:00"
  const val DEFAULT_CLOSE_TIME = "23:00"
  const val DEFAULT_SLOT_MINUTES = 60L

  val gmtTimeZone: TimeZone = TimeZone.getTimeZone("GMT")

  fun todayIsoDateGmt(nowMillis: Long = ServerClock.nowMillis()): String {
    val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = gmtTimeZone }
    return fmt.format(Date(nowMillis))
  }

  fun currentHhMmGmt(nowMillis: Long = ServerClock.nowMillis()): String {
    val fmt = SimpleDateFormat("HH:mm", Locale.US).apply { timeZone = gmtTimeZone }
    return fmt.format(Date(nowMillis))
  }

  fun nextSevenDaysGmt(nowMillis: Long = ServerClock.nowMillis()): List<GmtDayOption> {
    val isoFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = gmtTimeZone }
    val weekdayFmt = SimpleDateFormat("EEE", Locale.US).apply { timeZone = gmtTimeZone }
    val dateFmt = SimpleDateFormat("d MMM", Locale.US).apply { timeZone = gmtTimeZone }
    val cal = Calendar.getInstance(gmtTimeZone, Locale.US).apply { timeInMillis = nowMillis }

    return (0 until 7).map { offset ->
      val date = cal.time
      val option =
        GmtDayOption(
          isoDate = isoFmt.format(date),
          primaryLabel = if (offset == 0) "Today" else weekdayFmt.format(date),
          secondaryLabel = dateFmt.format(date),
        )
      cal.add(Calendar.DAY_OF_MONTH, 1)
      option
    }
  }

  fun addDaysIsoGmt(daysOffset: Int, nowMillis: Long = ServerClock.nowMillis()): String {
    val isoFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = gmtTimeZone }
    val cal = Calendar.getInstance(gmtTimeZone, Locale.US).apply {
      timeInMillis = nowMillis
      add(Calendar.DAY_OF_MONTH, daysOffset)
    }
    return isoFmt.format(cal.time)
  }

  fun isValidIsoDate(raw: String): Boolean =
    Regex("^20[0-9]{2}-(0[1-9]|1[0-2])-(0[1-9]|[12][0-9]|3[01])$").matches(raw.trim())

  fun formatTournamentDateRange(startDateIso: String, endDateIso: String): String {
    val parseFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = gmtTimeZone }
    val shortFmt = SimpleDateFormat("MMM d", Locale.US).apply { timeZone = gmtTimeZone }
    val startDate = runCatching { parseFmt.parse(startDateIso.trim()) }.getOrNull()
    val endDate = runCatching { parseFmt.parse(endDateIso.trim()) }.getOrNull()
    return when {
      startDate != null && endDate != null && startDateIso == endDateIso -> shortFmt.format(startDate)
      startDate != null && endDate != null -> "${shortFmt.format(startDate)} to ${shortFmt.format(endDate)}"
      startDate != null -> shortFmt.format(startDate)
      else -> "$startDateIso to $endDateIso"
    }
  }

  fun formatTournamentSingleDate(isoDate: String): String {
    val parseFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = gmtTimeZone }
    val fullFmt = SimpleDateFormat("MMM d, yyyy", Locale.US).apply { timeZone = gmtTimeZone }
    val parsed = runCatching { parseFmt.parse(isoDate.trim()) }.getOrNull()
    return parsed?.let { fullFmt.format(it) } ?: isoDate
  }

  fun formatDeadlineCountdownLabel(
    deadlineIso: String,
    nowMillis: Long = ServerClock.nowMillis(),
  ): String {
    val parseFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = gmtTimeZone }
    val todayIso = todayIsoDateGmt(nowMillis)
    val todayStart = runCatching { parseFmt.parse(todayIso)?.time }.getOrNull() ?: return deadlineIso
    val deadlineStart = runCatching { parseFmt.parse(deadlineIso.trim())?.time }.getOrNull() ?: return deadlineIso
    val diffDays = ((deadlineStart - todayStart) / (24L * 60L * 60L * 1000L)).toInt()
    return when {
      diffDays > 1 -> "Registration closes in $diffDays days"
      diffDays == 1 -> "Registration closes tomorrow"
      diffDays == 0 -> "Registration closes today"
      else -> "Registration closed"
    }
  }

  fun tournamentStatusLabel(status: String): String =
    when (status.lowercase()) {
      "draft" -> "Draft"
      "open" -> "Open"
      "closed" -> "Closed"
      "ongoing" -> "Ongoing"
      "completed" -> "Completed"
      "cancelled" -> "Cancelled"
      else -> status.replaceFirstChar { it.uppercase() }
    }

  fun slotDocId(dateIso: String, startTime: String): String = "${dateIso}_$startTime"

  fun normalizeTimeOrDefault(raw: String?, fallback: String): String {
    val clean = raw?.trim().orEmpty()
    val match = Regex("^(([01][0-9]|2[0-3]):[0-5][0-9]|24:00)$").matchEntire(clean)
    return if (match != null) clean else fallback
  }

  fun normalizeSlotMinutes(raw: Long?): Long = if (raw == 90L) 90L else 60L

  fun parseHhMmToMinutes(hhMm: String): Int? {
    val trimmed = hhMm.trim()
    if (trimmed == "24:00") return 24 * 60
    val parts = trimmed.split(":")
    if (parts.size != 2) return null
    val h = parts[0].toIntOrNull() ?: return null
    val m = parts[1].toIntOrNull() ?: return null
    if (h !in 0..23 || m !in 0..59) return null
    return h * 60 + m
  }

  fun minutesToHhMm(totalMinutes: Int): String {
    val clamped = totalMinutes.coerceIn(0, 24 * 60)
    if (clamped == 24 * 60) return "24:00"
    val h = clamped / 60
    val m = clamped % 60
    return String.format(Locale.US, "%02d:%02d", h, m)
  }

  fun hoursBetween(startTime: String, endTime: String): Double {
    val s = parseHhMmToMinutes(startTime) ?: return 0.0
    val e = parseHhMmToMinutes(endTime) ?: return 0.0
    if (e <= s) return 0.0
    return (e - s) / 60.0
  }

  fun generateSlotWindows(
    openTime: String,
    closeTime: String,
    slotMinutes: Long,
  ): List<SlotWindow> {
    val safeOpen = normalizeTimeOrDefault(openTime, DEFAULT_OPEN_TIME)
    val safeClose = normalizeTimeOrDefault(closeTime, DEFAULT_CLOSE_TIME)
    val step = normalizeSlotMinutes(slotMinutes).toInt()

    val openMins = parseHhMmToMinutes(safeOpen) ?: (8 * 60)
    val rawCloseMins = parseHhMmToMinutes(safeClose) ?: (23 * 60)
    val closeMins =
      if (rawCloseMins > openMins) rawCloseMins.coerceAtMost(24 * 60)
      else (openMins + step).coerceAtMost(24 * 60)

    val windows = mutableListOf<SlotWindow>()
    var cursor = openMins
    while (cursor + step <= closeMins && cursor + step <= 24 * 60 && windows.size < 24) {
      windows +=
        SlotWindow(
          startTime = minutesToHhMm(cursor),
          endTime = minutesToHhMm(cursor + step),
        )
      cursor += step
    }
    return windows
  }

  fun formatHhMmTo12Hour(hhMm: String): String {
    val mins = parseHhMmToMinutes(hhMm) ?: return hhMm
    if (mins == 24 * 60 || mins == 0) return "12:00 AM"
    val hour24 = mins / 60
    val minute = mins % 60
    val amPm = if (hour24 < 12) "AM" else "PM"
    val hour12 =
      when {
        hour24 == 0 -> 12
        hour24 > 12 -> hour24 - 12
        else -> hour24
      }
    return String.format(Locale.US, "%d:%02d %s", hour12, minute, amPm)
  }

  fun formatEpochMillisTo12HourGmt(epochMillis: Long): String {
    val fmt = SimpleDateFormat("h:mm a", Locale.US).apply { timeZone = gmtTimeZone }
    return fmt.format(Date(epochMillis))
  }

  fun formatTimestampTo12HourGmt(timestamp: Timestamp?): String? {
    val date = timestamp?.toDate() ?: return null
    return formatEpochMillisTo12HourGmt(date.time)
  }

  fun hhMmFromEpochMillisGmt(epochMillis: Long): String {
    val fmt = SimpleDateFormat("HH:mm", Locale.US).apply { timeZone = gmtTimeZone }
    return fmt.format(Date(epochMillis))
  }

  fun endHhMmFromEpochMillisGmt(dateIso: String, endEpochMillis: Long): String {
    val midnight = computeSlotEndEpochMillis(dateIso, "24:00")
    return if (endEpochMillis == midnight) "24:00" else hhMmFromEpochMillisGmt(endEpochMillis)
  }

  fun computeSlotStartEpochMillis(dateIso: String, startTime: String): Long {
    val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply { timeZone = gmtTimeZone }
    return runCatching { fmt.parse("$dateIso $startTime")?.time }.getOrNull()
      ?: ServerClock.nowMillis()
  }

  fun computeSlotEndEpochMillis(dateIso: String, endTime: String): Long {
    val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply { timeZone = gmtTimeZone }
    if (endTime.trim() == "24:00") {
      val dayStart = runCatching { fmt.parse("$dateIso 00:00")?.time }.getOrNull()
      if (dayStart != null) return dayStart + 24L * 60L * 60L * 1000L
    }
    val parsed = runCatching { fmt.parse("$dateIso $endTime")?.time }.getOrNull()
    return parsed ?: (ServerClock.nowMillis() + 60L * 60L * 1000L)
  }

  fun formatCountdownColon(remainingMillis: Long): String {
    val safeSeconds =
      if (remainingMillis <= 0L) 0L
      else (remainingMillis + 999L) / 1000L
    val hours = safeSeconds / 3600L
    val minutes = (safeSeconds % 3600L) / 60L
    val seconds = safeSeconds % 60L
    return if (hours > 0L) {
      String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
      String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
  }

  fun formatCountdown(remainingMillis: Long): String = formatCountdownColon(remainingMillis)

  fun isStartTimeNow(
    dateIso: String,
    startTime: String,
    nowMillis: Long = ServerClock.nowMillis(),
  ): Boolean {
    if (dateIso != todayIsoDateGmt(nowMillis)) return false
    val slotStart = computeSlotStartEpochMillis(dateIso, startTime)
    // "Now" if we are inside or within 30 mins of the slot's kickoff time
    return slotStart <= nowMillis + 30L * 60L * 1000L
  }

  fun findCoveredSlotsForRange(
    slots: List<TurfSlot>,
    startTime: String,
    endTime: String,
  ): List<TurfSlot> {
    val startMins = parseHhMmToMinutes(startTime) ?: return emptyList()
    val endMins = parseHhMmToMinutes(endTime) ?: return emptyList()
    if (endMins <= startMins) return emptyList()

    return slots
      .filter { slot ->
        val s = parseHhMmToMinutes(slot.startTime) ?: return@filter false
        val e = parseHhMmToMinutes(slot.endTime) ?: return@filter false
        // Overlaps [startMins, endMins)
        s < endMins && e > startMins
      }
      .sortedBy { it.startTime }
  }

  fun findOverlappingSlotsForEpochRange(
    slots: List<TurfSlot>,
    startEpochMillis: Long,
    endEpochMillis: Long,
    fallbackDateIso: String = todayIsoDateGmt(startEpochMillis),
  ): List<TurfSlot> {
    if (endEpochMillis <= startEpochMillis) return emptyList()
    return slots
      .filter { slot ->
        val slotDate = slot.date.ifBlank { fallbackDateIso }
        val slotStart = computeSlotStartEpochMillis(slotDate, slot.startTime)
        val slotEnd = computeSlotEndEpochMillis(slotDate, slot.endTime)
        slotStart < endEpochMillis && slotEnd > startEpochMillis
      }
      .sortedBy { it.startTime }
  }

  fun inspectSessionStartOverlap(
    daySlots: List<TurfSlot>,
    dateIso: String,
    startEpochMillis: Long,
    durationMillis: Long,
    ownBookingId: String? = null,
    nowMillis: Long = startEpochMillis,
  ): SessionOverlapCheck {
    val targetEnd = startEpochMillis + durationMillis.coerceAtLeast(15L * 60L * 1000L)
    val fullCovered =
      findOverlappingSlotsForEpochRange(
        slots = daySlots,
        startEpochMillis = startEpochMillis,
        endEpochMillis = targetEnd,
        fallbackDateIso = dateIso,
      )
    val externalSlots =
      fullCovered.filter { slot ->
        ownBookingId.isNullOrBlank() || slot.bookingId != ownBookingId
      }
    val inProgressConflict =
      externalSlots.firstOrNull { it.effectiveStatus(nowMillis) == "in_progress" }
    val conflictingSlots =
      externalSlots
        .filter { slot ->
          val eff = slot.effectiveStatus(nowMillis)
          eff == "booked" || eff == "blocked"
        }
        .sortedBy { it.startTime }
    val earliestConflict = conflictingSlots.firstOrNull()
    val conflictStartMs =
      earliestConflict?.let { conflict ->
        val d = conflict.date.ifBlank { dateIso }
        computeSlotStartEpochMillis(d, conflict.startTime)
      }
    val cappedCovered =
      if (conflictStartMs != null && conflictStartMs > startEpochMillis) {
        findOverlappingSlotsForEpochRange(
          slots = daySlots,
          startEpochMillis = startEpochMillis,
          endEpochMillis = conflictStartMs,
          fallbackDateIso = dateIso,
        ).filter { it.id != earliestConflict.id }
      } else {
        emptyList()
      }

    return SessionOverlapCheck(
      inProgressConflict = inProgressConflict,
      conflictingSlots = conflictingSlots,
      fullCoveredSlots = fullCovered,
      cappedCoveredSlots = cappedCovered,
      nextConflictStartMillis = conflictStartMs?.takeIf { it > startEpochMillis },
      cappedEndLabel = conflictStartMs?.takeIf { it > startEpochMillis }?.let { formatEpochMillisTo12HourGmt(it) },
    )
  }

  fun checkExtendSession(
    todaySlots: List<TurfSlot>,
    todayIso: String,
    activeSession: ActiveSlotSession,
    extendMinutes: Int = 30,
    closeTimeRaw: String? = null,
    nowMillis: Long = ServerClock.nowMillis(),
  ): SessionExtendCheck {
    val newEndsAt = activeSession.endsAtMillis + extendMinutes.toLong() * 60_000L
    val currentIds = activeSession.slots.map { it.id }.toSet()
    val closeTime = normalizeTimeOrDefault(closeTimeRaw, DEFAULT_CLOSE_TIME)
    val closeEpoch = computeSlotEndEpochMillis(todayIso, closeTime)

    val newlyTouched =
      todaySlots
        .filter { slot ->
          val slotDate = slot.date.ifBlank { todayIso }
          val slotStart = computeSlotStartEpochMillis(slotDate, slot.startTime)
          val slotEnd = computeSlotEndEpochMillis(slotDate, slot.endTime)
          val overlapsExtension = slotStart < newEndsAt && slotEnd > activeSession.endsAtMillis
          overlapsExtension &&
            !currentIds.contains(slot.id) &&
            (activeSession.bookingId.isNullOrBlank() || slot.bookingId != activeSession.bookingId)
        }
        .sortedBy { it.startTime }

    val blockingSlot =
      newlyTouched.firstOrNull { slot ->
        val eff = slot.effectiveStatus(nowMillis)
        eff == "booked" || eff == "blocked" || eff == "in_progress"
      }
    if (blockingSlot != null) {
      val stateWord =
        when (blockingSlot.effectiveStatus(nowMillis)) {
          "in_progress" -> "already in use"
          "booked" -> "already booked"
          else -> "blocked"
        }
      val label =
        "${formatHhMmTo12Hour(blockingSlot.startTime)}–${formatHhMmTo12Hour(blockingSlot.endTime)}"
      return SessionExtendCheck(
        canExtend = false,
        newEndsAtMillis = newEndsAt,
        additionalSlotsToClaim = emptyList(),
        reason = "Cannot extend: next slot ($label) is $stateWord.",
      )
    }

    if (newlyTouched.isEmpty() && newEndsAt > closeEpoch && activeSession.endsAtMillis <= closeEpoch) {
      return SessionExtendCheck(
        canExtend = false,
        newEndsAtMillis = newEndsAt,
        additionalSlotsToClaim = emptyList(),
        reason = "Cannot extend past closing time (${formatHhMmTo12Hour(closeTime)}).",
      )
    }

    return SessionExtendCheck(
      canExtend = true,
      newEndsAtMillis = newEndsAt,
      additionalSlotsToClaim = newlyTouched,
    )
  }

  fun findActiveSession(
    slots: List<TurfSlot>,
    nowMillis: Long = ServerClock.nowMillis(),
  ): ActiveSlotSession? {
    val activeSlots = slots.filter { it.effectiveStatus(nowMillis) == "in_progress" }.sortedBy { it.startTime }
    if (activeSlots.isEmpty()) return null
    val primaryBookingId = activeSlots.first().bookingId
    val grouped =
      if (!primaryBookingId.isNullOrBlank()) {
        activeSlots.filter { it.bookingId == primaryBookingId }
      } else {
        listOf(activeSlots.first())
      }
    val startedAtMillis = grouped.mapNotNull { it.startedAt?.toDate()?.time }.minOrNull()
    val endsAtMillis =
      grouped.mapNotNull { it.endsAt?.toDate()?.time }.maxOrNull()
        ?: computeSlotEndEpochMillis(grouped.last().date, grouped.last().endTime)
    return ActiveSlotSession(
      bookingId = primaryBookingId,
      slots = grouped,
      startTime = grouped.first().startTime,
      endTime = grouped.last().endTime,
      endsAtMillis = endsAtMillis,
      startedAtMillis = startedAtMillis,
    )
  }

  fun findExpiredInProgressSessions(
    slots: List<TurfSlot>,
    nowMillis: Long = ServerClock.nowMillis(),
  ): List<ActiveSlotSession> {
    val expired =
      slots.filter {
        it.status == "in_progress" &&
          (it.endsAt?.toDate()?.time?.let { endMs -> endMs <= nowMillis } == true)
      }
    if (expired.isEmpty()) return emptyList()
    return expired
      .groupBy { it.bookingId ?: it.id }
      .values
      .map { group ->
        val sorted = group.sortedBy { it.startTime }
        ActiveSlotSession(
          bookingId = sorted.first().bookingId,
          slots = sorted,
          startTime = sorted.first().startTime,
          endTime = sorted.last().endTime,
          endsAtMillis = sorted.mapNotNull { it.endsAt?.toDate()?.time }.maxOrNull() ?: nowMillis,
          startedAtMillis = sorted.mapNotNull { it.startedAt?.toDate()?.time }.minOrNull(),
        )
      }
  }

  fun findActiveInProgressSlot(
    slots: List<TurfSlot>,
    nowMillis: Long = ServerClock.nowMillis(),
  ): TurfSlot? = findActiveSession(slots, nowMillis)?.slots?.firstOrNull()

  fun findNextBookedSlot(
    slots: List<TurfSlot>,
    nowMillis: Long = ServerClock.nowMillis(),
  ): TurfSlot? {
    val nowHhMm = currentHhMmGmt(nowMillis)
    return slots
      .filter { it.effectiveStatus(nowMillis) == "booked" && it.endTime > nowHhMm }
      .sortedBy { it.startTime }
      .firstOrNull()
  }

  fun findNextAvailableSlotToday(
    slots: List<TurfSlot>,
    nowMillis: Long = ServerClock.nowMillis(),
  ): TurfSlot? {
    val nowHhMm = currentHhMmGmt(nowMillis)
    return slots
      .filter { it.effectiveStatus(nowMillis) == "available" && it.endTime > nowHhMm }
      .sortedBy { it.startTime }
      .firstOrNull()
  }

  fun computeLiveStatusForTurf(
    openTimeRaw: String?,
    closeTimeRaw: String?,
    slotMinutesRaw: Long?,
    isOpen: Boolean,
    todaySlots: List<TurfSlot>,
    nowMillis: Long = ServerClock.nowMillis(),
  ): TurfLiveStatusInfo {
    val openTime = normalizeTimeOrDefault(openTimeRaw, DEFAULT_OPEN_TIME)
    val closeTime = normalizeTimeOrDefault(closeTimeRaw, DEFAULT_CLOSE_TIME)
    val slotMinutes = normalizeSlotMinutes(slotMinutesRaw)
    val openMins = parseHhMmToMinutes(openTime) ?: (8 * 60)
    val closeMins = parseHhMmToMinutes(closeTime) ?: (23 * 60)
    val todayIso = todayIsoDateGmt(nowMillis)
    val nowHhMm = currentHhMmGmt(nowMillis)
    val nowMins = parseHhMmToMinutes(nowHhMm) ?: 0

    val todayDocs = todaySlots.filter { it.date.isBlank() || it.date == todayIso }
    val slotByStart = todayDocs.associateBy { it.startTime }
    val timeline = buildTodayDisplayTimeline(openTime, closeTime, slotMinutes, todayDocs, nowMillis)

    val activeSession = findActiveSession(todayDocs, nowMillis)
    if (activeSession != null) {
      val nextFreeSlot =
        timeline.firstOrNull { item ->
          item.status == "available" &&
            computeSlotStartEpochMillis(todayIso, item.startTime) >= activeSession.endsAtMillis
        }
      val untilLabel = formatEpochMillisTo12HourGmt(activeSession.endsAtMillis)
      val nextFreeLabel =
        if (nextFreeSlot != null) {
          formatHhMmTo12Hour(nextFreeSlot.startTime)
        } else {
          "tomorrow ${formatHhMmTo12Hour(openTime)}"
        }
      return TurfLiveStatusInfo(
        state = LiveTurfBadgeState.IN_USE,
        headerTag = "In use",
        slideTag = "In use",
        primaryDetail = "Until $untilLabel",
        secondaryDetail = "Next free: $nextFreeLabel",
        endsAtMillis = activeSession.endsAtMillis,
      )
    }

    if (!isOpen || nowMins < openMins || nowMins >= closeMins) {
      val opens12 = formatHhMmTo12Hour(openTime)
      return TurfLiveStatusInfo(
        state = LiveTurfBadgeState.CLOSED,
        headerTag = "Closed",
        slideTag = "Closed",
        primaryDetail = if (nowMins >= closeMins) "Opens tomorrow $opens12" else "Opens $opens12",
        secondaryDetail = "Hours: $opens12 – ${formatHhMmTo12Hour(closeTime)} GMT",
      )
    }

    val remaining =
      timeline.filter { (parseHhMmToMinutes(it.endTime) ?: 0) > nowMins }
    val currentSlot =
      remaining.firstOrNull {
        val s = parseHhMmToMinutes(it.startTime) ?: 0
        val e = parseHhMmToMinutes(it.endTime) ?: 0
        s <= nowMins && nowMins < e
      } ?: remaining.firstOrNull()

    val firstFree = remaining.firstOrNull { it.status == "available" }
    if (firstFree == null) {
      return TurfLiveStatusInfo(
        state = LiveTurfBadgeState.FULLY_BOOKED,
        headerTag = "Fully booked",
        slideTag = "Fully booked today",
        primaryDetail = "Next free: tomorrow ${formatHhMmTo12Hour(openTime)}",
        secondaryDetail = "All remaining slots today are reserved",
      )
    }

    if (currentSlot != null && currentSlot.status == "available") {
      val currentStartMins = parseHhMmToMinutes(currentSlot.startTime) ?: nowMins
      val nextOccupied =
        remaining.firstOrNull {
          (parseHhMmToMinutes(it.startTime) ?: 0) >= currentStartMins && it.status != "available"
        }
      val freeUntil = nextOccupied?.startTime ?: closeTime
      val extra =
        slotByStart.values
          .count { it.effectiveStatus(nowMillis) == "available" && (parseHhMmToMinutes(it.endTime) ?: 0) > nowMins }
      return TurfLiveStatusInfo(
        state = LiveTurfBadgeState.FREE_NOW,
        headerTag = "Free now",
        slideTag = "Free now",
        primaryDetail = "Free until ${formatHhMmTo12Hour(freeUntil)}",
        secondaryDetail =
          if (extra > 0) "$extra open slots left today"
          else "Open ${formatHhMmTo12Hour(openTime)} – ${formatHhMmTo12Hour(closeTime)} GMT",
      )
    }

    val nextFree12 = formatHhMmTo12Hour(firstFree.startTime)
    val isBlocked = currentSlot?.status == "blocked"
    return TurfLiveStatusInfo(
      state = LiveTurfBadgeState.BOOKED_NOW,
      headerTag = if (isBlocked) "Blocked" else "Booked",
      slideTag = if (isBlocked) "Blocked now" else "Booked now",
      primaryDetail = "Until $nextFree12",
      secondaryDetail = "Next free: $nextFree12",
    )
  }

  fun buildTodayDisplayTimeline(
    openTimeRaw: String?,
    closeTimeRaw: String?,
    slotMinutesRaw: Long?,
    todaySlots: List<TurfSlot>,
    nowMillis: Long = ServerClock.nowMillis(),
  ): List<DisplaySlotTimelineItem> {
    val openTime = normalizeTimeOrDefault(openTimeRaw, DEFAULT_OPEN_TIME)
    val closeTime = normalizeTimeOrDefault(closeTimeRaw, DEFAULT_CLOSE_TIME)
    val slotMinutes = normalizeSlotMinutes(slotMinutesRaw)
    val windows = generateSlotWindows(openTime, closeTime, slotMinutes)
    val byStart = todaySlots.associateBy { it.startTime }

    val merged =
      windows.map { w ->
        val slot = byStart[w.startTime]
        val rawStatus = slot?.effectiveStatus(nowMillis) ?: "available"
        val normalizedStatus = if (rawStatus == "completed") "available" else rawStatus
        DisplaySlotTimelineItem(
          startTime = w.startTime,
          endTime = w.endTime,
          status = normalizedStatus,
        )
      }

    // Include any extra slot docs outside standard grid cleanly (status & times only)
    val extraSlots =
      todaySlots
        .filter { slot -> windows.none { it.startTime == slot.startTime } }
        .map { slot ->
          val rawStatus = slot.effectiveStatus(nowMillis)
          DisplaySlotTimelineItem(
            startTime = slot.startTime,
            endTime = slot.endTime,
            status = if (rawStatus == "completed") "available" else rawStatus,
          )
        }
    return (merged + extraSlots).sortedBy { it.startTime }
  }

  // =========================================================================
  // FLEXIBLE AVAILABILITY / BUSY TIME RANGES HELPERS (GMT + SERVER CLOCK)
  // =========================================================================

  const val DEFAULT_MAX_BOOKING_MINUTES = 180L
  val MAX_BOOKING_DURATION_OPTIONS: List<Long> = listOf(60L, 90L, 120L, 180L, 240L, 0L)

  fun normalizeMaxBookingMinutes(raw: Long?): Long =
    when (raw) {
      0L, 60L, 90L, 120L, 180L, 240L -> raw
      else -> DEFAULT_MAX_BOOKING_MINUTES
    }

  fun formatMaxBookingMinutesLabel(minutes: Long): String =
    when (normalizeMaxBookingMinutes(minutes)) {
      60L -> "1h"
      90L -> "1.5h"
      120L -> "2h"
      180L -> "3h"
      240L -> "4h"
      0L -> "No limit"
      else -> "3h"
    }

  fun formatDurationMinutesLabel(durationMinutes: Int): String {
    if (durationMinutes <= 0) return "0m"
    val hours = durationMinutes / 60
    val mins = durationMinutes % 60
    return when {
      hours > 0 && mins == 30 -> "$hours.5 hrs"
      hours == 1 && mins == 0 -> "1 hr"
      hours > 1 && mins == 0 -> "$hours hrs"
      hours == 0 -> "${mins}m"
      else -> "${hours}h ${mins}m"
    }
  }

  fun formatTimelineDurationLabel(durationMinutes: Int): String {
    if (durationMinutes <= 0) return "0 min"
    val hours = durationMinutes / 60
    val mins = durationMinutes % 60
    val hrPart =
      when {
        hours == 1 -> "1 hr"
        hours > 1 -> "$hours hrs"
        else -> ""
      }
    val minPart = if (mins > 0) "$mins min" else ""
    return listOf(hrPart, minPart).filter { it.isNotEmpty() }.joinToString(" ")
  }

  /**
   * Matches firestore.rules exact whole-dalasi rounding:
   * int((durationMinutes * pricePerHour + 30) / 60)
   */
  fun calculatePriceDalasi(durationMinutes: Int, pricePerHour: Long): Long {
    val safeDur = durationMinutes.toLong().coerceAtLeast(0L)
    val safeRate = pricePerHour.coerceAtLeast(0L)
    return ((safeDur * safeRate) + 30L) / 60L
  }

  fun dayStartEpochMillisGmt(dateIso: String): Long =
    computeSlotStartEpochMillis(dateIso, "00:00")

  fun minuteOfDayGmt(dateIso: String, epochMillis: Long): Int {
    val dayStart = dayStartEpochMillisGmt(dateIso)
    return ((epochMillis - dayStart) / 60_000L).toInt().coerceIn(0, 24 * 60)
  }

  fun minuteOfDayCeilGmt(dateIso: String, epochMillis: Long): Int {
    val dayStart = dayStartEpochMillisGmt(dateIso)
    val diff = (epochMillis - dayStart).coerceAtLeast(0L)
    return ((diff + 59_999L) / 60_000L).toInt().coerceIn(0, 24 * 60)
  }

  fun busyRangesFromLegacySlots(
    slots: List<com.example.data.model.TurfSlot>,
    dateIso: String,
    nowMillis: Long = ServerClock.nowMillis(),
  ): List<com.example.data.model.BusyRange> {
    val occupying =
      slots.filter { slot ->
        val eff = slot.effectiveStatus(nowMillis)
        eff == "booked" || eff == "in_progress" || eff == "blocked"
      }
    if (occupying.isEmpty()) return emptyList()

    val grouped = occupying.groupBy { slot -> slot.bookingId?.takeIf { it.isNotBlank() } ?: slot.id }
    return grouped.entries.mapNotNull { (key, group) ->
      val sorted = group.sortedBy { it.startTime }
      val first = sorted.first()
      val last = sorted.last()
      val effStatus =
        if (sorted.any { it.effectiveStatus(nowMillis) == "in_progress" }) "in_progress"
        else first.effectiveStatus(nowMillis)
      val dIso = first.date.ifBlank { dateIso }
      val startMins = parseHhMmToMinutes(first.startTime) ?: return@mapNotNull null
      val endMins = parseHhMmToMinutes(last.endTime) ?: return@mapNotNull null
      val schedStartMs = computeSlotStartEpochMillis(dIso, first.startTime)
      val schedEndMs = computeSlotEndEpochMillis(dIso, last.endTime)
      val startedTs = sorted.mapNotNull { it.startedAt }.minByOrNull { it.toDate().time }
      val endsTs = sorted.mapNotNull { it.endsAt }.maxByOrNull { it.toDate().time }
      val effStart = startedTs?.toDate()?.time ?: schedStartMs
      val effEnd = endsTs?.toDate()?.time ?: schedEndMs
      val durMins = ((effEnd - effStart) / 60_000L).coerceAtLeast(1L)
      com.example.data.model.BusyRange(
        id = key,
        kind = if (effStatus == "blocked") "block" else "walk_in",
        status = effStatus,
        startMinute = startMins.toLong(),
        endMinute = endMins.toLong(),
        startAtMillis = schedStartMs,
        endAtMillis = schedEndMs,
        durationMinutes = durMins,
        startedAt = startedTs,
        endsAt = endsTs,
      )
    }.sortedBy { it.effectiveStartMillis() }
  }

  // =========================================================================
  // OPENING HOURS (24/7, SAME-DAY, AND AFTER-MIDNIGHT SUPPORT)
  // =========================================================================

  /**
   * Returns open minute intervals `[startMin, endMin)` on a GMT calendar date [0..1440].
   * - `24_7`: `[(0, 1440)]`
   * - Same-day `08:00`..`23:00`: `[(480, 1380)]`
   * - After-midnight `16:00`..`02:00`: `[(0, 120), (960, 1440)]` (00:00–02:00 + 16:00–24:00)
   */
  fun openMinuteBands(openingHours: com.example.data.model.TurfOpeningHours): List<Pair<Int, Int>> {
    val norm = openingHours.normalized()
    if (norm.is24Hours()) return listOf(0 to 24 * 60)
    val openMins = (parseHhMmToMinutes(norm.openTime) ?: (8 * 60)).coerceIn(0, 24 * 60 - 1)
    val closeMins = (parseHhMmToMinutes(norm.closeTime) ?: (23 * 60)).coerceIn(0, 24 * 60)
    return when {
      closeMins == openMins -> emptyList()
      closeMins > openMins -> listOf(openMins to closeMins)
      closeMins == 0 -> listOf(openMins to 24 * 60)
      else -> listOf(0 to closeMins, openMins to 24 * 60)
    }
  }

  fun isMomentOpen(
    minuteOfDay: Int,
    openingHours: com.example.data.model.TurfOpeningHours,
  ): Boolean {
    if (minuteOfDay < 0 || minuteOfDay >= 24 * 60) return false
    return openMinuteBands(openingHours).any { (s, e) -> minuteOfDay in s until e }
  }

  fun isRangeWithinOpeningHours(
    startMinute: Int,
    endMinute: Int,
    openingHours: com.example.data.model.TurfOpeningHours,
  ): Boolean {
    if (endMinute <= startMinute || startMinute < 0 || endMinute > 24 * 60) return false
    return openMinuteBands(openingHours).any { (s, e) -> startMinute >= s && endMinute <= e }
  }

  fun formatOpeningHoursLabel(openingHours: com.example.data.model.TurfOpeningHours): String {
    val norm = openingHours.normalized()
    if (norm.is24Hours()) return "Open 24/7"
    val open12 = formatHhMmTo12Hour(norm.openTime)
    val close12 = formatHhMmTo12Hour(norm.closeTime)
    return if (norm.closesAfterMidnight()) "$open12 – $close12 (+1 day)" else "$open12 – $close12"
  }

  fun findBandCloseEpochMillis(
    dateIso: String,
    referenceMillis: Long,
    openingHours: com.example.data.model.TurfOpeningHours,
  ): Long? {
    val dayStartMs = dayStartEpochMillisGmt(dateIso)
    val bands = openMinuteBands(openingHours)
    for ((s, e) in bands) {
      val sMs = dayStartMs + s * 60_000L
      val eMs = dayStartMs + e * 60_000L
      if (referenceMillis in sMs until eMs) {
        return eMs
      }
    }
    val lastEnd = bands.lastOrNull()?.second ?: return null
    return dayStartMs + lastEnd * 60_000L
  }

  fun findBookingsOutsideOpeningHours(
    bookings: List<com.example.data.model.TurfVenueBooking>,
    newHours: com.example.data.model.TurfOpeningHours,
    nowMillis: Long = ServerClock.nowMillis(),
  ): List<com.example.data.model.TurfVenueBooking> {
    val norm = newHours.normalized()
    if (norm.is24Hours()) return emptyList()
    val todayIso = todayIsoDateGmt(nowMillis)
    return bookings.filter { booking ->
      val isActive = booking.status == "confirmed" || booking.status == "in_progress"
      if (!isActive) return@filter false
      val isFutureOrCurrent =
        if (booking.endAtMillis > 0L) booking.endAtMillis > nowMillis
        else booking.date >= todayIso
      if (!isFutureOrCurrent) return@filter false

      val dateIso = booking.date
      val dayStartMs = if (isValidIsoDate(dateIso)) dayStartEpochMillisGmt(dateIso) else 0L
      val startMin: Int
      val endMin: Int
      if (dayStartMs > 0L && booking.startAtMillis > 0L && booking.endAtMillis > booking.startAtMillis) {
        startMin = minuteOfDayGmt(dateIso, booking.startAtMillis)
        endMin = minuteOfDayCeilGmt(dateIso, booking.endAtMillis)
      } else {
        startMin = parseHhMmToMinutes(booking.startTime) ?: return@filter false
        val parsedEnd = parseHhMmToMinutes(booking.endTime) ?: return@filter false
        endMin = if (parsedEnd == 0 && startMin > 0) 24 * 60 else parsedEnd
      }
      !isRangeWithinOpeningHours(startMin, endMin, norm)
    }.sortedBy { it.startAtMillis }
  }

  /**
   * Computes free windows inside [openTime, closeTime) for [dateIso] by subtracting active
   * busy ranges. When [trimToNow] is true and [dateIso] == today, trims past times to [nowMillis].
   */
  fun calculateFreeWindows(
    dateIso: String,
    openTimeRaw: String?,
    closeTimeRaw: String?,
    activeRanges: List<com.example.data.model.BusyRange>,
    nowMillis: Long = ServerClock.nowMillis(),
    trimToNow: Boolean = false,
  ): List<com.example.data.model.FreeWindow> {
    val hours =
      com.example.data.model.TurfOpeningHours(
        mode = com.example.data.model.TurfOpeningHours.MODE_CUSTOM,
        openTime = normalizeTimeOrDefault(openTimeRaw, DEFAULT_OPEN_TIME),
        closeTime = normalizeTimeOrDefault(closeTimeRaw, DEFAULT_CLOSE_TIME),
      )
    return calculateFreeWindows(
      dateIso = dateIso,
      openingHours = hours,
      activeRanges = activeRanges,
      nowMillis = nowMillis,
      trimToNow = trimToNow,
    )
  }

  fun calculateFreeWindows(
    dateIso: String,
    openingHours: com.example.data.model.TurfOpeningHours,
    activeRanges: List<com.example.data.model.BusyRange>,
    nowMillis: Long = ServerClock.nowMillis(),
    trimToNow: Boolean = false,
  ): List<com.example.data.model.FreeWindow> {
    val bands = openMinuteBands(openingHours)
    if (bands.isEmpty()) return emptyList()

    val todayIso = todayIsoDateGmt(nowMillis)
    if (trimToNow && dateIso < todayIso) return emptyList()

    val dayStartMs = dayStartEpochMillisGmt(dateIso)
    val activeBlocking = activeRanges.filter { it.isBlockingAvailability(nowMillis) }
    val freeWindows = mutableListOf<com.example.data.model.FreeWindow>()

    for ((bandOpenMins, bandCloseMins) in bands) {
      val rawOpenMs = dayStartMs + bandOpenMins * 60_000L
      val bandCloseMs = dayStartMs + bandCloseMins * 60_000L
      val effectiveOpenMs =
        if (trimToNow && dateIso == todayIso) maxOf(rawOpenMs, nowMillis) else rawOpenMs
      if (effectiveOpenMs >= bandCloseMs) continue

      val clampedBusy =
        activeBlocking
          .mapNotNull { range ->
            val s = maxOf(range.effectiveStartMillis(), effectiveOpenMs)
            val e = minOf(range.effectiveEndMillis(), bandCloseMs)
            if (e > s) s to e else null
          }
          .sortedBy { it.first }

      val merged = mutableListOf<Pair<Long, Long>>()
      for ((s, e) in clampedBusy) {
        if (merged.isEmpty() || s > merged.last().second) {
          merged += s to e
        } else {
          val last = merged.removeAt(merged.lastIndex)
          merged += last.first to maxOf(last.second, e)
        }
      }

      var cursorMs = effectiveOpenMs
      for ((busyStart, busyEnd) in merged) {
        if (busyStart > cursorMs) {
          freeWindows +=
            com.example.data.model.FreeWindow(
              startMinute = minuteOfDayGmt(dateIso, cursorMs),
              endMinute = minuteOfDayGmt(dateIso, busyStart),
              startAtMillis = cursorMs,
              endAtMillis = busyStart,
            )
        }
        cursorMs = maxOf(cursorMs, busyEnd)
      }
      if (cursorMs < bandCloseMs) {
        freeWindows +=
          com.example.data.model.FreeWindow(
            startMinute = minuteOfDayGmt(dateIso, cursorMs),
            endMinute = minuteOfDayGmt(dateIso, bandCloseMs),
            startAtMillis = cursorMs,
            endAtMillis = bandCloseMs,
          )
      }
    }
    return freeWindows.filter { it.endAtMillis > it.startAtMillis }.sortedBy { it.startAtMillis }
  }

  /**
   * Player booking start times: 30-minute steps strictly in the future (`> nowMillis`)
   * with at least 60 minutes remaining inside a free window before closing or next busy range.
   */
  fun generatePlayerStartMinutes(
    dateIso: String,
    freeWindows: List<com.example.data.model.FreeWindow>,
    nowMillis: Long = ServerClock.nowMillis(),
  ): List<Int> {
    val dayStartMs = dayStartEpochMillisGmt(dateIso)
    val result = linkedSetOf<Int>()
    for (w in freeWindows) {
      if (w.endAtMillis - w.startAtMillis < 60L * 60_000L) continue
      val earliestAllowedMs = maxOf(w.startAtMillis, nowMillis + 1_000L)
      val earliestMinute = ((earliestAllowedMs - dayStartMs + 59_999L) / 60_000L).toInt()
      var m = ((earliestMinute + 29) / 30) * 30
      while (dayStartMs + (m + 60) * 60_000L <= w.endAtMillis) {
        if (dayStartMs + m * 60_000L >= w.startAtMillis && dayStartMs + m * 60_000L > nowMillis) {
          result += m
        }
        m += 30
      }
    }
    return result.sorted()
  }

  /**
   * Valid duration choices (in minutes, 30-min steps, >= 60) from [startMinute]
   * capped by the containing free window, closing time, and [maxBookingMinutesRaw].
   */
  fun generateDurationOptionsMinutes(
    dateIso: String,
    startMinute: Int,
    freeWindows: List<com.example.data.model.FreeWindow>,
    closeTimeRaw: String?,
    maxBookingMinutesRaw: Long?,
  ): List<Int> {
    val closeMins =
      (parseHhMmToMinutes(normalizeTimeOrDefault(closeTimeRaw, DEFAULT_CLOSE_TIME)) ?: (23 * 60))
        .coerceIn(0, 24 * 60)
    val dayStartMs = dayStartEpochMillisGmt(dateIso)
    val startMs = dayStartMs + startMinute * 60_000L
    val container =
      freeWindows.firstOrNull { w ->
        startMs >= w.startAtMillis && startMs + 60L * 60_000L <= w.endAtMillis
      } ?: return emptyList()

    val windowEndMins = ((container.endAtMillis - dayStartMs) / 60_000L).toInt()
    val effectiveCloseCap = if (closeMins > startMinute) closeMins else 24 * 60
    val hardEndMins = minOf(windowEndMins, effectiveCloseCap, 24 * 60)
    val maxWindowDur = hardEndMins - startMinute
    val normalizedMax = normalizeMaxBookingMinutes(maxBookingMinutesRaw)
    val turfLimit = if (normalizedMax == 0L) 24 * 60 else normalizedMax.toInt()
    val effectiveLimit = minOf(maxWindowDur, turfLimit)
    if (effectiveLimit < 60) return emptyList()

    val options = mutableListOf<Int>()
    var d = 60
    while (d <= effectiveLimit) {
      options += d
      d += 30
    }
    return options
  }

  fun generateDurationOptionsMinutes(
    dateIso: String,
    startMinute: Int,
    freeWindows: List<com.example.data.model.FreeWindow>,
    openingHours: com.example.data.model.TurfOpeningHours,
    maxBookingMinutesRaw: Long?,
  ): List<Int> {
    val band = openMinuteBands(openingHours).firstOrNull { (s, e) -> startMinute in s until e } ?: return emptyList()
    val dayStartMs = dayStartEpochMillisGmt(dateIso)
    val startMs = dayStartMs + startMinute * 60_000L
    val container =
      freeWindows.firstOrNull { w ->
        startMs >= w.startAtMillis && startMs + 60L * 60_000L <= w.endAtMillis
      } ?: return emptyList()

    val windowEndMins = ((container.endAtMillis - dayStartMs) / 60_000L).toInt()
    val hardEndMins = minOf(windowEndMins, band.second, 24 * 60)
    val maxWindowDur = hardEndMins - startMinute
    val normalizedMax = normalizeMaxBookingMinutes(maxBookingMinutesRaw)
    val turfLimit = if (normalizedMax == 0L) 24 * 60 else normalizedMax.toInt()
    val effectiveLimit = minOf(maxWindowDur, turfLimit)
    if (effectiveLimit < 60) return emptyList()

    val options = mutableListOf<Int>()
    var d = 60
    while (d <= effectiveLimit) {
      options += d
      d += 30
    }
    return options
  }

  /**
   * Owner walk-in start times: current minute (rounded down/current) + remaining 30-min steps inside free windows.
   */
  fun generateOwnerStartMinutes(
    dateIso: String,
    openTimeRaw: String?,
    closeTimeRaw: String?,
    activeRanges: List<com.example.data.model.BusyRange>,
    nowMillis: Long = ServerClock.nowMillis(),
  ): List<Int> =
    generateOwnerStartMinutes(
      dateIso = dateIso,
      openingHours =
        com.example.data.model.TurfOpeningHours(
          mode = com.example.data.model.TurfOpeningHours.MODE_CUSTOM,
          openTime = normalizeTimeOrDefault(openTimeRaw, DEFAULT_OPEN_TIME),
          closeTime = normalizeTimeOrDefault(closeTimeRaw, DEFAULT_CLOSE_TIME),
        ),
      activeRanges = activeRanges,
      nowMillis = nowMillis,
    )

  fun generateOwnerStartMinutes(
    dateIso: String,
    openingHours: com.example.data.model.TurfOpeningHours,
    activeRanges: List<com.example.data.model.BusyRange>,
    nowMillis: Long = ServerClock.nowMillis(),
  ): List<Int> {
    val isToday = dateIso == todayIsoDateGmt(nowMillis)
    val freeWindows =
      calculateFreeWindows(
        dateIso = dateIso,
        openingHours = openingHours,
        activeRanges = activeRanges,
        nowMillis = nowMillis,
        trimToNow = isToday,
      )
    val dayStartMs = dayStartEpochMillisGmt(dateIso)
    val result = linkedSetOf<Int>()
    val nowMin = minuteOfDayGmt(dateIso, nowMillis)
    for (w in freeWindows) {
      if (w.endAtMillis - w.startAtMillis < 30L * 60_000L) continue
      if (isToday && nowMin in w.startMinute..(w.endMinute - 30)) {
        result += nowMin
      }
      var m = ((w.startMinute + 29) / 30) * 30
      while (dayStartMs + (m + 30) * 60_000L <= w.endAtMillis) {
        result += m
        m += 30
      }
    }
    return result.sorted()
  }

  fun findActiveBusyRange(
    ranges: List<com.example.data.model.BusyRange>,
    nowMillis: Long = ServerClock.nowMillis(),
  ): com.example.data.model.BusyRange? =
    ranges
      .filter { it.effectiveStatus(nowMillis) == "in_progress" }
      .minByOrNull { it.effectiveStartMillis() }

  fun findExpiredBusyRanges(
    ranges: List<com.example.data.model.BusyRange>,
    nowMillis: Long = ServerClock.nowMillis(),
  ): List<com.example.data.model.BusyRange> =
    ranges.filter { range ->
      range.status == "in_progress" && range.effectiveEndMillis() <= nowMillis
    }

  fun buildFlexibleDayTimeline(
    dateIso: String,
    openTimeRaw: String?,
    closeTimeRaw: String?,
    activeRanges: List<com.example.data.model.BusyRange>,
    nowMillis: Long = ServerClock.nowMillis(),
    isOpen: Boolean = true,
    includePassedBusy: Boolean = false,
  ): FlexibleDayTimelineResult =
    buildFlexibleDayTimeline(
      dateIso = dateIso,
      openingHours =
        com.example.data.model.TurfOpeningHours(
          mode = com.example.data.model.TurfOpeningHours.MODE_CUSTOM,
          openTime = normalizeTimeOrDefault(openTimeRaw, DEFAULT_OPEN_TIME),
          closeTime = normalizeTimeOrDefault(closeTimeRaw, DEFAULT_CLOSE_TIME),
        ),
      activeRanges = activeRanges,
      nowMillis = nowMillis,
      isOpen = isOpen,
      includePassedBusy = includePassedBusy,
    )

  fun buildFlexibleDayTimeline(
    dateIso: String,
    openingHours: com.example.data.model.TurfOpeningHours,
    activeRanges: List<com.example.data.model.BusyRange>,
    nowMillis: Long = ServerClock.nowMillis(),
    isOpen: Boolean = true,
    includePassedBusy: Boolean = false,
  ): FlexibleDayTimelineResult {
    val normHours = openingHours.normalized()
    val bands = openMinuteBands(normHours)
    val open12 = if (normHours.is24Hours()) "12:00 AM" else formatHhMmTo12Hour(normHours.openTime)
    val close12 = if (normHours.is24Hours()) "12:00 AM" else formatHhMmTo12Hour(normHours.closeTime)
    val now12 = formatEpochMillisTo12HourGmt(nowMillis)

    val todayIso = todayIsoDateGmt(nowMillis)
    val isToday = dateIso == todayIso
    val isPastDate = dateIso < todayIso

    if (bands.isEmpty()) {
      val phase =
        when {
          isPastDate -> DayOpenPhase.PAST_DATE
          isToday -> DayOpenPhase.CLOSED_FOR_TODAY
          else -> DayOpenPhase.FUTURE_OR_FULL_DAY
        }
      return FlexibleDayTimelineResult(
        phase = phase,
        openTime12 = open12,
        closeTime12 = close12,
        nowTime12 = now12,
        statusBannerText = if (isToday) "Closed for today" else null,
        entries = emptyList(),
      )
    }

    val active =
      activeRanges
        .filter { it.isBlockingAvailability(nowMillis) }
        .sortedBy { it.effectiveStartMillis() }

    if (isPastDate) {
      val passedItems =
        if (includePassedBusy) {
          active.map { r ->
            val sMs = r.effectiveStartMillis()
            val eMs = r.effectiveEndMillis()
            FlexibleTimelineEntry(
              id = r.id,
              isFreeWindow = false,
              status = "passed",
              kind = r.kind,
              startAtMillis = sMs,
              endAtMillis = eMs,
              startTime = hhMmFromEpochMillisGmt(sMs),
              endTime = endHhMmFromEpochMillisGmt(dateIso, eMs),
              durationMinutes = ((eMs - sMs) / 60_000L).toInt().coerceAtLeast(1),
              range = r,
              isPassed = true,
            )
          }
        } else {
          emptyList()
        }
      return FlexibleDayTimelineResult(
        phase = DayOpenPhase.PAST_DATE,
        openTime12 = open12,
        closeTime12 = close12,
        nowTime12 = now12,
        statusBannerText = null,
        entries = passedItems,
      )
    }

    if (!isToday) {
      val free =
        calculateFreeWindows(
          dateIso = dateIso,
          openingHours = normHours,
          activeRanges = active,
          nowMillis = nowMillis,
          trimToNow = false,
        )
      val busyItems =
        active.map { r ->
          val sMs = r.effectiveStartMillis()
          val eMs = r.effectiveEndMillis()
          FlexibleTimelineEntry(
            id = r.id,
            isFreeWindow = false,
            status = r.effectiveStatus(nowMillis),
            kind = r.kind,
            startAtMillis = sMs,
            endAtMillis = eMs,
            startTime = hhMmFromEpochMillisGmt(sMs),
            endTime = endHhMmFromEpochMillisGmt(dateIso, eMs),
            durationMinutes = ((eMs - sMs) / 60_000L).toInt().coerceAtLeast(1),
            range = r,
          )
        }
      val freeItems =
        free.map { w ->
          FlexibleTimelineEntry(
            id = "free_${w.startAtMillis}_${w.endAtMillis}",
            isFreeWindow = true,
            status = "available",
            kind = "free",
            startAtMillis = w.startAtMillis,
            endAtMillis = w.endAtMillis,
            startTime = hhMmFromEpochMillisGmt(w.startAtMillis),
            endTime = endHhMmFromEpochMillisGmt(dateIso, w.endAtMillis),
            durationMinutes = w.durationMinutes,
            freeWindow = w,
          )
        }
      val entries =
        (busyItems + freeItems).sortedWith(
          compareBy<FlexibleTimelineEntry> { it.startAtMillis }.thenBy { if (it.isFreeWindow) 1 else 0 }
        )
      return FlexibleDayTimelineResult(
        phase = DayOpenPhase.FUTURE_OR_FULL_DAY,
        openTime12 = open12,
        closeTime12 = close12,
        nowTime12 = now12,
        statusBannerText = null,
        entries = entries,
      )
    }

    // TODAY (server-calibrated GMT time)
    val nowMin = minuteOfDayGmt(dateIso, nowMillis)
    val isNowInsideAnyBand = bands.any { (s, e) -> nowMin in s until e }
    val nextBandToday = bands.firstOrNull { (s, _) -> nowMin < s }

    val phase =
      when {
        !isOpen -> DayOpenPhase.CLOSED_FOR_TODAY
        isNowInsideAnyBand -> DayOpenPhase.OPEN_NOW_TODAY
        nextBandToday != null -> DayOpenPhase.BEFORE_OPEN_TODAY
        else -> DayOpenPhase.CLOSED_FOR_TODAY
      }

    val nextOpenToday12 = nextBandToday?.let { formatHhMmTo12Hour(minutesToHhMm(it.first)) } ?: open12
    val statusBannerText =
      when (phase) {
        DayOpenPhase.BEFORE_OPEN_TODAY -> "Opens at $nextOpenToday12"
        DayOpenPhase.CLOSED_FOR_TODAY -> "Closed for today"
        else -> null
      }

    val busyItems =
      active.mapNotNull { r ->
        val sMs = r.effectiveStartMillis()
        val eMs = r.effectiveEndMillis()
        val passed = eMs <= nowMillis
        if (passed && !includePassedBusy) {
          return@mapNotNull null
        }
        val effStatus = if (passed) "passed" else r.effectiveStatus(nowMillis)
        val isCurrent = !passed && sMs <= nowMillis && nowMillis < eMs
        FlexibleTimelineEntry(
          id = r.id,
          isFreeWindow = false,
          status = effStatus,
          kind = r.kind,
          startAtMillis = sMs,
          endAtMillis = eMs,
          startTime = hhMmFromEpochMillisGmt(sMs),
          endTime = endHhMmFromEpochMillisGmt(dateIso, eMs),
          durationMinutes = ((eMs - sMs) / 60_000L).toInt().coerceAtLeast(1),
          range = r,
          startsAtNow = false,
          isCurrent = isCurrent,
          isPassed = passed,
        )
      }

    val freeItems =
      if (phase == DayOpenPhase.CLOSED_FOR_TODAY) {
        emptyList()
      } else {
        val free =
          calculateFreeWindows(
            dateIso = dateIso,
            openingHours = normHours,
            activeRanges = active,
            nowMillis = nowMillis,
            trimToNow = true,
          )
        free.map { w ->
          val containsNow =
            phase == DayOpenPhase.OPEN_NOW_TODAY &&
              w.startAtMillis <= nowMillis &&
              nowMillis < w.endAtMillis
          FlexibleTimelineEntry(
            id = "free_${w.startAtMillis}_${w.endAtMillis}",
            isFreeWindow = true,
            status = "available",
            kind = "free",
            startAtMillis = w.startAtMillis,
            endAtMillis = w.endAtMillis,
            startTime = hhMmFromEpochMillisGmt(w.startAtMillis),
            endTime = endHhMmFromEpochMillisGmt(dateIso, w.endAtMillis),
            durationMinutes = w.durationMinutes,
            freeWindow = w,
            startsAtNow = containsNow,
            isCurrent = containsNow,
            isPassed = false,
          )
        }
      }

    val entries =
      (busyItems + freeItems).sortedWith(
        compareBy<FlexibleTimelineEntry> { it.startAtMillis }.thenBy { if (it.isFreeWindow) 1 else 0 }
      )

    return FlexibleDayTimelineResult(
      phase = phase,
      openTime12 = nextOpenToday12,
      closeTime12 = close12,
      nowTime12 = now12,
      statusBannerText = statusBannerText,
      entries = entries,
    )
  }

  fun buildFlexibleTimeline(
    dateIso: String,
    openTimeRaw: String?,
    closeTimeRaw: String?,
    activeRanges: List<com.example.data.model.BusyRange>,
    nowMillis: Long = ServerClock.nowMillis(),
    isOpen: Boolean = true,
    includePassedBusy: Boolean = false,
  ): List<FlexibleTimelineEntry> =
    buildFlexibleDayTimeline(
      dateIso = dateIso,
      openTimeRaw = openTimeRaw,
      closeTimeRaw = closeTimeRaw,
      activeRanges = activeRanges,
      nowMillis = nowMillis,
      isOpen = isOpen,
      includePassedBusy = includePassedBusy,
    ).entries

  fun computeLiveStatusFromSchedule(
    openTimeRaw: String?,
    closeTimeRaw: String?,
    isOpen: Boolean,
    dateIso: String,
    daySchedule: com.example.data.model.TurfDaySchedule?,
    fallbackTodaySlots: List<TurfSlot> = emptyList(),
    nowMillis: Long = ServerClock.nowMillis(),
  ): TurfLiveStatusInfo =
    computeLiveStatusFromSchedule(
      openingHours =
        com.example.data.model.TurfOpeningHours(
          mode = com.example.data.model.TurfOpeningHours.MODE_CUSTOM,
          openTime = normalizeTimeOrDefault(openTimeRaw, DEFAULT_OPEN_TIME),
          closeTime = normalizeTimeOrDefault(closeTimeRaw, DEFAULT_CLOSE_TIME),
        ),
      isOpen = isOpen,
      dateIso = dateIso,
      daySchedule = daySchedule,
      fallbackTodaySlots = fallbackTodaySlots,
      nowMillis = nowMillis,
    )

  fun computeLiveStatusFromSchedule(
    openingHours: com.example.data.model.TurfOpeningHours,
    isOpen: Boolean,
    dateIso: String,
    daySchedule: com.example.data.model.TurfDaySchedule?,
    fallbackTodaySlots: List<TurfSlot> = emptyList(),
    nowMillis: Long = ServerClock.nowMillis(),
  ): TurfLiveStatusInfo {
    val normHours = openingHours.normalized()
    val bands = openMinuteBands(normHours)
    val hoursLabel = formatOpeningHoursLabel(normHours)
    val nowMin = minuteOfDayGmt(dateIso, nowMillis)
    val currentBand = bands.firstOrNull { (s, e) -> nowMin in s until e }
    val nextBandToday = bands.firstOrNull { (s, _) -> nowMin < s }
    val firstBandStart = bands.firstOrNull()?.first ?: 0
    val nextOpenLabel =
      when {
        nextBandToday != null -> formatHhMmTo12Hour(minutesToHhMm(nextBandToday.first))
        normHours.is24Hours() -> "tomorrow"
        else -> "tomorrow ${formatHhMmTo12Hour(minutesToHhMm(firstBandStart))}"
      }

    val activeRanges =
      if (daySchedule != null) {
        daySchedule.sortedActiveRanges(nowMillis)
      } else {
        busyRangesFromLegacySlots(fallbackTodaySlots, dateIso, nowMillis)
      }

    val freeAfterNow =
      calculateFreeWindows(
        dateIso = dateIso,
        openingHours = normHours,
        activeRanges = activeRanges,
        nowMillis = nowMillis,
        trimToNow = true,
      )

    val activeSession = findActiveBusyRange(activeRanges, nowMillis)
    if (activeSession != null) {
      val endsAt = activeSession.effectiveEndMillis()
      val nextFreeWindow =
        freeAfterNow.firstOrNull { w ->
          val candStart = maxOf(w.startAtMillis, endsAt)
          w.endAtMillis - candStart >= 30L * 60_000L
        }
      val nextFreeLabel =
        if (nextFreeWindow != null) {
          formatEpochMillisTo12HourGmt(maxOf(nextFreeWindow.startAtMillis, endsAt))
        } else {
          nextOpenLabel
        }
      return TurfLiveStatusInfo(
        state = LiveTurfBadgeState.IN_USE,
        headerTag = "In use",
        slideTag = "In use",
        primaryDetail = "Until ${formatEpochMillisTo12HourGmt(endsAt)}",
        secondaryDetail = "Next free: $nextFreeLabel",
        endsAtMillis = endsAt,
      )
    }

    if (!isOpen || currentBand == null) {
      val isBeforeOpenLaterToday = isOpen && nextBandToday != null
      val isClosedForToday = !isOpen || !isBeforeOpenLaterToday
      val opens12 = nextBandToday?.let { formatHhMmTo12Hour(minutesToHhMm(it.first)) } ?: formatHhMmTo12Hour(normHours.openTime)
      return TurfLiveStatusInfo(
        state = LiveTurfBadgeState.CLOSED,
        headerTag = "Closed",
        slideTag = if (isClosedForToday) "Closed for today" else "Closed",
        primaryDetail = if (isClosedForToday) "Closed for today" else "Opens at $opens12",
        secondaryDetail =
          if (isClosedForToday) "Pick tomorrow • Opens at $opens12"
          else "Hours: $hoursLabel GMT",
      )
    }

    val bookableFree = freeAfterNow.filter { it.endAtMillis - it.startAtMillis >= 60L * 60_000L }
    val currentFreeWindow =
      freeAfterNow.firstOrNull { w -> w.startAtMillis <= nowMillis && nowMillis < w.endAtMillis }

    if (currentFreeWindow != null) {
      val nextWindowCount = bookableFree.size
      return TurfLiveStatusInfo(
        state = LiveTurfBadgeState.FREE_NOW,
        headerTag = "Free now",
        slideTag = "Free now",
        primaryDetail =
          if (normHours.is24Hours() && currentFreeWindow.endMinute == 24 * 60 && freeAfterNow.size == 1) {
            "Open 24/7"
          } else {
            "Free until ${formatEpochMillisTo12HourGmt(currentFreeWindow.endAtMillis)}"
          },
        secondaryDetail =
          when {
            nextWindowCount > 1 -> "$nextWindowCount open windows left today"
            normHours.is24Hours() -> "Hours: $hoursLabel"
            else -> "Hours: $hoursLabel GMT"
          },
      )
    }

    val currentBusy =
      activeRanges.firstOrNull { r ->
        r.effectiveStartMillis() <= nowMillis && nowMillis < r.effectiveEndMillis()
      }
    val nextFreeWindow =
      freeAfterNow.firstOrNull { w -> w.endAtMillis - w.startAtMillis >= 60L * 60_000L }
        ?: freeAfterNow.firstOrNull { w -> w.endAtMillis - w.startAtMillis >= 30L * 60_000L }

    if (nextFreeWindow == null) {
      return TurfLiveStatusInfo(
        state = LiveTurfBadgeState.FULLY_BOOKED,
        headerTag = "Fully booked",
        slideTag = "Fully booked today",
        primaryDetail = "Next free: $nextOpenLabel",
        secondaryDetail = "No free time left today",
      )
    }

    val nextFree12 = formatEpochMillisTo12HourGmt(nextFreeWindow.startAtMillis)
    val isBlocked = currentBusy?.effectiveStatus(nowMillis) == "blocked"
    return TurfLiveStatusInfo(
      state = LiveTurfBadgeState.BOOKED_NOW,
      headerTag = if (isBlocked) "Blocked" else "Booked",
      slideTag = if (isBlocked) "Blocked now" else "Booked now",
      primaryDetail = "Until $nextFree12",
      secondaryDetail = "Next free: $nextFree12",
    )
  }

  /**
   * Inspects collisions when starting or booking an owner session [startMillis, startMillis + durationMillis),
   * enforcing NO cascading delays (only the immediate next booked range may be delayed, and only if
   * shifting it neither crosses closing time nor collides with a second active range).
   */
  fun inspectFlexibleStartOverlap(
    activeRanges: List<com.example.data.model.BusyRange>,
    dateIso: String,
    startMillis: Long,
    durationMillis: Long,
    closeTimeRaw: String?,
    ownRangeId: String? = null,
    nowMillis: Long = startMillis,
  ): FlexibleCollisionCheck {
    val closeTime = normalizeTimeOrDefault(closeTimeRaw, DEFAULT_CLOSE_TIME)
    val closeEpoch = computeSlotEndEpochMillis(dateIso, closeTime)
    return inspectFlexibleStartOverlapAtCloseEpoch(
      activeRanges = activeRanges,
      startMillis = startMillis,
      durationMillis = durationMillis,
      closeEpoch = closeEpoch,
      closeLabel = formatHhMmTo12Hour(closeTime),
      ownRangeId = ownRangeId,
      nowMillis = nowMillis,
    )
  }

  fun inspectFlexibleStartOverlap(
    activeRanges: List<com.example.data.model.BusyRange>,
    dateIso: String,
    startMillis: Long,
    durationMillis: Long,
    openingHours: com.example.data.model.TurfOpeningHours,
    ownRangeId: String? = null,
    nowMillis: Long = startMillis,
  ): FlexibleCollisionCheck {
    val normHours = openingHours.normalized()
    val closeEpoch =
      findBandCloseEpochMillis(dateIso, startMillis, normHours)
        ?: (dayStartEpochMillisGmt(dateIso) + 24 * 60 * 60_000L)
    val closeLabel =
      if (normHours.is24Hours()) "12:00 AM"
      else formatEpochMillisTo12HourGmt(closeEpoch)
    return inspectFlexibleStartOverlapAtCloseEpoch(
      activeRanges = activeRanges,
      startMillis = startMillis,
      durationMillis = durationMillis,
      closeEpoch = closeEpoch,
      closeLabel = closeLabel,
      ownRangeId = ownRangeId,
      nowMillis = nowMillis,
    )
  }

  private fun inspectFlexibleStartOverlapAtCloseEpoch(
    activeRanges: List<com.example.data.model.BusyRange>,
    startMillis: Long,
    durationMillis: Long,
    closeEpoch: Long,
    closeLabel: String,
    ownRangeId: String?,
    nowMillis: Long,
  ): FlexibleCollisionCheck {
    val targetEndMillis = (startMillis + durationMillis.coerceAtLeast(15L * 60_000L)).coerceAtMost(closeEpoch)

    val external =
      activeRanges
        .filter { r ->
          (ownRangeId.isNullOrBlank() || r.id != ownRangeId) && r.isBlockingAvailability(nowMillis)
        }
        .sortedBy { it.effectiveStartMillis() }

    val inProgressConflict =
      external.firstOrNull { r ->
        r.effectiveStatus(nowMillis) == "in_progress" &&
          r.effectiveStartMillis() < targetEndMillis &&
          r.effectiveEndMillis() > startMillis
      }

    val overlapping =
      external.filter { r ->
        val eff = r.effectiveStatus(nowMillis)
        (eff == "booked" || eff == "blocked" || eff == "tournament") &&
          r.effectiveStartMillis() < targetEndMillis &&
          r.effectiveEndMillis() > startMillis
      }

    val colliding = overlapping.firstOrNull()
    if (colliding == null) {
      return FlexibleCollisionCheck(
        inProgressConflict = inProgressConflict,
        collidingRange = null,
        targetEndMillis = targetEndMillis,
        cappedEndMillis = null,
        cappedEndLabel = null,
        canDelayWithoutCascade = false,
        delayedNextStartMillis = null,
        delayedNextEndMillis = null,
        delayBlockedReason = null,
      )
    }

    val cappedMs = colliding.effectiveStartMillis().takeIf { it > startMillis + 60_000L }
    val cappedLabel = cappedMs?.let { formatEpochMillisTo12HourGmt(it) }

    if (colliding.kind == "block" || colliding.kind == "tournament" || colliding.effectiveStatus(nowMillis) == "blocked") {
      return FlexibleCollisionCheck(
        inProgressConflict = inProgressConflict,
        collidingRange = colliding,
        targetEndMillis = targetEndMillis,
        cappedEndMillis = cappedMs,
        cappedEndLabel = cappedLabel,
        canDelayWithoutCascade = false,
        delayedNextStartMillis = null,
        delayedNextEndMillis = null,
        delayBlockedReason = "Next time is blocked (${colliding.kind}) and cannot be delayed.",
      )
    }

    if (overlapping.size > 1) {
      val second = overlapping[1]
      return FlexibleCollisionCheck(
        inProgressConflict = inProgressConflict,
        collidingRange = colliding,
        targetEndMillis = targetEndMillis,
        cappedEndMillis = cappedMs,
        cappedEndLabel = cappedLabel,
        canDelayWithoutCascade = false,
        delayedNextStartMillis = null,
        delayedNextEndMillis = null,
        delayBlockedReason =
          "Full time also overlaps ${formatEpochMillisTo12HourGmt(second.effectiveStartMillis())}. Cascading delays are blocked.",
      )
    }

    val nextDurMs = (colliding.effectiveEndMillis() - colliding.effectiveStartMillis()).coerceAtLeast(30L * 60_000L)
    val shiftedStart = targetEndMillis
    val shiftedEnd = shiftedStart + nextDurMs
    if (shiftedEnd > closeEpoch) {
      return FlexibleCollisionCheck(
        inProgressConflict = inProgressConflict,
        collidingRange = colliding,
        targetEndMillis = targetEndMillis,
        cappedEndMillis = cappedMs,
        cappedEndLabel = cappedLabel,
        canDelayWithoutCascade = false,
        delayedNextStartMillis = null,
        delayedNextEndMillis = null,
        delayBlockedReason = "Delaying the next booking would cross closing time ($closeLabel).",
      )
    }

    val secondCollision =
      external.firstOrNull { r ->
        r.id != colliding.id &&
          r.effectiveStartMillis() < shiftedEnd &&
          r.effectiveEndMillis() > shiftedStart
      }
    if (secondCollision != null) {
      return FlexibleCollisionCheck(
        inProgressConflict = inProgressConflict,
        collidingRange = colliding,
        targetEndMillis = targetEndMillis,
        cappedEndMillis = cappedMs,
        cappedEndLabel = cappedLabel,
        canDelayWithoutCascade = false,
        delayedNextStartMillis = null,
        delayedNextEndMillis = null,
        delayBlockedReason =
          "Delaying would collide with the ${formatEpochMillisTo12HourGmt(secondCollision.effectiveStartMillis())} booking. Cascading delays are blocked.",
      )
    }

    return FlexibleCollisionCheck(
      inProgressConflict = inProgressConflict,
      collidingRange = colliding,
      targetEndMillis = targetEndMillis,
      cappedEndMillis = cappedMs,
      cappedEndLabel = cappedLabel,
      canDelayWithoutCascade = true,
      delayedNextStartMillis = shiftedStart,
      delayedNextEndMillis = shiftedEnd,
      delayBlockedReason = null,
    )
  }

  /**
   * Checks extending an active [BusyRange] by [extendMinutes] (default 30 min).
   * Allows direct extension if free, or non-cascading delay offer if a single booked range collides right after.
   */
  fun checkFlexibleExtendSession(
    activeRanges: List<com.example.data.model.BusyRange>,
    dateIso: String,
    activeRange: com.example.data.model.BusyRange,
    extendMinutes: Int = 30,
    closeTimeRaw: String?,
    nowMillis: Long = ServerClock.nowMillis(),
  ): FlexibleExtendCheck {
    val closeTime = normalizeTimeOrDefault(closeTimeRaw, DEFAULT_CLOSE_TIME)
    val closeEpoch = computeSlotEndEpochMillis(dateIso, closeTime)
    return checkFlexibleExtendSessionWithBandClose(
      activeRanges = activeRanges,
      activeRange = activeRange,
      extendMinutes = extendMinutes,
      closeEpoch = closeEpoch,
      closeLabel = formatHhMmTo12Hour(closeTime),
      nowMillis = nowMillis,
    )
  }

  fun checkFlexibleExtendSession(
    activeRanges: List<com.example.data.model.BusyRange>,
    dateIso: String,
    activeRange: com.example.data.model.BusyRange,
    extendMinutes: Int = 30,
    openingHours: com.example.data.model.TurfOpeningHours,
    nowMillis: Long = ServerClock.nowMillis(),
  ): FlexibleExtendCheck {
    val normHours = openingHours.normalized()
    val closeEpoch =
      findBandCloseEpochMillis(dateIso, activeRange.effectiveStartMillis(), normHours)
        ?: (dayStartEpochMillisGmt(dateIso) + 24 * 60 * 60_000L)
    val closeLabel =
      if (normHours.is24Hours()) "12:00 AM"
      else formatEpochMillisTo12HourGmt(closeEpoch)
    return checkFlexibleExtendSessionWithBandClose(
      activeRanges = activeRanges,
      activeRange = activeRange,
      extendMinutes = extendMinutes,
      closeEpoch = closeEpoch,
      closeLabel = closeLabel,
      nowMillis = nowMillis,
    )
  }

  private fun checkFlexibleExtendSessionWithBandClose(
    activeRanges: List<com.example.data.model.BusyRange>,
    activeRange: com.example.data.model.BusyRange,
    extendMinutes: Int,
    closeEpoch: Long,
    closeLabel: String,
    nowMillis: Long,
  ): FlexibleExtendCheck {
    val currentEnd = activeRange.effectiveEndMillis()
    val proposedEnd = currentEnd + extendMinutes.toLong() * 60_000L

    if (proposedEnd > closeEpoch) {
      return FlexibleExtendCheck(
        canExtendDirectly = false,
        newEndsAtMillis = proposedEnd,
        collisionCheck = null,
        reason = "Cannot extend past closing time ($closeLabel).",
      )
    }

    val overlap =
      inspectFlexibleStartOverlapAtCloseEpoch(
        activeRanges = activeRanges,
        startMillis = currentEnd,
        durationMillis = extendMinutes.toLong() * 60_000L,
        closeEpoch = closeEpoch,
        closeLabel = closeLabel,
        ownRangeId = activeRange.id,
        nowMillis = nowMillis,
      )
    if (overlap.inProgressConflict != null) {
      return FlexibleExtendCheck(
        canExtendDirectly = false,
        newEndsAtMillis = proposedEnd,
        collisionCheck = overlap,
        reason = "Another session is already in progress.",
      )
    }
    if (overlap.collidingRange != null) {
      return FlexibleExtendCheck(
        canExtendDirectly = false,
        newEndsAtMillis = proposedEnd,
        collisionCheck = overlap,
        reason = overlap.delayBlockedReason
          ?: "Next booking starts at ${formatEpochMillisTo12HourGmt(overlap.collidingRange.effectiveStartMillis())}.",
      )
    }
    return FlexibleExtendCheck(
      canExtendDirectly = true,
      newEndsAtMillis = proposedEnd,
      collisionCheck = null,
      reason = null,
    )
  }

  // =========================================================================
  // CHALLENGES DATE / TIME / FEED SORTING HELPERS (GMT + 30-DAY WINDOW)
  // =========================================================================

  const val MAX_CHALLENGE_HORIZON_MILLIS = 30L * 24L * 60L * 60L * 1000L

  fun nextThirtyDaysGmt(nowMillis: Long = ServerClock.nowMillis()): List<GmtDayOption> {
    val isoFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = gmtTimeZone }
    val weekdayFmt = SimpleDateFormat("EEE", Locale.US).apply { timeZone = gmtTimeZone }
    val dateFmt = SimpleDateFormat("MMM d", Locale.US).apply { timeZone = gmtTimeZone }
    val cal = Calendar.getInstance(gmtTimeZone, Locale.US).apply { timeInMillis = nowMillis }

    return (0 until 30).map { offset ->
      val date = cal.time
      val option =
        GmtDayOption(
          isoDate = isoFmt.format(date),
          primaryLabel =
            when (offset) {
              0 -> "Today"
              1 -> "Tomorrow"
              else -> weekdayFmt.format(date)
            },
          secondaryLabel = dateFmt.format(date),
        )
      cal.add(Calendar.DAY_OF_MONTH, 1)
      option
    }
  }

  fun challengeTimeOptionsForDateGmt(
    dateIso: String,
    nowMillis: Long = ServerClock.nowMillis(),
  ): List<ChallengeTimeOption> {
    val dayStart = dayStartEpochMillisGmt(dateIso)
    val maxAllowed = nowMillis + MAX_CHALLENGE_HORIZON_MILLIS - 60_000L
    val list = mutableListOf<ChallengeTimeOption>()
    var minute = 7 * 60 // 7:00 AM GMT
    while (minute <= 23 * 60 + 30) {
      val epochMs = dayStart + minute * 60_000L
      if (epochMs > nowMillis + 60_000L && epochMs <= maxAllowed) {
        list +=
          ChallengeTimeOption(
            minuteOfDay = minute,
            epochMillis = epochMs,
            label12 = formatHhMmTo12Hour(minutesToHhMm(minute)),
          )
      }
      minute += 30
    }
    return list
  }

  fun formatChallengeKickoffLabelGmt(
    scheduledAtMillis: Long,
    nowMillis: Long = ServerClock.nowMillis(),
  ): String {
    if (scheduledAtMillis <= 0L) return "Kickoff TBD"
    val targetIso = todayIsoDateGmt(scheduledAtMillis)
    val todayIso = todayIsoDateGmt(nowMillis)
    val tomorrowIso = addDaysIsoGmt(1, nowMillis)
    val timePart = formatEpochMillisTo12HourGmt(scheduledAtMillis)
    val datePrefix =
      when (targetIso) {
        todayIso -> "Today"
        tomorrowIso -> "Tomorrow"
        else -> {
          val dateFmt = SimpleDateFormat("EEE MMM d", Locale.US).apply { timeZone = gmtTimeZone }
          dateFmt.format(Date(scheduledAtMillis))
        }
      }
    return "$datePrefix, $timePart"
  }
}

data class ChallengeTimeOption(
  val minuteOfDay: Int,
  val epochMillis: Long,
  val label12: String,
)

enum class LiveTurfBadgeState {
  FREE_NOW,
  IN_USE,
  BOOKED_NOW,
  FULLY_BOOKED,
  CLOSED,
}

data class TurfLiveStatusInfo(
  val state: LiveTurfBadgeState,
  val headerTag: String,
  val slideTag: String,
  val primaryDetail: String,
  val secondaryDetail: String,
  val endsAtMillis: Long? = null,
)

data class DisplaySlotTimelineItem(
  val startTime: String,
  val endTime: String,
  val status: String,
)

enum class DayOpenPhase {
  FUTURE_OR_FULL_DAY,
  BEFORE_OPEN_TODAY,
  OPEN_NOW_TODAY,
  CLOSED_FOR_TODAY,
  PAST_DATE,
}

data class FlexibleDayTimelineResult(
  val phase: DayOpenPhase,
  val openTime12: String,
  val closeTime12: String,
  val nowTime12: String,
  val statusBannerText: String? = null,
  val entries: List<FlexibleTimelineEntry>,
)

data class FlexibleTimelineEntry(
  val id: String,
  val isFreeWindow: Boolean,
  val status: String,
  val kind: String,
  val startAtMillis: Long,
  val endAtMillis: Long,
  val startTime: String,
  val endTime: String,
  val durationMinutes: Int,
  val range: com.example.data.model.BusyRange? = null,
  val freeWindow: com.example.data.model.FreeWindow? = null,
  val startsAtNow: Boolean = false,
  val isCurrent: Boolean = false,
  val isPassed: Boolean = false,
)

data class FlexibleCollisionCheck(
  val inProgressConflict: com.example.data.model.BusyRange?,
  val collidingRange: com.example.data.model.BusyRange?,
  val targetEndMillis: Long,
  val cappedEndMillis: Long?,
  val cappedEndLabel: String?,
  val canDelayWithoutCascade: Boolean,
  val delayedNextStartMillis: Long?,
  val delayedNextEndMillis: Long?,
  val delayBlockedReason: String?,
) {
  val hasInProgressConflict: Boolean get() = inProgressConflict != null
  val hasCollision: Boolean get() = collidingRange != null
  val canCapBeforeCollision: Boolean get() = cappedEndMillis != null
}

data class FlexibleExtendCheck(
  val canExtendDirectly: Boolean,
  val newEndsAtMillis: Long,
  val collisionCheck: FlexibleCollisionCheck?,
  val reason: String? = null,
)
