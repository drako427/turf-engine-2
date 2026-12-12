package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.EventNote
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.HomeWork
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.catalog.ActiveSlotSession
import com.example.data.catalog.GambianSlotTimeHelper
import com.example.data.catalog.TurfPhotoCompressor
import com.example.data.model.PlayerProfile
import com.example.data.model.TeamTournamentRegistration
import com.example.data.model.TournamentMatch
import com.example.data.model.TurfDaySchedule
import com.example.data.model.TurfListing
import com.example.data.model.TurfOpeningHours
import com.example.data.model.TurfTournament
import com.example.data.model.TurfVenueBooking
import com.example.data.remote.AppErrorMapper
import kotlinx.coroutines.flow.Flow
import com.example.ui.components.FootballBrandLogo
import com.example.ui.theme.CrimsonGlow
import com.example.ui.theme.CrimsonRed
import com.example.ui.theme.CrimsonSubtle
import com.example.ui.theme.EmeraldOpen
import com.example.ui.theme.EmeraldSubtle
import com.example.ui.theme.GoldSubtle
import com.example.ui.theme.GoldTrophy
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianCardElevated
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.UiState

enum class OwnerTab(val label: String, val icon: ImageVector) {
  TODAY("Today", Icons.Filled.Today),
  BOOKINGS("Bookings", Icons.AutoMirrored.Filled.EventNote),
  TOURNAMENTS("Tournaments", Icons.Filled.EmojiEvents),
  MY_TURF("My Turf", Icons.Filled.SportsSoccer),
  PROFILE("Profile", Icons.Filled.Person),
}

@Composable
fun OwnerPortalScreen(
  profile: PlayerProfile,
  turf: TurfListing,
  selectedDateIso: String,
  todaySchedule: TurfDaySchedule?,
  selectedDateScheduleState: UiState<TurfDaySchedule?>,
  bookingsState: UiState<List<TurfVenueBooking>>,
  tournamentsState: UiState<List<TurfTournament>>,
  observeTournamentRegistrations: (String) -> Flow<UiState<List<TeamTournamentRegistration>>>,
  observeTournamentMatches: (String) -> Flow<UiState<List<TournamentMatch>>>,
  liveScoreOverrides: Map<String, Pair<Int, Int>> = emptyMap(),
  liveGoalHistory: Map<String, List<Pair<Int, Int>>> = emptyMap(),
  isBusy: Boolean,
  statusMessage: String?,
  onClearStatusMessage: () -> Unit,
  onInitializeDay: (TurfListing, String) -> Unit,
  onSelectDate: (String) -> Unit,
  onAutoCompleteExpiredFlexible: (dateIso: String, TurfDaySchedule?, nowMillis: Long) -> Unit,
  onCreateFlexibleSessionBooking: (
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
  onSaveTurfDetails: (
    turfName: String,
    address: String,
    latitude: Double,
    longitude: Double,
    pricePerHour: Long,
    primaryFormat: String,
    facilities: List<String>,
    openTime: String,
    closeTime: String,
    slotMinutes: Long,
    photos: List<String>,
    description: String,
    maxBookingMinutes: Long,
    onResult: (Result<Unit>) -> Unit,
  ) -> Unit,
  onSaveOpeningHours: (
    openingHours: TurfOpeningHours,
    onResult: (Result<Unit>) -> Unit,
  ) -> Unit,
  onSaveTournament: (
    existingTournament: TurfTournament?,
    name: String,
    bannerPhoto: String,
    format: String,
    startDate: String,
    endDate: String,
    registrationDeadline: String,
    maxTeams: Long,
    entryFee: Long,
    prizeText: String,
    rules: String,
    publishNow: Boolean,
    onResult: (Result<String>) -> Unit,
  ) -> Unit,
  onPublishDraftTournament: (String) -> Unit,
  onGenerateTournamentFixtures: (
    tournamentId: String,
    format: String,
    groupCount: Int?,
    advancePerGroup: Int?,
  ) -> Unit,
  onShuffleTournamentDraw: (String) -> Unit,
  onCancelTournament: (String) -> Unit,
  onDecideTournamentRegistration: (tournamentId: String, TeamTournamentRegistration, newStatus: String) -> Unit,
  onToggleTournamentRegistrationPaid: (tournamentId: String, registrationId: String, paid: Boolean) -> Unit,
  observeTurfDaySchedule: (String) -> Flow<TurfDaySchedule?>,
  onScheduleTournamentMatch: (
    tournamentId: String,
    matchId: String,
    dateIso: String,
    startMinute: Int,
    durationMinutes: Int,
    onResult: (Result<Unit>) -> Unit,
  ) -> Unit,
  onStartTournamentMatch: (
    tournamentId: String,
    matchId: String,
    onResult: (Result<Unit>) -> Unit,
  ) -> Unit,
  onAdjustLiveMatchScore: (
    tournamentId: String,
    matchId: String,
    snapshotHome: Int,
    snapshotAway: Int,
    deltaHome: Int,
    deltaAway: Int,
    onError: (String) -> Unit,
  ) -> Unit,
  onUndoLastLiveGoal: (
    tournamentId: String,
    matchId: String,
    onError: (String) -> Unit,
  ) -> Unit,
  onSaveMatchResult: (
    tournamentId: String,
    matchId: String,
    homeScore: Int,
    awayScore: Int,
    decidedOnPenalties: Boolean,
    penaltyWinner: String?,
    walkoverWinner: String?,
    onResult: (Result<Unit>) -> Unit,
  ) -> Unit,
  onConfirmGroupQualifiers: (
    tournamentId: String,
    tieDecisions: Map<String, List<String>>,
    onResult: (Result<Unit>) -> Unit,
  ) -> Unit,
  onResolveLeagueChampionTie: (
    tournamentId: String,
    championTeamName: String,
    onResult: (Result<Unit>) -> Unit,
  ) -> Unit,
  onSignOut: () -> Unit,
) {
  var selectedTab by remember { mutableStateOf(OwnerTab.TODAY) }
  var showNewSession by remember { mutableStateOf(false) }
  var newSessionInitialStartMinute by remember { mutableStateOf<Int?>(null) }
  var showTournamentForm by remember { mutableStateOf(false) }
  var editingTournament by remember { mutableStateOf<TurfTournament?>(null) }
  var managingTournamentId by remember { mutableStateOf<String?>(null) }
  val snackbarHostState = remember { SnackbarHostState() }

  LaunchedEffect(turf.id, selectedDateIso, turf.openTime, turf.closeTime, turf.slotMinutes) {
    onInitializeDay(turf, selectedDateIso)
  }

  LaunchedEffect(statusMessage) {
    if (statusMessage != null) {
      snackbarHostState.showSnackbar(statusMessage)
      onClearStatusMessage()
    }
  }

  val bookings = (bookingsState as? UiState.Success)?.data.orEmpty()

  if (showNewSession) {
    val scheduleForDay = (selectedDateScheduleState as? UiState.Success)?.data
    OwnerNewSessionScreen(
      turf = turf,
      selectedDateIso = selectedDateIso,
      daySchedule = scheduleForDay,
      bookings = bookings,
      initialStartMinute = newSessionInitialStartMinute,
      isBusy = isBusy,
      onBack = { showNewSession = false },
      onSubmitFlexibleSession = {
        dateIso,
        customerName,
        phone,
        startMinute,
        durationMinutes,
        totalPrice,
        paymentMethod,
        startNow,
        capEndsAtMillis,
        delayNextBookingId,
        delayedNextStartMillis,
        delayedNextEndMillis,
        onResult ->
        onCreateFlexibleSessionBooking(
          dateIso,
          customerName,
          phone,
          startMinute,
          durationMinutes,
          totalPrice,
          paymentMethod,
          startNow,
          capEndsAtMillis,
          delayNextBookingId,
          delayedNextStartMillis,
          delayedNextEndMillis,
        ) { result ->
          if (result.isSuccess) {
            showNewSession = false
          }
          onResult(result)
        }
      },
    )
    return
  }

  var tournamentFormError by remember(showTournamentForm, editingTournament?.id) {
    mutableStateOf<String?>(null)
  }

  if (showTournamentForm) {
    Box(modifier = Modifier.fillMaxSize().background(ObsidianBlack).statusBarsPadding()) {
      OwnerCreateEditTournamentScreen(
        turf = turf,
        existingTournament = editingTournament,
        isBusy = isBusy,
        externalErrorMessage = tournamentFormError,
        onBack = {
          tournamentFormError = null
          showTournamentForm = false
          editingTournament = null
        },
        onSubmit = {
          name,
          bannerPhoto,
          format,
          startDate,
          endDate,
          registrationDeadline,
          maxTeams,
          entryFee,
          prizeText,
          rules,
          publishNow ->
          tournamentFormError = null
          onSaveTournament(
            editingTournament,
            name,
            bannerPhoto,
            format,
            startDate,
            endDate,
            registrationDeadline,
            maxTeams,
            entryFee,
            prizeText,
            rules,
            publishNow,
          ) { result ->
            if (result.isSuccess) {
              tournamentFormError = null
              showTournamentForm = false
              editingTournament = null
            } else {
              tournamentFormError =
                AppErrorMapper.toUserMessage(
                  error = result.exceptionOrNull(),
                  logTag = "OwnerTournament",
                  context = "saveTournament",
                )
            }
          }
        },
      )
    }
    return
  }

  val liveManagedTournament =
    managingTournamentId?.let { targetId ->
      (tournamentsState as? UiState.Success)?.data?.firstOrNull { it.id == targetId }
    }
  if (liveManagedTournament != null) {
    val registrationsState by
      remember(liveManagedTournament.id) {
        observeTournamentRegistrations(liveManagedTournament.id)
      }.collectAsStateWithLifecycle(initialValue = UiState.Loading)
    val matchesState by
      remember(liveManagedTournament.id) {
        observeTournamentMatches(liveManagedTournament.id)
      }.collectAsStateWithLifecycle(initialValue = UiState.Loading)

    Box(modifier = Modifier.fillMaxSize().background(ObsidianBlack).statusBarsPadding()) {
      OwnerTournamentManageScreen(
        turf = turf,
        tournament = liveManagedTournament,
        registrationsState = registrationsState,
        matchesState = matchesState,
        liveScoreOverrides = liveScoreOverrides,
        liveGoalHistory = liveGoalHistory,
        isBusy = isBusy,
        observeDaySchedule = observeTurfDaySchedule,
        onBack = { managingTournamentId = null },
        onEditClick = {
          editingTournament = liveManagedTournament
          showTournamentForm = true
        },
        onPublishDraft = { onPublishDraftTournament(liveManagedTournament.id) },
        onGenerateFixtures = { format, groupCount, advancePerGroup ->
          onGenerateTournamentFixtures(liveManagedTournament.id, format, groupCount, advancePerGroup)
        },
        onShuffleDraw = { onShuffleTournamentDraw(liveManagedTournament.id) },
        onCancelTournament = { onCancelTournament(liveManagedTournament.id) },
        onApproveRegistration = { reg ->
          onDecideTournamentRegistration(liveManagedTournament.id, reg, "approved")
        },
        onRejectRegistration = { reg ->
          onDecideTournamentRegistration(liveManagedTournament.id, reg, "rejected")
        },
        onTogglePaid = { reg, paid ->
          onToggleTournamentRegistrationPaid(liveManagedTournament.id, reg.id, paid)
        },
        onScheduleMatch = { matchId, dateIso, startMinute, durationMinutes, onResult ->
          onScheduleTournamentMatch(
            liveManagedTournament.id,
            matchId,
            dateIso,
            startMinute,
            durationMinutes,
            onResult,
          )
        },
        onStartMatch = { matchId, onResult ->
          onStartTournamentMatch(liveManagedTournament.id, matchId, onResult)
        },
        onAdjustLiveMatchScore = { matchId, snapshotHome, snapshotAway, deltaHome, deltaAway, onError ->
          onAdjustLiveMatchScore(
            liveManagedTournament.id,
            matchId,
            snapshotHome,
            snapshotAway,
            deltaHome,
            deltaAway,
            onError,
          )
        },
        onUndoLastLiveGoal = { matchId, onError ->
          onUndoLastLiveGoal(liveManagedTournament.id, matchId, onError)
        },
        onSaveMatchResult = {
          matchId,
          homeScore,
          awayScore,
          decidedOnPenalties,
          penaltyWinner,
          walkoverWinner,
          onResult ->
          onSaveMatchResult(
            liveManagedTournament.id,
            matchId,
            homeScore,
            awayScore,
            decidedOnPenalties,
            penaltyWinner,
            walkoverWinner,
            onResult,
          )
        },
        onConfirmGroupQualifiers = { tieDecisions, onResult ->
          onConfirmGroupQualifiers(liveManagedTournament.id, tieDecisions, onResult)
        },
        onResolveLeagueChampionTie = { championTeamName, onResult ->
          onResolveLeagueChampionTie(liveManagedTournament.id, championTeamName, onResult)
        },
      )
    }
    return
  }

  if (selectedTab != OwnerTab.TODAY) {
    BackHandler { selectedTab = OwnerTab.TODAY }
  }

  Scaffold(
    containerColor = ObsidianBlack,
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    bottomBar = {
      OwnerBottomNavBar(
        selectedTab = selectedTab,
        onSelectTab = { selectedTab = it },
      )
    },
  ) { innerPadding ->
    Box(
      modifier =
        Modifier.fillMaxSize()
          .background(ObsidianBlack)
          .statusBarsPadding()
          .padding(bottom = innerPadding.calculateBottomPadding()),
    ) {
      Box(
        modifier = Modifier.fillMaxSize().widthIn(max = 600.dp).align(Alignment.TopCenter),
      ) {
        when (selectedTab) {
          OwnerTab.TODAY -> {
            OwnerTodayTab(
              turf = turf,
              selectedDateIso = selectedDateIso,
              todaySchedule = todaySchedule,
              selectedDateScheduleState = selectedDateScheduleState,
              bookings = bookings,
              isBusy = isBusy,
              onSelectDate = onSelectDate,
              onOpenNewSession = { startMin ->
                newSessionInitialStartMinute = startMin
                showNewSession = true
              },
              onOpenBookingsTab = { selectedTab = OwnerTab.BOOKINGS },
              onAutoCompleteExpiredFlexible = onAutoCompleteExpiredFlexible,
              onBlockFlexibleRange = onBlockFlexibleRange,
              onUnblockFlexibleRange = onUnblockFlexibleRange,
              onStartFlexibleSession = onStartFlexibleSession,
              onExtendFlexibleSession = onExtendFlexibleSession,
              onEndFlexibleSessionEarly = onEndFlexibleSessionEarly,
              onCancelFlexibleBooking = onCancelFlexibleBooking,
              onMarkFlexibleBookingNoShow = onMarkFlexibleBookingNoShow,
            )
          }
          OwnerTab.BOOKINGS -> {
            OwnerBookingsTab(
              bookingsState = bookingsState,
              isBusy = isBusy,
              onCancelBooking = onCancelFlexibleBooking,
              onMarkNoShow = onMarkFlexibleBookingNoShow,
            )
          }
          OwnerTab.TOURNAMENTS -> {
            OwnerTournamentsTab(
              turf = turf,
              tournamentsState = tournamentsState,
              isBusy = isBusy,
              onCreateTournamentClick = {
                editingTournament = null
                showTournamentForm = true
              },
              onViewTournamentClick = { tournament ->
                managingTournamentId = tournament.id
              },
              onQuickPublishDraft = onPublishDraftTournament,
            )
          }
          OwnerTab.MY_TURF -> {
            OwnerMyTurfTab(
              turf = turf,
              bookings = bookings,
              isBusy = isBusy,
              onSaveTurfDetails = { submission, slotMinutes, maxBookingMinutes, onResult ->
                onSaveTurfDetails(
                  submission.turfName,
                  submission.address,
                  submission.latitude,
                  submission.longitude,
                  submission.pricePerHour,
                  submission.primaryFormat,
                  submission.facilities,
                  submission.openTime,
                  submission.closeTime,
                  slotMinutes,
                  submission.photos,
                  submission.description,
                  maxBookingMinutes,
                  onResult,
                )
              },
              onSaveOpeningHours = onSaveOpeningHours,
            )
          }
          OwnerTab.PROFILE -> {
            OwnerProfileTab(
              profile = profile,
              turf = turf,
              onSignOut = onSignOut,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun OwnerBottomNavBar(
  selectedTab: OwnerTab,
  onSelectTab: (OwnerTab) -> Unit,
) {
  Surface(
    color = ObsidianSurface,
    border = BorderStroke(1.dp, ObsidianBorder),
    modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
  ) {
    NavigationBar(
      containerColor = ObsidianSurface,
      tonalElevation = 0.dp,
    ) {
      OwnerTab.entries.forEach { tab ->
        val isSelected = selectedTab == tab
        NavigationBarItem(
          selected = isSelected,
          onClick = { onSelectTab(tab) },
          icon = {
            Icon(
              imageVector = tab.icon,
              contentDescription = tab.label,
              modifier = Modifier.size(22.dp),
            )
          },
          label = {
            Text(
              text = tab.label,
              fontSize = 10.sp,
              maxLines = 1,
              softWrap = false,
              overflow = TextOverflow.Ellipsis,
              fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            )
          },
          colors =
            NavigationBarItemDefaults.colors(
              selectedIconColor = CrimsonRed,
              selectedTextColor = CrimsonRed,
              unselectedIconColor = TextMuted,
              unselectedTextColor = TextMuted,
              indicatorColor = Color.Transparent,
            ),
          modifier = Modifier.testTag("owner_nav_${tab.name.lowercase()}"),
        )
      }
    }
  }
}

private data class PendingOwnerBookingsTabAction(
  val dateIso: String,
  val rangeId: String,
  val teamLabel: String,
  val isNoShow: Boolean,
)

@Composable
private fun OwnerBookingsTab(
  bookingsState: UiState<List<TurfVenueBooking>>,
  isBusy: Boolean,
  onCancelBooking: (dateIso: String, rangeId: String, cancelReason: String) -> Unit,
  onMarkNoShow: (dateIso: String, rangeId: String) -> Unit,
) {
  var pendingAction by remember { mutableStateOf<PendingOwnerBookingsTabAction?>(null) }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Text(
        text = "Bookings",
        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
        color = TextPrimary,
      )
      Text(
        text = "Recorded walk-ins and upcoming pitch sessions.",
        style = MaterialTheme.typography.bodySmall,
        color = TextSecondary,
      )
    }

    when (bookingsState) {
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
            text = bookingsState.message,
            color = CrimsonRed,
            style = MaterialTheme.typography.bodyMedium,
          )
        }
      }
      is UiState.Success -> {
        if (bookingsState.data.isEmpty()) {
          item {
            Surface(
              color = ObsidianCard,
              shape = RoundedCornerShape(18.dp),
              border = BorderStroke(1.dp, ObsidianBorder),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(modifier = Modifier.padding(18.dp)) {
                Icon(
                  imageVector = Icons.Filled.CalendarMonth,
                  contentDescription = null,
                  tint = TextMuted,
                  modifier = Modifier.size(28.dp),
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                  text = "No sessions recorded yet",
                  style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                  color = TextPrimary,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                  text = "Tap + New Session on Today to book or start a session.",
                  style = MaterialTheme.typography.bodySmall,
                  color = TextSecondary,
                )
              }
            }
          }
        } else {
          items(bookingsState.data, key = { it.id }) { booking ->
            val rangeId = booking.rangeId.ifBlank { booking.id }
            val canMarkNoShow = booking.status == "confirmed"
            val canCancel = booking.status == "confirmed" || booking.status == "in_progress"
            Surface(
              color = ObsidianCard,
              shape = RoundedCornerShape(16.dp),
              border = BorderStroke(1.dp, ObsidianBorder),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = booking.displayTeamName(),
                      style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                      color = TextPrimary,
                    )
                    val timeRange =
                      if (booking.startTime.isNotBlank() && booking.endTime.isNotBlank()) {
                        val datePrefix = if (booking.date.isNotBlank()) "${booking.date} • " else ""
                        "$datePrefix${GambianSlotTimeHelper.formatHhMmTo12Hour(booking.startTime)}–${GambianSlotTimeHelper.formatHhMmTo12Hour(booking.endTime)}"
                      } else {
                        booking.slotId.replace("_", " • ")
                      }
                    Text(
                      text =
                        if (booking.phone.isNotBlank()) "$timeRange • ${booking.phone}"
                        else timeRange,
                      style = MaterialTheme.typography.bodySmall,
                      color = TextSecondary,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    val methodLabel = booking.paymentMethod.replaceFirstChar { it.uppercase() }
                    Text(
                      text = "D${booking.totalPrice} • $methodLabel",
                      style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                      color = CrimsonGlow,
                    )
                  }
                  val (statusColor, statusBg) =
                    when (booking.status) {
                      "in_progress" -> Color(0xFFF59E0B) to Color(0xFF422607)
                      "completed" -> EmeraldOpen to EmeraldSubtle
                      "no_show", "cancelled" -> TextMuted to ObsidianCardElevated
                      else -> CrimsonGlow to CrimsonRed.copy(alpha = 0.16f)
                    }
                  Surface(color = statusBg, shape = RoundedCornerShape(50)) {
                    Text(
                      text =
                        when (booking.status) {
                          "in_progress" -> "In use"
                          "confirmed" -> "Booked"
                          "no_show" -> "No-show"
                          else -> booking.status.replace("_", " ").replaceFirstChar { it.uppercase() }
                        },
                      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                      color = statusColor,
                      modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                  }
                }

                if (booking.cancelReason.isNotBlank()) {
                  Spacer(modifier = Modifier.height(6.dp))
                  Text(
                    text = "Reason: ${booking.cancelReason}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                  )
                }

                if (canMarkNoShow || canCancel) {
                  Spacer(modifier = Modifier.height(10.dp))
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    if (canMarkNoShow) {
                      OutlinedButton(
                        onClick = {
                          pendingAction =
                            PendingOwnerBookingsTabAction(
                              dateIso = booking.date,
                              rangeId = rangeId,
                              teamLabel = booking.displayTeamName(),
                              isNoShow = true,
                            )
                        },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, ObsidianBorder),
                        modifier =
                          Modifier.weight(1f)
                            .height(48.dp)
                            .testTag("owner_booking_noshow_$rangeId"),
                      ) {
                        Text(
                          text = "Mark no-show",
                          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                          color = TextPrimary,
                        )
                      }
                    }
                    if (canCancel) {
                      OutlinedButton(
                        onClick = {
                          pendingAction =
                            PendingOwnerBookingsTabAction(
                              dateIso = booking.date,
                              rangeId = rangeId,
                              teamLabel = booking.displayTeamName(),
                              isNoShow = false,
                            )
                        },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, CrimsonRed.copy(alpha = 0.45f)),
                        modifier =
                          Modifier.weight(1f)
                            .height(48.dp)
                            .testTag("owner_booking_cancel_$rangeId"),
                      ) {
                        Text(
                          text = "Cancel booking",
                          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                          color = CrimsonGlow,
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
  }

  val actionTarget = pendingAction
  if (actionTarget != null) {
    OwnerBookingActionConfirmDialog(
      teamLabel = actionTarget.teamLabel,
      isNoShow = actionTarget.isNoShow,
      isBusy = isBusy,
      onConfirm = { reason ->
        if (actionTarget.isNoShow) {
          onMarkNoShow(actionTarget.dateIso, actionTarget.rangeId)
        } else {
          onCancelBooking(actionTarget.dateIso, actionTarget.rangeId, reason)
        }
        pendingAction = null
      },
      onDismiss = { pendingAction = null },
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OwnerMyTurfTab(
  turf: TurfListing,
  bookings: List<TurfVenueBooking>,
  isBusy: Boolean,
  onSaveTurfDetails: (
    TurfDetailsSubmission,
    slotMinutes: Long,
    maxBookingMinutes: Long,
    onResult: (Result<Unit>) -> Unit,
  ) -> Unit,
  onSaveOpeningHours: (
    openingHours: TurfOpeningHours,
    onResult: (Result<Unit>) -> Unit,
  ) -> Unit,
) {
  var showTurfForm by remember(turf.id) { mutableStateOf(false) }

  var slotMinutes by remember(turf.id, turf.slotMinutes) {
    mutableLongStateOf(turf.effectiveSlotMinutes())
  }
  var maxBookingMinutes by remember(turf.id, turf.maxBookingMinutes) {
    mutableLongStateOf(turf.effectiveMaxBookingMinutes())
  }

  val savedOpeningHours = remember(turf.id, turf.openingHours, turf.openTime, turf.closeTime) {
    turf.effectiveOpeningHours()
  }
  var hoursMode by remember(turf.id, turf.openingHours, turf.openTime, turf.closeTime) {
    mutableStateOf(savedOpeningHours.mode)
  }
  var draftOpenTime by remember(turf.id, turf.openingHours, turf.openTime, turf.closeTime) {
    mutableStateOf(savedOpeningHours.openTime)
  }
  var draftCloseTime by remember(turf.id, turf.openingHours, turf.openTime, turf.closeTime) {
    mutableStateOf(savedOpeningHours.closeTime)
  }
  var showOpenDropdown by remember { mutableStateOf(false) }
  var showCloseDropdown by remember { mutableStateOf(false) }
  var postSaveAffectedBookings by remember { mutableStateOf<List<TurfVenueBooking>>(emptyList()) }

  val draftOpeningHours =
    remember(hoursMode, draftOpenTime, draftCloseTime) {
      TurfOpeningHours(
        mode = hoursMode,
        openTime = draftOpenTime,
        closeTime = draftCloseTime,
      ).normalized()
    }
  val affectedBookings =
    remember(bookings, draftOpeningHours) {
      GambianSlotTimeHelper.findBookingsOutsideOpeningHours(bookings, draftOpeningHours)
    }

  if (showTurfForm) {
    BackHandler(enabled = !isBusy) { showTurfForm = false }
    Column(
      modifier =
        Modifier.fillMaxSize()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(
          onClick = { if (!isBusy) showTurfForm = false },
          modifier = Modifier.size(48.dp).testTag("my_turf_form_back_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = "Back to turf summary",
            tint = TextPrimary,
          )
        }
        Text(
          text = "Turf Details",
          style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
          color = TextPrimary,
        )
        Icon(
          imageVector = Icons.Filled.HomeWork,
          contentDescription = null,
          tint = CrimsonGlow,
          modifier = Modifier.size(24.dp),
        )
      }

      TurfDetailsFormContent(
        initialTurfName = turf.name,
        initialAddress = turf.city.ifBlank { turf.area },
        initialLatitude = turf.latitude,
        initialLongitude = turf.longitude,
        initialPricePerHour = turf.pricePerHour,
        initialFormat = turf.primaryFormat,
        initialFacilities = turf.amenities,
        initialOpenTime = turf.effectiveOpenTime(),
        initialCloseTime = turf.effectiveCloseTime(),
        initialPhotos = turf.photos,
        initialDescription = turf.description,
        isBusy = isBusy,
        submitButtonLabel = "Save and Publish",
        extraBeforeSubmit = {
          Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Text(
                text = "Max Booking Duration (Player bookings)",
                style = MaterialTheme.typography.labelLarge,
                color = TextSecondary,
              )
              Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GambianSlotTimeHelper.MAX_BOOKING_DURATION_OPTIONS.chunked(3).forEach { rowOptions ->
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    rowOptions.forEach { mins ->
                      val selected = maxBookingMinutes == mins
                      Surface(
                        color = if (selected) CrimsonRed else ObsidianCard,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, if (selected) CrimsonGlow else ObsidianBorder),
                        modifier =
                          Modifier.weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { maxBookingMinutes = mins }
                            .testTag("max_booking_duration_$mins"),
                      ) {
                        Box(contentAlignment = Alignment.Center) {
                          Text(
                            text = GambianSlotTimeHelper.formatMaxBookingMinutesLabel(mins),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = if (selected) Color.White else TextPrimary,
                          )
                        }
                      }
                    }
                  }
                }
              }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Text(
                text = "Walk-in Default Step",
                style = MaterialTheme.typography.labelLarge,
                color = TextSecondary,
              )
              Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(60L, 90L).forEach { mins ->
                  val selected = slotMinutes == mins
                  Surface(
                    color = if (selected) CrimsonRed else ObsidianCard,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, if (selected) CrimsonGlow else ObsidianBorder),
                    modifier =
                      Modifier.weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { slotMinutes = mins }
                        .testTag("slot_length_$mins"),
                  ) {
                    Box(contentAlignment = Alignment.Center) {
                      Text(
                        text = "$mins min",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = if (selected) Color.White else TextPrimary,
                      )
                    }
                  }
                }
              }
            }
          }
        },
        onSubmit = { submission ->
          onSaveTurfDetails(submission, slotMinutes, maxBookingMinutes) { result ->
            if (result.isSuccess) {
              showTurfForm = false
            }
          }
        },
      )

      Spacer(modifier = Modifier.height(16.dp))
    }
    return
  }

  Column(
    modifier =
      Modifier.fillMaxSize()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 18.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(18.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Spacer(modifier = Modifier.size(28.dp))
      Text(
        text = "My Turf",
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        color = TextPrimary,
      )
      Icon(
        imageVector = Icons.Filled.HomeWork,
        contentDescription = null,
        tint = CrimsonGlow,
        modifier = Modifier.size(24.dp),
      )
    }

    // 1) Turf Summary Card (turf name, photo, published status + "View form" button)
    Surface(
      color = ObsidianCard,
      shape = RoundedCornerShape(20.dp),
      border = BorderStroke(1.dp, ObsidianBorder),
      modifier = Modifier.fillMaxWidth().testTag("my_turf_summary_card"),
    ) {
      Column {
        val coverBitmap = remember(turf.photos.firstOrNull()) {
          turf.photos.firstOrNull()?.let { TurfPhotoCompressor.decodeDataUriToImageBitmap(it) }
        }
        Box(
          modifier = Modifier.fillMaxWidth().height(168.dp).background(ObsidianCardElevated),
        ) {
          if (coverBitmap != null) {
            Image(
              bitmap = coverBitmap,
              contentDescription = turf.name.ifBlank { "Turf photo" },
              contentScale = ContentScale.Crop,
              modifier = Modifier.fillMaxSize(),
            )
          } else {
            Image(
              painter = painterResource(id = R.drawable.img_turf_night),
              contentDescription = turf.name.ifBlank { "Default turf photo" },
              contentScale = ContentScale.Crop,
              modifier = Modifier.fillMaxSize(),
            )
          }
          Box(
            modifier =
              Modifier.fillMaxSize()
                .background(
                  Brush.verticalGradient(
                    colors = listOf(Color.Transparent, ObsidianBlack.copy(alpha = 0.72f))
                  )
                ),
          )
          val (statusLabel, statusColor, statusBg) =
            when (turf.verificationStatus) {
              "verified" -> Triple("Published", EmeraldOpen, EmeraldSubtle)
              "rejected" -> Triple("Rejected", CrimsonGlow, CrimsonSubtle)
              else -> Triple("Pending Review", GoldTrophy, GoldSubtle)
            }
          Surface(
            color = statusBg.copy(alpha = 0.92f),
            shape = RoundedCornerShape(50),
            border = BorderStroke(1.dp, statusColor.copy(alpha = 0.5f)),
            modifier =
              Modifier.align(Alignment.TopEnd)
                .padding(12.dp)
                .testTag("my_turf_status_badge"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(statusColor))
              Text(
                text = statusLabel,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = statusColor,
              )
            }
          }
        }

        Column(
          modifier = Modifier.padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Text(
            text = turf.name.ifBlank { "Your Turf" },
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag("my_turf_summary_name"),
          )
          Button(
            onClick = { showTurfForm = true },
            enabled = !isBusy,
            colors = ButtonDefaults.buttonColors(containerColor = CrimsonRed, contentColor = Color.White),
            shape = RoundedCornerShape(14.dp),
            modifier =
              Modifier.fillMaxWidth()
                .height(48.dp)
                .testTag("my_turf_view_form_button"),
          ) {
            Text(
              text = "View form",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            )
          }
        }
      }
    }

    // 2) Separate "Opening hours" Section (outside the form, stored as its own field)
    Surface(
      color = ObsidianCard,
      shape = RoundedCornerShape(20.dp),
      border = BorderStroke(1.dp, ObsidianBorder),
      modifier = Modifier.fillMaxWidth().testTag("my_turf_opening_hours_section"),
    ) {
      Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              imageVector = Icons.Filled.AccessTime,
              contentDescription = null,
              tint = CrimsonGlow,
              modifier = Modifier.size(20.dp),
            )
            Text(
              text = "Opening hours",
              style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
              color = TextPrimary,
            )
          }
          Surface(
            color = ObsidianCardElevated,
            shape = RoundedCornerShape(50),
            border = BorderStroke(1.dp, ObsidianBorder),
          ) {
            Text(
              text = GambianSlotTimeHelper.formatOpeningHoursLabel(draftOpeningHours),
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
              color = EmeraldOpen,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          val isCustom = hoursMode == TurfOpeningHours.MODE_CUSTOM
          Surface(
            color = if (isCustom) CrimsonRed else ObsidianCardElevated,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, if (isCustom) CrimsonGlow else ObsidianBorder),
            modifier =
              Modifier.weight(1f)
                .height(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable(enabled = !isBusy) {
                  hoursMode = TurfOpeningHours.MODE_CUSTOM
                }
                .testTag("opening_hours_mode_custom"),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Text(
                text = "Set hours",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = if (isCustom) Color.White else TextPrimary,
              )
            }
          }

          val is247 = hoursMode == TurfOpeningHours.MODE_24_7
          Surface(
            color = if (is247) CrimsonRed else ObsidianCardElevated,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, if (is247) CrimsonGlow else ObsidianBorder),
            modifier =
              Modifier.weight(1f)
                .height(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable(enabled = !isBusy) {
                  hoursMode = TurfOpeningHours.MODE_24_7
                  showOpenDropdown = false
                  showCloseDropdown = false
                }
                .testTag("opening_hours_mode_24_7"),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Text(
                text = "24/7",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = if (is247) Color.White else TextPrimary,
              )
            }
          }
        }

        if (hoursMode == TurfOpeningHours.MODE_24_7) {
          Surface(
            color = EmeraldSubtle.copy(alpha = 0.55f),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, EmeraldOpen.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = "Always open (00:00 – 24:00 GMT). Players and walk-ins can book any time of day or night.",
              style = MaterialTheme.typography.bodySmall,
              color = TextPrimary,
              modifier = Modifier.padding(12.dp),
            )
          }
        } else {
          val openOptions = remember {
            (0 until 48).map { step ->
              GambianSlotTimeHelper.minutesToHhMm(step * 30)
            }
          }
          val openMins = remember(draftOpenTime) {
            GambianSlotTimeHelper.parseHhMmToMinutes(draftOpenTime) ?: (8 * 60)
          }
          val closeOptions = remember(openMins) {
            val out = mutableListOf<Pair<String, String>>()
            var m = openMins + 30
            while (m <= 24 * 60) {
              val hhMm = GambianSlotTimeHelper.minutesToHhMm(m)
              val label =
                if (m == 24 * 60) "12:00 AM (Midnight)"
                else GambianSlotTimeHelper.formatHhMmTo12Hour(hhMm)
              out += hhMm to label
              m += 30
            }
            var nextDayMin = 30
            while (nextDayMin < openMins) {
              val hhMm = GambianSlotTimeHelper.minutesToHhMm(nextDayMin)
              out += hhMm to "${GambianSlotTimeHelper.formatHhMmTo12Hour(hhMm)} (+1 day)"
              nextDayMin += 30
            }
            out
          }
          val closeDisplayLabel =
            closeOptions.firstOrNull { it.first == draftCloseTime }?.second
              ?: GambianSlotTimeHelper.formatHhMmTo12Hour(draftCloseTime)

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Box(modifier = Modifier.weight(1f)) {
              Surface(
                color = ObsidianCardElevated,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier =
                  Modifier.fillMaxWidth()
                    .height(54.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = !isBusy) {
                      showOpenDropdown = true
                      showCloseDropdown = false
                    }
                    .testTag("opening_hours_open_picker"),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 12.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Column {
                    Text(
                      text = "Opens",
                      style = MaterialTheme.typography.labelSmall,
                      color = TextSecondary,
                    )
                    Text(
                      text = GambianSlotTimeHelper.formatHhMmTo12Hour(draftOpenTime),
                      style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                      color = TextPrimary,
                    )
                  }
                  Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = "Choose opening time",
                    tint = TextSecondary,
                  )
                }
              }
              DropdownMenu(
                expanded = showOpenDropdown,
                onDismissRequest = { showOpenDropdown = false },
                modifier = Modifier.background(ObsidianCardElevated).heightIn(max = 280.dp),
              ) {
                openOptions.forEach { hhMm ->
                  DropdownMenuItem(
                    text = {
                      Text(
                        text = GambianSlotTimeHelper.formatHhMmTo12Hour(hhMm),
                        color = if (hhMm == draftOpenTime) CrimsonGlow else TextPrimary,
                        fontWeight = if (hhMm == draftOpenTime) FontWeight.Bold else FontWeight.Normal,
                      )
                    },
                    onClick = {
                      draftOpenTime = hhMm
                      if (draftCloseTime == hhMm || (draftCloseTime == "00:00" && hhMm != "00:00")) {
                        val nextM = ((GambianSlotTimeHelper.parseHhMmToMinutes(hhMm) ?: 480) + 60)
                        draftCloseTime =
                          if (nextM > 24 * 60) GambianSlotTimeHelper.minutesToHhMm(nextM - 24 * 60)
                          else GambianSlotTimeHelper.minutesToHhMm(nextM)
                      }
                      showOpenDropdown = false
                    },
                  )
                }
              }
            }

            Box(modifier = Modifier.weight(1f)) {
              Surface(
                color = ObsidianCardElevated,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier =
                  Modifier.fillMaxWidth()
                    .height(54.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = !isBusy) {
                      showCloseDropdown = true
                      showOpenDropdown = false
                    }
                    .testTag("opening_hours_close_picker"),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 12.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = "Closes",
                      style = MaterialTheme.typography.labelSmall,
                      color = TextSecondary,
                    )
                    Text(
                      text = closeDisplayLabel,
                      style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                      color = TextPrimary,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                  Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = "Choose closing time",
                    tint = TextSecondary,
                  )
                }
              }
              DropdownMenu(
                expanded = showCloseDropdown,
                onDismissRequest = { showCloseDropdown = false },
                modifier = Modifier.background(ObsidianCardElevated).heightIn(max = 280.dp),
              ) {
                closeOptions.forEach { (hhMm, label) ->
                  DropdownMenuItem(
                    text = {
                      Text(
                        text = label,
                        color = if (hhMm == draftCloseTime) CrimsonGlow else TextPrimary,
                        fontWeight = if (hhMm == draftCloseTime) FontWeight.Bold else FontWeight.Normal,
                      )
                    },
                    onClick = {
                      draftCloseTime = hhMm
                      showCloseDropdown = false
                    },
                  )
                }
              }
            }
          }
        }

        if (affectedBookings.isNotEmpty()) {
          Surface(
            color = GoldSubtle.copy(alpha = 0.85f),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, GoldTrophy.copy(alpha = 0.6f)),
            modifier = Modifier.fillMaxWidth().testTag("opening_hours_out_of_hours_warning"),
          ) {
            Column(
              modifier = Modifier.padding(12.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(
                  imageVector = Icons.Filled.Warning,
                  contentDescription = null,
                  tint = GoldTrophy,
                  modifier = Modifier.size(18.dp),
                )
                Text(
                  text = "${affectedBookings.size} existing booking(s) fall outside these hours",
                  style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                  color = GoldTrophy,
                )
              }
              Text(
                text = "All existing bookings will stay as scheduled. You can still manage them in Today or Bookings:",
                style = MaterialTheme.typography.bodySmall,
                color = TextPrimary,
              )
              affectedBookings.take(3).forEach { b ->
                val s12 = GambianSlotTimeHelper.formatHhMmTo12Hour(b.startTime)
                val e12 = GambianSlotTimeHelper.formatHhMmTo12Hour(b.endTime)
                Text(
                  text = "• ${b.displayTeamName()} (${b.date}, $s12–$e12 GMT)",
                  style = MaterialTheme.typography.bodySmall,
                  color = TextSecondary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              if (affectedBookings.size > 3) {
                Text(
                  text = "• +${affectedBookings.size - 3} more",
                  style = MaterialTheme.typography.bodySmall,
                  color = TextSecondary,
                )
              }
            }
          }
        }

        val hoursValid =
          draftOpeningHours.is24Hours() || GambianSlotTimeHelper.openMinuteBands(draftOpeningHours).isNotEmpty()
        val hasPendingChange =
          draftOpeningHours != savedOpeningHours || turf.openingHours == null

        Button(
          onClick = {
            val snapshotAffected = affectedBookings
            onSaveOpeningHours(draftOpeningHours) { result ->
              if (result.isSuccess && snapshotAffected.isNotEmpty()) {
                postSaveAffectedBookings = snapshotAffected
              }
            }
          },
          enabled = !isBusy && hoursValid && hasPendingChange,
          colors =
            ButtonDefaults.buttonColors(
              containerColor = CrimsonRed,
              contentColor = Color.White,
              disabledContainerColor = ObsidianCardElevated,
              disabledContentColor = TextMuted,
            ),
          shape = RoundedCornerShape(14.dp),
          modifier =
            Modifier.fillMaxWidth()
              .height(48.dp)
              .testTag("opening_hours_save_button"),
        ) {
          Text(
            text = if (isBusy) "Saving..." else "Save opening hours",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
          )
        }
      }
    }

    Spacer(modifier = Modifier.height(16.dp))
  }

  if (postSaveAffectedBookings.isNotEmpty()) {
    AlertDialog(
      onDismissRequest = { postSaveAffectedBookings = emptyList() },
      containerColor = ObsidianCardElevated,
      titleContentColor = TextPrimary,
      textContentColor = TextSecondary,
      title = {
        Text(
          text = "Existing bookings kept",
          fontWeight = FontWeight.Bold,
        )
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            text = "Your new opening hours are saved. ${postSaveAffectedBookings.size} existing booking(s) fall outside the new hours and were kept untouched:",
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary,
          )
          postSaveAffectedBookings.take(5).forEach { b ->
            val s12 = GambianSlotTimeHelper.formatHhMmTo12Hour(b.startTime)
            val e12 = GambianSlotTimeHelper.formatHhMmTo12Hour(b.endTime)
            Text(
              text = "• ${b.displayTeamName()} • ${b.date} ($s12–$e12 GMT)",
              style = MaterialTheme.typography.bodySmall,
              color = TextSecondary,
            )
          }
          if (postSaveAffectedBookings.size > 5) {
            Text(
              text = "• +${postSaveAffectedBookings.size - 5} more",
              style = MaterialTheme.typography.bodySmall,
              color = TextSecondary,
            )
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { postSaveAffectedBookings = emptyList() }) {
          Text("Got it", color = CrimsonGlow, fontWeight = FontWeight.Bold)
        }
      },
    )
  }
}

@Composable
private fun OwnerProfileTab(
  profile: PlayerProfile,
  turf: TurfListing,
  onSignOut: () -> Unit,
) {
  Column(
    modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 16.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      FootballBrandLogo(size = 44.dp)
      Spacer(modifier = Modifier.width(12.dp))
      Column {
        Text(
          text = profile.displayName,
          style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
          color = TextPrimary,
        )
        Text(
          text = "${profile.city} • Verified Owner",
          style = MaterialTheme.typography.bodySmall,
          color = EmeraldOpen,
        )
      }
    }

    Surface(
      color = ObsidianCard,
      shape = RoundedCornerShape(18.dp),
      border = BorderStroke(1.dp, ObsidianBorder),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        modifier = Modifier.padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(
          modifier = Modifier.size(44.dp).clip(CircleShape).background(EmeraldSubtle),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Filled.VerifiedUser,
            contentDescription = null,
            tint = EmeraldOpen,
          )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column {
          Text(
            text = turf.name,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = TextPrimary,
          )
          Text(
            text = profile.contactPhone.ifBlank { turf.contactPhone.ifBlank { turf.city } },
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
          )
        }
      }
    }

    OutlinedButton(
      onClick = onSignOut,
      border = BorderStroke(1.dp, ObsidianBorder),
      shape = RoundedCornerShape(24.dp),
      modifier = Modifier.fillMaxWidth().height(50.dp).testTag("owner_sign_out_button"),
    ) {
      Icon(
        imageVector = Icons.AutoMirrored.Filled.ExitToApp,
        contentDescription = null,
        tint = TextPrimary,
        modifier = Modifier.size(18.dp),
      )
      Spacer(modifier = Modifier.width(8.dp))
      Text("Sign Out", color = TextPrimary, fontWeight = FontWeight.SemiBold)
    }
  }
}
