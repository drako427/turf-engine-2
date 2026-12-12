package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Wallet
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.catalog.GambianSlotTimeHelper
import com.example.data.catalog.ServerClock
import com.example.data.catalog.TurfPhotoCompressor
import com.example.data.model.TurfDaySchedule
import com.example.data.model.TurfListing
import com.example.data.model.TurfSlot
import com.example.data.model.TurfVenueBooking
import com.example.ui.components.VerifiedBadge
import com.example.ui.theme.CrimsonGlow
import com.example.ui.theme.CrimsonRed
import com.example.ui.theme.EmeraldOpen
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianCardElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay

@Composable
fun OwnerNewSessionScreen(
  turf: TurfListing,
  selectedDateIso: String,
  daySchedule: TurfDaySchedule?,
  bookings: List<TurfVenueBooking>,
  initialStartMinute: Int?,
  isBusy: Boolean,
  onBack: () -> Unit,
  onSubmitFlexibleSession: (
    dateIso: String,
    customerName: String,
    phone: String,
    startMinute: Int,
    durationMinutes: Int,
    totalPrice: Long,
    paymentMethod: String,
    startNow: Boolean,
    capEndsAtMillis: Long?,
    delayNextBookingId: String?,
    delayedNextStartMillis: Long?,
    delayedNextEndMillis: Long?,
    onResult: (Result<String>) -> Unit,
  ) -> Unit,
) {
  BackHandler(onBack = onBack)

  var nowMillis by remember { mutableLongStateOf(ServerClock.nowMillis()) }
  LaunchedEffect(Unit) {
    while (true) {
      delay(1000L)
      nowMillis = ServerClock.nowMillis()
    }
  }

  val todayIso = remember(nowMillis / 60_000L) { GambianSlotTimeHelper.todayIsoDateGmt(nowMillis) }
  val isToday = selectedDateIso == todayIso
  val nowMin = remember(selectedDateIso, nowMillis / 60_000L) {
    GambianSlotTimeHelper.minuteOfDayGmt(selectedDateIso, nowMillis)
  }

  val openingHours = remember(turf.id, turf.openingHours, turf.openTime, turf.closeTime) {
    turf.effectiveOpeningHours()
  }
  val openBands = remember(openingHours) {
    GambianSlotTimeHelper.openMinuteBands(openingHours)
  }

  val activeRanges =
    remember(daySchedule) {
      daySchedule?.ranges?.values?.toList().orEmpty()
    }
  val bookingsById = remember(bookings) { bookings.associateBy { it.id } }

  // Walk-in start options: current minute (if today & within opening hours) + all free 30-min options + fallback 30-min grid
  val ownerOpenStarts =
    remember(selectedDateIso, openingHours, activeRanges, nowMillis / 60_000L) {
      GambianSlotTimeHelper.generateOwnerStartMinutes(
        dateIso = selectedDateIso,
        openingHours = openingHours,
        activeRanges = activeRanges,
        nowMillis = nowMillis,
      )
    }

  val allStartMinutes =
    remember(openBands, isToday, nowMin, ownerOpenStarts) {
      val set = linkedSetOf<Int>()
      for ((bStart, bEnd) in openBands) {
        if (isToday && nowMin in bStart..(bEnd - 30)) {
          set += nowMin
        }
        var m = ((bStart + 29) / 30) * 30
        while (m <= bEnd - 30) {
          if (!isToday || m >= nowMin) {
            set += m
          }
          m += 30
        }
      }
      set.addAll(ownerOpenStarts)
      set.toList().sorted()
    }

  val defaultStartMinute =
    remember(initialStartMinute, allStartMinutes, ownerOpenStarts, openBands) {
      when {
        initialStartMinute != null &&
          openBands.any { (s, e) -> initialStartMinute in s..(e - 30) } -> initialStartMinute
        ownerOpenStarts.isNotEmpty() -> ownerOpenStarts.first()
        allStartMinutes.isNotEmpty() -> allStartMinutes.first()
        else -> openBands.firstOrNull()?.first ?: (8 * 60)
      }
    }

  var customerName by remember { mutableStateOf("") }
  var phone by remember { mutableStateOf("") }
  var startMinute by remember(defaultStartMinute) { mutableIntStateOf(defaultStartMinute) }
  val activeBandCloseMin =
    remember(startMinute, openBands) {
      openBands.firstOrNull { (s, e) -> startMinute in s until e }?.second ?: (24 * 60)
    }
  var durationMinutes by remember(defaultStartMinute, activeBandCloseMin) {
    val maxRem = (activeBandCloseMin - defaultStartMinute).coerceAtLeast(30)
    mutableIntStateOf(if (maxRem >= 120) 120 else if (maxRem >= 60) 60 else maxRem)
  }

  val endMinute = (startMinute + durationMinutes).coerceAtMost(activeBandCloseMin)
  val effectiveDurationMinutes = (endMinute - startMinute).coerceAtLeast(30)

  val finishOptions =
    remember(startMinute, activeBandCloseMin) {
      val list = mutableListOf<Int>()
      var cand = startMinute + 30
      while (cand <= activeBandCloseMin) {
        list += cand
        cand += 30
      }
      if (list.isEmpty() && activeBandCloseMin > startMinute) {
        list += activeBandCloseMin
      }
      list
    }

  val autoCalculatedPrice =
    remember(effectiveDurationMinutes, turf.pricePerHour) {
      GambianSlotTimeHelper.calculatePriceDalasi(effectiveDurationMinutes, turf.pricePerHour)
    }

  var totalPriceInput by remember(autoCalculatedPrice) {
    mutableStateOf(autoCalculatedPrice.toString())
  }
  var paymentMethod by remember { mutableStateOf("cash") }
  var showStartMenu by remember { mutableStateOf(false) }
  var showFinishMenu by remember { mutableStateOf(false) }
  var formError by remember { mutableStateOf<String?>(null) }
  var showOverlapWarningDialog by remember { mutableStateOf(false) }

  val isStartNow = isToday && kotlin.math.abs(startMinute - nowMin) <= 1
  val durationMillis = effectiveDurationMinutes.toLong() * 60_000L
  val dayStartMs = remember(selectedDateIso) { GambianSlotTimeHelper.dayStartEpochMillisGmt(selectedDateIso) }
  val scheduledStartMillis = dayStartMs + startMinute.toLong() * 60_000L

  val liveCollisionCheck =
    remember(
      activeRanges,
      selectedDateIso,
      isStartNow,
      nowMillis,
      scheduledStartMillis,
      durationMillis,
      openingHours,
    ) {
      GambianSlotTimeHelper.inspectFlexibleStartOverlap(
        activeRanges = activeRanges,
        dateIso = selectedDateIso,
        startMillis = if (isStartNow) nowMillis else scheduledStartMillis,
        durationMillis = durationMillis,
        openingHours = openingHours,
        ownRangeId = null,
        nowMillis = nowMillis,
      )
    }

  Box(modifier = Modifier.fillMaxSize().background(ObsidianBlack)) {
    Column(
      modifier =
        Modifier.fillMaxSize()
          .statusBarsPadding()
          .navigationBarsPadding()
          .widthIn(max = 600.dp)
          .align(Alignment.TopCenter),
    ) {
      // Header Bar
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(
          onClick = onBack,
          modifier = Modifier.size(48.dp).testTag("new_session_back_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
            contentDescription = "Back",
            tint = TextPrimary,
            modifier = Modifier.size(28.dp),
          )
        }
        Text(
          text = "New Session",
          style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
          color = TextPrimary,
        )
        Box(
          modifier = Modifier.size(48.dp),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Filled.CalendarMonth,
            contentDescription = null,
            tint = CrimsonGlow,
            modifier = Modifier.size(22.dp),
          )
        }
      }

      Column(
        modifier =
          Modifier.fillMaxWidth()
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        // Turf Info Header Card
        Surface(
          color = ObsidianCard,
          shape = RoundedCornerShape(16.dp),
          border = BorderStroke(1.dp, ObsidianBorder),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            val coverBitmap =
              remember(turf.photos) {
                turf.photos.firstOrNull()?.let { TurfPhotoCompressor.decodeDataUriToImageBitmap(it) }
              }
            Box(
              modifier =
                Modifier.size(width = 88.dp, height = 62.dp)
                  .clip(RoundedCornerShape(10.dp))
                  .background(ObsidianCardElevated),
            ) {
              if (coverBitmap != null) {
                Image(
                  bitmap = coverBitmap,
                  contentDescription = turf.name,
                  contentScale = ContentScale.Crop,
                  modifier = Modifier.fillMaxSize(),
                )
              } else {
                Image(
                  painter = painterResource(id = R.drawable.img_turf_night),
                  contentDescription = turf.name,
                  contentScale = ContentScale.Crop,
                  modifier = Modifier.fillMaxSize(),
                )
              }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                  text = turf.name,
                  style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                  color = TextPrimary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f, fill = false),
                )
                if (turf.verificationStatus == "verified") {
                  Spacer(modifier = Modifier.width(6.dp))
                  VerifiedBadge(tint = Color(0xFF38BDF8))
                }
              }
              Spacer(modifier = Modifier.height(4.dp))
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                  imageVector = Icons.Filled.LocationOn,
                  contentDescription = null,
                  tint = Color(0xFFF59E0B),
                  modifier = Modifier.size(14.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                  text = turf.city,
                  style = MaterialTheme.typography.bodySmall,
                  color = TextSecondary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }
        }

        // Customer / Team Name *
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Filled.Groups,
              contentDescription = null,
              tint = TextSecondary,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = "Customer / Team Name",
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
              color = TextPrimary,
            )
            Text(" *", color = CrimsonGlow, fontWeight = FontWeight.Bold)
          }
          OutlinedTextField(
            value = customerName,
            onValueChange = {
              customerName = it
              formError = null
            },
            placeholder = { Text("Young Stars FC", color = TextMuted) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = sessionFieldColors(),
            modifier = Modifier.fillMaxWidth().testTag("new_session_customer_input"),
          )
        }

        // Phone Number *
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Filled.Phone,
              contentDescription = null,
              tint = TextSecondary,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = "Phone Number",
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
              color = TextPrimary,
            )
            Text(" *", color = CrimsonGlow, fontWeight = FontWeight.Bold)
          }
          OutlinedTextField(
            value = phone,
            onValueChange = {
              phone = it
              formError = null
            },
            placeholder = { Text("+220 7012345", color = TextMuted) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            shape = RoundedCornerShape(14.dp),
            colors = sessionFieldColors(),
            modifier = Modifier.fillMaxWidth().testTag("new_session_phone_input"),
          )
        }

        // Start Time * & Finish Time * side by side
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Box(modifier = Modifier.weight(1f)) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                  imageVector = Icons.Filled.RadioButtonUnchecked,
                  contentDescription = null,
                  tint = TextSecondary,
                  modifier = Modifier.size(14.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  text = "Start Time",
                  style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                  color = TextPrimary,
                )
                Text(" *", color = CrimsonGlow, fontWeight = FontWeight.Bold)
              }
              Surface(
                color = ObsidianCard,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier =
                  Modifier.fillMaxWidth()
                    .height(50.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { showStartMenu = true }
                    .testTag("new_session_start_time_picker"),
              ) {
                Row(
                  modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  val startLabel =
                    GambianSlotTimeHelper.formatHhMmTo12Hour(
                      GambianSlotTimeHelper.minutesToHhMm(startMinute)
                    )
                  Text(
                    text = if (isToday && startMinute == nowMin) "Now ($startLabel)" else startLabel,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                  )
                  Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = "Select start time",
                    tint = TextSecondary,
                  )
                }
              }
            }
            DropdownMenu(
              expanded = showStartMenu,
              onDismissRequest = { showStartMenu = false },
              containerColor = ObsidianCardElevated,
            ) {
              allStartMinutes.forEach { m ->
                val label = GambianSlotTimeHelper.formatHhMmTo12Hour(GambianSlotTimeHelper.minutesToHhMm(m))
                DropdownMenuItem(
                  text = {
                    Text(
                      text = if (isToday && m == nowMin) "Now ($label)" else label,
                      color = TextPrimary,
                    )
                  },
                  onClick = {
                    startMinute = m
                    val bandEnd =
                      openBands.firstOrNull { (s, e) -> m in s until e }?.second ?: (24 * 60)
                    val maxAllowed = (bandEnd - m).coerceAtLeast(30)
                    if (durationMinutes > maxAllowed) {
                      durationMinutes = ((maxAllowed / 30) * 30).coerceAtLeast(30)
                    }
                    formError = null
                    showStartMenu = false
                  },
                )
              }
            }
          }

          Box(modifier = Modifier.weight(1f)) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                  imageVector = Icons.Filled.RadioButtonChecked,
                  contentDescription = null,
                  tint = TextSecondary,
                  modifier = Modifier.size(14.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  text = "Finish Time",
                  style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                  color = TextPrimary,
                )
                Text(" *", color = CrimsonGlow, fontWeight = FontWeight.Bold)
              }
              Surface(
                color = ObsidianCard,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier =
                  Modifier.fillMaxWidth()
                    .height(50.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { showFinishMenu = true }
                    .testTag("new_session_finish_time_picker"),
              ) {
                Row(
                  modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text = GambianSlotTimeHelper.formatHhMmTo12Hour(GambianSlotTimeHelper.minutesToHhMm(endMinute)),
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    color = TextPrimary,
                  )
                  Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = "Select finish time",
                    tint = TextSecondary,
                  )
                }
              }
            }
            DropdownMenu(
              expanded = showFinishMenu,
              onDismissRequest = { showFinishMenu = false },
              containerColor = ObsidianCardElevated,
            ) {
              finishOptions.forEach { candEnd ->
                DropdownMenuItem(
                  text = {
                    val durLabel = GambianSlotTimeHelper.formatDurationMinutesLabel(candEnd - startMinute)
                    Text(
                      text = "${GambianSlotTimeHelper.formatHhMmTo12Hour(GambianSlotTimeHelper.minutesToHhMm(candEnd))} ($durLabel)",
                      color = TextPrimary,
                    )
                  },
                  onClick = {
                    durationMinutes = (candEnd - startMinute).coerceAtLeast(30)
                    formError = null
                    showFinishMenu = false
                  },
                )
              }
            }
          }
        }

        // Quick duration chips (1h, 1.5h, 2h, 3h)
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          listOf(60, 90, 120, 180).forEach { durMins ->
            val targetValid = startMinute + durMins <= activeBandCloseMin
            val isSelected = effectiveDurationMinutes == durMins
            val chipLabel = GambianSlotTimeHelper.formatMaxBookingMinutesLabel(durMins.toLong())

            Surface(
              color = if (isSelected) CrimsonRed else ObsidianCard,
              shape = RoundedCornerShape(50),
              border = BorderStroke(1.dp, if (isSelected) CrimsonGlow else ObsidianBorder),
              modifier =
                Modifier.weight(1f)
                  .height(48.dp)
                  .clip(RoundedCornerShape(50))
                  .clickable(enabled = targetValid) {
                    durationMinutes = durMins
                    formError = null
                  }
                  .testTag("duration_chip_$durMins"),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Text(
                  text = chipLabel,
                  style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                  color =
                    when {
                      isSelected -> Color.White
                      targetValid -> TextPrimary
                      else -> TextMuted
                    },
                )
              }
            }
          }
        }

        // Price Summary card (auto-calculated whole dalasi + editable for discounts)
        Surface(
          color = ObsidianCard,
          shape = RoundedCornerShape(16.dp),
          border = BorderStroke(1.dp, ObsidianBorder),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = Icons.Filled.LocalOffer,
                contentDescription = null,
                tint = CrimsonGlow,
                modifier = Modifier.size(16.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text = "Price Summary",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = TextSecondary,
              )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "${GambianSlotTimeHelper.formatDurationMinutesLabel(effectiveDurationMinutes)} x D${turf.pricePerHour}",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = TextPrimary,
              )

              Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                  text = "= D",
                  style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                  color = CrimsonGlow,
                )
                Spacer(modifier = Modifier.width(2.dp))
                Surface(
                  color = ObsidianCardElevated,
                  shape = RoundedCornerShape(8.dp),
                  border = BorderStroke(1.dp, ObsidianBorder),
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    BasicTextField(
                      value = totalPriceInput,
                      onValueChange = { v -> totalPriceInput = v.filter { it.isDigit() }.take(6) },
                      singleLine = true,
                      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                      textStyle =
                        TextStyle(
                          color = CrimsonGlow,
                          fontSize = 20.sp,
                          fontWeight = FontWeight.Bold,
                          textAlign = TextAlign.End,
                        ),
                      cursorBrush = SolidColor(CrimsonGlow),
                      modifier =
                        Modifier.widthIn(min = 48.dp, max = 96.dp)
                          .testTag("new_session_total_price_input"),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                      imageVector = Icons.Filled.Edit,
                      contentDescription = "Edit discount price",
                      tint = TextMuted,
                      modifier = Modifier.size(14.dp),
                    )
                  }
                }
              }
            }
          }
        }

        // Payment Method (Cash or Wave — recorded only)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Filled.Wallet,
              contentDescription = null,
              tint = TextSecondary,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = "Payment Method",
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
              color = TextPrimary,
            )
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            PaymentMethodCard(
              label = "Cash",
              selected = paymentMethod == "cash",
              isWave = false,
              onClick = { paymentMethod = "cash" },
              modifier = Modifier.weight(1f).testTag("payment_method_cash"),
            )
            PaymentMethodCard(
              label = "Wave",
              selected = paymentMethod == "wave",
              isWave = true,
              onClick = { paymentMethod = "wave" },
              modifier = Modifier.weight(1f).testTag("payment_method_wave"),
            )
          }
        }

        // Live server-timer finish estimate preview when starting immediately
        if (isStartNow && effectiveDurationMinutes >= 30) {
          Surface(
            color = EmeraldOpen.copy(alpha = 0.12f),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, EmeraldOpen.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth().testTag("new_session_live_estimate"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = Icons.Filled.Schedule,
                contentDescription = null,
                tint = EmeraldOpen,
                modifier = Modifier.size(16.dp),
              )
              Spacer(modifier = Modifier.width(8.dp))
              val estEndLabel =
                GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(nowMillis + durationMillis)
              Text(
                text = "Starts on server time • Ends ~$estEndLabel",
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                color = EmeraldOpen,
              )
            }
          }
        }

        // Overlap Warning / Error Banner
        val conflictBannerText =
          when {
            liveCollisionCheck.hasInProgressConflict -> {
              val active = liveCollisionCheck.inProgressConflict!!
              val label =
                "${GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(active.effectiveStartMillis())} – ${GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(active.effectiveEndMillis())}"
              "Overlaps an in use session ($label). End the active session first."
            }
            isStartNow && liveCollisionCheck.hasCollision -> {
              val nextRange = liveCollisionCheck.collidingRange!!
              val label =
                "${GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(nextRange.effectiveStartMillis())} – ${GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(nextRange.effectiveEndMillis())}"
              val stateWord = if (nextRange.kind == "block") "blocked range" else "booked session"
              "Overlaps a $stateWord ($label). Tap Start Timer to cap or delay."
            }
            !isStartNow && liveCollisionCheck.hasCollision -> {
              val nextRange = liveCollisionCheck.collidingRange!!
              val label =
                "${GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(nextRange.effectiveStartMillis())} – ${GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(nextRange.effectiveEndMillis())}"
              "Overlaps an existing range ($label). Pick another start time or shorter duration."
            }
            else -> formError
          }

        if (conflictBannerText != null) {
          val isAmberOverlapHint =
            isStartNow &&
              !liveCollisionCheck.hasInProgressConflict &&
              liveCollisionCheck.hasCollision &&
              formError == null
          if (isAmberOverlapHint) {
            Surface(
              color = Color(0xFFF59E0B).copy(alpha = 0.14f),
              shape = RoundedCornerShape(14.dp),
              border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.65f)),
              modifier = Modifier.fillMaxWidth().testTag("new_session_error_banner"),
            ) {
              Text(
                text = conflictBannerText,
                color = TextPrimary,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(12.dp),
              )
            }
          } else {
            Text(
              text = conflictBannerText,
              color = Color(0xFFFCA5A5),
              style = MaterialTheme.typography.bodySmall,
              modifier =
                Modifier.fillMaxWidth()
                  .padding(horizontal = 2.dp, vertical = 2.dp)
                  .testTag("new_session_error_banner"),
            )
          }
        }

        Spacer(modifier = Modifier.height(6.dp))
      }

      var isSubmitting by remember { mutableStateOf(false) }
      val submitBusy = isBusy || isSubmitting

      // Bottom Submit Action ("Start Timer" when now, "Confirm Booking" when later)
      Surface(
        color = ObsidianBlack,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
      ) {
        Button(
          onClick = {
            val cleanName = customerName.trim()
            val cleanPhone = phone.trim()
            val parsedTotal = totalPriceInput.toLongOrNull() ?: autoCalculatedPrice
            when {
              cleanName.isEmpty() -> formError = "Customer or team name is required."
              cleanPhone.isEmpty() -> formError = "Phone number is required."
              endMinute <= startMinute || effectiveDurationMinutes < 30 ->
                formError = "Session must be at least 30 minutes within opening hours."
              liveCollisionCheck.hasInProgressConflict -> {
                val active = liveCollisionCheck.inProgressConflict!!
                val label =
                  "${GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(active.effectiveStartMillis())}–${GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(active.effectiveEndMillis())}"
                formError = "Pitch is already in use ($label)."
              }
              isStartNow && liveCollisionCheck.hasCollision -> {
                formError = null
                showOverlapWarningDialog = true
              }
              !isStartNow && liveCollisionCheck.hasCollision -> {
                val nextRange = liveCollisionCheck.collidingRange!!
                val label =
                  "${GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(nextRange.effectiveStartMillis())}–${GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(nextRange.effectiveEndMillis())}"
                formError = "Selected time overlaps an existing booking ($label)."
              }
              else -> {
                formError = null
                isSubmitting = true
                onSubmitFlexibleSession(
                  selectedDateIso,
                  cleanName,
                  cleanPhone,
                  startMinute,
                  effectiveDurationMinutes,
                  parsedTotal,
                  paymentMethod,
                  isStartNow,
                  null,
                  null,
                  null,
                  null,
                ) { result ->
                  isSubmitting = false
                  if (result.isFailure) {
                    formError =
                      com.example.data.remote.AppErrorMapper.toUserMessage(
                        error = result.exceptionOrNull(),
                        logTag = "OwnerNewSession",
                        context = "createFlexibleSessionBooking",
                      )
                  }
                }
              }
            }
          },
          enabled = !submitBusy,
          colors = ButtonDefaults.buttonColors(containerColor = CrimsonRed, contentColor = Color.White),
          shape = RoundedCornerShape(16.dp),
          modifier = Modifier.fillMaxWidth().height(56.dp).testTag("new_session_submit_button"),
        ) {
          if (submitBusy) {
            CircularProgressIndicator(
              color = Color.White,
              strokeWidth = 2.5.dp,
              modifier = Modifier.size(22.dp),
            )
          } else {
            Icon(
              imageVector =
                if (isStartNow) Icons.Filled.PlayArrow else Icons.Filled.CheckCircle,
              contentDescription = null,
              modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = if (isStartNow) "Start Timer" else "Confirm Booking",
              style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            )
          }
        }
      }
    }
  }

  if (showOverlapWarningDialog && liveCollisionCheck.hasCollision) {
    val cleanName = customerName.trim()
    val cleanPhone = phone.trim()
    val parsedTotal = totalPriceInput.toLongOrNull() ?: autoCalculatedPrice
    val colliding = liveCollisionCheck.collidingRange
    val nextBooking = colliding?.let { bookingsById[it.id] }

    FlexibleOverlapWarningDialog(
      isExtendMode = false,
      proposedEndMillis = liveCollisionCheck.targetEndMillis,
      currentEndMillis = null,
      collisionCheck = liveCollisionCheck,
      nextBooking = nextBooking,
      onPrimaryCapOrStop = {
        val capMs = liveCollisionCheck.cappedEndMillis
        showOverlapWarningDialog = false
        if (capMs != null) {
          val cappedMins =
            ((capMs - nowMillis) / 60_000L).toInt().coerceIn(5, effectiveDurationMinutes)
          onSubmitFlexibleSession(
            selectedDateIso,
            cleanName,
            cleanPhone,
            startMinute,
            cappedMins,
            parsedTotal,
            paymentMethod,
            true,
            capMs,
            null,
            null,
            null,
          ) { result ->
            if (result.isFailure) {
              formError =
                com.example.data.remote.AppErrorMapper.toUserMessage(
                  error = result.exceptionOrNull(),
                  logTag = "OwnerNewSession",
                  context = "capStartSession",
                )
            }
          }
        }
      },
      onDelayNextBooking = {
        val nextRange = colliding
        val shiftedStart = liveCollisionCheck.delayedNextStartMillis
        val shiftedEnd = liveCollisionCheck.delayedNextEndMillis
        showOverlapWarningDialog = false
        if (nextRange != null && shiftedStart != null && shiftedEnd != null) {
          onSubmitFlexibleSession(
            selectedDateIso,
            cleanName,
            cleanPhone,
            startMinute,
            effectiveDurationMinutes,
            parsedTotal,
            paymentMethod,
            true,
            null,
            nextRange.id,
            shiftedStart,
            shiftedEnd,
          ) { result ->
            if (result.isFailure) {
              formError =
                com.example.data.remote.AppErrorMapper.toUserMessage(
                  error = result.exceptionOrNull(),
                  logTag = "OwnerNewSession",
                  context = "delayStartSession",
                )
            }
          }
        }
      },
      onDismiss = { showOverlapWarningDialog = false },
    )
  }
}

@Composable
private fun PaymentMethodCard(
  label: String,
  selected: Boolean,
  isWave: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = ObsidianCard,
    shape = RoundedCornerShape(14.dp),
    border = BorderStroke(1.5.dp, if (selected) CrimsonRed else ObsidianBorder),
    modifier = modifier.height(62.dp).clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick),
  ) {
    Box(modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
      Row(
        modifier = Modifier.align(Alignment.CenterStart),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (isWave) {
          Surface(
            color = Color(0xFF1D4ED8).copy(alpha = 0.25f),
            shape = CircleShape,
            modifier = Modifier.size(30.dp),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Text(
                text = "W",
                color = Color(0xFF60A5FA),
                fontWeight = FontWeight.ExtraBold,
                fontSize = 15.sp,
              )
            }
          }
        } else {
          Surface(
            color = EmeraldOpen.copy(alpha = 0.2f),
            shape = CircleShape,
            modifier = Modifier.size(30.dp),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                imageVector = Icons.Filled.Payments,
                contentDescription = null,
                tint = EmeraldOpen,
                modifier = Modifier.size(16.dp),
              )
            }
          }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Text(
          text = label,
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
          color = TextPrimary,
        )
      }
      if (selected) {
        Surface(
          color = CrimsonRed,
          shape = CircleShape,
          modifier = Modifier.align(Alignment.TopEnd).padding(top = 6.dp).size(18.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = Icons.Filled.Check,
              contentDescription = null,
              tint = Color.White,
              modifier = Modifier.size(12.dp),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun sessionFieldColors() =
  OutlinedTextFieldDefaults.colors(
    focusedBorderColor = CrimsonRed,
    unfocusedBorderColor = ObsidianBorder,
    focusedContainerColor = ObsidianCardElevated,
    unfocusedContainerColor = ObsidianCard,
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
    cursorColor = CrimsonRed,
  )
