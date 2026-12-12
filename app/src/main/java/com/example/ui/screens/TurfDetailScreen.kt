package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Checkroom
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.LocalParking
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.catalog.DayOpenPhase
import com.example.data.catalog.GambianFootballCatalog
import com.example.data.catalog.GambianSlotTimeHelper
import com.example.data.catalog.LiveTurfBadgeState
import com.example.data.catalog.ServerClock
import com.example.data.catalog.TurfPhotoCompressor
import com.example.data.model.BusyRange
import com.example.data.model.TurfDaySchedule
import com.example.data.model.TurfOpeningHours
import com.example.data.model.TurfSlot
import com.example.data.model.TurfVenue
import com.example.data.remote.AppErrorMapper
import com.example.ui.components.VerifiedBadge
import com.example.ui.theme.CrimsonGlow
import com.example.ui.theme.CrimsonRed
import com.example.ui.theme.CrimsonSubtle
import com.example.ui.theme.EmeraldOpen
import com.example.ui.theme.GoldTrophy
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianCardElevated
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

@Composable
fun TurfDetailScreen(
  turf: TurfVenue,
  isFavorited: Boolean,
  isBusy: Boolean,
  onBack: () -> Unit,
  onToggleFavorite: () -> Unit,
  onBookNow: (dateLabel: String, timeSlot: String) -> Unit,
  modifier: Modifier = Modifier,
  openingHours: TurfOpeningHours? = null,
  hasLiveSlots: Boolean = false,
  observeScheduleForDate: (String) -> Flow<TurfDaySchedule?> = { emptyFlow() },
  playerDisplayName: String = "",
  playerPhone: String = "",
  onBookFlexible: (
    dateIso: String,
    dateLabel: String,
    startMinute: Int,
    durationMinutes: Int,
    customerName: String,
    customerPhone: String,
    onResult: (Result<String>) -> Unit,
  ) -> Unit = { _, _, _, _, _, _, onResult ->
    onResult(Result.failure(IllegalStateException("Flexible booking unavailable.")))
  },
) {
  var nowMillis by remember { mutableLongStateOf(ServerClock.nowMillis()) }
  LaunchedEffect(hasLiveSlots) {
    if (hasLiveSlots) {
      while (true) {
        delay(1000L)
        nowMillis = ServerClock.nowMillis()
      }
    }
  }

  val todayIso = remember(nowMillis / 60_000L) { GambianSlotTimeHelper.todayIsoDateGmt(nowMillis) }
  val days = remember(nowMillis / 60_000L) { GambianSlotTimeHelper.nextSevenDaysGmt(nowMillis) }
  var selectedDateIso by remember(turf.id, todayIso) { mutableStateOf(todayIso) }
  val selectedDayOption = remember(days, selectedDateIso) {
    days.firstOrNull { it.isoDate == selectedDateIso } ?: days.first()
  }

  val todaySchedule by
    remember(turf.id, todayIso, hasLiveSlots) {
      if (hasLiveSlots) observeScheduleForDate(todayIso) else emptyFlow()
    }.collectAsStateWithLifecycle(initialValue = null)

  val selectedSchedule by
    remember(turf.id, selectedDayOption.isoDate, hasLiveSlots) {
      if (hasLiveSlots) observeScheduleForDate(selectedDayOption.isoDate) else emptyFlow()
    }.collectAsStateWithLifecycle(initialValue = null)

  val todayActiveRanges =
    remember(todaySchedule) {
      todaySchedule?.ranges?.values?.toList().orEmpty()
    }

  val selectedActiveRanges =
    remember(selectedSchedule) {
      selectedSchedule?.ranges?.values?.toList().orEmpty()
    }

  val minuteBucket = nowMillis / 60_000L
  val selectedExpiredCount =
    remember(selectedActiveRanges, nowMillis / 5_000L) {
      selectedActiveRanges.count { it.effectiveEndMillis() <= nowMillis }
    }

  val effectiveOpeningHours =
    remember(openingHours, turf.openTime, turf.closeTime) {
      (openingHours
        ?: TurfOpeningHours(
          mode = TurfOpeningHours.MODE_CUSTOM,
          openTime = turf.openTime,
          closeTime = turf.closeTime,
        )).normalized()
    }

  val freeWindows =
    remember(
      selectedDayOption.isoDate,
      effectiveOpeningHours,
      selectedActiveRanges,
      minuteBucket,
      selectedExpiredCount,
    ) {
      GambianSlotTimeHelper.calculateFreeWindows(
        dateIso = selectedDayOption.isoDate,
        openingHours = effectiveOpeningHours,
        activeRanges = selectedActiveRanges,
        nowMillis = nowMillis,
        trimToNow = true,
      )
    }

  val startMinutes =
    remember(selectedDayOption.isoDate, freeWindows, minuteBucket, selectedExpiredCount) {
      GambianSlotTimeHelper.generatePlayerStartMinutes(
        dateIso = selectedDayOption.isoDate,
        freeWindows = freeWindows,
        nowMillis = nowMillis,
      )
    }

  var selectedStartMinute by remember(turf.id, selectedDayOption.isoDate) {
    mutableStateOf(startMinutes.firstOrNull())
  }
  LaunchedEffect(startMinutes) {
    val cur = selectedStartMinute
    if (cur == null || !startMinutes.contains(cur)) {
      selectedStartMinute = startMinutes.firstOrNull()
    }
  }

  val durationOptions =
    remember(
      selectedDayOption.isoDate,
      selectedStartMinute,
      freeWindows,
      effectiveOpeningHours,
      turf.maxBookingMinutes,
    ) {
      val s = selectedStartMinute ?: return@remember emptyList()
      GambianSlotTimeHelper.generateDurationOptionsMinutes(
        dateIso = selectedDayOption.isoDate,
        startMinute = s,
        freeWindows = freeWindows,
        openingHours = effectiveOpeningHours,
        maxBookingMinutesRaw = turf.maxBookingMinutes,
      )
    }

  var selectedDurationMinutes by remember(turf.id, selectedDayOption.isoDate) {
    mutableIntStateOf(60)
  }
  LaunchedEffect(durationOptions) {
    if (durationOptions.isNotEmpty() && !durationOptions.contains(selectedDurationMinutes)) {
      selectedDurationMinutes = durationOptions.first()
    }
  }

  // Fallback for non-Firestore catalog items if ever shown
  var fallbackDate by remember { mutableStateOf(GambianFootballCatalog.dateOptions.first()) }
  var fallbackSlot by remember(turf.id) {
    mutableStateOf(turf.timeSlots.getOrElse(2) { turf.timeSlots.first() })
  }

  var showConfirmBookingDialog by remember { mutableStateOf(false) }
  var bookingErrorMessage by remember { mutableStateOf<String?>(null) }

  val effectivePriceDalasi =
    if (hasLiveSlots) {
      GambianSlotTimeHelper.calculatePriceDalasi(
        durationMinutes = selectedDurationMinutes,
        pricePerHour = turf.pricePerHour.toLong(),
      )
    } else {
      turf.pricePerHour.toLong()
    }

  val canBookFlexible =
    hasLiveSlots &&
      selectedStartMinute != null &&
      durationOptions.contains(selectedDurationMinutes)

  Scaffold(
    containerColor = ObsidianBlack,
    bottomBar = {
      Surface(
        color = ObsidianSurface,
        border = BorderStroke(1.dp, ObsidianBorder),
        modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            if (hasLiveSlots) {
              Row(verticalAlignment = Alignment.Bottom) {
                Text(
                  text = "D$effectivePriceDalasi",
                  style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                  color = TextPrimary,
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  text = "total (D${turf.pricePerHour}/hr)",
                  style = MaterialTheme.typography.labelMedium,
                  color = TextSecondary,
                  modifier = Modifier.padding(bottom = 3.dp),
                )
              }
              val startMin = selectedStartMinute
              val subtitleText =
                if (startMin != null && durationOptions.contains(selectedDurationMinutes)) {
                  val s12 =
                    GambianSlotTimeHelper.formatHhMmTo12Hour(
                      GambianSlotTimeHelper.minutesToHhMm(startMin)
                    )
                  val e12 =
                    GambianSlotTimeHelper.formatHhMmTo12Hour(
                      GambianSlotTimeHelper.minutesToHhMm(startMin + selectedDurationMinutes)
                    )
                  val dLabel = GambianSlotTimeHelper.formatDurationMinutesLabel(selectedDurationMinutes)
                  "${selectedDayOption.primaryLabel} • $s12–$e12 ($dLabel)"
                } else {
                  "${selectedDayOption.primaryLabel} • No free time left"
                }
              Text(
                text = subtitleText,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            } else {
              Text(
                text = "D${turf.pricePerHour}/hr",
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = TextPrimary,
              )
              Text(
                text = "$fallbackDate • $fallbackSlot",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                color = TextSecondary,
              )
            }
          }

          Button(
            onClick = {
              if (hasLiveSlots) {
                bookingErrorMessage = null
                showConfirmBookingDialog = true
              } else {
                onBookNow(fallbackDate, fallbackSlot)
              }
            },
            enabled = !isBusy && (!hasLiveSlots || canBookFlexible),
            colors =
              ButtonDefaults.buttonColors(
                containerColor = CrimsonRed,
                contentColor = Color.White,
                disabledContainerColor = ObsidianCardElevated,
                disabledContentColor = TextMuted,
              ),
            shape = RoundedCornerShape(26.dp),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
            modifier = Modifier.height(52.dp).testTag("turf_book_now_button"),
          ) {
            if (isBusy) {
              CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                color = Color.White,
                strokeWidth = 2.dp,
              )
            } else {
              Text(
                text = "Book Now",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
              )
              Spacer(modifier = Modifier.width(8.dp))
              Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
            }
          }
        }
      }
    },
    modifier = modifier.fillMaxSize(),
  ) { innerPadding ->
    LazyColumn(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      contentPadding = PaddingValues(bottom = 24.dp),
    ) {
      // Top Turf Hero Photo + Floating Action Bar
      item {
        val photoCount = maxOf(turf.photos.size, 1)
        val photoPagerState = rememberPagerState(pageCount = { photoCount })
        Box(modifier = Modifier.fillMaxWidth().height(250.dp)) {
          HorizontalPager(
            state = photoPagerState,
            modifier = Modifier.fillMaxSize(),
          ) { pageIdx ->
            val rawPhoto = turf.photos.getOrNull(pageIdx)
            val decoded =
              remember(rawPhoto) {
                rawPhoto?.let { TurfPhotoCompressor.decodeDataUriToImageBitmap(it) }
              }
            if (decoded != null) {
              Image(
                bitmap = decoded,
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
          Box(
            modifier =
              Modifier.fillMaxSize()
                .background(
                  Brush.verticalGradient(
                    0.0f to Color.Black.copy(alpha = 0.55f),
                    0.5f to Color.Transparent,
                    1.0f to ObsidianBlack,
                  )
                )
          )

          Row(
            modifier =
              Modifier.fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Surface(
              color = ObsidianBlack.copy(alpha = 0.65f),
              shape = CircleShape,
            ) {
              IconButton(
                onClick = onBack,
                modifier = Modifier.size(48.dp).testTag("turf_detail_back_button"),
              ) {
                Icon(
                  imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                  contentDescription = "Back",
                  tint = Color.White,
                )
              }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Surface(
                color = ObsidianBlack.copy(alpha = 0.65f),
                shape = CircleShape,
              ) {
                IconButton(
                  onClick = onToggleFavorite,
                  modifier = Modifier.size(48.dp).testTag("turf_detail_favorite_button"),
                ) {
                  Icon(
                    imageVector =
                      if (isFavorited) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    contentDescription = "Save turf",
                    tint = if (isFavorited) CrimsonRed else Color.White,
                  )
                }
              }
              Surface(
                color = ObsidianBlack.copy(alpha = 0.65f),
                shape = CircleShape,
              ) {
                IconButton(onClick = {}, modifier = Modifier.size(48.dp)) {
                  Icon(
                    imageVector = Icons.Filled.Share,
                    contentDescription = "Share turf",
                    tint = Color.White,
                  )
                }
              }
            }
          }

          Surface(
            color = ObsidianBlack.copy(alpha = 0.78f),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.align(Alignment.BottomEnd).padding(14.dp),
          ) {
            Text(
              text = "${photoPagerState.currentPage + 1} / $photoCount",
              style = MaterialTheme.typography.labelSmall,
              color = Color.White,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            )
          }
        }
      }

      // Turf Heading & Rating
      item {
        Column(modifier = Modifier.padding(horizontal = 18.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
              text = turf.name,
              style = MaterialTheme.typography.headlineLarge,
              color = TextPrimary,
            )
            if (turf.isVerified) {
              Spacer(modifier = Modifier.width(8.dp))
              VerifiedBadge(tint = Color(0xFF38BDF8))
            }
          }
          Spacer(modifier = Modifier.height(6.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            if (turf.rating > 0.0 && !turf.reviewCountLabel.equals("Verified venue", ignoreCase = true)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                  imageVector = Icons.Filled.Star,
                  contentDescription = null,
                  tint = GoldTrophy,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                  text = "${turf.rating} (${turf.reviewCountLabel})",
                  style = MaterialTheme.typography.bodyLarge,
                  color = TextPrimary,
                )
              }
            } else {
              Row(verticalAlignment = Alignment.CenterVertically) {
                VerifiedBadge(tint = Color(0xFF38BDF8), modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                  text = "Verified venue",
                  style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                  color = TextPrimary,
                )
              }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = Icons.Filled.LocationOn,
                contentDescription = null,
                tint = TextSecondary,
                modifier = Modifier.size(15.dp),
              )
              Spacer(modifier = Modifier.width(3.dp))
              Text(
                text = "${turf.distanceKm} km",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
              )
            }
          }
          Spacer(modifier = Modifier.height(4.dp))
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Filled.LocationOn,
              contentDescription = null,
              tint = CrimsonRed,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
              text = turf.city,
              style = MaterialTheme.typography.bodyMedium,
              color = TextSecondary,
            )
          }
          Spacer(modifier = Modifier.height(10.dp))
          Text(
            text = turf.description,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
          )
        }
      }

      // Live Pitch Status + Selected Day Free/Busy Timeline (Read-Only, zero customer PII)
      if (hasLiveSlots) {
        item {
          Spacer(modifier = Modifier.height(16.dp))
          PlayerLivePitchStatusCard(
            turf = turf,
            openingHours = effectiveOpeningHours,
            todayIso = todayIso,
            todaySchedule = todaySchedule,
            nowMillis = nowMillis,
            modifier = Modifier.padding(horizontal = 18.dp),
          )
        }
        item {
          Spacer(modifier = Modifier.height(14.dp))
          val tomorrowOption = days.getOrNull(1)
          PlayerFlexibleTimelineCard(
            turf = turf,
            openingHours = effectiveOpeningHours,
            dateIso = selectedDayOption.isoDate,
            dateTitle =
              if (selectedDayOption.primaryLabel == "Today") "Today's Free & Busy Windows"
              else "${selectedDayOption.primaryLabel}, ${selectedDayOption.secondaryLabel} Schedule",
            activeRanges = selectedActiveRanges,
            nowMillis = nowMillis,
            tomorrowLabel = tomorrowOption?.secondaryLabel,
            onPickTomorrow = tomorrowOption?.let { tom -> { selectedDateIso = tom.isoDate } },
            onFreeWindowClick = { window ->
              val matchingStart =
                startMinutes.firstOrNull { m ->
                  val dayStart = GambianSlotTimeHelper.dayStartEpochMillisGmt(selectedDayOption.isoDate)
                  val sMs = dayStart + m * 60_000L
                  sMs >= window.startAtMillis && sMs + 60L * 60_000L <= window.endAtMillis
                }
              if (matchingStart != null) {
                selectedStartMinute = matchingStart
              }
            },
            modifier = Modifier.padding(horizontal = 18.dp),
          )
        }
      }

      // Amenities Row (4 icon tiles)
      item {
        Spacer(modifier = Modifier.height(18.dp))
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          turf.amenities.take(4).forEach { amenity ->
            val icon =
              when {
                amenity.contains("side", true) -> Icons.Filled.SportsSoccer
                amenity.contains("Flood", true) -> Icons.Filled.WbSunny
                amenity.contains("Changing", true) || amenity.contains("Showers", true) ->
                  Icons.Filled.Checkroom
                else -> Icons.Filled.LocalParking
              }
            AmenityIconTile(
              label = amenity,
              icon = icon,
              modifier = Modifier.weight(1f),
            )
          }
        }
      }

      // Select Time & Duration Section
      item {
        Spacer(modifier = Modifier.height(22.dp))
        Column(modifier = Modifier.padding(horizontal = 18.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = if (hasLiveSlots) "Pick Start & Duration" else "Select Time",
              style = MaterialTheme.typography.titleLarge,
              color = TextPrimary,
            )
            Text(
              text = "All times GMT",
              style = MaterialTheme.typography.labelLarge,
              color = CrimsonRed,
            )
          }
          Spacer(modifier = Modifier.height(12.dp))

          if (hasLiveSlots) {
            // 7-day GMT date strip
            Row(
              modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              days.forEach { day ->
                val isSelected = selectedDayOption.isoDate == day.isoDate
                Surface(
                  color = if (isSelected) CrimsonRed else ObsidianCard,
                  shape = RoundedCornerShape(14.dp),
                  border = BorderStroke(1.dp, if (isSelected) CrimsonGlow else ObsidianBorder),
                  modifier =
                    Modifier.clip(RoundedCornerShape(14.dp))
                      .clickable { selectedDateIso = day.isoDate }
                      .testTag("date_pill_${day.isoDate}"),
                ) {
                  Column(
                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                  ) {
                    Text(
                      text = day.primaryLabel,
                      style = MaterialTheme.typography.labelSmall,
                      color = if (isSelected) Color.White else TextSecondary,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                      text = day.secondaryLabel,
                      style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                      color = if (isSelected) Color.White else TextPrimary,
                    )
                  }
                }
              }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
              text = "Start Time (30-min steps)",
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
              color = TextSecondary,
            )
            Spacer(modifier = Modifier.height(8.dp))

            if (startMinutes.isEmpty()) {
              val isClosedForToday =
                selectedDayOption.isoDate == todayIso &&
                  (!turf.isOpen ||
                    GambianSlotTimeHelper.openMinuteBands(effectiveOpeningHours)
                      .none { (_, e) ->
                        GambianSlotTimeHelper.minuteOfDayGmt(todayIso, nowMillis) < e - 60
                      })
              val tomorrowOption = days.getOrNull(1)
              Surface(
                color = ObsidianCard,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth().padding(14.dp),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text =
                      if (isClosedForToday) {
                        "Closed for today. Pick tomorrow to book."
                      } else {
                        "No open 1h+ windows left for ${selectedDayOption.primaryLabel}. Try another day above."
                      },
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    modifier = Modifier.weight(1f),
                  )
                  if (isClosedForToday && tomorrowOption != null) {
                    Spacer(modifier = Modifier.width(8.dp))
                    TextButton(onClick = { selectedDateIso = tomorrowOption.isoDate }) {
                      Text("Pick tomorrow", color = CrimsonGlow, fontWeight = FontWeight.Bold)
                    }
                  }
                }
              }
            } else {
              val rows = startMinutes.chunked(3)
              Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                rows.forEach { rowStarts ->
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    rowStarts.forEach { startMin ->
                      val isSelected = selectedStartMinute == startMin
                      val label =
                        GambianSlotTimeHelper.formatHhMmTo12Hour(
                          GambianSlotTimeHelper.minutesToHhMm(startMin)
                        )
                      Surface(
                        color = if (isSelected) CrimsonRed else ObsidianCard,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, if (isSelected) CrimsonGlow else ObsidianBorder),
                        modifier =
                          Modifier.weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { selectedStartMinute = startMin }
                            .testTag("player_start_$startMin"),
                      ) {
                        Box(contentAlignment = Alignment.Center) {
                          Text(
                            text = label,
                            style =
                              MaterialTheme.typography.labelLarge.copy(
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                              ),
                            color = if (isSelected) Color.White else TextPrimary,
                          )
                        }
                      }
                    }
                    repeat(3 - rowStarts.size) { Spacer(modifier = Modifier.weight(1f)) }
                  }
                }
              }

              Spacer(modifier = Modifier.height(16.dp))
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = "Duration",
                  style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                  color = TextSecondary,
                )
                val maxLabel =
                  GambianSlotTimeHelper.formatMaxBookingMinutesLabel(turf.maxBookingMinutes)
                Text(
                  text =
                    if (turf.maxBookingMinutes == 0L) "Up to closing"
                    else "Max $maxLabel per booking",
                  style = MaterialTheme.typography.labelSmall,
                  color = TextMuted,
                )
              }
              Spacer(modifier = Modifier.height(8.dp))

              Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                durationOptions.forEach { durMins ->
                  val isSelected = selectedDurationMinutes == durMins
                  val durLabel = GambianSlotTimeHelper.formatDurationMinutesLabel(durMins)
                  val durPrice =
                    GambianSlotTimeHelper.calculatePriceDalasi(durMins, turf.pricePerHour.toLong())
                  Surface(
                    color = if (isSelected) CrimsonRed else ObsidianCard,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, if (isSelected) CrimsonGlow else ObsidianBorder),
                    modifier =
                      Modifier.height(54.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { selectedDurationMinutes = durMins }
                        .testTag("player_duration_$durMins"),
                  ) {
                    Column(
                      modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                      horizontalAlignment = Alignment.CenterHorizontally,
                      verticalArrangement = Arrangement.Center,
                    ) {
                      Text(
                        text = durLabel,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = if (isSelected) Color.White else TextPrimary,
                      )
                      Text(
                        text = "D$durPrice",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSelected) Color.White.copy(alpha = 0.9f) else CrimsonGlow,
                      )
                    }
                  }
                }
              }
            }
          } else {
            // Catalog static fallback
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              GambianFootballCatalog.dateOptions.take(3).forEach { dateLabel ->
                val isSelected = fallbackDate == dateLabel
                val parts = dateLabel.split(" ")
                Surface(
                  color = if (isSelected) CrimsonRed else ObsidianCard,
                  shape = RoundedCornerShape(14.dp),
                  border = BorderStroke(1.dp, if (isSelected) CrimsonGlow else ObsidianBorder),
                  modifier =
                    Modifier.weight(1f)
                      .clip(RoundedCornerShape(14.dp))
                      .clickable { fallbackDate = dateLabel }
                      .testTag("date_pill_$dateLabel"),
                ) {
                  Column(
                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                  ) {
                    Text(
                      text = parts.firstOrNull().orEmpty(),
                      style = MaterialTheme.typography.labelSmall,
                      color = if (isSelected) Color.White else TextSecondary,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                      text = parts.drop(1).joinToString(" "),
                      style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                      color = if (isSelected) Color.White else TextPrimary,
                    )
                  }
                }
              }
            }

            Spacer(modifier = Modifier.height(14.dp))

            val rows = turf.timeSlots.chunked(3)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
              rows.forEach { rowSlots ->
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  rowSlots.forEach { slot ->
                    val isSelected = fallbackSlot == slot
                    Surface(
                      color = if (isSelected) CrimsonRed else ObsidianCard,
                      shape = RoundedCornerShape(12.dp),
                      border =
                        BorderStroke(
                          1.dp,
                          if (isSelected) CrimsonGlow else ObsidianBorder,
                        ),
                      modifier =
                        Modifier.weight(1f)
                          .height(48.dp)
                          .clip(RoundedCornerShape(12.dp))
                          .clickable { fallbackSlot = slot }
                          .testTag("slot_pill_$slot"),
                    ) {
                      Box(contentAlignment = Alignment.Center) {
                        Text(
                          text = slot,
                          style =
                            MaterialTheme.typography.labelLarge.copy(
                              fontSize = 12.sp,
                              fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            ),
                          color = if (isSelected) Color.White else TextPrimary,
                        )
                      }
                    }
                  }
                  repeat(3 - rowSlots.size) { Spacer(modifier = Modifier.weight(1f)) }
                }
              }
            }
          }
        }
      }
    }
  }

  if (showConfirmBookingDialog && hasLiveSlots && selectedStartMinute != null) {
    val startMin = selectedStartMinute!!
    var nameInput by remember(playerDisplayName) { mutableStateOf(playerDisplayName.ifBlank { "" }) }
    var phoneInput by remember(playerPhone) { mutableStateOf(playerPhone) }
    var isSubmittingBooking by remember(showConfirmBookingDialog) { mutableStateOf(false) }
    val dialogBusy = isBusy || isSubmittingBooking
    val s12 =
      GambianSlotTimeHelper.formatHhMmTo12Hour(GambianSlotTimeHelper.minutesToHhMm(startMin))
    val e12 =
      GambianSlotTimeHelper.formatHhMmTo12Hour(
        GambianSlotTimeHelper.minutesToHhMm(startMin + selectedDurationMinutes)
      )
    val durLabel = GambianSlotTimeHelper.formatDurationMinutesLabel(selectedDurationMinutes)

    AlertDialog(
      onDismissRequest = {
        if (!dialogBusy) showConfirmBookingDialog = false
      },
      containerColor = ObsidianCardElevated,
      title = {
        Text(
          text = "Confirm Pitch Booking",
          style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
          color = TextPrimary,
        )
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Surface(
            color = ObsidianCard,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, ObsidianBorder),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Text(
                text = turf.name,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = TextPrimary,
              )
              Text(
                text = "${selectedDayOption.primaryLabel} (${selectedDayOption.secondaryLabel}) • $s12–$e12 GMT",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
              )
              Text(
                text = "$durLabel • Total: D$effectivePriceDalasi",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = CrimsonGlow,
              )
            }
          }

          OutlinedTextField(
            value = nameInput,
            onValueChange = {
              nameInput = it
              bookingErrorMessage = null
            },
            label = { Text("Your Name or Team Name") },
            singleLine = true,
            colors =
              OutlinedTextFieldDefaults.colors(
                focusedBorderColor = CrimsonRed,
                unfocusedBorderColor = ObsidianBorder,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
              ),
            modifier = Modifier.fillMaxWidth().testTag("player_booking_name_input"),
          )

          OutlinedTextField(
            value = phoneInput,
            onValueChange = {
              phoneInput = it
              bookingErrorMessage = null
            },
            label = { Text("Contact Phone Number") },
            placeholder = { Text("+220 7012345", color = TextMuted) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            colors =
              OutlinedTextFieldDefaults.colors(
                focusedBorderColor = CrimsonRed,
                unfocusedBorderColor = ObsidianBorder,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
              ),
            modifier = Modifier.fillMaxWidth().testTag("player_booking_phone_input"),
          )

          if (!bookingErrorMessage.isNullOrBlank()) {
            Text(
              text = bookingErrorMessage.orEmpty(),
              style = MaterialTheme.typography.bodySmall,
              color = Color(0xFFFCA5A5),
              modifier =
                Modifier.fillMaxWidth()
                  .padding(top = 2.dp)
                  .testTag("player_booking_error_text"),
            )
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            val cleanPhone = phoneInput.trim()
            if (cleanPhone.length < 4) {
              bookingErrorMessage = "Please enter a valid contact phone number."
              return@Button
            }
            bookingErrorMessage = null
            isSubmittingBooking = true
            val dateLbl = "${selectedDayOption.primaryLabel}, ${selectedDayOption.secondaryLabel}"
            onBookFlexible(
              selectedDayOption.isoDate,
              dateLbl,
              startMin,
              selectedDurationMinutes,
              nameInput.trim().ifBlank { "Player" },
              cleanPhone,
            ) { result ->
              isSubmittingBooking = false
              if (result.isSuccess) {
                showConfirmBookingDialog = false
              } else {
                bookingErrorMessage =
                  AppErrorMapper.toUserMessage(
                    error = result.exceptionOrNull(),
                    logTag = "BookingPopup",
                    context = "createFlexiblePlayerBooking",
                  )
              }
            }
          },
          enabled = !dialogBusy,
          colors = ButtonDefaults.buttonColors(containerColor = CrimsonRed, contentColor = Color.White),
          modifier = Modifier.height(48.dp).testTag("player_booking_confirm_button"),
        ) {
          if (dialogBusy) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
          } else {
            Text("Confirm D$effectivePriceDalasi", fontWeight = FontWeight.Bold)
          }
        }
      },
      dismissButton = {
        TextButton(
          onClick = { showConfirmBookingDialog = false },
          enabled = !dialogBusy,
        ) {
          Text("Cancel", color = TextSecondary)
        }
      },
    )
  }
}

@Composable
private fun AmenityIconTile(
  label: String,
  icon: ImageVector,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = ObsidianCard,
    shape = RoundedCornerShape(14.dp),
    border = BorderStroke(1.dp, ObsidianBorder),
    modifier = modifier.height(78.dp),
  ) {
    Column(
      modifier = Modifier.fillMaxSize().padding(6.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = label,
        tint = TextPrimary,
        modifier = Modifier.size(20.dp),
      )
      Spacer(modifier = Modifier.height(6.dp))
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
        color = TextSecondary,
        textAlign = TextAlign.Center,
        maxLines = 2,
      )
    }
  }
}

@Composable
private fun PlayerLivePitchStatusCard(
  turf: TurfVenue,
  openingHours: TurfOpeningHours,
  todayIso: String,
  todaySchedule: TurfDaySchedule?,
  nowMillis: Long,
  modifier: Modifier = Modifier,
) {
  val statusInfo =
    remember(openingHours, turf.isOpen, todayIso, todaySchedule, nowMillis) {
      GambianSlotTimeHelper.computeLiveStatusFromSchedule(
        openingHours = openingHours,
        isOpen = turf.isOpen,
        dateIso = todayIso,
        daySchedule = todaySchedule,
        fallbackTodaySlots = emptyList(),
        nowMillis = nowMillis,
      )
    }
  val accent =
    when (statusInfo.state) {
      LiveTurfBadgeState.FREE_NOW -> EmeraldOpen
      LiveTurfBadgeState.IN_USE -> Color(0xFFF97316)
      LiveTurfBadgeState.BOOKED_NOW -> GoldTrophy
      LiveTurfBadgeState.FULLY_BOOKED -> CrimsonGlow
      LiveTurfBadgeState.CLOSED -> TextSecondary
    }
  val badgeBg = accent.copy(alpha = 0.16f)

  Surface(
    color = ObsidianCard,
    shape = RoundedCornerShape(16.dp),
    border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
    modifier = modifier.fillMaxWidth().testTag("player_live_pitch_status_card"),
  ) {
    Column(modifier = Modifier.padding(14.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(accent))
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text =
              if (statusInfo.state == LiveTurfBadgeState.IN_USE) {
                "In use, ${statusInfo.primaryDetail.lowercase()}"
              } else {
                statusInfo.slideTag
              },
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = TextPrimary,
          )
        }
        Surface(color = badgeBg, shape = RoundedCornerShape(50)) {
          Text(
            text = "Live (GMT)",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = accent,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          )
        }
      }

      if (statusInfo.endsAtMillis != null) {
        val remaining = (statusInfo.endsAtMillis - nowMillis).coerceAtLeast(0L)
        Spacer(modifier = Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Filled.Schedule,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(15.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = "${GambianSlotTimeHelper.formatCountdownColon(remaining)} left",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = accent,
          )
        }
      }

      Spacer(modifier = Modifier.height(6.dp))
      Text(
        text =
          if (statusInfo.state == LiveTurfBadgeState.IN_USE) {
            statusInfo.secondaryDetail
          } else {
            "${statusInfo.primaryDetail} • ${statusInfo.secondaryDetail}"
          },
        style = MaterialTheme.typography.bodySmall,
        color = TextSecondary,
      )
    }
  }
}

@Composable
private fun PlayerFlexibleTimelineCard(
  turf: TurfVenue,
  openingHours: TurfOpeningHours,
  dateIso: String,
  dateTitle: String,
  activeRanges: List<BusyRange>,
  nowMillis: Long,
  tomorrowLabel: String? = null,
  onPickTomorrow: (() -> Unit)? = null,
  onFreeWindowClick: (com.example.data.model.FreeWindow) -> Unit,
  modifier: Modifier = Modifier,
) {
  val minuteBucket = nowMillis / 60_000L
  val expiredCount =
    remember(activeRanges, nowMillis / 5_000L) {
      activeRanges.count { it.effectiveEndMillis() <= nowMillis }
    }
  val dayTimeline =
    remember(
      dateIso,
      openingHours,
      turf.isOpen,
      activeRanges,
      minuteBucket,
      expiredCount,
    ) {
      GambianSlotTimeHelper.buildFlexibleDayTimeline(
        dateIso = dateIso,
        openingHours = openingHours,
        activeRanges = activeRanges,
        nowMillis = nowMillis,
        isOpen = turf.isOpen,
        includePassedBusy = false,
      )
    }

  Surface(
    color = ObsidianCard,
    shape = RoundedCornerShape(16.dp),
    border = BorderStroke(1.dp, ObsidianBorder),
    modifier = modifier.fillMaxWidth().testTag("player_today_timeline_card"),
  ) {
    Column(modifier = Modifier.padding(14.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = dateTitle,
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
          color = TextPrimary,
        )
        Text(
          text = "GMT",
          style = MaterialTheme.typography.labelSmall,
          color = TextSecondary,
        )
      }
      Spacer(modifier = Modifier.height(10.dp))

      when (dayTimeline.phase) {
        DayOpenPhase.CLOSED_FOR_TODAY -> {
          Surface(
            color = ObsidianCardElevated,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, ObsidianBorder),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(12.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(TextSecondary))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                  text = "Closed for today",
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                  color = TextPrimary,
                )
              }
              Text(
                text =
                  if (tomorrowLabel != null) "Opens tomorrow at ${dayTimeline.openTime12}. Pick tomorrow ($tomorrowLabel) to view free windows."
                  else "Opens tomorrow at ${dayTimeline.openTime12}. Pick tomorrow to book.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
              )
              if (onPickTomorrow != null) {
                OutlinedButton(
                  onClick = onPickTomorrow,
                  border = BorderStroke(1.dp, CrimsonGlow.copy(alpha = 0.65f)),
                  shape = RoundedCornerShape(10.dp),
                  modifier = Modifier.height(40.dp).testTag("timeline_pick_tomorrow_button"),
                ) {
                  Text(
                    text = if (tomorrowLabel != null) "Pick tomorrow ($tomorrowLabel)" else "Pick tomorrow",
                    color = CrimsonGlow,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                  )
                }
              }
            }
          }
        }
        else -> {
          if (dayTimeline.phase == DayOpenPhase.BEFORE_OPEN_TODAY) {
            Surface(
              color = ObsidianCardElevated,
              shape = RoundedCornerShape(10.dp),
              border = BorderStroke(1.dp, ObsidianBorder),
              modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = "Closed right now",
                  style = MaterialTheme.typography.labelMedium,
                  color = TextSecondary,
                )
                Text(
                  text = "Opens at ${dayTimeline.openTime12}",
                  style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                  color = EmeraldOpen,
                )
              }
            }
          }

          if (dayTimeline.phase == DayOpenPhase.OPEN_NOW_TODAY || dayTimeline.phase == DayOpenPhase.BEFORE_OPEN_TODAY) {
            PlayerTimelineNowMarker(nowTime12 = dayTimeline.nowTime12)
            Spacer(modifier = Modifier.height(8.dp))
          }

          if (dayTimeline.entries.isEmpty()) {
            Text(
              text = "No schedule windows published for this date.",
              style = MaterialTheme.typography.bodySmall,
              color = TextSecondary,
            )
          } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              dayTimeline.entries.forEach { entry ->
                val (statusLabel, statusColor) =
                  when {
                    entry.isPassed -> "Passed" to TextMuted
                    entry.isFreeWindow ->
                      "Free ${GambianSlotTimeHelper.formatTimelineDurationLabel(entry.durationMinutes)}" to EmeraldOpen
                    entry.status == "in_progress" ->
                      "In use, until ${GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(entry.endAtMillis)}" to Color(0xFFF97316)
                    entry.status == "booked" -> "Booked" to CrimsonGlow
                    else -> "Booked" to Color(0xFF9CA3AF)
                  }
                val startDisplay =
                  if (entry.startsAtNow) "Now"
                  else GambianSlotTimeHelper.formatHhMmTo12Hour(entry.startTime)
                val endDisplay = GambianSlotTimeHelper.formatHhMmTo12Hour(entry.endTime)

                Row(
                  modifier =
                    Modifier.fillMaxWidth()
                      .clip(RoundedCornerShape(8.dp))
                      .clickable(enabled = !entry.isPassed && entry.isFreeWindow && entry.freeWindow != null) {
                        entry.freeWindow?.let(onFreeWindowClick)
                      }
                      .padding(vertical = 3.dp),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                  ) {
                    Box(
                      modifier = Modifier.size(8.dp).clip(CircleShape).background(statusColor)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                      text = "$startDisplay to $endDisplay",
                      style =
                        MaterialTheme.typography.bodyMedium.copy(
                          fontWeight = if (entry.startsAtNow || entry.isCurrent) FontWeight.SemiBold else FontWeight.Normal
                        ),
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
                  Surface(
                    color = statusColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(50),
                  ) {
                    Text(
                      text = statusLabel,
                      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                      color = statusColor,
                      modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun PlayerTimelineNowMarker(nowTime12: String) {
  Row(
    modifier = Modifier.fillMaxWidth().testTag("player_timeline_now_marker"),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Surface(
      color = CrimsonRed,
      shape = RoundedCornerShape(50),
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(Color.White))
        Spacer(modifier = Modifier.width(4.dp))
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
