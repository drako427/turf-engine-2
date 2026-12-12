package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.MoreTime
import androidx.compose.material.icons.filled.PersonOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.catalog.DayOpenPhase
import com.example.data.catalog.FlexibleCollisionCheck
import com.example.data.catalog.FlexibleExtendCheck
import com.example.data.catalog.FlexibleTimelineEntry
import com.example.data.catalog.GambianSlotTimeHelper
import com.example.data.catalog.ServerClock
import com.example.data.model.BusyRange
import com.example.data.model.FreeWindow
import com.example.data.model.TurfDaySchedule
import com.example.data.model.TurfListing
import com.example.data.model.TurfVenueBooking
import com.example.ui.theme.CrimsonGlow
import com.example.ui.theme.CrimsonRed
import com.example.ui.theme.CrimsonSubtle
import com.example.ui.theme.EmeraldOpen
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianCardElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.UiState
import kotlinx.coroutines.delay

private val AmberInUse = Color(0xFFF59E0B)
private val AmberInUseBg = Color(0xFF422607)
private val SlateBlocked = Color(0xFF8B8B99)
private val SlateBlockedBg = Color(0xFF23232C)

private sealed interface PendingFlexibleOverlapPrompt {
  val dateIso: String
  val rangeId: String
  val proposedEndMillis: Long
  val collisionCheck: FlexibleCollisionCheck

  data class StartSession(
    override val dateIso: String,
    override val rangeId: String,
    override val proposedEndMillis: Long,
    override val collisionCheck: FlexibleCollisionCheck,
  ) : PendingFlexibleOverlapPrompt

  data class ExtendSession(
    override val dateIso: String,
    override val rangeId: String,
    override val proposedEndMillis: Long,
    override val collisionCheck: FlexibleCollisionCheck,
    val currentEndMillis: Long,
    val extendMinutes: Int,
  ) : PendingFlexibleOverlapPrompt
}

private data class PendingOwnerBookingAction(
  val dateIso: String,
  val rangeId: String,
  val teamLabel: String,
  val isNoShow: Boolean,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OwnerTodayTab(
  turf: TurfListing,
  selectedDateIso: String,
  todaySchedule: TurfDaySchedule?,
  selectedDateScheduleState: UiState<TurfDaySchedule?>,
  bookings: List<TurfVenueBooking>,
  isBusy: Boolean,
  onSelectDate: (String) -> Unit,
  onOpenNewSession: (initialStartMinute: Int?) -> Unit,
  onOpenBookingsTab: () -> Unit,
  onAutoCompleteExpiredFlexible: (dateIso: String, TurfDaySchedule?, nowMillis: Long) -> Unit,
  onBlockFlexibleRange: (dateIso: String, startMinute: Int, endMinute: Int) -> Unit,
  onUnblockFlexibleRange: (dateIso: String, rangeId: String) -> Unit,
  onStartFlexibleSession: (
    dateIso: String,
    rangeId: String,
    capEndsAtMillis: Long?,
    delayNextBookingId: String?,
    delayedNextStartMillis: Long?,
    delayedNextEndMillis: Long?,
  ) -> Unit,
  onExtendFlexibleSession: (
    dateIso: String,
    rangeId: String,
    extendMinutes: Int,
    delayNextBookingId: String?,
    delayedNextStartMillis: Long?,
    delayedNextEndMillis: Long?,
  ) -> Unit,
  onEndFlexibleSessionEarly: (dateIso: String, rangeId: String) -> Unit,
  onCancelFlexibleBooking: (dateIso: String, rangeId: String, cancelReason: String) -> Unit,
  onMarkFlexibleBookingNoShow: (dateIso: String, rangeId: String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  var nowMillis by remember { mutableLongStateOf(ServerClock.nowMillis()) }
  LaunchedEffect(Unit) {
    while (true) {
      delay(1000L)
      nowMillis = ServerClock.nowMillis()
    }
  }

  val days = remember(nowMillis / 60_000L) { GambianSlotTimeHelper.nextSevenDaysGmt(nowMillis) }
  val todayIso = remember(nowMillis / 60_000L) { GambianSlotTimeHelper.todayIsoDateGmt(nowMillis) }
  val bookingsById = remember(bookings) { bookings.associateBy { it.id } }

  // Auto-mark expired in-progress sessions completed & free time when server endsAt passes
  LaunchedEffect(todaySchedule, todayIso, nowMillis / 2000L) {
    if (todaySchedule != null) {
      onAutoCompleteExpiredFlexible(todayIso, todaySchedule, nowMillis)
    }
  }

  val activeTodayRanges =
    remember(todaySchedule) {
      todaySchedule?.ranges?.values?.toList().orEmpty()
    }

  val daySchedule = (selectedDateScheduleState as? UiState.Success)?.data
  val activeDayRanges =
    remember(daySchedule) {
      daySchedule?.ranges?.values?.toList().orEmpty()
    }

  var selectedTimelineEntry by remember { mutableStateOf<FlexibleTimelineEntry?>(null) }
  var pendingOverlapPrompt by remember { mutableStateOf<PendingFlexibleOverlapPrompt?>(null) }
  var blockWindowTarget by remember { mutableStateOf<FreeWindow?>(null) }
  var pendingBookingAction by remember { mutableStateOf<PendingOwnerBookingAction?>(null) }
  var inProgressBlockedMessage by remember { mutableStateOf<String?>(null) }

  val activeNowRange =
    remember(activeTodayRanges, nowMillis) {
      GambianSlotTimeHelper.findActiveBusyRange(activeTodayRanges, nowMillis)
    }
  val activeNowTeam =
    remember(activeNowRange, bookingsById) {
      activeNowRange?.let { bookingsById[it.id]?.displayTeamName() }
    }
  val openingHours = remember(turf.id, turf.openingHours, turf.openTime, turf.closeTime) {
    turf.effectiveOpeningHours()
  }

  val activeExtendCheck =
    remember(activeNowRange, activeTodayRanges, todayIso, openingHours, nowMillis / 2_000L) {
      activeNowRange?.let { range ->
        GambianSlotTimeHelper.checkFlexibleExtendSession(
          activeRanges = activeTodayRanges,
          dateIso = todayIso,
          activeRange = range,
          extendMinutes = 30,
          openingHours = openingHours,
          nowMillis = nowMillis,
        )
      }
    }
  val nextBookedRange =
    remember(activeTodayRanges, nowMillis) {
      activeTodayRanges
        .filter {
          it.isBlockingAvailability(nowMillis) &&
            it.effectiveStatus(nowMillis) == "booked" &&
            it.effectiveStartMillis() > nowMillis
        }
        .minByOrNull { it.effectiveStartMillis() }
    }
  val nextBookedTeam =
    remember(nextBookedRange, bookingsById) {
      nextBookedRange?.let { bookingsById[it.id]?.displayTeamName() }
    }

  val minuteBucket = nowMillis / 60_000L
  val dayExpiredCount =
    remember(activeDayRanges, nowMillis / 5_000L) {
      activeDayRanges.count { it.effectiveEndMillis() <= nowMillis }
    }
  val dayTimeline =
    remember(
      activeDayRanges,
      selectedDateIso,
      openingHours,
      turf.isOpen,
      minuteBucket,
      dayExpiredCount,
    ) {
      GambianSlotTimeHelper.buildFlexibleDayTimeline(
        dateIso = selectedDateIso,
        openingHours = openingHours,
        activeRanges = activeDayRanges,
        nowMillis = nowMillis,
        isOpen = turf.isOpen,
        includePassedBusy = true,
      )
    }
  val timelineEntries = dayTimeline.entries

  fun triggerExtendOrWarn(range: BusyRange, check: FlexibleExtendCheck?) {
    if (check == null) return
    val collision = check.collisionCheck
    when {
      check.canExtendDirectly -> {
        onExtendFlexibleSession(todayIso, range.id, 30, null, null, null)
      }
      collision?.collidingRange != null -> {
        pendingOverlapPrompt =
          PendingFlexibleOverlapPrompt.ExtendSession(
            dateIso = todayIso,
            rangeId = range.id,
            proposedEndMillis = check.newEndsAtMillis,
            collisionCheck = collision,
            currentEndMillis = range.effectiveEndMillis(),
            extendMinutes = 30,
          )
      }
    }
  }

  Column(
    modifier = modifier.fillMaxSize().background(ObsidianBlack),
  ) {
    // Top Header ("Today" + Bookings quick icon with badge count)
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Spacer(modifier = Modifier.size(40.dp))
      Text(
        text = "Today",
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        color = TextPrimary,
      )
      val activeCount =
        remember(bookings) {
          bookings.count { it.status == "in_progress" || it.status == "confirmed" }
        }
      Box(modifier = Modifier.size(40.dp), contentAlignment = Alignment.Center) {
        IconButton(
          onClick = onOpenBookingsTab,
          modifier = Modifier.size(48.dp).testTag("owner_today_bookings_shortcut"),
        ) {
          Icon(
            imageVector = Icons.Filled.CalendarMonth,
            contentDescription = "Open bookings",
            tint = TextPrimary,
          )
        }
        if (activeCount > 0) {
          Surface(
            color = CrimsonRed,
            shape = CircleShape,
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 2.dp).size(16.dp),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Text(
                text = activeCount.coerceAtMost(9).toString(),
                color = Color.White,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
              )
            }
          }
        }
      }
    }

    LazyColumn(
      modifier = Modifier.fillMaxWidth().weight(1f),
      contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // Hero "Now" Countdown / Free Card
      item {
        OwnerNowHeroCard(
          activeRange = activeNowRange,
          teamName = activeNowTeam,
          nextBookedRange = nextBookedRange,
          nextBookedTeam = nextBookedTeam,
          extendCheck = activeExtendCheck,
          openingHours = openingHours,
          isOpen = turf.isOpen,
          todayIso = todayIso,
          nowMillis = nowMillis,
          isBusy = isBusy,
          onExtendSession = { range -> triggerExtendOrWarn(range, activeExtendCheck) },
          onEndSession = { range -> onEndFlexibleSessionEarly(todayIso, range.id) },
        )
      }

      // 7-day GMT date switcher strip
      item {
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          days.forEach { day ->
            val selected = day.isoDate == selectedDateIso
            Surface(
              color = if (selected) CrimsonRed else ObsidianCard,
              shape = RoundedCornerShape(12.dp),
              border = BorderStroke(1.dp, if (selected) CrimsonGlow else ObsidianBorder),
              modifier =
                Modifier.clip(RoundedCornerShape(12.dp))
                  .clickable { onSelectDate(day.isoDate) }
                  .testTag("owner_date_chip_${day.isoDate}"),
            ) {
              Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
              ) {
                Text(
                  text = day.primaryLabel,
                  style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                  color = if (selected) Color.White else TextPrimary,
                )
                Text(
                  text = day.secondaryLabel,
                  style = MaterialTheme.typography.labelSmall,
                  color = if (selected) Color.White.copy(alpha = 0.9f) else TextSecondary,
                )
              }
            }
          }
        }
      }

      // "Today's Schedule" header
      item {
        val selectedDayLabel =
          days.firstOrNull { it.isoDate == selectedDateIso }?.let { day ->
            if (day.primaryLabel == "Today") "Today's Schedule"
            else "${day.primaryLabel}, ${day.secondaryLabel} Schedule"
          } ?: "Today's Schedule"

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Filled.CalendarMonth,
              contentDescription = null,
              tint = TextPrimary,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = selectedDayLabel,
              style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
              color = TextPrimary,
            )
          }
          Text(
            text = GambianSlotTimeHelper.formatOpeningHoursLabel(openingHours),
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
          )
        }
      }

      val isLoading =
        selectedDateScheduleState is UiState.Loading &&
          timelineEntries.isEmpty()

      when {
        isLoading -> {
          item {
            Box(
              modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
              contentAlignment = Alignment.Center,
            ) {
              CircularProgressIndicator(color = CrimsonRed)
            }
          }
        }
        selectedDateScheduleState is UiState.Error -> {
          item {
            Surface(
              color = CrimsonSubtle,
              shape = RoundedCornerShape(14.dp),
              border = BorderStroke(1.dp, CrimsonRed.copy(alpha = 0.5f)),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                text = selectedDateScheduleState.message,
                color = TextPrimary,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(14.dp),
              )
            }
          }
        }
        else -> {
          val tomorrowOption = days.getOrNull(1)
          if (dayTimeline.phase == DayOpenPhase.BEFORE_OPEN_TODAY) {
            item {
              Surface(
                color = ObsidianCard,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text = "Closed right now",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                  )
                  Text(
                    text = "Opens at ${dayTimeline.openTime12}",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = EmeraldOpen,
                  )
                }
              }
            }
            item {
              OwnerTimelineNowMarker(nowTime12 = dayTimeline.nowTime12)
            }
          }

          if (dayTimeline.phase == DayOpenPhase.CLOSED_FOR_TODAY) {
            item {
              Surface(
                color = ObsidianCard,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(
                  modifier = Modifier.padding(14.dp),
                  verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Text(
                    text = "Closed for today",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = TextPrimary,
                  )
                  Text(
                    text = "Opens tomorrow at ${dayTimeline.openTime12}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                  )
                  if (tomorrowOption != null) {
                    OutlinedButton(
                      onClick = { onSelectDate(tomorrowOption.isoDate) },
                      border = BorderStroke(1.dp, CrimsonGlow.copy(alpha = 0.65f)),
                      shape = RoundedCornerShape(10.dp),
                      modifier = Modifier.height(40.dp).testTag("owner_pick_tomorrow_button"),
                    ) {
                      Text(
                        text = "Pick tomorrow (${tomorrowOption.secondaryLabel})",
                        color = CrimsonGlow,
                        fontWeight = FontWeight.Bold,
                      )
                    }
                  }
                }
              }
            }
          }

          if (timelineEntries.isEmpty() && dayTimeline.phase != DayOpenPhase.CLOSED_FOR_TODAY) {
            item {
              Surface(
                color = ObsidianCard,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Text(
                  text = "No open hours configured for $selectedDateIso.",
                  color = TextSecondary,
                  style = MaterialTheme.typography.bodyMedium,
                  modifier = Modifier.padding(16.dp),
                )
              }
            }
          } else if (dayTimeline.phase == DayOpenPhase.OPEN_NOW_TODAY) {
            val passedEntries = timelineEntries.filter { it.isPassed }
            val upcomingEntries = timelineEntries.filterNot { it.isPassed }
            itemsIndexed(passedEntries, key = { _, e -> "passed_${e.id}" }) { index, entry ->
              FlexibleTimelineRow(
                entry = entry,
                booking = entry.range?.let { bookingsById[it.id] },
                isFirst = index == 0,
                isLast = index == passedEntries.lastIndex && upcomingEntries.isEmpty(),
                onClick = {
                  inProgressBlockedMessage = null
                  selectedTimelineEntry = entry
                },
              )
            }
            item(key = "owner_now_marker") {
              OwnerTimelineNowMarker(nowTime12 = dayTimeline.nowTime12)
            }
            itemsIndexed(upcomingEntries, key = { _, e -> e.id }) { index, entry ->
              FlexibleTimelineRow(
                entry = entry,
                booking = entry.range?.let { bookingsById[it.id] },
                isFirst = index == 0 && passedEntries.isEmpty(),
                isLast = index == upcomingEntries.lastIndex,
                onClick = {
                  inProgressBlockedMessage = null
                  selectedTimelineEntry = entry
                },
              )
            }
          } else {
            itemsIndexed(timelineEntries, key = { _, e -> e.id }) { index, entry ->
              FlexibleTimelineRow(
                entry = entry,
                booking = entry.range?.let { bookingsById[it.id] },
                isFirst = index == 0,
                isLast = index == timelineEntries.lastIndex,
                onClick = {
                  inProgressBlockedMessage = null
                  selectedTimelineEntry = entry
                },
              )
            }
          }
        }
      }
    }

    // Persistent Crimson "+ New Session" CTA above Bottom Navigation Bar
    Surface(
      color = ObsidianBlack,
      modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
    ) {
      Button(
        onClick = { onOpenNewSession(null) },
        colors = ButtonDefaults.buttonColors(containerColor = CrimsonRed, contentColor = Color.White),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().height(54.dp).testTag("owner_new_session_button"),
      ) {
        Icon(
          imageVector = Icons.Filled.Add,
          contentDescription = null,
          modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
          text = "New Session",
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        )
      }
    }
  }

  val sheetEntry = selectedTimelineEntry
  if (sheetEntry != null) {
    val booking = sheetEntry.range?.let { bookingsById[it.id] }
    ModalBottomSheet(
      onDismissRequest = {
        inProgressBlockedMessage = null
        selectedTimelineEntry = null
      },
      containerColor = ObsidianCardElevated,
      contentColor = TextPrimary,
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        val sheetStartLabel =
          if (sheetEntry.startsAtNow) "Now"
          else GambianSlotTimeHelper.formatHhMmTo12Hour(sheetEntry.startTime)
        val sheetEndLabel = GambianSlotTimeHelper.formatHhMmTo12Hour(sheetEntry.endTime)
        Text(
          text = "$sheetStartLabel to $sheetEndLabel GMT",
          style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
          color = TextPrimary,
        )

        if (sheetEntry.isFreeWindow && sheetEntry.freeWindow != null) {
          Text(
            text = "Free window • ${GambianSlotTimeHelper.formatTimelineDurationLabel(sheetEntry.durationMinutes)} open",
            style = MaterialTheme.typography.bodyMedium,
            color = EmeraldOpen,
          )
        } else if (booking != null) {
          val phoneLabel = booking.phone.takeIf { it.isNotBlank() }?.let { " • $it" }.orEmpty()
          Text(
            text = "${booking.displayTeamName()}$phoneLabel • D${booking.totalPrice} (${booking.paymentMethod.replaceFirstChar { it.uppercase() }})",
            style = MaterialTheme.typography.bodyMedium,
            color = AmberInUse,
          )
          if (booking.wasDelayed && booking.delayReason.isNotBlank()) {
            Text(
              text = booking.delayReason,
              style = MaterialTheme.typography.bodySmall,
              color = AmberInUse,
            )
          }
          if (booking.phone.isNotBlank()) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              OutlinedButton(
                onClick = { openDialerForPhone(context, booking.phone) },
                border = BorderStroke(1.dp, ObsidianBorder),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).height(48.dp).testTag("sheet_call_button"),
              ) {
                Icon(Icons.Filled.Call, contentDescription = null, tint = EmeraldOpen, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Call", color = TextPrimary, fontWeight = FontWeight.SemiBold)
              }
              OutlinedButton(
                onClick = { openWhatsAppForPhone(context, booking.phone) },
                border = BorderStroke(1.dp, EmeraldOpen.copy(alpha = 0.6f)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).height(48.dp).testTag("sheet_whatsapp_button"),
              ) {
                Icon(Icons.Filled.Chat, contentDescription = null, tint = EmeraldOpen, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("WhatsApp", color = EmeraldOpen, fontWeight = FontWeight.SemiBold)
              }
            }
          }
        } else {
          Text(
            text = "Status: ${flexibleStatusLabel(sheetEntry.status)}",
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
          )
        }

        if (!inProgressBlockedMessage.isNullOrBlank()) {
          Surface(
            color = CrimsonSubtle,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, CrimsonRed.copy(alpha = 0.6f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = inProgressBlockedMessage.orEmpty(),
              color = TextPrimary,
              style = MaterialTheme.typography.bodySmall,
              modifier = Modifier.padding(10.dp),
            )
          }
        }

        Spacer(modifier = Modifier.height(4.dp))

        when {
          sheetEntry.isFreeWindow && sheetEntry.freeWindow != null -> {
            val window = sheetEntry.freeWindow
            val firstValidStart =
              remember(window, selectedDateIso, nowMillis) {
                val nowMin = GambianSlotTimeHelper.minuteOfDayGmt(selectedDateIso, nowMillis)
                if (selectedDateIso == todayIso && nowMin in window.startMinute..(window.endMinute - 30)) {
                  nowMin
                } else {
                  val stepStart = ((window.startMinute + 29) / 30) * 30
                  if (stepStart + 30 <= window.endMinute) stepStart else window.startMinute
                }
              }
            Button(
              onClick = {
                selectedTimelineEntry = null
                onOpenNewSession(firstValidStart)
              },
              enabled = !isBusy,
              colors = ButtonDefaults.buttonColors(containerColor = CrimsonRed, contentColor = Color.White),
              shape = RoundedCornerShape(16.dp),
              modifier = Modifier.fillMaxWidth().height(50.dp).testTag("slot_action_walkin"),
            ) {
              Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text("New Session / Walk-in", fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
              onClick = {
                selectedTimelineEntry = null
                blockWindowTarget = window
              },
              enabled = !isBusy && window.durationMinutes >= 30,
              border = BorderStroke(1.dp, ObsidianBorder),
              shape = RoundedCornerShape(16.dp),
              modifier = Modifier.fillMaxWidth().height(50.dp).testTag("slot_action_block"),
            ) {
              Icon(
                Icons.Filled.Block,
                contentDescription = null,
                tint = TextSecondary,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text("Block time (Maintenance)", color = TextPrimary)
            }
          }

          sheetEntry.status == "booked" && sheetEntry.range != null -> {
            val range = sheetEntry.range
            Button(
              onClick = {
                val durMs =
                  (range.effectiveEndMillis() - range.effectiveStartMillis())
                    .takeIf { it > 0L }
                    ?: (range.durationMinutes.coerceAtLeast(30L) * 60_000L)
                val startEpochMs = ServerClock.nowMillis()
                val check =
                  GambianSlotTimeHelper.inspectFlexibleStartOverlap(
                    activeRanges = activeDayRanges,
                    dateIso = selectedDateIso,
                    startMillis = startEpochMs,
                    durationMillis = durMs,
                    openingHours = openingHours,
                    ownRangeId = range.id,
                    nowMillis = startEpochMs,
                  )
                when {
                  check.hasInProgressConflict -> {
                    val active = check.inProgressConflict!!
                    val label =
                      "${GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(active.effectiveStartMillis())}–${GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(active.effectiveEndMillis())}"
                    inProgressBlockedMessage =
                      "Another session is already active ($label). End it before starting this one."
                  }
                  check.hasCollision -> {
                    selectedTimelineEntry = null
                    pendingOverlapPrompt =
                      PendingFlexibleOverlapPrompt.StartSession(
                        dateIso = selectedDateIso,
                        rangeId = range.id,
                        proposedEndMillis = check.targetEndMillis,
                        collisionCheck = check,
                      )
                  }
                  else -> {
                    selectedTimelineEntry = null
                    onStartFlexibleSession(selectedDateIso, range.id, null, null, null, null)
                  }
                }
              },
              enabled = !isBusy,
              colors = ButtonDefaults.buttonColors(containerColor = EmeraldOpen, contentColor = ObsidianBlack),
              shape = RoundedCornerShape(16.dp),
              modifier = Modifier.fillMaxWidth().height(50.dp).testTag("slot_action_start"),
            ) {
              Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text("Start session", fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
              onClick = {
                val team = booking?.displayTeamName() ?: "this team"
                selectedTimelineEntry = null
                pendingBookingAction =
                  PendingOwnerBookingAction(
                    dateIso = selectedDateIso,
                    rangeId = range.id,
                    teamLabel = team,
                    isNoShow = true,
                  )
              },
              enabled = !isBusy,
              border = BorderStroke(1.dp, AmberInUse.copy(alpha = 0.65f)),
              shape = RoundedCornerShape(16.dp),
              modifier = Modifier.fillMaxWidth().height(50.dp).testTag("slot_action_noshow"),
            ) {
              Icon(
                Icons.Filled.PersonOff,
                contentDescription = null,
                tint = AmberInUse,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text("Mark no-show", color = AmberInUse, fontWeight = FontWeight.SemiBold)
            }
            OutlinedButton(
              onClick = {
                val team = booking?.displayTeamName() ?: "this booking"
                selectedTimelineEntry = null
                pendingBookingAction =
                  PendingOwnerBookingAction(
                    dateIso = selectedDateIso,
                    rangeId = range.id,
                    teamLabel = team,
                    isNoShow = false,
                  )
              },
              enabled = !isBusy,
              border = BorderStroke(1.dp, CrimsonRed.copy(alpha = 0.65f)),
              shape = RoundedCornerShape(16.dp),
              modifier = Modifier.fillMaxWidth().height(50.dp).testTag("slot_action_cancel_booking"),
            ) {
              Icon(
                Icons.Filled.Cancel,
                contentDescription = null,
                tint = CrimsonRed,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text("Cancel booking", color = CrimsonRed, fontWeight = FontWeight.SemiBold)
            }
          }

          sheetEntry.status == "in_progress" && sheetEntry.range != null -> {
            val range = sheetEntry.range
            val sheetExtendCheck =
              remember(range, activeDayRanges, selectedDateIso, openingHours, nowMillis / 2_000L) {
                GambianSlotTimeHelper.checkFlexibleExtendSession(
                  activeRanges = activeDayRanges,
                  dateIso = selectedDateIso,
                  activeRange = range,
                  extendMinutes = 30,
                  openingHours = openingHours,
                  nowMillis = nowMillis,
                )
              }
            val extendButtonInteractive =
              sheetExtendCheck.canExtendDirectly || sheetExtendCheck.collisionCheck?.collidingRange != null

            OutlinedButton(
              onClick = {
                selectedTimelineEntry = null
                if (sheetExtendCheck.canExtendDirectly) {
                  onExtendFlexibleSession(selectedDateIso, range.id, 30, null, null, null)
                } else if (sheetExtendCheck.collisionCheck?.collidingRange != null) {
                  pendingOverlapPrompt =
                    PendingFlexibleOverlapPrompt.ExtendSession(
                      dateIso = selectedDateIso,
                      rangeId = range.id,
                      proposedEndMillis = sheetExtendCheck.newEndsAtMillis,
                      collisionCheck = sheetExtendCheck.collisionCheck,
                      currentEndMillis = range.effectiveEndMillis(),
                      extendMinutes = 30,
                    )
                }
              },
              enabled = !isBusy && extendButtonInteractive,
              border =
                BorderStroke(
                  1.dp,
                  when {
                    sheetExtendCheck.canExtendDirectly -> EmeraldOpen
                    sheetExtendCheck.collisionCheck?.collidingRange != null -> AmberInUse
                    else -> ObsidianBorder
                  },
                ),
              shape = RoundedCornerShape(16.dp),
              modifier = Modifier.fillMaxWidth().height(50.dp).testTag("slot_action_extend"),
            ) {
              val tint =
                when {
                  sheetExtendCheck.canExtendDirectly -> EmeraldOpen
                  sheetExtendCheck.collisionCheck?.collidingRange != null -> AmberInUse
                  else -> TextMuted
                }
              Icon(
                Icons.Filled.MoreTime,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = "Extend 30 min",
                color = tint,
                fontWeight = FontWeight.Bold,
              )
            }
            if (!sheetExtendCheck.canExtendDirectly && !sheetExtendCheck.reason.isNullOrBlank()) {
              Text(
                text = sheetExtendCheck.reason,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
              )
            }
            Button(
              onClick = {
                onEndFlexibleSessionEarly(selectedDateIso, range.id)
                selectedTimelineEntry = null
              },
              enabled = !isBusy,
              colors = ButtonDefaults.buttonColors(containerColor = CrimsonRed, contentColor = Color.White),
              shape = RoundedCornerShape(16.dp),
              modifier = Modifier.fillMaxWidth().height(50.dp).testTag("slot_action_end"),
            ) {
              Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text("End session", fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
              onClick = {
                val team = booking?.displayTeamName() ?: "this booking"
                selectedTimelineEntry = null
                pendingBookingAction =
                  PendingOwnerBookingAction(
                    dateIso = selectedDateIso,
                    rangeId = range.id,
                    teamLabel = team,
                    isNoShow = false,
                  )
              },
              enabled = !isBusy,
              border = BorderStroke(1.dp, CrimsonRed.copy(alpha = 0.55f)),
              shape = RoundedCornerShape(16.dp),
              modifier = Modifier.fillMaxWidth().height(50.dp).testTag("slot_action_cancel_active"),
            ) {
              Icon(Icons.Filled.Cancel, contentDescription = null, tint = CrimsonRed, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text("Cancel booking", color = CrimsonRed, fontWeight = FontWeight.SemiBold)
            }
          }

          sheetEntry.status == "blocked" && sheetEntry.range != null -> {
            val range = sheetEntry.range
            Button(
              onClick = {
                onUnblockFlexibleRange(selectedDateIso, range.id)
                selectedTimelineEntry = null
              },
              enabled = !isBusy,
              colors = ButtonDefaults.buttonColors(containerColor = CrimsonRed, contentColor = Color.White),
              shape = RoundedCornerShape(16.dp),
              modifier = Modifier.fillMaxWidth().height(50.dp).testTag("slot_action_unblock"),
            ) {
              Icon(
                Icons.Filled.EventAvailable,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text("Unblock", fontWeight = FontWeight.Bold)
            }
          }
        }
        Spacer(modifier = Modifier.height(16.dp))
      }
    }
  }

  val prompt = pendingOverlapPrompt
  if (prompt != null) {
    val colliding = prompt.collisionCheck.collidingRange
    val nextBooking = colliding?.let { bookingsById[it.id] }
    FlexibleOverlapWarningDialog(
      isExtendMode = prompt is PendingFlexibleOverlapPrompt.ExtendSession,
      proposedEndMillis = prompt.proposedEndMillis,
      currentEndMillis = (prompt as? PendingFlexibleOverlapPrompt.ExtendSession)?.currentEndMillis,
      collisionCheck = prompt.collisionCheck,
      nextBooking = nextBooking,
      onPrimaryCapOrStop = {
        val check = prompt.collisionCheck
        pendingOverlapPrompt = null
        when (prompt) {
          is PendingFlexibleOverlapPrompt.StartSession -> {
            val capMs = check.cappedEndMillis ?: return@FlexibleOverlapWarningDialog
            onStartFlexibleSession(prompt.dateIso, prompt.rangeId, capMs, null, null, null)
          }
          is PendingFlexibleOverlapPrompt.ExtendSession -> {
            // End on time: keep current endsAt untouched
          }
        }
      },
      onDelayNextBooking = {
        val nextRange = colliding ?: return@FlexibleOverlapWarningDialog
        val shiftedStart = prompt.collisionCheck.delayedNextStartMillis ?: return@FlexibleOverlapWarningDialog
        val shiftedEnd = prompt.collisionCheck.delayedNextEndMillis ?: return@FlexibleOverlapWarningDialog
        pendingOverlapPrompt = null
        when (prompt) {
          is PendingFlexibleOverlapPrompt.StartSession -> {
            onStartFlexibleSession(
              prompt.dateIso,
              prompt.rangeId,
              null,
              nextRange.id,
              shiftedStart,
              shiftedEnd,
            )
          }
          is PendingFlexibleOverlapPrompt.ExtendSession -> {
            onExtendFlexibleSession(
              prompt.dateIso,
              prompt.rangeId,
              prompt.extendMinutes,
              nextRange.id,
              shiftedStart,
              shiftedEnd,
            )
          }
        }
      },
      onDismiss = { pendingOverlapPrompt = null },
    )
  }

  val windowToBlock = blockWindowTarget
  if (windowToBlock != null) {
    FlexibleBlockRangeDialog(
      freeWindow = windowToBlock,
      onConfirmBlock = { startMin, endMin ->
        blockWindowTarget = null
        onBlockFlexibleRange(selectedDateIso, startMin, endMin)
      },
      onDismiss = { blockWindowTarget = null },
    )
  }

  val actionTarget = pendingBookingAction
  if (actionTarget != null) {
    OwnerBookingActionConfirmDialog(
      teamLabel = actionTarget.teamLabel,
      isNoShow = actionTarget.isNoShow,
      isBusy = isBusy,
      onConfirm = { reason ->
        val date = actionTarget.dateIso
        val rangeId = actionTarget.rangeId
        val noShow = actionTarget.isNoShow
        pendingBookingAction = null
        if (noShow) {
          onMarkFlexibleBookingNoShow(date, rangeId)
        } else {
          onCancelFlexibleBooking(date, rangeId, reason)
        }
      },
      onDismiss = { pendingBookingAction = null },
    )
  }
}

@Composable
internal fun OwnerBookingActionConfirmDialog(
  teamLabel: String,
  isNoShow: Boolean,
  isBusy: Boolean,
  onConfirm: (reason: String) -> Unit,
  onDismiss: () -> Unit,
) {
  var reasonInput by remember(teamLabel, isNoShow) { mutableStateOf("") }
  AlertDialog(
    onDismissRequest = { if (!isBusy) onDismiss() },
    containerColor = ObsidianCardElevated,
    title = {
      Text(
        text = if (isNoShow) "Mark as no-show?" else "Cancel booking?",
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        color = TextPrimary,
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          text =
            if (isNoShow) {
              "Confirm $teamLabel did not arrive. The time window will become free immediately and the player will see No-show in My Bookings."
            } else {
              "Cancel the booking for $teamLabel? The time window will become free immediately and the player will see Cancelled by the turf."
            },
          style = MaterialTheme.typography.bodyMedium,
          color = TextSecondary,
        )
        if (!isNoShow) {
          OutlinedTextField(
            value = reasonInput,
            onValueChange = { reasonInput = it.take(200) },
            label = { Text("Reason (optional)") },
            placeholder = { Text("e.g. Heavy rain / pitch maintenance", color = TextMuted) },
            singleLine = false,
            maxLines = 2,
            colors =
              OutlinedTextFieldDefaults.colors(
                focusedBorderColor = CrimsonRed,
                unfocusedBorderColor = ObsidianBorder,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
              ),
            modifier = Modifier.fillMaxWidth().testTag("owner_cancel_reason_input"),
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onConfirm(reasonInput.trim()) },
        enabled = !isBusy,
        colors = ButtonDefaults.buttonColors(containerColor = CrimsonRed, contentColor = Color.White),
        modifier = Modifier.height(48.dp).testTag("owner_confirm_booking_action_button"),
      ) {
        Text(if (isNoShow) "Confirm No-show" else "Cancel Booking", fontWeight = FontWeight.Bold)
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss, enabled = !isBusy) {
        Text("Keep Booking", color = TextSecondary)
      }
    },
  )
}

@Composable
internal fun FlexibleOverlapWarningDialog(
  isExtendMode: Boolean,
  proposedEndMillis: Long,
  currentEndMillis: Long?,
  collisionCheck: FlexibleCollisionCheck,
  nextBooking: TurfVenueBooking?,
  onPrimaryCapOrStop: () -> Unit,
  onDelayNextBooking: () -> Unit,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val colliding = collisionCheck.collidingRange
  val proposedEndLabel = GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(proposedEndMillis)

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = ObsidianCardElevated,
    titleContentColor = TextPrimary,
    textContentColor = TextSecondary,
    icon = {
      Icon(
        imageVector = Icons.Filled.Warning,
        contentDescription = null,
        tint = AmberInUse,
        modifier = Modifier.size(28.dp),
      )
    },
    title = {
      Text(
        text = if (isExtendMode) "Extend overlaps next booking" else "Overlaps next booking",
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        color = TextPrimary,
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          text =
            if (isExtendMode) {
              "Extending 30 min ends at $proposedEndLabel and overlaps:"
            } else {
              "Running full time ends at $proposedEndLabel and overlaps:"
            },
          style = MaterialTheme.typography.bodyMedium,
          color = TextSecondary,
        )

        if (colliding != null) {
          Surface(
            color = ObsidianCard,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, AmberInUse.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(12.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              val rangeLabel =
                "${GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(colliding.effectiveStartMillis())} – ${GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(colliding.effectiveEndMillis())}"
              Text(
                text = rangeLabel,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = AmberInUse,
              )
              if (nextBooking != null) {
                Text(
                  text = nextBooking.displayTeamName(),
                  style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                  color = TextPrimary,
                )
                if (nextBooking.phone.isNotBlank()) {
                  Text(
                    text = nextBooking.phone,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                  )
                  Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    OutlinedButton(
                      onClick = { openDialerForPhone(context, nextBooking.phone) },
                      border = BorderStroke(1.dp, ObsidianBorder),
                      shape = RoundedCornerShape(10.dp),
                      contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                      modifier = Modifier.weight(1f).height(48.dp).testTag("overlap_call_button"),
                    ) {
                      Icon(
                        Icons.Filled.Call,
                        contentDescription = "Call next team",
                        tint = EmeraldOpen,
                        modifier = Modifier.size(16.dp),
                      )
                      Spacer(modifier = Modifier.width(6.dp))
                      Text("Call", color = TextPrimary, fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                      onClick = { openWhatsAppForPhone(context, nextBooking.phone) },
                      border = BorderStroke(1.dp, EmeraldOpen.copy(alpha = 0.6f)),
                      shape = RoundedCornerShape(10.dp),
                      contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                      modifier = Modifier.weight(1f).height(48.dp).testTag("overlap_whatsapp_button"),
                    ) {
                      Icon(
                        Icons.Filled.Chat,
                        contentDescription = "WhatsApp next team",
                        tint = EmeraldOpen,
                        modifier = Modifier.size(16.dp),
                      )
                      Spacer(modifier = Modifier.width(6.dp))
                      Text("WhatsApp", color = EmeraldOpen, fontWeight = FontWeight.SemiBold)
                    }
                  }
                }
              } else {
                Text(
                  text = if (colliding.kind == "block") "Blocked for maintenance" else "Reserved time (${colliding.kind})",
                  style = MaterialTheme.typography.bodySmall,
                  color = TextSecondary,
                )
              }
            }
          }
        }

        if (isExtendMode) {
          val endOnTimeLabel =
            currentEndMillis?.let { GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(it) } ?: "scheduled time"
          Button(
            onClick = onPrimaryCapOrStop,
            colors = ButtonDefaults.buttonColors(containerColor = CrimsonRed, contentColor = Color.White),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("overlap_choice_cap"),
          ) {
            Text(
              text = "End on time ($endOnTimeLabel)",
              fontWeight = FontWeight.Bold,
              maxLines = 2,
            )
          }
        } else if (collisionCheck.canCapBeforeCollision && collisionCheck.cappedEndLabel != null) {
          Button(
            onClick = onPrimaryCapOrStop,
            colors = ButtonDefaults.buttonColors(containerColor = CrimsonRed, contentColor = Color.White),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("overlap_choice_cap"),
          ) {
            Text(
              text = "Cap at next booking (ends ${collisionCheck.cappedEndLabel})",
              fontWeight = FontWeight.Bold,
              maxLines = 2,
            )
          }
        }

        if (collisionCheck.canDelayWithoutCascade &&
          collisionCheck.delayedNextStartMillis != null &&
          collisionCheck.delayedNextEndMillis != null
        ) {
          val shiftedLabel =
            "${GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(collisionCheck.delayedNextStartMillis)}–${GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(collisionCheck.delayedNextEndMillis)}"
          OutlinedButton(
            onClick = onDelayNextBooking,
            border = BorderStroke(1.dp, AmberInUse.copy(alpha = 0.8f)),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().height(54.dp).testTag("overlap_choice_delay"),
          ) {
            Text(
              text =
                if (isExtendMode) "Extend 30 min & delay next ($shiftedLabel)"
                else "Run full time & delay next ($shiftedLabel)",
              color = AmberInUse,
              fontWeight = FontWeight.SemiBold,
              maxLines = 2,
            )
          }
        } else if (!collisionCheck.delayBlockedReason.isNullOrBlank()) {
          Surface(
            color = CrimsonSubtle,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, CrimsonRed.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = collisionCheck.delayBlockedReason,
              style = MaterialTheme.typography.bodySmall,
              color = TextPrimary,
              modifier = Modifier.padding(10.dp),
            )
          }
        }
      }
    },
    confirmButton = {},
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.testTag("overlap_choice_cancel"),
      ) {
        Text("Cancel", color = TextSecondary)
      }
    },
  )
}

@Composable
private fun FlexibleBlockRangeDialog(
  freeWindow: FreeWindow,
  onConfirmBlock: (startMinute: Int, endMinute: Int) -> Unit,
  onDismiss: () -> Unit,
) {
  val stepMinutes = remember(freeWindow) {
    val startStep = ((freeWindow.startMinute + 29) / 30) * 30
    val endFloor = (freeWindow.endMinute / 30) * 30
    val list = mutableListOf<Int>()
    if (freeWindow.startMinute < startStep && freeWindow.endMinute - freeWindow.startMinute >= 30) {
      list += freeWindow.startMinute
    }
    var m = startStep
    while (m <= freeWindow.endMinute) {
      list += m
      m += 30
    }
    if (freeWindow.endMinute > endFloor) list += freeWindow.endMinute
    list.distinct().sorted()
  }

  val startOptions = remember(stepMinutes) {
    stepMinutes.filter { s -> stepMinutes.any { it >= s + 30 } }
  }
  var selectedStart by remember(startOptions) { mutableIntStateOf(startOptions.firstOrNull() ?: freeWindow.startMinute) }
  val endOptions = remember(stepMinutes, selectedStart) {
    stepMinutes.filter { it >= selectedStart + 30 }
  }
  var selectedEnd by remember(endOptions) { mutableIntStateOf(endOptions.firstOrNull() ?: freeWindow.endMinute) }
  var showStartMenu by remember { mutableStateOf(false) }
  var showEndMenu by remember { mutableStateOf(false) }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = ObsidianCardElevated,
    title = {
      Text(
        text = "Block Time (Maintenance)",
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        color = TextPrimary,
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
          text = "Select the time range inside this free window to block.",
          style = MaterialTheme.typography.bodySmall,
          color = TextSecondary,
        )
        Box {
          OutlinedButton(
            onClick = { showStartMenu = true },
            border = BorderStroke(1.dp, ObsidianBorder),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("block_start_picker"),
          ) {
            Text(
              text = "From: ${GambianSlotTimeHelper.formatHhMmTo12Hour(GambianSlotTimeHelper.minutesToHhMm(selectedStart))}",
              color = TextPrimary,
            )
          }
          DropdownMenu(
            expanded = showStartMenu,
            onDismissRequest = { showStartMenu = false },
            containerColor = ObsidianCardElevated,
          ) {
            startOptions.forEach { m ->
              DropdownMenuItem(
                text = { Text(GambianSlotTimeHelper.formatHhMmTo12Hour(GambianSlotTimeHelper.minutesToHhMm(m)), color = TextPrimary) },
                onClick = {
                  selectedStart = m
                  val nextValid = stepMinutes.firstOrNull { it >= m + 30 } ?: freeWindow.endMinute
                  if (selectedEnd < m + 30) selectedEnd = nextValid
                  showStartMenu = false
                },
              )
            }
          }
        }
        Box {
          OutlinedButton(
            onClick = { showEndMenu = true },
            border = BorderStroke(1.dp, ObsidianBorder),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("block_end_picker"),
          ) {
            Text(
              text = "Until: ${GambianSlotTimeHelper.formatHhMmTo12Hour(GambianSlotTimeHelper.minutesToHhMm(selectedEnd))}",
              color = TextPrimary,
            )
          }
          DropdownMenu(
            expanded = showEndMenu,
            onDismissRequest = { showEndMenu = false },
            containerColor = ObsidianCardElevated,
          ) {
            endOptions.forEach { m ->
              DropdownMenuItem(
                text = { Text(GambianSlotTimeHelper.formatHhMmTo12Hour(GambianSlotTimeHelper.minutesToHhMm(m)), color = TextPrimary) },
                onClick = {
                  selectedEnd = m
                  showEndMenu = false
                },
              )
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onConfirmBlock(selectedStart, selectedEnd) },
        enabled = selectedEnd > selectedStart,
        colors = ButtonDefaults.buttonColors(containerColor = CrimsonRed, contentColor = Color.White),
        modifier = Modifier.height(48.dp).testTag("block_confirm_button"),
      ) {
        Text("Block Time", fontWeight = FontWeight.Bold)
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancel", color = TextSecondary)
      }
    },
  )
}

@Composable
private fun OwnerNowHeroCard(
  activeRange: BusyRange?,
  teamName: String?,
  nextBookedRange: BusyRange?,
  nextBookedTeam: String?,
  extendCheck: FlexibleExtendCheck?,
  openingHours: com.example.data.model.TurfOpeningHours,
  isOpen: Boolean,
  todayIso: String,
  nowMillis: Long,
  isBusy: Boolean,
  onExtendSession: (BusyRange) -> Unit,
  onEndSession: (BusyRange) -> Unit,
) {
  val isLive = activeRange != null
  val bands = remember(openingHours) { GambianSlotTimeHelper.openMinuteBands(openingHours) }
  val nowMin = GambianSlotTimeHelper.minuteOfDayGmt(todayIso, nowMillis)
  val isNowOpen = bands.any { (s, e) -> nowMin in s until e }
  val nextBandToday = bands.firstOrNull { (s, _) -> nowMin < s }
  val isBeforeOpen = !isLive && isOpen && !isNowOpen && nextBandToday != null
  val isClosedForToday = !isLive && (!isOpen || (!isNowOpen && nextBandToday == null))
  val nextOpenLabel =
    nextBandToday?.let { GambianSlotTimeHelper.formatHhMmTo12Hour(GambianSlotTimeHelper.minutesToHhMm(it.first)) }
      ?: GambianSlotTimeHelper.formatHhMmTo12Hour(
        GambianSlotTimeHelper.minutesToHhMm(bands.firstOrNull()?.first ?: 0)
      )
  val borderColor =
    when {
      isLive -> Color(0xFF5C2618)
      isBeforeOpen || isClosedForToday -> ObsidianBorder
      else -> EmeraldOpen.copy(alpha = 0.45f)
    }

  Surface(
    color = ObsidianCard,
    shape = RoundedCornerShape(20.dp),
    border = BorderStroke(1.dp, borderColor),
    modifier = Modifier.fillMaxWidth().testTag("owner_now_card"),
  ) {
    Box(
      modifier =
        Modifier.fillMaxWidth()
          .background(
            Brush.horizontalGradient(
              colors =
                when {
                  isLive -> listOf(Color(0xFF1C1311), Color(0xFF2B1014))
                  isBeforeOpen || isClosedForToday -> listOf(Color(0xFF14141B), Color(0xFF13131A))
                  else -> listOf(Color(0xFF111A16), Color(0xFF13131A))
                }
            )
          )
    ) {
      Icon(
        imageVector = Icons.Filled.SportsSoccer,
        contentDescription = null,
        tint = (if (isLive) CrimsonRed else EmeraldOpen).copy(alpha = 0.14f),
        modifier =
          Modifier.align(Alignment.CenterEnd)
            .padding(end = 10.dp)
            .size(110.dp)
            .alpha(0.75f),
      )

      Column(modifier = Modifier.padding(16.dp)) {
        if (activeRange == null) {
          val badgeColor = if (isBeforeOpen || isClosedForToday) TextSecondary else EmeraldOpen
          Surface(
            color = badgeColor.copy(alpha = 0.16f),
            shape = RoundedCornerShape(50),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(badgeColor))
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text =
                  when {
                    isClosedForToday -> "Closed"
                    isBeforeOpen -> "Closed right now"
                    else -> "Free now"
                  },
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = badgeColor,
              )
            }
          }
          Spacer(modifier = Modifier.height(10.dp))
          Text(
            text =
              when {
                isClosedForToday -> "Closed for today"
                isBeforeOpen -> "Opens at $nextOpenLabel"
                else -> "Free now"
              },
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
            color = TextPrimary,
          )
          Spacer(modifier = Modifier.height(4.dp))
          val nextBookedText =
            when {
              isClosedForToday -> "Opens tomorrow at $nextOpenLabel"
              nextBookedRange != null -> {
                val teamSuffix = nextBookedTeam?.let { " • $it" }.orEmpty()
                "Next booked: ${GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(nextBookedRange.effectiveStartMillis())}$teamSuffix"
              }
              else -> "No upcoming bookings scheduled today"
            }
          Text(
            text = nextBookedText,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
          )
        } else {
          val endsAtMs = activeRange.effectiveEndMillis()
          val remainingMillis = (endsAtMs - nowMillis).coerceAtLeast(0L)
          val finishLabel = GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(endsAtMs)

          Surface(
            color = AmberInUseBg,
            shape = RoundedCornerShape(50),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(AmberInUse))
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text = "In use",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = AmberInUse,
              )
            }
          }

          Spacer(modifier = Modifier.height(10.dp))

          Row(verticalAlignment = Alignment.Bottom) {
            Text(
              text = GambianSlotTimeHelper.formatCountdownColon(remainingMillis),
              fontSize = 40.sp,
              fontWeight = FontWeight.ExtraBold,
              color = Color.White,
              letterSpacing = 0.5.sp,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = "left",
              style = MaterialTheme.typography.titleMedium,
              color = TextSecondary,
              modifier = Modifier.padding(bottom = 7.dp),
            )
          }

          Spacer(modifier = Modifier.height(8.dp))

          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Filled.Groups,
              contentDescription = null,
              tint = TextPrimary,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = teamName ?: "Active Session",
              style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
              color = TextPrimary,
            )
          }
          Spacer(modifier = Modifier.height(4.dp))
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Filled.Schedule,
              contentDescription = null,
              tint = TextSecondary,
              modifier = Modifier.size(15.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = "Finish: $finishLabel",
              style = MaterialTheme.typography.bodyMedium,
              color = TextSecondary,
              modifier = Modifier.testTag("now_card_finish_time"),
            )
          }

          Spacer(modifier = Modifier.height(14.dp))

          val hasCollidingRange = extendCheck?.collisionCheck?.collidingRange != null
          val canExtendDirect = extendCheck?.canExtendDirectly == true
          val extendInteractive = canExtendDirect || hasCollidingRange
          val extendAccent =
            when {
              canExtendDirect -> EmeraldOpen
              hasCollidingRange -> AmberInUse
              else -> TextMuted
            }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            OutlinedButton(
              onClick = { onExtendSession(activeRange) },
              enabled = !isBusy && extendInteractive,
              border = BorderStroke(1.dp, if (extendInteractive) extendAccent else ObsidianBorder),
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.weight(1f).height(48.dp).testTag("now_card_extend_button"),
            ) {
              Icon(
                imageVector = Icons.Filled.MoreTime,
                contentDescription = null,
                tint = extendAccent,
                modifier = Modifier.size(17.dp),
              )
              Spacer(modifier = Modifier.width(5.dp))
              Text(
                text = "Extend 30 min",
                color = extendAccent,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }

            Button(
              onClick = { onEndSession(activeRange) },
              enabled = !isBusy,
              colors = ButtonDefaults.buttonColors(containerColor = CrimsonRed, contentColor = Color.White),
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.weight(1f).height(48.dp).testTag("now_card_end_session_button"),
            ) {
              Icon(
                imageVector = Icons.Filled.Stop,
                contentDescription = null,
                modifier = Modifier.size(17.dp),
              )
              Spacer(modifier = Modifier.width(5.dp))
              Text("End session", fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
            }
          }

          if (!canExtendDirect && !extendCheck?.reason.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text = extendCheck?.reason.orEmpty(),
              style = MaterialTheme.typography.labelSmall,
              color = if (hasCollidingRange) AmberInUse else TextSecondary,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun OwnerTimelineNowMarker(nowTime12: String) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp).testTag("owner_timeline_now_marker"),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Surface(
      color = CrimsonRed,
      shape = RoundedCornerShape(50),
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(Color.White))
        Spacer(modifier = Modifier.width(5.dp))
        Text(
          text = "NOW • $nowTime12",
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
          color = Color.White,
        )
      }
    }
    Spacer(modifier = Modifier.width(8.dp))
    HorizontalDivider(
      modifier = Modifier.weight(1f),
      thickness = 1.dp,
      color = CrimsonRed.copy(alpha = 0.65f),
    )
  }
}

@Composable
private fun FlexibleTimelineRow(
  entry: FlexibleTimelineEntry,
  booking: TurfVenueBooking?,
  isFirst: Boolean,
  isLast: Boolean,
  onClick: () -> Unit,
) {
  val dotColor =
    when {
      entry.isPassed -> TextMuted
      entry.isFreeWindow -> EmeraldOpen
      entry.status == "in_progress" -> AmberInUse
      entry.status == "booked" -> CrimsonRed
      else -> SlateBlocked
    }

  Row(
    modifier =
      Modifier.fillMaxWidth()
        .height(IntrinsicSize.Min)
        .alpha(if (entry.isPassed) 0.55f else 1f)
        .clip(RoundedCornerShape(12.dp))
        .clickable(onClick = onClick)
        .padding(horizontal = 4.dp)
        .testTag("owner_timeline_row_${entry.id}"),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier = Modifier.width(24.dp).fillMaxHeight(),
      contentAlignment = Alignment.Center,
    ) {
      Column(
        modifier = Modifier.fillMaxHeight(),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Box(
          modifier =
            Modifier.width(2.dp)
              .weight(1f)
              .background(if (isFirst) Color.Transparent else ObsidianBorder)
        )
        Box(
          modifier =
            Modifier.size(10.dp)
              .clip(CircleShape)
              .background(dotColor)
        )
        Box(
          modifier =
            Modifier.width(2.dp)
              .weight(1f)
              .background(if (isLast) Color.Transparent else ObsidianBorder)
        )
      }
    }

    Spacer(modifier = Modifier.width(10.dp))

    Column(
      modifier = Modifier.weight(1f).padding(vertical = 10.dp),
    ) {
      val startLabel =
        if (entry.startsAtNow) "Now"
        else GambianSlotTimeHelper.formatHhMmTo12Hour(entry.startTime)
      val endLabel = GambianSlotTimeHelper.formatHhMmTo12Hour(entry.endTime)
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
          text = "$startLabel to $endLabel",
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
          color = if (entry.isPassed) TextMuted else TextPrimary,
        )
        if (entry.startsAtNow || entry.isCurrent) {
          Spacer(modifier = Modifier.width(6.dp))
          Surface(
            color = CrimsonRed.copy(alpha = 0.2f),
            shape = RoundedCornerShape(6.dp),
          ) {
            Text(
              text = "Now",
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
              color = CrimsonGlow,
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
          }
        }
      }
      val subtitle =
        when {
          entry.isPassed -> {
            val name = booking?.displayTeamName()
            if (name != null) "$name • Passed" else "Passed"
          }
          entry.isFreeWindow ->
            "Available • ${GambianSlotTimeHelper.formatTimelineDurationLabel(entry.durationMinutes)} free"
          entry.status == "in_progress" -> {
            val name = booking?.displayTeamName() ?: if (entry.kind == "player") "Player Booking" else "Session"
            val untilLabel = GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(entry.endAtMillis)
            "In use, until $untilLabel • $name"
          }
          entry.status == "booked" -> {
            val name = booking?.displayTeamName() ?: if (entry.kind == "player") "Player Booking" else "Session"
            val durLabel = GambianSlotTimeHelper.formatTimelineDurationLabel(entry.durationMinutes)
            val delayNote =
              entry.range?.delayedFromMillis?.let {
                " • Delayed from ${GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(it)}"
              }.orEmpty()
            "$name • $durLabel$delayNote"
          }
          entry.status == "blocked" -> "Blocked (Maintenance)"
          entry.kind == "tournament" -> "Tournament Match"
          else -> null
        }
      if (!subtitle.isNullOrBlank()) {
        Spacer(modifier = Modifier.height(2.dp))
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color =
            when {
              entry.isPassed -> TextMuted
              entry.isFreeWindow -> EmeraldOpen
              entry.status == "in_progress" -> AmberInUse
              else -> TextSecondary
            },
        )
      }
    }

    when {
      entry.isPassed -> {
        Surface(
          color = SlateBlockedBg,
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, ObsidianBorder),
        ) {
          Text(
            text = "Passed",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = TextMuted,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
          )
        }
      }
      entry.isFreeWindow -> {
        Surface(
          color = EmeraldOpen.copy(alpha = 0.12f),
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, EmeraldOpen.copy(alpha = 0.4f)),
        ) {
          Text(
            text = "Free",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = EmeraldOpen,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
          )
        }
      }
      entry.status == "in_progress" -> {
        Surface(
          color = AmberInUseBg,
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, AmberInUse.copy(alpha = 0.55f)),
        ) {
          Text(
            text = "In use",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = AmberInUse,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
          )
        }
      }
      entry.status == "booked" -> {
        Surface(
          color = CrimsonRed.copy(alpha = 0.18f),
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, CrimsonRed.copy(alpha = 0.65f)),
        ) {
          Text(
            text = "Booked",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = CrimsonGlow,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
          )
        }
      }
      else -> {
        Surface(
          color = SlateBlockedBg,
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, ObsidianBorder),
        ) {
          Text(
            text = "Blocked",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = SlateBlocked,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
          )
        }
      }
    }
  }
}

private fun flexibleStatusLabel(status: String): String =
  when (status) {
    "available" -> "Free"
    "booked" -> "Booked"
    "in_progress" -> "In use"
    "completed" -> "Completed"
    "blocked" -> "Blocked"
    "passed" -> "Passed"
    else -> status
  }

internal fun openDialerForPhone(context: Context, rawPhone: String) {
  val trimmed = rawPhone.trim()
  if (trimmed.isEmpty()) return
  runCatching {
    context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$trimmed")))
  }.onFailure {
    Toast.makeText(context, "Unable to open phone dialer.", Toast.LENGTH_SHORT).show()
  }
}

internal fun openWhatsAppForPhone(context: Context, rawPhone: String) {
  val digits = rawPhone.filter { it.isDigit() }
  if (digits.isEmpty()) return
  val normalized = if (digits.length == 7) "220$digits" else digits
  runCatching {
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$normalized")))
  }.onFailure {
    Toast.makeText(context, "Unable to open WhatsApp.", Toast.LENGTH_SHORT).show()
  }
}
