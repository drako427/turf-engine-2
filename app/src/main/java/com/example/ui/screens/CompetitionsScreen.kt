package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Balance
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Notes
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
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
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.catalog.ChallengeTimeOption
import com.example.data.catalog.GambianFootballCatalog
import com.example.data.catalog.GambianSlotTimeHelper
import com.example.data.catalog.ServerClock
import com.example.data.catalog.TurfPhotoCompressor
import com.example.data.model.Challenge
import com.example.data.model.PlayerProfile
import com.example.data.model.TournamentRegistration
import com.example.data.model.TurfListing
import com.example.data.model.TurfTournament
import com.example.data.remote.AppErrorMapper
import com.example.ui.components.VerifiedBadge
import com.example.ui.theme.CrimsonGlow
import com.example.ui.theme.CrimsonRed
import com.example.ui.theme.EmeraldOpen
import com.example.ui.theme.GoldTrophy
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianCardElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.catalog.KnockoutTournamentEngine
import com.example.data.model.TournamentMatch
import com.example.ui.viewmodel.UiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

private val VerifiedTurfBlue = Color(0xFF38BDF8)
private val OpenDotGreen = Color(0xFF22C55E)

sealed interface MergedFeedItem {
  val key: String

  data class ChallengeItem(val challenge: Challenge) : MergedFeedItem {
    override val key: String = "challenge_${challenge.id}"
  }

  data class TournamentItem(val tournament: TurfTournament) : MergedFeedItem {
    override val key: String = "tournament_${tournament.id}"
  }
}

fun buildMergedTournamentsAndChallengesFeed(
  tournaments: List<TurfTournament>,
  challenges: List<Challenge>,
  filter: String,
  searchQuery: String,
  nowMillis: Long,
): List<MergedFeedItem> {
  val q = searchQuery.trim()
  val includeTournaments = filter == "All" || filter == "Tournaments"
  val includeChallenges = filter == "All" || filter == "Challenges"

  val visibleChallenges =
    if (!includeChallenges) emptyList()
    else {
      challenges
        .filter { c ->
          c.isVisibleInPublicFeed(nowMillis) &&
            (q.isEmpty() ||
              c.hostTeamName.contains(q, ignoreCase = true) ||
              (c.acceptedTeamName?.contains(q, ignoreCase = true) == true) ||
              c.whereDisplayLabel().contains(q, ignoreCase = true) ||
              c.area.contains(q, ignoreCase = true) ||
              c.format.contains(q, ignoreCase = true) ||
              (c.note?.contains(q, ignoreCase = true) == true))
        }
        .map { MergedFeedItem.ChallengeItem(it) }
    }

  val visibleTournaments =
    if (!includeTournaments) emptyList()
    else {
      tournaments
        .filter { t ->
          t.isVisibleToPlayers() &&
            (q.isEmpty() ||
              t.name.contains(q, ignoreCase = true) ||
              t.turfName.contains(q, ignoreCase = true) ||
              t.turfArea.contains(q, ignoreCase = true))
        }
        .map { MergedFeedItem.TournamentItem(it) }
    }

  fun rankOf(item: MergedFeedItem): Int =
    when (item) {
      is MergedFeedItem.ChallengeItem -> 0
      is MergedFeedItem.TournamentItem ->
        when (item.tournament.status) {
          "open" -> 0
          "ongoing" -> 1
          "completed" -> 2
          else -> 3
        }
    }

  fun openSortMillis(item: MergedFeedItem): Long =
    when (item) {
      is MergedFeedItem.ChallengeItem -> item.challenge.scheduledAtMillis
      is MergedFeedItem.TournamentItem -> {
        val t = item.tournament
        when {
          t.startDate.isNotBlank() -> GambianSlotTimeHelper.computeSlotStartEpochMillis(t.startDate, "00:00")
          t.registrationDeadline.isNotBlank() ->
            GambianSlotTimeHelper.computeSlotStartEpochMillis(t.registrationDeadline, "23:59")
          else -> Long.MAX_VALUE
        }
      }
    }

  return (visibleChallenges + visibleTournaments).sortedWith { a, b ->
    val rankA = rankOf(a)
    val rankB = rankOf(b)
    if (rankA != rankB) return@sortedWith rankA.compareTo(rankB)
    when (rankA) {
      0 -> {
        val msCmp = openSortMillis(a).compareTo(openSortMillis(b))
        if (msCmp != 0) msCmp
        else if (a is MergedFeedItem.TournamentItem && b is MergedFeedItem.TournamentItem) {
          val dl =
            a.tournament.registrationDeadline
              .ifBlank { "9999-99-99" }
              .compareTo(b.tournament.registrationDeadline.ifBlank { "9999-99-99" })
          if (dl != 0) dl else a.tournament.name.compareTo(b.tournament.name, ignoreCase = true)
        } else {
          a.key.compareTo(b.key)
        }
      }
      1 -> {
        val ta = (a as MergedFeedItem.TournamentItem).tournament
        val tb = (b as MergedFeedItem.TournamentItem).tournament
        ta.startDate.ifBlank { "9999-99-99" }.compareTo(tb.startDate.ifBlank { "9999-99-99" })
      }
      2 -> {
        val ta = (a as MergedFeedItem.TournamentItem).tournament
        val tb = (b as MergedFeedItem.TournamentItem).tournament
        tb.endDate.ifBlank { "" }.compareTo(ta.endDate.ifBlank { "" })
      }
      else -> a.key.compareTo(b.key)
    }
  }
}

@Composable
fun CompetitionsScreen(
  selectedFeedFilter: String,
  publicTournamentsState: UiState<List<TurfTournament>>,
  openChallengesState: UiState<List<Challenge>>,
  verifiedListings: List<TurfListing>,
  registrations: List<TournamentRegistration>,
  profile: PlayerProfile?,
  currentUserId: String,
  playerAnchorLat: Double,
  playerAnchorLon: Double,
  isBusy: Boolean = false,
  openCreateChallengeRequested: Boolean = false,
  prefillChallengeTurfName: String? = null,
  prefillChallengeArea: String? = null,
  initialSelectedTournamentId: String? = null,
  observeTournamentMatches: (String) -> Flow<UiState<List<TournamentMatch>>> = {
    flowOf(UiState.Success(emptyList()))
  },
  onConsumeOpenCreateChallenge: () -> Unit = {},
  onConsumeInitialTournamentId: () -> Unit = {},
  onSelectFeedFilter: (String) -> Unit,
  onRegisterPublishedTournament: (
    TurfTournament,
    teamName: String,
    captainName: String,
    captainPhone: String,
    onResult: (Result<String>) -> Unit,
  ) -> Unit,
  onCreateChallenge: (
    hostTeamName: String,
    hostCaptainName: String,
    hostPhone: String,
    format: String,
    whereType: String,
    selectedTurfId: String?,
    areaInput: String,
    scheduledAtMillis: Long,
    feeRule: String,
    note: String,
    onResult: (Result<String>) -> Unit,
  ) -> Unit,
  onAcceptChallenge: (
    challengeId: String,
    acceptedTeamName: String,
    acceptedCaptainName: String,
    acceptedPhone: String,
    onResult: (Result<Unit>) -> Unit,
  ) -> Unit,
  onCancelChallenge: (challengeId: String, onResult: (Result<Unit>) -> Unit) -> Unit,
  onOpenNotifications: () -> Unit,
  onCreateChallengeOpenChange: (Boolean) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  var tournamentToRegister by remember { mutableStateOf<TurfTournament?>(null) }
  var selectedDetailTournamentId by remember { mutableStateOf<String?>(null) }
  var initialDetailTab by remember { mutableIntStateOf(0) }
  var showCreateChallengePage by remember { mutableStateOf(false) }
  var createPrefillTurf by remember { mutableStateOf<String?>(null) }
  var createPrefillArea by remember { mutableStateOf<String?>(null) }
  var challengeToAccept by remember { mutableStateOf<Challenge?>(null) }
  var showSearchBar by remember { mutableStateOf(false) }
  var feedSearchQuery by remember { mutableStateOf("") }
  var nowMillis by remember { mutableLongStateOf(ServerClock.nowMillis()) }

  // Refresh server-calibrated GMT time so expired open challenges and 5-minute accepted cards leave promptly
  LaunchedEffect(Unit) {
    while (true) {
      delay(15_000L)
      nowMillis = ServerClock.nowMillis()
    }
  }

  LaunchedEffect(openCreateChallengeRequested) {
    if (openCreateChallengeRequested) {
      createPrefillTurf = prefillChallengeTurfName
      createPrefillArea = prefillChallengeArea
      showCreateChallengePage = true
      onConsumeOpenCreateChallenge()
    }
  }

  DisposableEffect(showCreateChallengePage) {
    onCreateChallengeOpenChange(showCreateChallengePage)
    onDispose {
      if (showCreateChallengePage) {
        onCreateChallengeOpenChange(false)
      }
    }
  }

  val allPublicTournaments =
    remember(publicTournamentsState) {
      (publicTournamentsState as? UiState.Success)?.data?.filter { it.isVisibleToPlayers() }.orEmpty()
    }

  LaunchedEffect(initialSelectedTournamentId, allPublicTournaments) {
    if (!initialSelectedTournamentId.isNullOrBlank()) {
      val match = allPublicTournaments.firstOrNull { it.id == initialSelectedTournamentId }
      if (match != null) {
        initialDetailTab = 0
        selectedDetailTournamentId = match.id
        onConsumeInitialTournamentId()
      }
    }
  }

  val turfById = remember(verifiedListings) { verifiedListings.associateBy { it.id } }

  val registeredIds = remember(registrations) {
    registrations.filter { it.status == "registered" }.map { it.tournamentId }.toSet()
  }

  val selectedDetailTournament =
    selectedDetailTournamentId?.let { id -> allPublicTournaments.firstOrNull { it.id == id } }

  if (showCreateChallengePage) {
    CreateChallengeScreen(
      profile = profile,
      verifiedListings = verifiedListings.filter { it.verificationStatus == "verified" },
      playerAnchorLat = playerAnchorLat,
      playerAnchorLon = playerAnchorLon,
      prefillTurfName = createPrefillTurf,
      prefillArea = createPrefillArea,
      isBusy = isBusy,
      onBack = {
        showCreateChallengePage = false
        createPrefillTurf = null
        createPrefillArea = null
      },
      onSubmit = { team, captain, phone, format, whereType, turfId, area, scheduledMs, feeRule, note, onResult ->
        onCreateChallenge(
          team,
          captain,
          phone,
          format,
          whereType,
          turfId,
          area,
          scheduledMs,
          feeRule,
          note,
        ) { res ->
          onResult(res)
          if (res.isSuccess) {
            showCreateChallengePage = false
            createPrefillTurf = null
            createPrefillArea = null
          }
        }
      },
      modifier = modifier,
    )
    return
  }

  if (selectedDetailTournament != null) {
    BackHandler { selectedDetailTournamentId = null }
    TournamentDetailsView(
      tournament = selectedDetailTournament,
      turf = turfById[selectedDetailTournament.turfId],
      isRegistered = registeredIds.contains(selectedDetailTournament.id),
      initialTab = initialDetailTab,
      observeTournamentMatches = observeTournamentMatches,
      onBack = { selectedDetailTournamentId = null },
      onRegisterClick = { tournamentToRegister = selectedDetailTournament },
      modifier = modifier,
    )
    tournamentToRegister?.let { target ->
      RegisterPublishedTournamentDialog(
        tournament = target,
        defaultCaptainName = profile?.displayName.orEmpty(),
        isBusy = isBusy,
        onDismiss = { tournamentToRegister = null },
        onConfirm = { teamName, captainName, captainPhone, onResult ->
          onRegisterPublishedTournament(target, teamName, captainName, captainPhone, onResult)
        },
      )
    }
    return
  }

  Box(
    modifier = modifier.fillMaxSize().background(ObsidianBlack).statusBarsPadding(),
  ) {
    Column(modifier = Modifier.fillMaxSize()) {
      // Top Header
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Filled.EmojiEvents,
            contentDescription = null,
            tint = GoldTrophy,
            modifier = Modifier.size(26.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = "Tournaments",
            style = MaterialTheme.typography.headlineLarge,
            color = TextPrimary,
          )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
          IconButton(
            onClick = {
              showSearchBar = !showSearchBar
              if (!showSearchBar) feedSearchQuery = ""
            },
            modifier = Modifier.testTag("tournaments_search_button"),
          ) {
            Icon(
              imageVector = if (showSearchBar) Icons.Filled.Close else Icons.Filled.Search,
              contentDescription = "Search feed",
              tint = TextPrimary,
            )
          }
          IconButton(onClick = onOpenNotifications) {
            Icon(
              imageVector = Icons.Filled.NotificationsNone,
              contentDescription = "Notifications",
              tint = TextPrimary,
            )
          }
        }
      }

      // Filter Chips: All | Tournaments | Challenges
      Row(
        modifier =
          Modifier.fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        listOf("All", "Tournaments", "Challenges").forEach { chip ->
          val active = selectedFeedFilter == chip
          Surface(
            color = if (active) CrimsonRed else ObsidianCard,
            shape = RoundedCornerShape(50),
            border = BorderStroke(1.dp, if (active) CrimsonGlow else ObsidianBorder),
            modifier =
              Modifier.clip(RoundedCornerShape(50))
                .clickable { onSelectFeedFilter(chip) }
                .testTag("feed_filter_chip_${chip.lowercase()}"),
          ) {
            Text(
              text = chip,
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
              color = if (active) Color.White else TextSecondary,
              modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(6.dp))

      if (showSearchBar) {
        OutlinedTextField(
          value = feedSearchQuery,
          onValueChange = { feedSearchQuery = it },
          placeholder = { Text("Search tournament, team, area, or turf...", color = TextMuted) },
          singleLine = true,
          leadingIcon = {
            Icon(imageVector = Icons.Filled.Search, contentDescription = null, tint = TextMuted)
          },
          colors =
            OutlinedTextFieldDefaults.colors(
              focusedBorderColor = CrimsonRed,
              unfocusedBorderColor = ObsidianBorder,
              focusedContainerColor = ObsidianCard,
              unfocusedContainerColor = ObsidianCard,
              focusedTextColor = TextPrimary,
              unfocusedTextColor = TextPrimary,
            ),
          shape = RoundedCornerShape(24.dp),
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        )
        Spacer(modifier = Modifier.height(6.dp))
      }

      TournamentsAndChallengesFeed(
        selectedFeedFilter = selectedFeedFilter,
        tournamentsState = publicTournamentsState,
        challengesState = openChallengesState,
        turfById = turfById,
        registeredIds = registeredIds,
        currentUserId = currentUserId,
        playerAnchorLat = playerAnchorLat,
        playerAnchorLon = playerAnchorLon,
        nowMillis = nowMillis,
        searchQuery = feedSearchQuery,
        onRegisterTournamentClick = { tournamentToRegister = it },
        onOpenTournamentDetails = { tournament, tabIdx ->
          initialDetailTab = tabIdx
          selectedDetailTournamentId = tournament.id
        },
        onAcceptChallengeClick = { challengeToAccept = it },
        onCancelChallengeClick = { challenge ->
          onCancelChallenge(challenge.id) {}
        },
      )
    }

    // Floating "+ Challenge" CTA (shown on the Challenges tab)
    if (selectedFeedFilter == "Challenges") {
      ExtendedFloatingActionButton(
        onClick = {
          nowMillis = ServerClock.nowMillis()
          createPrefillTurf = null
          createPrefillArea = null
          showCreateChallengePage = true
        },
        containerColor = CrimsonRed,
        contentColor = Color.White,
        shape = RoundedCornerShape(50),
        icon = {
          Icon(
            imageVector = Icons.Filled.Add,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
        },
        text = {
          Text(
            text = "Challenge",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
          )
        },
        modifier =
          Modifier.align(Alignment.BottomEnd)
            .padding(end = 16.dp, bottom = 96.dp)
            .testTag("floating_create_challenge_button"),
      )
    }
  }

  tournamentToRegister?.let { tournament ->
    RegisterPublishedTournamentDialog(
      tournament = tournament,
      defaultCaptainName = profile?.displayName.orEmpty(),
      isBusy = isBusy,
      onDismiss = { tournamentToRegister = null },
      onConfirm = { teamName, captainName, captainPhone, onResult ->
        onRegisterPublishedTournament(tournament, teamName, captainName, captainPhone, onResult)
      },
    )
  }

  challengeToAccept?.let { target ->
    AcceptChallengeBottomSheet(
      challenge = target,
      profile = profile,
      nowMillis = nowMillis,
      isBusy = isBusy,
      onDismiss = { challengeToAccept = null },
      onConfirmAccept = { teamName, captainName, phone, onResult ->
        onAcceptChallenge(target.id, teamName, captainName, phone) { res ->
          onResult(res)
          if (res.isSuccess) {
            challengeToAccept = null
          }
        }
      },
    )
  }
}

@Composable
private fun TournamentsAndChallengesFeed(
  selectedFeedFilter: String,
  tournamentsState: UiState<List<TurfTournament>>,
  challengesState: UiState<List<Challenge>>,
  turfById: Map<String, TurfListing>,
  registeredIds: Set<String>,
  currentUserId: String,
  playerAnchorLat: Double,
  playerAnchorLon: Double,
  nowMillis: Long,
  searchQuery: String,
  onRegisterTournamentClick: (TurfTournament) -> Unit,
  onOpenTournamentDetails: (TurfTournament, tabIndex: Int) -> Unit,
  onAcceptChallengeClick: (Challenge) -> Unit,
  onCancelChallengeClick: (Challenge) -> Unit,
) {
  val tournaments = (tournamentsState as? UiState.Success)?.data.orEmpty()
  val openChallenges = (challengesState as? UiState.Success)?.data.orEmpty()

  val isLoading =
    when (selectedFeedFilter) {
      "Tournaments" -> tournamentsState is UiState.Loading
      "Challenges" -> challengesState is UiState.Loading
      else -> tournamentsState is UiState.Loading && challengesState is UiState.Loading
    }

  val errorMessage: String? =
    when (selectedFeedFilter) {
      "Tournaments" -> (tournamentsState as? UiState.Error)?.message
      "Challenges" -> (challengesState as? UiState.Error)?.message
      else ->
        if (tournamentsState is UiState.Error && challengesState is UiState.Error) {
          tournamentsState.message
        } else null
    }

  val mergedItems =
    remember(tournaments, openChallenges, selectedFeedFilter, searchQuery, nowMillis) {
      buildMergedTournamentsAndChallengesFeed(
        tournaments = tournaments,
        challenges = openChallenges,
        filter = selectedFeedFilter,
        searchQuery = searchQuery,
        nowMillis = nowMillis,
      )
    }

  LazyColumn(
    modifier = Modifier.fillMaxSize().testTag("player_tournaments_list"),
    contentPadding = PaddingValues(bottom = 160.dp),
  ) {
    when {
      isLoading -> {
        item {
          Box(
            modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
            contentAlignment = Alignment.Center,
          ) {
            CircularProgressIndicator(color = CrimsonRed)
          }
        }
      }
      errorMessage != null && mergedItems.isEmpty() -> {
        item {
          Box(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 40.dp),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text = errorMessage,
              style = MaterialTheme.typography.bodyMedium,
              color = CrimsonRed,
              textAlign = TextAlign.Center,
            )
          }
        }
      }
      mergedItems.isEmpty() -> {
        item {
          val emptyTitle =
            when {
              searchQuery.trim().isNotEmpty() -> "No matching results"
              selectedFeedFilter == "Challenges" -> "No open challenges right now"
              selectedFeedFilter == "Tournaments" -> "No tournaments right now"
              else -> "Nothing scheduled yet"
            }
          val emptySubtitle =
            when {
              searchQuery.trim().isNotEmpty() -> "Try clearing your search to view all posts."
              selectedFeedFilter == "Challenges" -> "Tap + Challenge below to post a game for other captains to accept."
              else -> "Tournaments and open team challenges will show up right here."
            }
          Column(
            modifier =
              Modifier.fillMaxWidth()
                .padding(horizontal = 28.dp, vertical = 48.dp)
                .testTag("player_tournaments_empty"),
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            Icon(
              imageVector =
                if (selectedFeedFilter == "Challenges") Icons.Filled.SportsSoccer
                else Icons.Filled.EmojiEvents,
              contentDescription = null,
              tint = if (selectedFeedFilter == "Challenges") CrimsonRed else GoldTrophy,
              modifier = Modifier.size(44.dp),
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
              text = emptyTitle,
              style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
              color = TextPrimary,
              textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text = emptySubtitle,
              style = MaterialTheme.typography.bodyMedium,
              color = TextSecondary,
              textAlign = TextAlign.Center,
            )
          }
        }
      }
      else -> {
        items(mergedItems, key = { it.key }) { feedItem ->
          when (feedItem) {
            is MergedFeedItem.TournamentItem -> {
              val tournament = feedItem.tournament
              FramelessTournamentFeedCard(
                tournament = tournament,
                turf = turfById[tournament.turfId],
                isRegistered = registeredIds.contains(tournament.id),
                onOpenDetails = { tabIdx -> onOpenTournamentDetails(tournament, tabIdx) },
                onRegisterClick = { onRegisterTournamentClick(tournament) },
              )
            }
            is MergedFeedItem.ChallengeItem -> {
              val challenge = feedItem.challenge
              FramelessChallengeFeedCard(
                challenge = challenge,
                isHost = challenge.hostUserId == currentUserId,
                playerAnchorLat = playerAnchorLat,
                playerAnchorLon = playerAnchorLon,
                nowMillis = nowMillis,
                onAcceptClick = { onAcceptChallengeClick(challenge) },
                onCancelClick = { onCancelChallengeClick(challenge) },
              )
            }
          }
          HorizontalDivider(
            color = ObsidianBorder.copy(alpha = 0.55f),
            thickness = 0.5.dp,
          )
        }
      }
    }
  }
}

@Composable
private fun FramelessTournamentFeedCard(
  tournament: TurfTournament,
  turf: TurfListing?,
  isRegistered: Boolean,
  onOpenDetails: (tabIndex: Int) -> Unit,
  onRegisterClick: () -> Unit,
) {
  val bannerBitmap =
    remember(tournament.bannerPhoto) {
      if (tournament.bannerPhoto.isNotBlank()) {
        TurfPhotoCompressor.decodeDataUriToImageBitmap(tournament.bannerPhoto)
      } else {
        null
      }
    }
  val turfAvatarDataUri =
    turf?.logoUrl?.takeIf { it.isNotBlank() } ?: turf?.photos?.firstOrNull()
  val turfAvatarBitmap =
    remember(turfAvatarDataUri) {
      turfAvatarDataUri?.let { TurfPhotoCompressor.decodeDataUriToImageBitmap(it) }
    }

  Column(
    modifier =
      Modifier.fillMaxWidth()
        .background(ObsidianBlack)
        .clickable { onOpenDetails(0) }
        .padding(vertical = 14.dp)
        .testTag("player_tournament_card_${tournament.id}"),
  ) {
    // 1. Turf Header Row (Avatar + Turf Name + Verified Badge + Area + Right Status Pill)
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(
        modifier = Modifier.weight(1f),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(
          modifier =
            Modifier.size(40.dp)
              .clip(CircleShape)
              .border(1.5.dp, CrimsonRed, CircleShape)
              .background(ObsidianCard),
          contentAlignment = Alignment.Center,
        ) {
          if (turfAvatarBitmap != null) {
            Image(
              bitmap = turfAvatarBitmap,
              contentDescription = tournament.turfName,
              contentScale = ContentScale.Crop,
              modifier = Modifier.fillMaxSize().clip(CircleShape),
            )
          } else {
            Image(
              painter = painterResource(id = R.drawable.img_turf_night),
              contentDescription = tournament.turfName,
              contentScale = ContentScale.Crop,
              modifier = Modifier.fillMaxSize().clip(CircleShape),
            )
          }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
              text = tournament.turfName.ifBlank { turf?.name ?: "Verified Turf" },
              style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
              color = TextPrimary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(modifier = Modifier.width(5.dp))
            VerifiedBadge(tint = VerifiedTurfBlue, modifier = Modifier.size(15.dp))
          }
          Text(
            text = tournament.turfArea.ifBlank { turf?.area ?: "The Gambia" },
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      Spacer(modifier = Modifier.width(8.dp))

      TournamentFeedStatusPill(status = tournament.status)
    }

    Spacer(modifier = Modifier.height(10.dp))

    // 2. Full-Bleed Edge-to-Edge Banner Artwork + Bold Uppercase Title
    Box(
      modifier =
        Modifier.fillMaxWidth()
          .height(188.dp)
          .background(ObsidianCardElevated),
    ) {
      if (bannerBitmap != null) {
        Image(
          bitmap = bannerBitmap,
          contentDescription = tournament.name,
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize(),
        )
      } else {
        Image(
          painter = painterResource(id = R.drawable.img_trophy_cup),
          contentDescription = tournament.name,
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize(),
        )
      }

      Box(
        modifier =
          Modifier.fillMaxSize()
            .background(
              Brush.verticalGradient(
                0.0f to Color.Black.copy(alpha = 0.15f),
                0.45f to Color.Black.copy(alpha = 0.35f),
                1.0f to ObsidianBlack.copy(alpha = 0.88f),
              )
            )
      )

      Text(
        text = tournament.name.uppercase(),
        style =
          MaterialTheme.typography.headlineMedium.copy(
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.8.sp,
          ),
        color = Color.White,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 16.dp, vertical = 14.dp),
      )
    }

    Spacer(modifier = Modifier.height(12.dp))

    // 3. 4-Column Quick Stats Strip
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      TournamentStatMiniItem(
        icon = Icons.Filled.Groups,
        text = "${tournament.maxTeams} teams",
        modifier = Modifier.weight(1f),
      )
      TournamentStatMiniItem(
        icon = Icons.Filled.EmojiEvents,
        text = tournament.prizeText,
        tint = GoldTrophy,
        modifier = Modifier.weight(1f),
      )
      TournamentStatMiniItem(
        icon = Icons.Filled.ConfirmationNumber,
        text = if (tournament.entryFee <= 0L) "Free entry" else "Entry D${tournament.entryFee}",
        modifier = Modifier.weight(1f),
      )
      TournamentStatMiniItem(
        icon = Icons.Filled.CalendarToday,
        text = GambianSlotTimeHelper.formatTournamentDateRange(tournament.startDate, tournament.endDate),
        modifier = Modifier.weight(1.1f),
      )
    }

    Spacer(modifier = Modifier.height(12.dp))

    // 4. Status-specific Footer Actions
    when (tournament.status) {
      "open" -> {
        val spotsLeft = tournament.spotsLeft()
        val progress =
          if (tournament.maxTeams > 0L) {
            (tournament.registeredTeamsCount.toFloat() / tournament.maxTeams.toFloat()).coerceIn(0f, 1f)
          } else 0f

        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = tournament.spotsTakenLabel(),
              style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
              color = TextPrimary,
            )
            Text(
              text = tournament.spotsLeftLabel(),
              style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
              color = CrimsonRed,
            )
          }
          Spacer(modifier = Modifier.height(6.dp))
          Box(
            modifier =
              Modifier.fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(50))
                .background(ObsidianCardElevated)
          ) {
            Box(
              modifier =
                Modifier.fillMaxWidth(progress)
                  .height(6.dp)
                  .clip(RoundedCornerShape(50))
                  .background(CrimsonRed)
            )
          }
          Spacer(modifier = Modifier.height(14.dp))

          Button(
            onClick = {
              if (!isRegistered && spotsLeft > 0L) onRegisterClick()
              else onOpenDetails(0)
            },
            colors =
              ButtonDefaults.buttonColors(
                containerColor = if (isRegistered) EmeraldOpen else CrimsonRed,
                contentColor = Color.White,
              ),
            shape = RoundedCornerShape(24.dp),
            modifier =
              Modifier.fillMaxWidth()
                .height(48.dp)
                .testTag("player_register_cta_${tournament.id}"),
          ) {
            Icon(
              imageVector = if (isRegistered) Icons.Filled.CheckCircle else Icons.Filled.GroupAdd,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text =
                when {
                  isRegistered -> "Registered"
                  spotsLeft <= 0L -> "Tournament Full — View Details"
                  else -> "Register Team"
                },
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            )
          }

          Spacer(modifier = Modifier.height(8.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Filled.Schedule,
              contentDescription = null,
              tint = TextMuted,
              modifier = Modifier.size(14.dp),
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
              text = GambianSlotTimeHelper.formatDeadlineCountdownLabel(tournament.registrationDeadline),
              style = MaterialTheme.typography.bodySmall,
              color = TextSecondary,
            )
          }
        }
      }
      "ongoing" -> {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
          Text(
            text = "${tournament.teamsCountLabel()} competing • Live tournament",
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
            modifier = Modifier.align(Alignment.CenterHorizontally),
          )
          Spacer(modifier = Modifier.height(10.dp))
          OutlinedButton(
            onClick = { onOpenDetails(2) },
            border = BorderStroke(1.dp, ObsidianBorder),
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier.fillMaxWidth().height(46.dp),
          ) {
            Icon(
              imageVector = Icons.Filled.AccountTree,
              contentDescription = null,
              tint = TextPrimary,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = "View Bracket",
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
              color = TextPrimary,
            )
          }
        }
      }
      else -> {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
          if (tournament.winnerTeamName.isNotBlank()) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.Center,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = Icons.Filled.EmojiEvents,
                contentDescription = null,
                tint = GoldTrophy,
                modifier = Modifier.size(17.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text = "Winner: ${tournament.winnerTeamName}",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = TextPrimary,
              )
            }
            Spacer(modifier = Modifier.height(10.dp))
          }
          OutlinedButton(
            onClick = { onOpenDetails(0) },
            border = BorderStroke(1.dp, ObsidianBorder),
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier.fillMaxWidth().height(46.dp),
          ) {
            Icon(
              imageVector = Icons.Filled.EmojiEvents,
              contentDescription = null,
              tint = GoldTrophy,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = "View Results",
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
              color = TextPrimary,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun TournamentFeedStatusPill(status: String) {
  val (dotColor, bgColor, textColor, label) =
    when (status) {
      "open" -> Quad(OpenDotGreen, OpenDotGreen.copy(alpha = 0.16f), TextPrimary, "Registration open")
      "ongoing" -> Quad(CrimsonRed, CrimsonRed.copy(alpha = 0.18f), CrimsonGlow, "Tournament ongoing")
      else -> Quad(GoldTrophy, ObsidianCardElevated, TextSecondary, "Completed")
    }
  Surface(
    color = bgColor,
    shape = RoundedCornerShape(50),
    border = BorderStroke(0.5.dp, ObsidianBorder),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(dotColor))
      Spacer(modifier = Modifier.width(6.dp))
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
        color = textColor,
      )
    }
  }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
private fun TournamentStatMiniItem(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  text: String,
  modifier: Modifier = Modifier,
  tint: Color = TextSecondary,
) {
  Row(
    modifier = modifier,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = tint,
      modifier = Modifier.size(15.dp),
    )
    Spacer(modifier = Modifier.width(5.dp))
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
      color = TextPrimary,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun TournamentDetailsView(
  tournament: TurfTournament,
  turf: TurfListing?,
  isRegistered: Boolean,
  initialTab: Int,
  observeTournamentMatches: (String) -> Flow<UiState<List<TournamentMatch>>>,
  onBack: () -> Unit,
  onRegisterClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var selectedDetailTab by remember(tournament.id, initialTab) { mutableIntStateOf(initialTab) }
  var rulesExpanded by remember(tournament.id) { mutableStateOf(false) }
  val matchesState by
    remember(tournament.id) { observeTournamentMatches(tournament.id) }
      .collectAsStateWithLifecycle(initialValue = UiState.Loading)
  var nowMillis by remember(tournament.id) { mutableLongStateOf(ServerClock.nowMillis()) }
  var selectedMatchId by remember(tournament.id) { mutableStateOf<String?>(null) }

  val hasLiveMatch =
    (matchesState as? UiState.Success)?.data?.any { it.status == "live" } == true
  LaunchedEffect(tournament.id, hasLiveMatch) {
    while (true) {
      nowMillis = ServerClock.nowMillis()
      delay(if (hasLiveMatch) 5_000L else 30_000L)
    }
  }

  val bannerBitmap =
    remember(tournament.bannerPhoto) {
      if (tournament.bannerPhoto.isNotBlank()) {
        TurfPhotoCompressor.decodeDataUriToImageBitmap(tournament.bannerPhoto)
      } else null
    }
  val turfAvatarDataUri =
    turf?.logoUrl?.takeIf { it.isNotBlank() } ?: turf?.photos?.firstOrNull()
  val turfAvatarBitmap =
    remember(turfAvatarDataUri) {
      turfAvatarDataUri?.let { TurfPhotoCompressor.decodeDataUriToImageBitmap(it) }
    }

  Column(
    modifier = modifier.fillMaxSize().background(ObsidianBlack).statusBarsPadding(),
  ) {
    // Top Navigation Row
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      IconButton(onClick = onBack, modifier = Modifier.testTag("tournament_details_back")) {
        Icon(
          imageVector = Icons.AutoMirrored.Filled.ArrowBack,
          contentDescription = "Back",
          tint = TextPrimary,
        )
      }
      Text(
        text = "Tournament Details",
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        color = TextPrimary,
      )
      Spacer(modifier = Modifier.size(48.dp))
    }

    Column(
      modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
    ) {
      // Banner Hero Header
      Box(modifier = Modifier.fillMaxWidth().height(215.dp)) {
        if (bannerBitmap != null) {
          Image(
            bitmap = bannerBitmap,
            contentDescription = tournament.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        } else {
          Image(
            painter = painterResource(id = R.drawable.img_trophy_cup),
            contentDescription = tournament.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        }
        Box(
          modifier =
            Modifier.fillMaxSize()
              .background(
                Brush.verticalGradient(
                  0.0f to Color.Black.copy(alpha = 0.25f),
                  1.0f to ObsidianBlack.copy(alpha = 0.94f),
                )
              )
        )

        Row(
          modifier =
            Modifier.fillMaxWidth()
              .align(Alignment.BottomStart)
              .padding(horizontal = 16.dp, vertical = 14.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(
            modifier =
              Modifier.size(48.dp)
                .clip(CircleShape)
                .border(2.dp, CrimsonRed, CircleShape)
                .background(ObsidianCard),
          ) {
            if (turfAvatarBitmap != null) {
              Image(
                bitmap = turfAvatarBitmap,
                contentDescription = tournament.turfName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(CircleShape),
              )
            } else {
              Image(
                painter = painterResource(id = R.drawable.img_turf_night),
                contentDescription = tournament.turfName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(CircleShape),
              )
            }
          }
          Spacer(modifier = Modifier.width(12.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = tournament.name.uppercase(),
              style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
              color = Color.White,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
              Text(
                text = tournament.turfName,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                color = TextPrimary,
              )
              Spacer(modifier = Modifier.width(5.dp))
              VerifiedBadge(tint = VerifiedTurfBlue, modifier = Modifier.size(14.dp))
            }
            Text(
              text = tournament.turfArea,
              style = MaterialTheme.typography.labelSmall,
              color = TextSecondary,
            )
          }
        }
      }

      // Tabs: About | Teams | Bracket | Schedule
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
      ) {
        listOf("About", "Teams", "Bracket", "Schedule").forEachIndexed { idx, label ->
          val active = selectedDetailTab == idx
          Column(
            modifier =
              Modifier.weight(1f)
                .clickable { selectedDetailTab = idx }
                .padding(top = 12.dp)
                .testTag("tournament_detail_tab_$label"),
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            Text(
              text = label,
              style =
                MaterialTheme.typography.labelLarge.copy(
                  fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                ),
              color = if (active) TextPrimary else TextSecondary,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Box(
              modifier =
                Modifier.fillMaxWidth()
                  .height(2.dp)
                  .background(if (active) CrimsonRed else ObsidianBorder)
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(16.dp))

      when (selectedDetailTab) {
        0 -> {
          Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Text(
              text = "About this Tournament",
              style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
              color = TextPrimary,
            )
            Text(
              text =
                "${tournament.maxTeams} teams will compete at ${tournament.turfName} (${tournament.turfArea}) from ${
                  GambianSlotTimeHelper.formatTournamentDateRange(tournament.startDate, tournament.endDate)
                }.",
              style = MaterialTheme.typography.bodyMedium,
              color = TextSecondary,
            )

            if (tournament.winnerTeamName.isNotBlank()) {
              Surface(
                color = ObsidianCard,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, GoldTrophy.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier.padding(14.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Icon(
                    imageVector = Icons.Filled.EmojiEvents,
                    contentDescription = null,
                    tint = GoldTrophy,
                  )
                  Spacer(modifier = Modifier.width(10.dp))
                  Text(
                    text = "Champion: ${tournament.winnerTeamName}",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = TextPrimary,
                  )
                }
              }
            }

            DetailInfoRow(Icons.Filled.EmojiEvents, "Prize: ${tournament.prizeText}", GoldTrophy)
            DetailInfoRow(
              Icons.Filled.ConfirmationNumber,
              "Entry Fee: ${if (tournament.entryFee <= 0L) "Free" else "D${tournament.entryFee}"}",
              TextSecondary,
            )
            DetailInfoRow(
              Icons.Filled.Groups,
              "Teams: ${tournament.registeredTeamsCount} / ${tournament.maxTeams} registered",
              TextSecondary,
            )
            DetailInfoRow(
              Icons.Filled.CalendarToday,
              "Deadline: ${GambianSlotTimeHelper.formatTournamentSingleDate(tournament.registrationDeadline)}",
              TextSecondary,
            )

            Spacer(modifier = Modifier.height(4.dp))

            if (tournament.status == "open") {
              Button(
                onClick = { if (!isRegistered && tournament.spotsLeft() > 0L) onRegisterClick() },
                enabled = !isRegistered && tournament.spotsLeft() > 0L,
                colors =
                  ButtonDefaults.buttonColors(
                    containerColor = if (isRegistered) EmeraldOpen else CrimsonRed,
                    contentColor = Color.White,
                    disabledContainerColor = if (isRegistered) EmeraldOpen.copy(alpha = 0.25f) else ObsidianCardElevated,
                    disabledContentColor = if (isRegistered) EmeraldOpen else TextMuted,
                  ),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("detail_register_cta"),
              ) {
                Icon(
                  imageVector = if (isRegistered) Icons.Filled.CheckCircle else Icons.Filled.GroupAdd,
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                  text =
                    when {
                      isRegistered -> "Team Registered"
                      tournament.spotsLeft() <= 0L -> "Tournament Full"
                      else -> "Register Team"
                    },
                  style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                )
              }
            }

            HorizontalDivider(color = ObsidianBorder.copy(alpha = 0.5f))

            Row(
              modifier =
                Modifier.fillMaxWidth()
                  .clip(RoundedCornerShape(10.dp))
                  .clickable { rulesExpanded = !rulesExpanded }
                  .padding(vertical = 10.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                  imageVector = Icons.Filled.CalendarMonth,
                  contentDescription = null,
                  tint = TextSecondary,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                  text = "Tournament Rules",
                  style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                  color = TextPrimary,
                )
              }
              Icon(
                imageVector =
                  if (rulesExpanded) Icons.Filled.KeyboardArrowDown
                  else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "Expand rules",
                tint = TextSecondary,
              )
            }
            if (rulesExpanded) {
              Text(
                text =
                  tournament.rules.ifBlank {
                    "Standard turf tournament rules apply. Captains must check in 15 minutes before kickoff."
                  },
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                modifier = Modifier.padding(bottom = 12.dp),
              )
            }
          }
        }
        1 -> {
          Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Text(
              text = "${tournament.approvedTeamNames.size} Confirmed Squads (${tournament.teamsCountLabel()} spots filled)",
              style = MaterialTheme.typography.bodyMedium,
              color = TextSecondary,
            )
            if (tournament.approvedTeamNames.isEmpty()) {
              Text(
                text = "Approved squads will appear here once confirmed by ${tournament.turfName}.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextMuted,
              )
            } else {
              tournament.approvedTeamNames.forEachIndexed { idx, team ->
                Surface(
                  color = ObsidianCard,
                  shape = RoundedCornerShape(12.dp),
                  border = BorderStroke(1.dp, ObsidianBorder),
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Icon(
                      imageVector = Icons.Filled.Shield,
                      contentDescription = null,
                      tint = GoldTrophy,
                      modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                      text = "${idx + 1}. $team",
                      style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                      color = TextPrimary,
                    )
                  }
                }
              }
            }
          }
        }
        2 -> {
          PlayerTournamentBracketPane(
            tournament = tournament,
            matchesState = matchesState,
            nowMillis = nowMillis,
            onSelectMatch = { match -> selectedMatchId = match.id },
          )
        }
        else -> {
          PlayerTournamentSchedulePane(
            tournament = tournament,
            matchesState = matchesState,
            nowMillis = nowMillis,
            onSelectMatch = { match -> selectedMatchId = match.id },
          )
        }
      }

      Spacer(modifier = Modifier.height(48.dp))
    }
  }

  val resolvedMatches =
    remember(matchesState) {
      val raw = (matchesState as? UiState.Success)?.data.orEmpty()
      resolveBracketDisplayMatches(raw)
    }
  val selectedMatch = selectedMatchId?.let { id -> resolvedMatches.firstOrNull { it.id == id } }
  if (selectedMatch != null) {
    val knockoutMatches = resolvedMatches.filter { it.effectiveStage() == "knockout" }
    val totalKnockoutRounds =
      KnockoutTournamentEngine.totalRoundsFromMatches(knockoutMatches, tournament.maxTeams)
    PlayerMatchDetailBottomSheet(
      tournament = tournament,
      match = selectedMatch,
      totalKnockoutRounds = totalKnockoutRounds,
      nowMillis = nowMillis,
      onDismiss = { selectedMatchId = null },
    )
  }
}

@Composable
private fun DetailInfoRow(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  label: String,
  iconTint: Color,
) {
  Row(verticalAlignment = Alignment.CenterVertically) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = iconTint,
      modifier = Modifier.size(18.dp),
    )
    Spacer(modifier = Modifier.width(10.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
      color = TextPrimary,
    )
  }
}


@Composable
private fun RegisterPublishedTournamentDialog(
  tournament: TurfTournament,
  defaultCaptainName: String,
  isBusy: Boolean,
  onDismiss: () -> Unit,
  onConfirm: (
    teamName: String,
    captainName: String,
    captainPhone: String,
    onResult: (Result<String>) -> Unit,
  ) -> Unit,
) {
  var teamName by remember { mutableStateOf("") }
  var captainName by remember(defaultCaptainName) { mutableStateOf(defaultCaptainName) }
  var captainPhone by remember { mutableStateOf("") }
  var localError by remember { mutableStateOf<String?>(null) }
  var isSubmitting by remember(tournament.id) { mutableStateOf(false) }
  val dialogBusy = isBusy || isSubmitting

  AlertDialog(
    onDismissRequest = { if (!dialogBusy) onDismiss() },
    containerColor = ObsidianCardElevated,
    title = {
      Text(
        text = "Register Team",
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        color = TextPrimary,
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          text =
            "${tournament.name} • ${tournament.turfName}\nEntry: ${
              if (tournament.entryFee <= 0L) "Free" else "D${tournament.entryFee}"
            } • ${tournament.spotsLeftLabel()}",
          style = MaterialTheme.typography.bodySmall,
          color = TextSecondary,
        )
        OutlinedTextField(
          value = teamName,
          onValueChange = {
            teamName = it
            localError = null
          },
          label = { Text("Team Name") },
          placeholder = { Text("e.g. Brikama Warriors FC", color = TextMuted) },
          singleLine = true,
          colors =
            OutlinedTextFieldDefaults.colors(
              focusedBorderColor = CrimsonRed,
              unfocusedBorderColor = ObsidianBorder,
              focusedTextColor = TextPrimary,
              unfocusedTextColor = TextPrimary,
            ),
          modifier = Modifier.fillMaxWidth().testTag("register_team_input"),
        )
        OutlinedTextField(
          value = captainName,
          onValueChange = {
            captainName = it
            localError = null
          },
          label = { Text("Captain Name") },
          singleLine = true,
          colors =
            OutlinedTextFieldDefaults.colors(
              focusedBorderColor = CrimsonRed,
              unfocusedBorderColor = ObsidianBorder,
              focusedTextColor = TextPrimary,
              unfocusedTextColor = TextPrimary,
            ),
          modifier = Modifier.fillMaxWidth().testTag("register_captain_input"),
        )
        OutlinedTextField(
          value = captainPhone,
          onValueChange = {
            captainPhone = it
            localError = null
          },
          label = { Text("Captain Phone") },
          placeholder = { Text("e.g. +220 712 3456", color = TextMuted) },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
          colors =
            OutlinedTextFieldDefaults.colors(
              focusedBorderColor = CrimsonRed,
              unfocusedBorderColor = ObsidianBorder,
              focusedTextColor = TextPrimary,
              unfocusedTextColor = TextPrimary,
            ),
          modifier = Modifier.fillMaxWidth().testTag("register_phone_input"),
        )
        if (!localError.isNullOrBlank()) {
          Text(
            text = localError.orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFFFCA5A5),
            modifier =
              Modifier.fillMaxWidth()
                .padding(top = 2.dp)
                .testTag("register_tournament_error_text"),
          )
        }
      }
    },
    confirmButton = {
      Button(
        enabled = !dialogBusy,
        onClick = {
          when {
            teamName.trim().length < 2 -> localError = "Enter your team name."
            captainName.trim().length < 2 -> localError = "Enter the captain's name."
            captainPhone.trim().length < 4 -> localError = "Enter a valid phone number."
            else -> {
              localError = null
              isSubmitting = true
              onConfirm(teamName.trim(), captainName.trim(), captainPhone.trim()) { result ->
                isSubmitting = false
                if (result.isSuccess) {
                  onDismiss()
                } else {
                  localError =
                    AppErrorMapper.toUserMessage(
                      error = result.exceptionOrNull(),
                      logTag = "TournamentRegister",
                      context = "registerForPublishedTournament",
                    )
                }
              }
            }
          }
        },
        colors = ButtonDefaults.buttonColors(containerColor = CrimsonRed),
        modifier = Modifier.testTag("confirm_tournament_registration_button"),
      ) {
        if (dialogBusy) {
          CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            color = Color.White,
            strokeWidth = 2.dp,
          )
        } else {
          Text("Submit Entry")
        }
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss, enabled = !dialogBusy) {
        Text("Cancel", color = TextSecondary)
      }
    },
  )
}

@Composable
private fun TeamInitialsCrest(
  teamName: String,
  sizeDp: androidx.compose.ui.unit.Dp = 52.dp,
) {
  val words =
    remember(teamName) {
      teamName
        .trim()
        .uppercase()
        .split(Regex("\\s+"))
        .filter { it.isNotBlank() }
        .take(3)
    }
  val displayText =
    when {
      words.isEmpty() -> "FC"
      words.size == 1 -> words.first().take(6)
      else -> words.joinToString("\n") { it.take(6) }
    }
  Box(
    modifier =
      Modifier.size(sizeDp)
        .clip(CircleShape)
        .border(1.5.dp, CrimsonRed, CircleShape)
        .background(ObsidianCard),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = displayText,
      style =
        MaterialTheme.typography.labelSmall.copy(
          fontSize = if (words.size >= 3) 8.5.sp else 10.sp,
          lineHeight = if (words.size >= 3) 9.5.sp else 11.5.sp,
          fontWeight = FontWeight.ExtraBold,
          letterSpacing = 0.3.sp,
        ),
      color = Color.White,
      textAlign = TextAlign.Center,
      maxLines = 3,
      modifier = Modifier.padding(4.dp),
    )
  }
}

@Composable
private fun FramelessChallengeFeedCard(
  challenge: Challenge,
  isHost: Boolean,
  playerAnchorLat: Double,
  playerAnchorLon: Double,
  nowMillis: Long,
  onAcceptClick: () -> Unit,
  onCancelClick: () -> Unit,
) {
  val distanceLabel =
    remember(challenge.latitude, challenge.longitude, playerAnchorLat, playerAnchorLon) {
      val lat = challenge.latitude
      val lon = challenge.longitude
      if (lat != null && lon != null && GambianFootballCatalog.hasValidCoordinates(lat, lon)) {
        val km = GambianFootballCatalog.haversineDistanceKmExact(playerAnchorLat, playerAnchorLon, lat, lon)
        GambianFootballCatalog.formatDistanceLabel(km)
      } else {
        null
      }
    }

  val kickoffText =
    remember(challenge.scheduledAtMillis, challenge.scheduleLabel, nowMillis) {
      if (challenge.scheduledAtMillis > 0L) {
        GambianSlotTimeHelper.formatChallengeKickoffLabelGmt(challenge.scheduledAtMillis, nowMillis)
      } else {
        challenge.scheduleLabel
      }
    }

  val feeRuleIcon =
    when (challenge.feeRule) {
      "split" -> Icons.Filled.Balance
      "host_pays" -> Icons.Filled.WorkspacePremium
      else -> Icons.Filled.Groups
    }

  val isAccepted = challenge.status == "accepted"

  Column(
    modifier =
      Modifier.fillMaxWidth()
        .background(ObsidianBlack)
        .clickable(enabled = !isHost && !isAccepted, onClick = onAcceptClick)
        .padding(horizontal = 16.dp, vertical = 14.dp)
        .testTag("challenge_card_${challenge.id}"),
  ) {
    // Header row: Red-ringed crest + Team wants a game / Accepted by <Team> + status pill
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.Top,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(
        modifier = Modifier.weight(1f),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        TeamInitialsCrest(teamName = challenge.hostTeamName, sizeDp = 52.dp)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text =
              buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = TextPrimary)) {
                  append(challenge.hostTeamName)
                }
                append("\n")
                if (isAccepted) {
                  val acceptedTeam = challenge.acceptedTeamName?.takeIf { it.isNotBlank() }
                  withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = EmeraldOpen)) {
                    append(if (acceptedTeam != null) "Accepted by $acceptedTeam" else "Challenge accepted")
                  }
                } else {
                  withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = TextPrimary)) {
                    append("wants a game")
                  }
                }
              },
            style = MaterialTheme.typography.titleMedium.copy(lineHeight = 20.sp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          Spacer(modifier = Modifier.height(3.dp))
          val metaParts =
            listOfNotNull(
              challenge.format.takeIf { it.isNotBlank() },
              challenge.area.takeIf { it.isNotBlank() },
              distanceLabel,
            )
          Text(
            text = metaParts.joinToString(", "),
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      Spacer(modifier = Modifier.width(8.dp))

      Surface(
        color = if (isAccepted) EmeraldOpen.copy(alpha = 0.14f) else CrimsonRed.copy(alpha = 0.08f),
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, if (isAccepted) EmeraldOpen else CrimsonRed),
      ) {
        Text(
          text = if (isAccepted) "Accepted" else "Challenge",
          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
          color = if (isAccepted) EmeraldOpen else CrimsonRed,
          modifier = Modifier.padding(horizontal = 11.dp, vertical = 4.dp),
        )
      }
    }

    Spacer(modifier = Modifier.height(12.dp))

    // 3-item detail strip matching mockup
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      // Kickoff date & time
      Row(
        modifier = Modifier.weight(1f),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          imageVector = Icons.Filled.CalendarToday,
          contentDescription = null,
          tint = TextSecondary,
          modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
          text = kickoffText,
          style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
          color = TextPrimary,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }

      // Turf or area + verified badge if verified turf
      Row(
        modifier = Modifier.weight(1.05f),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          imageVector = Icons.Filled.LocationOn,
          contentDescription = null,
          tint = TextSecondary,
          modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
          text = challenge.whereDisplayLabel(),
          style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
          color = TextPrimary,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f, fill = false),
        )
        if (challenge.whereType == "turf" && challenge.turfVerified) {
          Spacer(modifier = Modifier.width(4.dp))
          VerifiedBadge(tint = VerifiedTurfBlue, modifier = Modifier.size(14.dp))
        }
      }

      // Fee rule + price
      Row(
        modifier = Modifier.weight(1f),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          imageVector = feeRuleIcon,
          contentDescription = null,
          tint = TextSecondary,
          modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(5.dp))
        Column {
          Text(
            text = challenge.feeRuleLabel(),
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
            color = TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          if (challenge.whereType == "turf" && challenge.pitchPricePerHour != null) {
            Text(
              text = "Pitch fee: D${challenge.pitchPricePerHour}/hr",
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
              color = TextSecondary,
              maxLines = 1,
            )
          }
        }
      }
    }

    if (!isAccepted || !challenge.note.isNullOrBlank()) {
      Spacer(modifier = Modifier.height(10.dp))

      // Bottom row: optional note on left + Accept Challenge / Cancel CTA on right (hidden when accepted)
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        if (!challenge.note.isNullOrBlank()) {
          Text(
            text = challenge.note,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
            color = TextPrimary.copy(alpha = 0.88f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = if (isAccepted) 0.dp else 10.dp),
          )
        } else {
          Spacer(modifier = Modifier.weight(1f))
        }

        if (!isAccepted) {
          if (isHost) {
            OutlinedButton(
              onClick = onCancelClick,
              border = BorderStroke(1.dp, CrimsonRed.copy(alpha = 0.7f)),
              shape = RoundedCornerShape(50),
              contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
              modifier = Modifier.height(40.dp).testTag("cancel_open_challenge_${challenge.id}"),
            ) {
              Text(
                text = "Cancel challenge",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = CrimsonRed,
              )
            }
          } else {
            Button(
              onClick = onAcceptClick,
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = CrimsonRed,
                  contentColor = Color.White,
                ),
              shape = RoundedCornerShape(50),
              contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
              modifier = Modifier.height(40.dp).testTag("accept_challenge_button_${challenge.id}"),
            ) {
              Text(
                text = "Accept Challenge",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun CreateChallengeScreen(
  profile: PlayerProfile?,
  verifiedListings: List<TurfListing>,
  playerAnchorLat: Double,
  playerAnchorLon: Double,
  prefillTurfName: String?,
  prefillArea: String?,
  isBusy: Boolean,
  onBack: () -> Unit,
  onSubmit: (
    hostTeamName: String,
    hostCaptainName: String,
    hostPhone: String,
    format: String,
    whereType: String,
    selectedTurfId: String?,
    areaInput: String,
    scheduledAtMillis: Long,
    feeRule: String,
    note: String,
    onResult: (Result<String>) -> Unit,
  ) -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler(enabled = !isBusy, onBack = onBack)

  val defaultTeam =
    remember(profile?.favoriteTeamId) {
      GambianFootballCatalog.teams.firstOrNull { it.id == profile?.favoriteTeamId }?.name
        ?: GambianFootballCatalog.teams.first().name
    }

  val matchedPrefillTurf =
    remember(prefillTurfName, verifiedListings) {
      prefillTurfName?.let { name ->
        verifiedListings.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }
      }
    }

  var teamName by remember(defaultTeam) { mutableStateOf(defaultTeam) }
  val captainName = remember(profile?.displayName) { profile?.displayName?.ifBlank { "Captain" } ?: "Captain" }
  var format by remember { mutableStateOf("7-a-side") }
  var whereType by remember(matchedPrefillTurf, prefillTurfName, prefillArea) {
    mutableStateOf(
      if (matchedPrefillTurf != null || (prefillArea.isNullOrBlank() && prefillTurfName.isNullOrBlank())) {
        if (verifiedListings.isNotEmpty()) "turf" else "area"
      } else {
        "area"
      }
    )
  }
  var selectedTurfId by remember(matchedPrefillTurf, verifiedListings) {
    mutableStateOf(matchedPrefillTurf?.id ?: verifiedListings.firstOrNull()?.id)
  }
  var areaInput by remember(prefillArea, prefillTurfName, profile?.city) {
    mutableStateOf(
      prefillArea?.takeIf { it.isNotBlank() }
        ?: if (matchedPrefillTurf == null && !prefillTurfName.isNullOrBlank()) prefillTurfName
        else profile?.city?.ifBlank { "Serrekunda" } ?: "Serrekunda"
    )
  }

  val nowMillis = remember { ServerClock.nowMillis() }
  val dayOptions = remember(nowMillis) { GambianSlotTimeHelper.nextThirtyDaysGmt(nowMillis) }
  val defaultDateIso =
    remember(dayOptions, nowMillis) {
      dayOptions.firstOrNull { opt ->
        GambianSlotTimeHelper.challengeTimeOptionsForDateGmt(opt.isoDate, nowMillis).isNotEmpty()
      }?.isoDate ?: dayOptions.first().isoDate
    }

  var selectedDateIso by remember(defaultDateIso) { mutableStateOf(defaultDateIso) }
  val timeOptions =
    remember(selectedDateIso, nowMillis) {
      GambianSlotTimeHelper.challengeTimeOptionsForDateGmt(selectedDateIso, nowMillis)
    }
  var selectedTimeOption by remember(timeOptions) {
    mutableStateOf<ChallengeTimeOption?>(timeOptions.firstOrNull())
  }
  var showDateMenu by remember { mutableStateOf(false) }
  var showTimeMenu by remember { mutableStateOf(false) }

  var feeRule by remember { mutableStateOf("loser_pays") }
  var captainPhone by remember(profile?.contactPhone) { mutableStateOf(profile?.contactPhone.orEmpty()) }
  var note by remember { mutableStateOf("") }
  var localError by remember { mutableStateOf<String?>(null) }
  var isSubmitting by remember { mutableStateOf(false) }
  val submitBusy = isBusy || isSubmitting

  val selectedDayOption = dayOptions.firstOrNull { it.isoDate == selectedDateIso } ?: dayOptions.first()

  Column(
    modifier =
      modifier
        .fillMaxSize()
        .background(ObsidianBlack)
        .statusBarsPadding()
        .navigationBarsPadding()
        .imePadding(),
  ) {
    // Top App Bar
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(
        onClick = { if (!submitBusy) onBack() },
        modifier = Modifier.testTag("create_challenge_back_button"),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Filled.ArrowBack,
          contentDescription = "Back",
          tint = TextPrimary,
        )
      }
      Spacer(modifier = Modifier.width(4.dp))
      Text(
        text = "Create Challenge",
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        color = TextPrimary,
      )
    }

    Column(
      modifier =
        Modifier.weight(1f)
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 16.dp, vertical = 6.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      // Team Header (crest + editable Team Name + Captain label)
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        TeamInitialsCrest(teamName = teamName, sizeDp = 62.dp)
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
          OutlinedTextField(
            value = teamName,
            onValueChange = {
              teamName = it
              localError = null
            },
            label = { Text("Your Team Name") },
            singleLine = true,
            colors =
              OutlinedTextFieldDefaults.colors(
                focusedBorderColor = CrimsonRed,
                unfocusedBorderColor = ObsidianBorder,
                focusedContainerColor = ObsidianCard,
                unfocusedContainerColor = ObsidianCard,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
              ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().testTag("challenge_team_input"),
          )
          Spacer(modifier = Modifier.height(4.dp))
          Text(
            text = "Captain: $captainName",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
          )
        }
      }

      // Pitch Format
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = "Pitch Format",
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
          color = TextPrimary,
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          listOf("5-a-side", "7-a-side", "11-a-side").forEach { option ->
            val selected = format == option
            Surface(
              color = if (selected) CrimsonRed else ObsidianCard,
              shape = RoundedCornerShape(50),
              border = BorderStroke(1.dp, if (selected) CrimsonGlow else ObsidianBorder),
              modifier =
                Modifier.weight(1f)
                  .clip(RoundedCornerShape(50))
                  .clickable { format = option }
                  .testTag("challenge_format_$option"),
            ) {
              Text(
                text = option,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = if (selected) Color.White else TextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(vertical = 10.dp),
              )
            }
          }
        }
      }

      // Where? Pick a turf | Type an area
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          text = "Where?",
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
          color = TextPrimary,
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          WhereTogglePill(
            label = "Pick a turf",
            selected = whereType == "turf",
            iconTint = if (whereType == "turf") Color.White else TextSecondary,
            onClick = {
              whereType = "turf"
              localError = null
              if (selectedTurfId == null) selectedTurfId = verifiedListings.firstOrNull()?.id
            },
            modifier = Modifier.weight(1f).testTag("challenge_where_turf"),
          )
          WhereTogglePill(
            label = "Type an area",
            selected = whereType == "area",
            iconTint = if (whereType == "area") Color.White else TextSecondary,
            onClick = {
              whereType = "area"
              localError = null
            },
            modifier = Modifier.weight(1f).testTag("challenge_where_area"),
          )
        }

        if (whereType == "turf") {
          if (verifiedListings.isEmpty()) {
            Surface(
              color = ObsidianCard,
              shape = RoundedCornerShape(14.dp),
              border = BorderStroke(1.dp, ObsidianBorder),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                text = "No verified turfs available yet. Switch to Type an area instead.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                modifier = Modifier.padding(14.dp),
              )
            }
          } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              verifiedListings.forEach { turf ->
                val isSelected = selectedTurfId == turf.id
                val distLabel =
                  if (turf.hasValidCoordinates()) {
                    val km =
                      GambianFootballCatalog.haversineDistanceKmExact(
                        playerAnchorLat,
                        playerAnchorLon,
                        turf.latitude,
                        turf.longitude,
                      )
                    GambianFootballCatalog.formatDistanceLabel(km)
                  } else {
                    "Gambia"
                  }
                val thumbUri = turf.logoUrl.takeIf { it.isNotBlank() } ?: turf.photos.firstOrNull()
                val thumbBitmap =
                  remember(thumbUri) {
                    thumbUri?.let { TurfPhotoCompressor.decodeDataUriToImageBitmap(it) }
                  }
                Surface(
                  color = ObsidianCard,
                  shape = RoundedCornerShape(16.dp),
                  border =
                    BorderStroke(
                      if (isSelected) 1.5.dp else 1.dp,
                      if (isSelected) CrimsonRed else ObsidianBorder,
                    ),
                  modifier =
                    Modifier.fillMaxWidth()
                      .clip(RoundedCornerShape(16.dp))
                      .clickable {
                        selectedTurfId = turf.id
                        localError = null
                      }
                      .testTag("challenge_turf_option_${turf.id}"),
                ) {
                  Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Box(
                      modifier =
                        Modifier.size(44.dp)
                          .clip(CircleShape)
                          .border(1.dp, if (isSelected) CrimsonRed else ObsidianBorder, CircleShape)
                          .background(ObsidianCardElevated),
                    ) {
                      if (thumbBitmap != null) {
                        Image(
                          bitmap = thumbBitmap,
                          contentDescription = turf.name,
                          contentScale = ContentScale.Crop,
                          modifier = Modifier.fillMaxSize().clip(CircleShape),
                        )
                      } else {
                        Image(
                          painter = painterResource(id = R.drawable.img_turf_night),
                          contentDescription = turf.name,
                          contentScale = ContentScale.Crop,
                          modifier = Modifier.fillMaxSize().clip(CircleShape),
                        )
                      }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                      Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                          text = turf.name,
                          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                          color = TextPrimary,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                          modifier = Modifier.weight(1f, fill = false),
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        VerifiedBadge(tint = VerifiedTurfBlue, modifier = Modifier.size(14.dp))
                      }
                      Text(
                        text = "${turf.area} • $distLabel • D${turf.pricePerHour}/hr",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        color = TextSecondary,
                      )
                    }
                    if (isSelected) {
                      Box(
                        modifier =
                          Modifier.size(24.dp).clip(CircleShape).background(CrimsonRed),
                        contentAlignment = Alignment.Center,
                      ) {
                        Icon(
                          imageVector = Icons.Filled.Check,
                          contentDescription = "Selected",
                          tint = Color.White,
                          modifier = Modifier.size(15.dp),
                        )
                      }
                    }
                  }
                }
              }
            }
          }
        } else {
          OutlinedTextField(
            value = areaInput,
            onValueChange = {
              areaInput = it
              localError = null
            },
            label = { Text("Area or Community Pitch") },
            placeholder = { Text("e.g. Serrekunda, Banjul, Bakau", color = TextMuted) },
            singleLine = true,
            leadingIcon = {
              Icon(imageVector = Icons.Filled.LocationOn, contentDescription = null, tint = CrimsonRed)
            },
            colors =
              OutlinedTextFieldDefaults.colors(
                focusedBorderColor = CrimsonRed,
                unfocusedBorderColor = ObsidianBorder,
                focusedContainerColor = ObsidianCard,
                unfocusedContainerColor = ObsidianCard,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
              ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().testTag("challenge_area_input"),
          )
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            GambianFootballCatalog.cities.forEach { city ->
              val picked = areaInput.equals(city, ignoreCase = true)
              Surface(
                color = if (picked) CrimsonRed.copy(alpha = 0.18f) else ObsidianCard,
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, if (picked) CrimsonRed else ObsidianBorder),
                modifier = Modifier.clip(RoundedCornerShape(50)).clickable { areaInput = city },
              ) {
                Text(
                  text = city,
                  style = MaterialTheme.typography.labelSmall,
                  color = if (picked) TextPrimary else TextSecondary,
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
              }
            }
          }
        }
      }

      // Date & Time (GMT within 30 days)
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "Date & Time",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = TextPrimary,
          )
          Text(
            text = "GMT • Next 30 days",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
          )
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          // Date selector
          Box(modifier = Modifier.weight(1f)) {
            Surface(
              color = ObsidianCard,
              shape = RoundedCornerShape(14.dp),
              border = BorderStroke(1.dp, ObsidianBorder),
              modifier =
                Modifier.fillMaxWidth()
                  .clip(RoundedCornerShape(14.dp))
                  .clickable { showDateMenu = true }
                  .testTag("challenge_date_selector"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  modifier = Modifier.weight(1f),
                ) {
                  Icon(
                    imageVector = Icons.Filled.CalendarToday,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(16.dp),
                  )
                  Spacer(modifier = Modifier.width(8.dp))
                  Text(
                    text =
                      if (selectedDayOption.primaryLabel in listOf("Today", "Tomorrow")) {
                        selectedDayOption.primaryLabel
                      } else {
                        "${selectedDayOption.primaryLabel}, ${selectedDayOption.secondaryLabel}"
                      },
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
                Icon(
                  imageVector = Icons.Filled.KeyboardArrowDown,
                  contentDescription = "Choose date",
                  tint = TextSecondary,
                  modifier = Modifier.size(18.dp),
                )
              }
            }
            DropdownMenu(
              expanded = showDateMenu,
              onDismissRequest = { showDateMenu = false },
              containerColor = ObsidianCardElevated,
            ) {
              dayOptions.forEach { dayOpt ->
                val validTimes =
                  GambianSlotTimeHelper.challengeTimeOptionsForDateGmt(dayOpt.isoDate, nowMillis)
                if (validTimes.isNotEmpty()) {
                  DropdownMenuItem(
                    text = {
                      Text(
                        text = "${dayOpt.primaryLabel} • ${dayOpt.secondaryLabel}",
                        color = TextPrimary,
                      )
                    },
                    onClick = {
                      selectedDateIso = dayOpt.isoDate
                      showDateMenu = false
                      localError = null
                    },
                  )
                }
              }
            }
          }

          // Time selector
          Box(modifier = Modifier.weight(1f)) {
            Surface(
              color = ObsidianCard,
              shape = RoundedCornerShape(14.dp),
              border = BorderStroke(1.dp, ObsidianBorder),
              modifier =
                Modifier.fillMaxWidth()
                  .clip(RoundedCornerShape(14.dp))
                  .clickable { showTimeMenu = true }
                  .testTag("challenge_time_selector"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  modifier = Modifier.weight(1f),
                ) {
                  Icon(
                    imageVector = Icons.Filled.Schedule,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(16.dp),
                  )
                  Spacer(modifier = Modifier.width(8.dp))
                  Text(
                    text = selectedTimeOption?.label12 ?: "Select Time",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
                Icon(
                  imageVector = Icons.Filled.KeyboardArrowDown,
                  contentDescription = "Choose time",
                  tint = TextSecondary,
                  modifier = Modifier.size(18.dp),
                )
              }
            }
            DropdownMenu(
              expanded = showTimeMenu,
              onDismissRequest = { showTimeMenu = false },
              containerColor = ObsidianCardElevated,
            ) {
              timeOptions.forEach { tOpt ->
                DropdownMenuItem(
                  text = { Text(text = "${tOpt.label12} GMT", color = TextPrimary) },
                  onClick = {
                    selectedTimeOption = tOpt
                    showTimeMenu = false
                    localError = null
                  },
                )
              }
            }
          }
        }
      }

      // Pitch Fee Rule (3 cards side by side)
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = "Pitch Fee Rule",
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
          color = TextPrimary,
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          FeeRuleCard(
            label = "Loser pays\nthe pitch",
            icon = Icons.Filled.Groups,
            selected = feeRule == "loser_pays",
            onClick = { feeRule = "loser_pays" },
            modifier = Modifier.weight(1f).testTag("fee_rule_loser_pays"),
          )
          FeeRuleCard(
            label = "Split the\npitch",
            icon = Icons.Filled.Balance,
            selected = feeRule == "split",
            onClick = { feeRule = "split" },
            modifier = Modifier.weight(1f).testTag("fee_rule_split"),
          )
          FeeRuleCard(
            label = "Host pays",
            icon = Icons.Filled.WorkspacePremium,
            selected = feeRule == "host_pays",
            onClick = { feeRule = "host_pays" },
            modifier = Modifier.weight(1f).testTag("fee_rule_host_pays"),
          )
        }
      }

      // Captain Phone Number
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          text = "Captain Phone Number",
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
          color = TextPrimary,
        )
        OutlinedTextField(
          value = captainPhone,
          onValueChange = {
            captainPhone = it
            localError = null
          },
          placeholder = { Text("+220 7771234", color = TextMuted) },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
          leadingIcon = {
            Icon(imageVector = Icons.Filled.Phone, contentDescription = null, tint = TextSecondary)
          },
          colors =
            OutlinedTextFieldDefaults.colors(
              focusedBorderColor = CrimsonRed,
              unfocusedBorderColor = ObsidianBorder,
              focusedContainerColor = ObsidianCard,
              unfocusedContainerColor = ObsidianCard,
              focusedTextColor = TextPrimary,
              unfocusedTextColor = TextPrimary,
            ),
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.fillMaxWidth().testTag("challenge_phone_input"),
        )
        Text(
          text = "Only shared with the team that accepts",
          style = MaterialTheme.typography.labelSmall,
          color = TextSecondary,
        )
      }

      // Note (Optional)
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          text = "Note (Optional)",
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
          color = TextPrimary,
        )
        OutlinedTextField(
          value = note,
          onValueChange = {
            if (it.length <= 240) note = it
            localError = null
          },
          placeholder = { Text("Add a note...", color = TextMuted) },
          maxLines = 3,
          leadingIcon = {
            Icon(imageVector = Icons.Filled.Notes, contentDescription = null, tint = TextSecondary)
          },
          colors =
            OutlinedTextFieldDefaults.colors(
              focusedBorderColor = CrimsonRed,
              unfocusedBorderColor = ObsidianBorder,
              focusedContainerColor = ObsidianCard,
              unfocusedContainerColor = ObsidianCard,
              focusedTextColor = TextPrimary,
              unfocusedTextColor = TextPrimary,
            ),
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.fillMaxWidth().testTag("challenge_note_input"),
        )
      }

      if (!localError.isNullOrBlank()) {
        Text(
          text = localError.orEmpty(),
          style = MaterialTheme.typography.bodySmall,
          color = Color(0xFFFCA5A5),
          modifier = Modifier.fillMaxWidth().testTag("create_challenge_error_text"),
        )
      }

      Spacer(modifier = Modifier.height(6.dp))
    }

    // Bottom Post Challenge Button
    Box(
      modifier =
        Modifier.fillMaxWidth()
          .background(ObsidianBlack)
          .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
      Button(
        enabled = !submitBusy,
        onClick = {
          val chosenTime = selectedTimeOption
          val currentNow = ServerClock.nowMillis()
          when {
            teamName.trim().length < 2 -> localError = "Enter your team name."
            whereType == "turf" && selectedTurfId.isNullOrBlank() ->
              localError = "Pick a verified turf or switch to Type an area."
            whereType == "area" && areaInput.trim().length < 2 ->
              localError = "Enter the area where you want to play."
            chosenTime == null || chosenTime.epochMillis <= currentNow + 30_000L ->
              localError = AppErrorMapper.MSG_CHALLENGE_TIME_PASSED
            chosenTime.epochMillis >
              currentNow + GambianSlotTimeHelper.MAX_CHALLENGE_HORIZON_MILLIS - 30_000L ->
              localError = AppErrorMapper.MSG_CHALLENGE_POST_WINDOW
            captainPhone.trim().length < 4 ->
              localError = "Enter your captain phone number."
            else -> {
              localError = null
              isSubmitting = true
              onSubmit(
                teamName.trim(),
                captainName.trim(),
                captainPhone.trim(),
                format,
                whereType,
                if (whereType == "turf") selectedTurfId else null,
                areaInput.trim(),
                chosenTime.epochMillis,
                feeRule,
                note.trim(),
              ) { res ->
                isSubmitting = false
                if (res.isFailure) {
                  localError =
                    AppErrorMapper.toUserMessage(
                      error = res.exceptionOrNull(),
                      logTag = "CreateChallenge",
                      context = "createChallenge",
                    )
                }
              }
            }
          }
        },
        colors =
          ButtonDefaults.buttonColors(
            containerColor = CrimsonRed,
            contentColor = Color.White,
          ),
        shape = RoundedCornerShape(50),
        modifier = Modifier.fillMaxWidth().height(50.dp).testTag("submit_challenge_button"),
      ) {
        if (submitBusy) {
          CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            color = Color.White,
            strokeWidth = 2.dp,
          )
        } else {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.Send,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = "Post Challenge",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
          )
        }
      }
    }
  }
}

@Composable
private fun WhereTogglePill(
  label: String,
  selected: Boolean,
  iconTint: Color,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = if (selected) CrimsonRed else ObsidianCard,
    shape = RoundedCornerShape(14.dp),
    border = BorderStroke(1.dp, if (selected) CrimsonGlow else ObsidianBorder),
    modifier = modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.Center,
    ) {
      Icon(
        imageVector = Icons.Filled.LocationOn,
        contentDescription = null,
        tint = iconTint,
        modifier = Modifier.size(16.dp),
      )
      Spacer(modifier = Modifier.width(6.dp))
      Text(
        text = label,
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
        color = if (selected) Color.White else TextSecondary,
      )
    }
  }
}

@Composable
private fun FeeRuleCard(
  label: String,
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = ObsidianCard,
    shape = RoundedCornerShape(14.dp),
    border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) CrimsonRed else ObsidianBorder),
    modifier = modifier.height(92.dp).clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick),
  ) {
    Box(modifier = Modifier.fillMaxSize().padding(10.dp)) {
      if (selected) {
        Box(
          modifier =
            Modifier.size(8.dp)
              .clip(CircleShape)
              .background(CrimsonRed)
              .align(Alignment.TopStart),
        )
      }
      Column(
        modifier = Modifier.align(Alignment.Center),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = TextPrimary,
          modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
          text = label,
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
          color = TextPrimary,
          textAlign = TextAlign.Center,
          lineHeight = 14.sp,
        )
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AcceptChallengeBottomSheet(
  challenge: Challenge,
  profile: PlayerProfile?,
  nowMillis: Long,
  isBusy: Boolean,
  onDismiss: () -> Unit,
  onConfirmAccept: (
    acceptedTeamName: String,
    acceptedCaptainName: String,
    acceptedPhone: String,
    onResult: (Result<Unit>) -> Unit,
  ) -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val defaultTeam =
    remember(profile?.favoriteTeamId) {
      GambianFootballCatalog.teams.firstOrNull { it.id == profile?.favoriteTeamId }?.name
        ?: GambianFootballCatalog.teams.first().name
    }
  val captainName = remember(profile?.displayName) { profile?.displayName?.ifBlank { "Captain" } ?: "Captain" }
  var teamName by remember(defaultTeam) { mutableStateOf(defaultTeam) }
  var phone by remember(profile?.contactPhone) { mutableStateOf(profile?.contactPhone.orEmpty()) }
  var localError by remember { mutableStateOf<String?>(null) }
  var isSubmitting by remember(challenge.id) { mutableStateOf(false) }
  val sheetBusy = isBusy || isSubmitting

  ModalBottomSheet(
    onDismissRequest = { if (!sheetBusy) onDismiss() },
    sheetState = sheetState,
    containerColor = ObsidianCardElevated,
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(
        text = "Accept this challenge?",
        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
        color = TextPrimary,
        textAlign = TextAlign.Center,
      )

      TeamInitialsCrest(teamName = challenge.hostTeamName, sizeDp = 64.dp)

      Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
          text = challenge.hostTeamName,
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
          color = TextPrimary,
        )
        Text(
          text = "wants a game",
          style = MaterialTheme.typography.bodySmall,
          color = TextSecondary,
        )
      }

      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        SheetDetailRow(
          icon = Icons.Filled.SportsSoccer,
          text = "Format: ${challenge.format}",
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Filled.LocationOn,
            contentDescription = null,
            tint = TextSecondary,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(10.dp))
          Text(
            text =
              if (challenge.whereType == "turf") "Turf: ${challenge.whereDisplayLabel()}"
              else "Area: ${challenge.area}",
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary,
          )
          if (challenge.whereType == "turf" && challenge.turfVerified) {
            Spacer(modifier = Modifier.width(6.dp))
            VerifiedBadge(tint = VerifiedTurfBlue, modifier = Modifier.size(15.dp))
          }
        }
        SheetDetailRow(
          icon = Icons.Filled.CalendarToday,
          text =
            "Date: ${
              if (challenge.scheduledAtMillis > 0L) {
                GambianSlotTimeHelper.formatChallengeKickoffLabelGmt(challenge.scheduledAtMillis, nowMillis)
              } else {
                challenge.scheduleLabel
              }
            }",
        )
        SheetDetailRow(
          icon = Icons.Filled.Payments,
          text =
            if (challenge.whereType == "turf" && challenge.pitchPricePerHour != null) {
              "Pitch Fee: D${challenge.pitchPricePerHour}/hr • ${challenge.feeRuleLabel()}"
            } else {
              "Pitch Fee: ${challenge.feeRuleLabel()}"
            },
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          imageVector = Icons.Filled.Handshake,
          contentDescription = null,
          tint = GoldTrophy,
          modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = "Are you sure you want to accept this challenge?",
          style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
          color = TextPrimary,
        )
      }

      OutlinedTextField(
        value = teamName,
        onValueChange = {
          teamName = it
          localError = null
        },
        label = { Text("Your Team Name") },
        singleLine = true,
        colors =
          OutlinedTextFieldDefaults.colors(
            focusedBorderColor = CrimsonRed,
            unfocusedBorderColor = ObsidianBorder,
            focusedContainerColor = ObsidianCard,
            unfocusedContainerColor = ObsidianCard,
            focusedTextColor = TextPrimary,
            unfocusedTextColor = TextPrimary,
          ),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().testTag("accept_challenge_team_input"),
      )

      OutlinedTextField(
        value = phone,
        onValueChange = {
          phone = it
          localError = null
        },
        label = { Text("Your Phone Number") },
        placeholder = { Text("+220 7771234", color = TextMuted) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
        colors =
          OutlinedTextFieldDefaults.colors(
            focusedBorderColor = CrimsonRed,
            unfocusedBorderColor = ObsidianBorder,
            focusedContainerColor = ObsidianCard,
            unfocusedContainerColor = ObsidianCard,
            focusedTextColor = TextPrimary,
            unfocusedTextColor = TextPrimary,
          ),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().testTag("accept_challenge_phone_input"),
      )

      Text(
        text = "The turf isn't booked automatically. Contact ${challenge.hostTeamName} after accepting to confirm booking.",
        style = MaterialTheme.typography.labelSmall,
        color = TextSecondary,
        textAlign = TextAlign.Center,
      )

      if (!localError.isNullOrBlank()) {
        Text(
          text = localError.orEmpty(),
          style = MaterialTheme.typography.bodySmall,
          color = Color(0xFFFCA5A5),
          textAlign = TextAlign.Center,
          modifier = Modifier.fillMaxWidth().testTag("accept_challenge_error_text"),
        )
      }

      Button(
        enabled = !sheetBusy,
        onClick = {
          when {
            challenge.scheduledAtMillis <= ServerClock.nowMillis() ->
              localError = AppErrorMapper.MSG_CHALLENGE_TIME_PASSED
            teamName.trim().length < 2 -> localError = "Enter your team name."
            phone.trim().length < 4 -> localError = "Enter your phone number so the host can reach you."
            else -> {
              localError = null
              isSubmitting = true
              onConfirmAccept(teamName.trim(), captainName, phone.trim()) { res ->
                isSubmitting = false
                if (res.isFailure) {
                  localError =
                    AppErrorMapper.toUserMessage(
                      error = res.exceptionOrNull(),
                      logTag = "AcceptChallenge",
                      context = "acceptChallenge",
                    )
                }
              }
            }
          }
        },
        colors =
          ButtonDefaults.buttonColors(
            containerColor = CrimsonRed,
            contentColor = Color.White,
          ),
        shape = RoundedCornerShape(50),
        modifier = Modifier.fillMaxWidth().height(50.dp).testTag("confirm_accept_challenge_button"),
      ) {
        if (sheetBusy) {
          CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            color = Color.White,
            strokeWidth = 2.dp,
          )
        } else {
          Text(
            text = "Accept Challenge",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
          )
        }
      }

      OutlinedButton(
        enabled = !sheetBusy,
        onClick = onDismiss,
        border = BorderStroke(1.dp, ObsidianBorder),
        shape = RoundedCornerShape(50),
        modifier = Modifier.fillMaxWidth().height(48.dp),
      ) {
        Text(
          text = "Cancel",
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
          color = TextPrimary,
        )
      }
    }
  }
}

@Composable
private fun SheetDetailRow(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  text: String,
) {
  Row(verticalAlignment = Alignment.CenterVertically) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = TextSecondary,
      modifier = Modifier.size(18.dp),
    )
    Spacer(modifier = Modifier.width(10.dp))
    Text(
      text = text,
      style = MaterialTheme.typography.bodyMedium,
      color = TextPrimary,
    )
  }
}
