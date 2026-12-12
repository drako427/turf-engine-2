package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.catalog.ActiveSlotSession
import com.example.data.catalog.ComputedRouteData
import com.example.data.catalog.GambianFootballCatalog
import com.example.data.catalog.GambianSlotTimeHelper
import com.example.data.catalog.GeoPoint
import com.example.data.catalog.RouteProgressSnapshot
import com.example.data.catalog.RouteTrackingEngine
import com.example.data.catalog.RouteTravelMode
import com.example.data.catalog.ServerClock
import com.example.data.model.Challenge
import com.example.data.model.ChallengeContact
import com.example.data.model.FootballTeam
import com.example.data.model.OsmPitch
import com.example.data.model.OsmPlaceSuggestion
import com.example.data.model.PlayerFavorite
import com.example.data.model.PlayerProfile
import com.example.data.model.TeamTournamentRegistration
import com.example.data.model.Tournament
import com.example.data.model.TournamentMatch
import com.example.data.model.TournamentRegistration
import com.example.data.model.TurfBooking
import com.example.data.model.TurfDaySchedule
import com.example.data.model.TurfListing
import com.example.data.model.TurfOpeningHours
import com.example.data.model.TurfSlot
import com.example.data.model.TurfTournament
import com.example.data.model.TurfVenue
import com.example.data.model.TurfVenueBooking
import com.example.data.remote.AppErrorMapper
import com.example.data.remote.OpenRouteService
import com.example.data.remote.OpenStreetMapService
import com.example.data.repository.FootballHubRepository
import com.example.ui.components.MapTileConfig
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface UiState<out T> {
  data object Loading : UiState<Nothing>

  data class Success<T>(val data: T) : UiState<T>

  data class Error(val message: String) : UiState<Nothing>
}

data class MapCameraTarget(
  val latitude: Double,
  val longitude: Double,
  val zoom: Double,
  val nonce: Long = System.nanoTime(),
)

data class OsmMapState(
  val osmPitches: List<OsmPitch> = emptyList(),
  val isLoadingPitches: Boolean = false,
  val osmErrorNote: String? = null,
  val placeSuggestions: List<OsmPlaceSuggestion> = emptyList(),
  val isSearchingPlaces: Boolean = false,
  val selectedOsmPitchId: String? = null,
  val playerAnchorLat: Double = GambianFootballCatalog.DEFAULT_GAMBIA_CENTER.latitude,
  val playerAnchorLon: Double = GambianFootballCatalog.DEFAULT_GAMBIA_CENTER.longitude,
  val playerAnchorLabel: String = "Serrekunda / Banjul",
  val usingLiveGps: Boolean = false,
  val cameraTarget: MapCameraTarget? = null,
)

data class FootballHubUiControls(
  val selectedCity: String = "Banjul",
  val searchQuery: String = "",
  val selectedMapFilter: String = "All Turfs",
  val selectedTurfId: String = "",
  val selectedTournamentTab: String = "Open",
  val selectedFeedFilter: String = "All", // All | Tournaments | Challenges
  val selectedTeamId: String = GambianFootballCatalog.teams.first().id,
  val openCreateChallengeRequested: Boolean = false,
  val prefillChallengeTurfName: String? = null,
  val prefillChallengeArea: String? = null,
  val isActionBusy: Boolean = false,
  val statusMessage: String? = null,
  val codeRejectedAtOnboarding: Boolean = false,
)

data class ActiveMapRouteState(
  val selectedMode: RouteTravelMode = RouteTravelMode.WALK,
  val route: ComputedRouteData? = null,
  val progress: RouteProgressSnapshot? = null,
  val isLoading: Boolean = false,
  val fitNonce: Long = 0L,
  val statusTurfId: String? = null,
  val statusMessage: String? = null,
  val arrivedBannerVisible: Boolean = false,
  val lastRecalculatedAtMillis: Long? = null,
)

class FootballHubViewModel(
  private val repository: FootballHubRepository,
  private val currentUserId: String,
  private val isOwnerEntryMode: Boolean = false,
) : ViewModel() {

  private val _controls = MutableStateFlow(FootballHubUiControls())
  val controls: StateFlow<FootballHubUiControls> = _controls.asStateFlow()

  private val _osmState = MutableStateFlow(OsmMapState())
  val osmState: StateFlow<OsmMapState> = _osmState.asStateFlow()

  private val _routeState = MutableStateFlow(ActiveMapRouteState())
  val routeState: StateFlow<ActiveMapRouteState> = _routeState.asStateFlow()

  private val _liveGoalHistory = MutableStateFlow<Map<String, List<Pair<Int, Int>>>>(emptyMap())
  val liveGoalHistory: StateFlow<Map<String, List<Pair<Int, Int>>>> = _liveGoalHistory.asStateFlow()

  private val _optimisticLiveScores = MutableStateFlow<Map<String, Pair<Int, Int>>>(emptyMap())
  val optimisticLiveScores: StateFlow<Map<String, Pair<Int, Int>>> = _optimisticLiveScores.asStateFlow()

  private val liveScoreMutex = Mutex()
  private val liveInFlightCounts = mutableMapOf<String, Int>()
  private val lastKnownLiveScores = mutableMapOf<String, Pair<Int, Int>>()

  private var placeSearchJob: Job? = null
  private var overpassJob: Job? = null
  private var routeRequestJob: Job? = null

  val profileState: StateFlow<UiState<PlayerProfile?>> =
    repository
      .observePlayerProfile(currentUserId)
      .map<PlayerProfile?, UiState<PlayerProfile?>> { profile ->
        if (profile != null && profile.city.isNotBlank() && !_osmState.value.usingLiveGps) {
          val areaPoint = GambianFootballCatalog.resolveAreaPoint(profile.city)
          _osmState.update { state ->
            if (state.playerAnchorLabel == profile.city) state
            else {
              state.copy(
                playerAnchorLat = areaPoint.latitude,
                playerAnchorLon = areaPoint.longitude,
                playerAnchorLabel = profile.city,
              )
            }
          }
        }
        UiState.Success(profile)
      }
      .catch { error -> emit(UiState.Error(unwrapFirestoreMessage(error, "Failed to load profile"))) }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

  val bookingsState: StateFlow<UiState<List<TurfBooking>>> =
    repository
      .observeBookings(currentUserId)
      .map<List<TurfBooking>, UiState<List<TurfBooking>>> { UiState.Success(it) }
      .catch { error -> emit(UiState.Error(unwrapFirestoreMessage(error, "Failed to load bookings"))) }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

  val registrationsState: StateFlow<UiState<List<TournamentRegistration>>> =
    repository
      .observeRegistrations(currentUserId)
      .map<List<TournamentRegistration>, UiState<List<TournamentRegistration>>> {
        UiState.Success(it)
      }
      .catch { error ->
        emit(UiState.Error(unwrapFirestoreMessage(error, "Failed to load registrations")))
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

  private val _homeTodaySchedulesCache = MutableStateFlow<Map<String, TurfDaySchedule?>>(emptyMap())
  val homeTodaySchedulesCache: StateFlow<Map<String, TurfDaySchedule?>> = _homeTodaySchedulesCache.asStateFlow()

  private val _isHomeRefreshing = MutableStateFlow(false)
  val isHomeRefreshing: StateFlow<Boolean> = _isHomeRefreshing.asStateFlow()

  private val _homeRefreshNonce = MutableStateFlow(0L)
  val homeRefreshNonce: StateFlow<Long> = _homeRefreshNonce.asStateFlow()

  @OptIn(ExperimentalCoroutinesApi::class)
  val openChallengesState: StateFlow<UiState<List<Challenge>>> =
    _homeRefreshNonce
      .flatMapLatest { repository.observeOpenChallenges(currentUserId) }
      .map<List<Challenge>, UiState<List<Challenge>>> { UiState.Success(it) }
      .catch { error ->
        emit(UiState.Error(unwrapFirestoreMessage(error, "Failed to load challenges")))
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

  val myPostedChallengesState: StateFlow<UiState<List<Challenge>>> =
    repository
      .observeMyPostedChallenges(currentUserId)
      .map<List<Challenge>, UiState<List<Challenge>>> { UiState.Success(it) }
      .catch { error ->
        emit(UiState.Error(unwrapFirestoreMessage(error, "Failed to load your posted challenges")))
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

  val myAcceptedChallengesState: StateFlow<UiState<List<Challenge>>> =
    repository
      .observeMyAcceptedChallenges(currentUserId)
      .map<List<Challenge>, UiState<List<Challenge>>> { UiState.Success(it) }
      .catch { error ->
        emit(UiState.Error(unwrapFirestoreMessage(error, "Failed to load accepted challenges")))
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

  val favoritesState: StateFlow<UiState<List<PlayerFavorite>>> =
    repository
      .observeFavorites(currentUserId)
      .map<List<PlayerFavorite>, UiState<List<PlayerFavorite>>> { UiState.Success(it) }
      .catch { error -> emit(UiState.Error(unwrapFirestoreMessage(error, "Failed to load favorites"))) }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

  // Single shared Firestore listener for verified turfs reused across Home feed and Play Map
  @OptIn(ExperimentalCoroutinesApi::class)
  val homeVerifiedListingsState: StateFlow<UiState<List<TurfListing>>> =
    _homeRefreshNonce
      .flatMapLatest { repository.observeVerifiedTurfListings() }
      .map<List<TurfListing>, UiState<List<TurfListing>>> { listings ->
        UiState.Success(
          listings
            .filter { it.verificationStatus == "verified" }
            .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
        )
      }
      .catch { error ->
        emit(UiState.Error(unwrapFirestoreMessage(error, "Failed to load verified turfs")))
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

  val remoteVerifiedTurfIds: StateFlow<Set<String>> =
    homeVerifiedListingsState
      .map { state -> (state as? UiState.Success)?.data?.map { it.id }?.toSet().orEmpty() }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptySet())

  val mapVerifiedListings: StateFlow<List<TurfListing>> =
    homeVerifiedListingsState
      .map { state ->
        (state as? UiState.Success)?.data
          ?.filter { it.verificationStatus == "verified" && it.hasValidCoordinates() }
          .orEmpty()
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

  val ownerTurfsState: StateFlow<UiState<List<TurfListing>>> =
    repository
      .observeOwnerTurfs(currentUserId)
      .map<List<TurfListing>, UiState<List<TurfListing>>> { UiState.Success(it) }
      .catch { error ->
        emit(UiState.Error(unwrapFirestoreMessage(error, "Failed to load owner turfs")))
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

  private val _selectedOwnerDateIso = MutableStateFlow(GambianSlotTimeHelper.todayIsoDateGmt())
  val selectedOwnerDateIso: StateFlow<String> = _selectedOwnerDateIso.asStateFlow()

  private val verifiedOwnerTurfIdFlow: Flow<String?> =
    ownerTurfsState
      .map { state ->
        (state as? UiState.Success)?.data?.firstOrNull { it.verificationStatus == "verified" }?.id
      }
      .distinctUntilChanged()

  @OptIn(ExperimentalCoroutinesApi::class)
  val ownerTodaySchedule: StateFlow<TurfDaySchedule?> =
    verifiedOwnerTurfIdFlow
      .flatMapLatest { turfId ->
        if (turfId == null) flowOf(null)
        else {
          repository
            .observeDaySchedule(turfId, GambianSlotTimeHelper.todayIsoDateGmt())
            .catch { emit(null) }
        }
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

  @OptIn(ExperimentalCoroutinesApi::class)
  val ownerSelectedDateScheduleState: StateFlow<UiState<TurfDaySchedule?>> =
    combine(verifiedOwnerTurfIdFlow, _selectedOwnerDateIso) { turfId, dateIso -> turfId to dateIso }
      .flatMapLatest { (turfId, dateIso) ->
        if (turfId == null) {
          flowOf(UiState.Success(null))
        } else {
          repository
            .observeDaySchedule(turfId, dateIso)
            .map<TurfDaySchedule?, UiState<TurfDaySchedule?>> { UiState.Success(it) }
            .catch { error ->
              emit(UiState.Error(unwrapFirestoreMessage(error, "Failed to load schedule")))
            }
        }
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

  @OptIn(ExperimentalCoroutinesApi::class)
  val ownerVenueBookingsState: StateFlow<UiState<List<TurfVenueBooking>>> =
    verifiedOwnerTurfIdFlow
      .flatMapLatest { turfId ->
        if (turfId == null) {
          flowOf(UiState.Success(emptyList()))
        } else {
          repository
            .observeTurfBookings(turfId)
            .map<List<TurfVenueBooking>, UiState<List<TurfVenueBooking>>> { UiState.Success(it) }
            .catch { error ->
              emit(UiState.Error(unwrapFirestoreMessage(error, "Failed to load venue bookings")))
            }
        }
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

  @OptIn(ExperimentalCoroutinesApi::class)
  val ownerTournamentsState: StateFlow<UiState<List<TurfTournament>>> =
    verifiedOwnerTurfIdFlow
      .flatMapLatest { turfId ->
        if (turfId == null) {
          flowOf(UiState.Success(emptyList()))
        } else {
          repository
            .observeOwnerTournaments(currentUserId)
            .map<List<TurfTournament>, UiState<List<TurfTournament>>> { UiState.Success(it) }
            .catch { error ->
              emit(UiState.Error(unwrapFirestoreMessage(error, "Failed to load tournaments")))
            }
        }
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

  @OptIn(ExperimentalCoroutinesApi::class)
  val publicTournamentsState: StateFlow<UiState<List<TurfTournament>>> =
    _homeRefreshNonce
      .flatMapLatest { repository.observePublicTournaments() }
      .map<List<TurfTournament>, UiState<List<TurfTournament>>> { UiState.Success(it) }
      .catch { error ->
        emit(UiState.Error(unwrapFirestoreMessage(error, "Failed to load tournaments")))
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

  init {
    viewModelScope.launch {
      repository.calibrateServerClock()
      if (!isOwnerEntryMode) {
        // Seed initial player record only if missing; never overwrite or pre-create in Owner Mode
        val displayName = Firebase.auth.currentUser?.displayName
        repository.ensurePlayerProfile(displayName)
        repository.cleanupFreedBookingQuota()
        repository.cleanupFreedChallengeQuota()
      }
    }
  }

  fun ensurePlayerAccountSeeded() {
    viewModelScope.launch {
      repository.calibrateServerClock()
      val displayName = Firebase.auth.currentUser?.displayName
      repository.ensurePlayerProfile(displayName)
      repository.cleanupFreedBookingQuota()
      repository.cleanupFreedChallengeQuota()
    }
  }

  private val autoCompletingSessionKeys = mutableSetOf<String>()

  fun submitOwnerOnboarding(
    membershipCode: String,
    ownerName: String,
    contactPhone: String,
    turfName: String,
    area: String,
    pricePerHour: Long,
    primaryFormat: String,
    hasFloodlights: Boolean,
    description: String,
    latitude: Double? = null,
    longitude: Double? = null,
    facilities: List<String> = emptyList(),
    openTime: String = GambianSlotTimeHelper.DEFAULT_OPEN_TIME,
    closeTime: String = GambianSlotTimeHelper.DEFAULT_CLOSE_TIME,
    photos: List<String> = emptyList(),
  ) {
    viewModelScope.launch {
      _controls.update { it.copy(isActionBusy = true) }
      try {
        val result =
          repository.submitOwnerOnboarding(
            membershipCode = membershipCode,
            ownerName = ownerName,
            contactPhone = contactPhone,
            turfName = turfName,
            area = area,
            pricePerHour = pricePerHour,
            primaryFormat = primaryFormat,
            hasFloodlights = hasFloodlights,
            description = description,
            latitude = latitude,
            longitude = longitude,
            facilities = facilities,
            openTime = openTime,
            closeTime = closeTime,
            photos = photos,
          )
        var isPermissionDenied = false
        val errorMsg =
          result.exceptionOrNull()?.let { err ->
            val fsError =
              generateSequence(err) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
              AppErrorMapper.logError(TAG, "submitOwnerOnboarding", err)
              isPermissionDenied = true
              "Invalid membership code. Visit or contact admin."
            } else {
              AppErrorMapper.toUserMessage(err, TAG, "submitOwnerOnboarding")
            }
          }
        _controls.update {
          it.copy(
            codeRejectedAtOnboarding = isPermissionDenied,
            statusMessage =
              if (result.isSuccess) {
                "Turf submitted! Pending admin verification."
              } else {
                errorMsg
              },
          )
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _controls.update {
          it.copy(statusMessage = AppErrorMapper.toUserMessage(e, TAG, "submitOwnerOnboarding"))
        }
      } finally {
        _controls.update { it.copy(isActionBusy = false) }
      }
    }
  }

  fun clearCodeRejectedAtOnboarding() {
    _controls.update { it.copy(codeRejectedAtOnboarding = false) }
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  fun observePlayerDaySchedule(turfId: String, dateIso: String): Flow<TurfDaySchedule?> =
    remoteVerifiedTurfIds
      .map { ids -> ids.contains(turfId) }
      .distinctUntilChanged()
      .flatMapLatest { isRemote ->
        if (!isRemote) {
          flowOf(null)
        } else {
          repository
            .observeDaySchedule(turfId, dateIso)
            .catch { emit(null) }
        }
      }

  fun observePlayerLiveScheduleToday(turfId: String): Flow<TurfDaySchedule?> =
    observePlayerDaySchedule(turfId, GambianSlotTimeHelper.todayIsoDateGmt())

  suspend fun collectVisibleHomeTurfSlots(turfId: String) {
    val todayIso = GambianSlotTimeHelper.todayIsoDateGmt()
    repository
      .observeDaySchedule(turfId, todayIso)
      .catch { /* keep existing cached schedule if offline */ }
      .collect { schedule ->
        _homeTodaySchedulesCache.update { current ->
          current + (turfId to schedule)
        }
      }
  }

  fun prefetchTodaySlotsOnceForFilter(turfs: List<TurfListing>) {
    val todayIso = GambianSlotTimeHelper.todayIsoDateGmt()
    val cachedSchedules = _homeTodaySchedulesCache.value
    val missing = turfs.filter { !cachedSchedules.containsKey(it.id) }
    if (missing.isEmpty()) return
    viewModelScope.launch {
      missing.forEach { turf ->
        repository.fetchDayScheduleOnce(turf.id, todayIso).onSuccess { schedule ->
          _homeTodaySchedulesCache.update { it + (turf.id to schedule) }
        }
      }
    }
  }

  fun refreshHomeFeed(visibleTurfIds: Set<String>) {
    if (_isHomeRefreshing.value) return
    viewModelScope.launch {
      _isHomeRefreshing.value = true
      try {
        _homeRefreshNonce.value = System.nanoTime()
        val todayIso = GambianSlotTimeHelper.todayIsoDateGmt()
        visibleTurfIds.forEach { turfId ->
          repository.fetchDayScheduleOnce(turfId, todayIso).onSuccess { schedule ->
            _homeTodaySchedulesCache.update { it + (turfId to schedule) }
          }
        }
        delay(350L)
      } finally {
        _isHomeRefreshing.value = false
      }
    }
  }

  fun selectOwnerDate(dateIso: String) {
    _selectedOwnerDateIso.value = dateIso
  }

  fun initializeOwnerDay(turf: TurfListing, dateIso: String) {
    viewModelScope.launch {
      if (!ServerClock.isSynced()) {
        repository.calibrateServerClock()
      }
      repository.ensureTurfScheduleDefaults(turf.id)
      repository.initializeOwnerDaySchedule(
        turfId = turf.id,
        dateIso = dateIso,
      )
    }
  }

  fun saveOwnerTurfDetails(
    turfId: String,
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
    maxBookingMinutes: Long = GambianSlotTimeHelper.DEFAULT_MAX_BOOKING_MINUTES,
    onResult: (Result<Unit>) -> Unit = {},
  ) {
    viewModelScope.launch {
      _controls.update { it.copy(isActionBusy = true) }
      try {
        val result =
          repository.saveTurfDetails(
            turfId = turfId,
            turfName = turfName,
            address = address,
            latitude = latitude,
            longitude = longitude,
            pricePerHour = pricePerHour,
            primaryFormat = primaryFormat,
            facilities = facilities,
            openTime = openTime,
            closeTime = closeTime,
            slotMinutes = slotMinutes,
            photos = photos,
            description = description,
            maxBookingMinutes = maxBookingMinutes,
          )
        _controls.update {
          it.copy(
            statusMessage =
              if (result.isSuccess) "Turf details saved."
              else AppErrorMapper.toUserMessage(result.exceptionOrNull(), TAG, "saveOwnerTurfDetails"),
          )
        }
        onResult(result)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _controls.update {
          it.copy(statusMessage = AppErrorMapper.toUserMessage(e, TAG, "saveOwnerTurfDetails"))
        }
        onResult(Result.failure(e))
      } finally {
        _controls.update { it.copy(isActionBusy = false) }
      }
    }
  }

  fun updateOwnerTurfOpeningHours(
    turfId: String,
    openingHours: TurfOpeningHours,
    onResult: (Result<Unit>) -> Unit = {},
  ) {
    viewModelScope.launch {
      _controls.update { it.copy(isActionBusy = true) }
      try {
        val result =
          repository.updateTurfOpeningHours(
            turfId = turfId,
            openingHours = openingHours,
          )
        _controls.update {
          it.copy(
            statusMessage =
              if (result.isSuccess) "Opening hours updated."
              else AppErrorMapper.toUserMessage(result.exceptionOrNull(), TAG, "updateOwnerTurfOpeningHours"),
          )
        }
        onResult(result)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _controls.update {
          it.copy(statusMessage = AppErrorMapper.toUserMessage(e, TAG, "updateOwnerTurfOpeningHours"))
        }
        onResult(Result.failure(e))
      } finally {
        _controls.update { it.copy(isActionBusy = false) }
      }
    }
  }

  fun updateOwnerTurfSettings(
    turfId: String,
    openTime: String,
    closeTime: String,
    slotMinutes: Long,
    pricePerHour: Long,
    maxBookingMinutes: Long = GambianSlotTimeHelper.DEFAULT_MAX_BOOKING_MINUTES,
  ) {
    viewModelScope.launch {
      _controls.update { it.copy(isActionBusy = true) }
      try {
        val result =
          repository.updateTurfSettings(
            turfId = turfId,
            openTime = openTime,
            closeTime = closeTime,
            slotMinutes = slotMinutes,
            pricePerHour = pricePerHour,
            maxBookingMinutes = maxBookingMinutes,
          )
        _controls.update {
          it.copy(
            statusMessage =
              if (result.isSuccess) "Turf settings updated."
              else AppErrorMapper.toUserMessage(result.exceptionOrNull(), TAG, "updateOwnerTurfSettings"),
          )
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _controls.update {
          it.copy(statusMessage = AppErrorMapper.toUserMessage(e, TAG, "updateOwnerTurfSettings"))
        }
      } finally {
        _controls.update { it.copy(isActionBusy = false) }
      }
    }
  }


  // =========================================================================
  // FLEXIBLE AVAILABILITY & LIVE SESSION METHODS (day_schedules)
  // =========================================================================

  fun createFlexiblePlayerBooking(
    turf: TurfVenue,
    dateIso: String,
    dateLabel: String,
    startMinute: Int,
    durationMinutes: Int,
    customerName: String,
    customerPhone: String,
    onResult: (Result<String>) -> Unit = {},
  ) {
    viewModelScope.launch {
      _controls.update { it.copy(isActionBusy = true) }
      var deliveredResult: Result<String>? = null
      try {
        val result =
          repository.createPlayerFlexibleBooking(
            turf = turf,
            dateIso = dateIso,
            dateLabel = dateLabel,
            startMinute = startMinute,
            durationMinutes = durationMinutes,
            customerName = customerName,
            customerPhone = customerPhone,
          )
        val startLabel =
          GambianSlotTimeHelper.formatHhMmTo12Hour(GambianSlotTimeHelper.minutesToHhMm(startMinute))
        val endLabel =
          GambianSlotTimeHelper.formatHhMmTo12Hour(
            GambianSlotTimeHelper.minutesToHhMm(startMinute + durationMinutes)
          )
        if (result.isSuccess) {
          _controls.update {
            it.copy(
              statusMessage = "Booked ${turf.name} for $dateLabel • $startLabel–$endLabel GMT",
            )
          }
        } else {
          // Popup displays the calm friendly error directly; log full cause for debugging.
          AppErrorMapper.logError(TAG, "createFlexiblePlayerBooking", result.exceptionOrNull())
        }
        deliveredResult = result
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        AppErrorMapper.logError(TAG, "createFlexiblePlayerBooking", e)
        deliveredResult = Result.failure(e)
      } finally {
        _controls.update { it.copy(isActionBusy = false) }
      }
      deliveredResult?.let(onResult)
    }
  }

  fun cancelPlayerBooking(booking: TurfBooking) {
    viewModelScope.launch {
      _controls.update { it.copy(isActionBusy = true) }
      try {
        val result = repository.cancelPlayerFlexibleBooking(booking)
        _controls.update {
          it.copy(
            statusMessage =
              if (result.isSuccess) "Booking cancelled."
              else AppErrorMapper.toUserMessage(result.exceptionOrNull(), TAG, "cancelPlayerBooking"),
          )
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _controls.update {
          it.copy(statusMessage = AppErrorMapper.toUserMessage(e, TAG, "cancelPlayerBooking"))
        }
      } finally {
        _controls.update { it.copy(isActionBusy = false) }
      }
    }
  }

  fun createOwnerFlexibleSessionBooking(
    turfId: String,
    dateIso: String,
    customerName: String,
    phone: String,
    startMinute: Int,
    durationMinutes: Int,
    totalPrice: Long,
    paymentMethod: String,
    startNow: Boolean,
    capEndsAtMillis: Long? = null,
    delayNextBookingId: String? = null,
    delayedNextStartMillis: Long? = null,
    delayedNextEndMillis: Long? = null,
    onResult: (Result<String>) -> Unit,
  ) {
    viewModelScope.launch {
      _controls.update { it.copy(isActionBusy = true) }
      var deliveredResult: Result<String>? = null
      try {
        val result =
          repository.createFlexibleSessionBooking(
            turfId = turfId,
            dateIso = dateIso,
            customerName = customerName,
            phone = phone,
            startMinute = startMinute,
            durationMinutes = durationMinutes,
            totalPrice = totalPrice,
            paymentMethod = paymentMethod,
            startNow = startNow,
            capEndsAtMillis = capEndsAtMillis,
            delayNextBookingId = delayNextBookingId,
            delayedNextStartMillis = delayedNextStartMillis,
            delayedNextEndMillis = delayedNextEndMillis,
          )
        val startLabel =
          GambianSlotTimeHelper.formatHhMmTo12Hour(GambianSlotTimeHelper.minutesToHhMm(startMinute))
        if (result.isSuccess) {
          _controls.update {
            it.copy(
              statusMessage =
                when {
                  delayNextBookingId != null -> "Session started for $customerName & next booking shifted."
                  startNow -> "Session started for $customerName!"
                  else -> "Booking confirmed for $customerName ($startLabel)."
                },
            )
          }
        } else {
          AppErrorMapper.logError(TAG, "createOwnerFlexibleSessionBooking", result.exceptionOrNull())
        }
        deliveredResult = result
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        AppErrorMapper.logError(TAG, "createOwnerFlexibleSessionBooking", e)
        deliveredResult = Result.failure(e)
      } finally {
        _controls.update { it.copy(isActionBusy = false) }
      }
      deliveredResult?.let(onResult)
    }
  }

  fun startOwnerFlexibleSession(
    turfId: String,
    dateIso: String,
    rangeId: String,
    capEndsAtMillis: Long? = null,
    delayNextBookingId: String? = null,
    delayedNextStartMillis: Long? = null,
    delayedNextEndMillis: Long? = null,
  ) {
    viewModelScope.launch {
      _controls.update { it.copy(isActionBusy = true) }
      try {
        val result =
          repository.startFlexibleSession(
            turfId = turfId,
            dateIso = dateIso,
            rangeId = rangeId,
            capEndsAtMillis = capEndsAtMillis,
            delayNextBookingId = delayNextBookingId,
            delayedNextStartMillis = delayedNextStartMillis,
            delayedNextEndMillis = delayedNextEndMillis,
          )
        _controls.update {
          it.copy(
            statusMessage =
              if (result.isSuccess) {
                if (delayNextBookingId != null) "Session started & next booking delayed."
                else "Session started!"
              } else {
                AppErrorMapper.toUserMessage(result.exceptionOrNull(), TAG, "startOwnerFlexibleSession")
              },
          )
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _controls.update {
          it.copy(statusMessage = AppErrorMapper.toUserMessage(e, TAG, "startOwnerFlexibleSession"))
        }
      } finally {
        _controls.update { it.copy(isActionBusy = false) }
      }
    }
  }

  fun extendOwnerFlexibleSession(
    turfId: String,
    dateIso: String,
    rangeId: String,
    extendMinutes: Int = 30,
    delayNextBookingId: String? = null,
    delayedNextStartMillis: Long? = null,
    delayedNextEndMillis: Long? = null,
  ) {
    viewModelScope.launch {
      _controls.update { it.copy(isActionBusy = true) }
      try {
        val result =
          repository.extendFlexibleSession(
            turfId = turfId,
            dateIso = dateIso,
            rangeId = rangeId,
            extendMinutes = extendMinutes,
            delayNextBookingId = delayNextBookingId,
            delayedNextStartMillis = delayedNextStartMillis,
            delayedNextEndMillis = delayedNextEndMillis,
          )
        _controls.update {
          it.copy(
            statusMessage =
              result.fold(
                onSuccess = { newEnd ->
                  val endLabel = GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(newEnd)
                  if (delayNextBookingId != null) {
                    "Extended +$extendMinutes min (ends $endLabel) & next booking shifted."
                  } else {
                    "Extended +$extendMinutes min (ends $endLabel)."
                  }
                },
                onFailure = { err ->
                  AppErrorMapper.toUserMessage(err, TAG, "extendOwnerFlexibleSession")
                },
              ),
          )
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _controls.update {
          it.copy(statusMessage = AppErrorMapper.toUserMessage(e, TAG, "extendOwnerFlexibleSession"))
        }
      } finally {
        _controls.update { it.copy(isActionBusy = false) }
      }
    }
  }

  fun endOwnerFlexibleSessionEarly(turfId: String, dateIso: String, rangeId: String) {
    viewModelScope.launch {
      _controls.update { it.copy(isActionBusy = true) }
      try {
        val result = repository.endFlexibleSessionEarly(turfId, dateIso, rangeId)
        _controls.update {
          it.copy(
            statusMessage =
              if (result.isSuccess) "Session ended. Remaining time is free now."
              else AppErrorMapper.toUserMessage(result.exceptionOrNull(), TAG, "endOwnerFlexibleSessionEarly"),
          )
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _controls.update {
          it.copy(statusMessage = AppErrorMapper.toUserMessage(e, TAG, "endOwnerFlexibleSessionEarly"))
        }
      } finally {
        _controls.update { it.copy(isActionBusy = false) }
      }
    }
  }

  fun autoCompleteExpiredFlexibleSessions(
    turfId: String,
    dateIso: String,
    schedule: TurfDaySchedule?,
    nowMillis: Long,
  ) {
    val activeRanges = schedule?.ranges?.values?.toList().orEmpty()
    if (activeRanges.isEmpty()) return
    val candidateNow = if (ServerClock.isSynced()) ServerClock.nowMillis() else nowMillis
    val expired = GambianSlotTimeHelper.findExpiredBusyRanges(activeRanges, candidateNow)
    if (expired.isEmpty()) return
    val key = "flex_${turfId}_${dateIso}_${expired.joinToString("_") { it.id }}"
    if (autoCompletingSessionKeys.add(key)) {
      viewModelScope.launch {
        try {
          val verifiedServerNow =
            if (!ServerClock.isSynced()) repository.calibrateServerClock() else ServerClock.nowMillis()
          val confirmedIds =
            GambianSlotTimeHelper.findExpiredBusyRanges(activeRanges, verifiedServerNow).map { it.id }
          if (confirmedIds.isNotEmpty()) {
            repository.autoCompleteExpiredFlexibleSessions(turfId, dateIso, confirmedIds)
          }
        } finally {
          autoCompletingSessionKeys.remove(key)
        }
      }
    }
  }

  fun blockOwnerFlexibleRange(turfId: String, dateIso: String, startMinute: Int, endMinute: Int) {
    viewModelScope.launch {
      _controls.update { it.copy(isActionBusy = true) }
      try {
        val result = repository.blockFlexibleRange(turfId, dateIso, startMinute, endMinute)
        _controls.update {
          it.copy(
            statusMessage =
              if (result.isSuccess) "Time range blocked."
              else AppErrorMapper.toUserMessage(result.exceptionOrNull(), TAG, "blockOwnerFlexibleRange"),
          )
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _controls.update {
          it.copy(statusMessage = AppErrorMapper.toUserMessage(e, TAG, "blockOwnerFlexibleRange"))
        }
      } finally {
        _controls.update { it.copy(isActionBusy = false) }
      }
    }
  }

  fun unblockOwnerFlexibleRange(turfId: String, dateIso: String, rangeId: String) {
    viewModelScope.launch {
      _controls.update { it.copy(isActionBusy = true) }
      try {
        val result = repository.unblockFlexibleRange(turfId, dateIso, rangeId)
        _controls.update {
          it.copy(
            statusMessage =
              if (result.isSuccess) "Time range unblocked."
              else AppErrorMapper.toUserMessage(result.exceptionOrNull(), TAG, "unblockOwnerFlexibleRange"),
          )
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _controls.update {
          it.copy(statusMessage = AppErrorMapper.toUserMessage(e, TAG, "unblockOwnerFlexibleRange"))
        }
      } finally {
        _controls.update { it.copy(isActionBusy = false) }
      }
    }
  }

  fun cancelOwnerFlexibleBooking(
    turfId: String,
    dateIso: String,
    rangeId: String,
    cancelReason: String = "",
  ) {
    viewModelScope.launch {
      _controls.update { it.copy(isActionBusy = true) }
      try {
        val result = repository.ownerCancelFlexibleBooking(turfId, dateIso, rangeId, cancelReason)
        _controls.update {
          it.copy(
            statusMessage =
              if (result.isSuccess) "Booking cancelled; time is free again."
              else AppErrorMapper.toUserMessage(result.exceptionOrNull(), TAG, "cancelOwnerFlexibleBooking"),
          )
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _controls.update {
          it.copy(statusMessage = AppErrorMapper.toUserMessage(e, TAG, "cancelOwnerFlexibleBooking"))
        }
      } finally {
        _controls.update { it.copy(isActionBusy = false) }
      }
    }
  }

  fun markOwnerFlexibleBookingNoShow(
    turfId: String,
    dateIso: String,
    rangeId: String,
    cancelReason: String = "",
  ) {
    viewModelScope.launch {
      _controls.update { it.copy(isActionBusy = true) }
      try {
        val result = repository.markFlexibleBookingNoShow(turfId, dateIso, rangeId, cancelReason)
        _controls.update {
          it.copy(
            statusMessage =
              if (result.isSuccess) "Marked as no-show; time is free again."
              else AppErrorMapper.toUserMessage(result.exceptionOrNull(), TAG, "markOwnerFlexibleBookingNoShow"),
          )
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _controls.update {
          it.copy(statusMessage = AppErrorMapper.toUserMessage(e, TAG, "markOwnerFlexibleBookingNoShow"))
        }
      } finally {
        _controls.update { it.copy(isActionBusy = false) }
      }
    }
  }

  fun completeOnboarding(
    displayName: String,
    handle: String,
    city: String,
    position: String,
    favoriteTeamId: String,
    customLatitude: Double? = null,
    customLongitude: Double? = null,
  ) {
    val resolvedPoint =
      if (customLatitude != null && customLongitude != null) {
        com.example.data.model.GeoPoint(customLatitude, customLongitude)
      } else {
        GambianFootballCatalog.resolveAreaPoint(city)
      }
    viewModelScope.launch {
      _controls.update { it.copy(isActionBusy = true) }
      try {
        val result =
          repository.completeOnboarding(
            displayName = displayName,
            handle = handle,
            city = city,
            position = position,
            favoriteTeamId = favoriteTeamId,
          )
        _osmState.update {
          it.copy(
            playerAnchorLat = resolvedPoint.latitude,
            playerAnchorLon = resolvedPoint.longitude,
            playerAnchorLabel = city.ifBlank { "Banjul" },
            usingLiveGps = false,
            placeSuggestions = emptyList(),
            cameraTarget =
              MapCameraTarget(
                latitude = resolvedPoint.latitude,
                longitude = resolvedPoint.longitude,
                zoom = 12.2,
              ),
          )
        }
        _controls.update {
          it.copy(
            selectedCity = city.ifBlank { it.selectedCity },
            selectedTeamId =
              if (favoriteTeamId != "free_agent") favoriteTeamId else it.selectedTeamId,
            statusMessage =
              if (result.isSuccess) "Welcome to Football Hub, $displayName!"
              else AppErrorMapper.toUserMessage(result.exceptionOrNull(), TAG, "completeOnboarding"),
          )
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _controls.update {
          it.copy(statusMessage = AppErrorMapper.toUserMessage(e, TAG, "completeOnboarding"))
        }
      } finally {
        _controls.update { it.copy(isActionBusy = false) }
      }
    }
  }

  private fun unwrapFirestoreMessage(error: Throwable, context: String): String {
    val firestoreError =
      generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
    if (firestoreError == null && error is CancellationException) throw error
    return AppErrorMapper.toUserMessage(error, TAG, context)
  }

  fun selectCity(city: String) {
    val areaPoint = GambianFootballCatalog.resolveAreaPoint(city)
    _controls.update { it.copy(selectedCity = city) }
    _osmState.update {
      it.copy(
        playerAnchorLat = areaPoint.latitude,
        playerAnchorLon = areaPoint.longitude,
        playerAnchorLabel = city,
        usingLiveGps = false,
        cameraTarget =
          MapCameraTarget(
            latitude = areaPoint.latitude,
            longitude = areaPoint.longitude,
            zoom = 12.2,
          ),
      )
    }
    viewModelScope.launch { repository.updatePlayerCity(city) }
  }

  fun updateSearchQuery(query: String) {
    _controls.update { it.copy(searchQuery = query) }
    searchOsmPlaces(query)
  }

  fun searchOsmPlaces(query: String) {
    placeSearchJob?.cancel()
    val trimmed = query.trim()
    if (trimmed.length < 2) {
      _osmState.update { it.copy(placeSuggestions = emptyList(), isSearchingPlaces = false) }
      return
    }
    placeSearchJob =
      viewModelScope.launch {
        _osmState.update { it.copy(isSearchingPlaces = true) }
        delay(350)
        val result = OpenStreetMapService.searchGambianPlaces(trimmed)
        _osmState.update { state ->
          state.copy(
            isSearchingPlaces = false,
            placeSuggestions = result.getOrDefault(emptyList()),
          )
        }
      }
  }

  fun clearPlaceSuggestions() {
    placeSearchJob?.cancel()
    _osmState.update { it.copy(placeSuggestions = emptyList(), isSearchingPlaces = false) }
  }

  fun selectOsmPlaceOnMap(place: OsmPlaceSuggestion) {
    _controls.update { it.copy(searchQuery = place.shortName) }
    _osmState.update {
      it.copy(
        placeSuggestions = emptyList(),
        playerAnchorLat = place.latitude,
        playerAnchorLon = place.longitude,
        playerAnchorLabel = place.shortName,
        usingLiveGps = false,
        cameraTarget =
          MapCameraTarget(
            latitude = place.latitude,
            longitude = place.longitude,
            zoom = 13.5,
          ),
      )
    }
    loadOsmPitchesForBounds(
      south = place.latitude - 0.06,
      west = place.longitude - 0.06,
      north = place.latitude + 0.06,
      east = place.longitude + 0.06,
    )
  }

  fun loadOsmPitchesForBounds(
    south: Double,
    west: Double,
    north: Double,
    east: Double,
  ) {
    if (!MapTileConfig.ENABLE_OSM_PITCHES) return
    overpassJob?.cancel()
    overpassJob =
      viewModelScope.launch {
        delay(450)
        _osmState.update { it.copy(isLoadingPitches = true, osmErrorNote = null) }
        val result = OpenStreetMapService.fetchFootballPitches(south, west, north, east)
        result.fold(
          onSuccess = { fetched ->
            _osmState.update { state ->
              val merged =
                (state.osmPitches + fetched)
                  .distinctBy { it.id }
                  .takeLast(120)
              state.copy(
                osmPitches = merged,
                isLoadingPitches = false,
                osmErrorNote = null,
              )
            }
          },
          onFailure = { err ->
            val friendly = AppErrorMapper.toUserMessage(err, TAG, "loadOsmPitchesForBounds")
            _osmState.update { state ->
              state.copy(
                isLoadingPitches = false,
                osmErrorNote = friendly,
              )
            }
          },
        )
      }
  }

  fun updatePlayerLiveCoordinates(
    latitude: Double,
    longitude: Double,
    label: String,
    isGps: Boolean,
    moveCamera: Boolean = true,
  ) {
    val nearGambia =
      GambianFootballCatalog.haversineDistanceKmExact(
        latitude,
        longitude,
        GambianFootballCatalog.DEFAULT_GAMBIA_CENTER.latitude,
        GambianFootballCatalog.DEFAULT_GAMBIA_CENTER.longitude,
      ) <= 50.0
    val shouldLoadOsm = moveCamera || nearGambia
    _osmState.update { state ->
      state.copy(
        playerAnchorLat = latitude,
        playerAnchorLon = longitude,
        playerAnchorLabel = label,
        usingLiveGps = isGps,
        cameraTarget =
          if (moveCamera) MapCameraTarget(latitude, longitude, 14.2) else state.cameraTarget,
      )
    }
    if (shouldLoadOsm) {
      loadOsmPitchesForBounds(
        south = latitude - 0.07,
        west = longitude - 0.07,
        north = latitude + 0.07,
        east = longitude + 0.07,
      )
    }
  }

  fun ensureInitialOsmPitchesLoaded() {
    if (!MapTileConfig.ENABLE_OSM_PITCHES) return
    if (_osmState.value.osmPitches.isEmpty() && !_osmState.value.isLoadingPitches) {
      loadOsmPitchesForBounds(13.34, -16.76, 13.49, -16.55)
    }
  }

  fun setMapLocationDeniedFallback() {
    val fallback = GambianFootballCatalog.DEFAULT_GAMBIA_CENTER
    _osmState.update {
      it.copy(
        playerAnchorLat = fallback.latitude,
        playerAnchorLon = fallback.longitude,
        playerAnchorLabel = "Serrekunda / Banjul",
        usingLiveGps = false,
        cameraTarget = MapCameraTarget(fallback.latitude, fallback.longitude, 12.2),
      )
    }
    ensureInitialOsmPitchesLoaded()
  }

  fun recenterMapToAnchor() {
    val state = _osmState.value
    _osmState.update {
      it.copy(
        cameraTarget =
          MapCameraTarget(
            latitude = state.playerAnchorLat,
            longitude = state.playerAnchorLon,
            zoom = if (state.usingLiveGps) 13.4 else 12.4,
          )
      )
    }
  }

  fun selectMapFilter(filter: String) {
    if (!MapTileConfig.ENABLE_OSM_PITCHES && filter == "OSM Pitches") return
    _controls.update { it.copy(selectedMapFilter = filter) }
    if (filter == "OSM Pitches") {
      val firstOsm = _osmState.value.osmPitches.firstOrNull()
      if (firstOsm != null) {
        _osmState.update { it.copy(selectedOsmPitchId = firstOsm.id) }
      }
    } else {
      _osmState.update { it.copy(selectedOsmPitchId = null) }
    }
  }

  fun selectMapTurf(turfId: String) {
    _controls.update { it.copy(selectedTurfId = turfId) }
    _osmState.update { state ->
      val turf = mapVerifiedListings.value.firstOrNull { it.id == turfId }
      state.copy(
        selectedOsmPitchId = null,
        cameraTarget =
          turf?.let { MapCameraTarget(it.latitude, it.longitude, 13.8) } ?: state.cameraTarget,
      )
    }
  }

  fun selectOsmPitch(pitchId: String) {
    if (!MapTileConfig.ENABLE_OSM_PITCHES) return
    _osmState.update { state ->
      val pitch = state.osmPitches.firstOrNull { it.id == pitchId }
      state.copy(
        selectedOsmPitchId = pitchId,
        cameraTarget =
          pitch?.let { MapCameraTarget(it.latitude, it.longitude, 14.2) } ?: state.cameraTarget,
      )
    }
  }

  fun selectRouteTravelMode(
    mode: RouteTravelMode,
    turf: TurfListing?,
    hasRealLocation: Boolean,
    playerLat: Double?,
    playerLon: Double?,
  ) {
    val activeRoute = _routeState.value.route
    _routeState.update { it.copy(selectedMode = mode) }
    if (turf != null && activeRoute != null && activeRoute.turfId == turf.id) {
      showRouteToTurf(
        turf = turf,
        hasRealLocation = hasRealLocation,
        playerLat = playerLat,
        playerLon = playerLon,
        modeOverride = mode,
        fitCamera = true,
        ignoreCache = false,
      )
    }
  }

  fun showRouteToTurf(
    turf: TurfListing,
    hasRealLocation: Boolean,
    playerLat: Double?,
    playerLon: Double?,
    modeOverride: RouteTravelMode? = null,
    fitCamera: Boolean = true,
    ignoreCache: Boolean = false,
  ) {
    val mode = modeOverride ?: _routeState.value.selectedMode
    if (!hasRealLocation || playerLat == null || playerLon == null) {
      routeRequestJob?.cancel()
      _routeState.update {
        it.copy(
          selectedMode = mode,
          route = null,
          progress = null,
          isLoading = false,
          statusTurfId = turf.id,
          statusMessage = "Turn on location to see the route",
          arrivedBannerVisible = false,
        )
      }
      return
    }
    if (!turf.hasValidCoordinates()) {
      _routeState.update {
        it.copy(
          selectedMode = mode,
          route = null,
          progress = null,
          isLoading = false,
          statusTurfId = turf.id,
          statusMessage = OpenRouteService.FRIENDLY_ROUTE_ERROR,
          arrivedBannerVisible = false,
        )
      }
      return
    }

    val start = GeoPoint(playerLat, playerLon)
    val destination = GeoPoint(turf.latitude, turf.longitude)
    if (RouteTrackingEngine.distanceMeters(start, destination) <= RouteTrackingEngine.ARRIVAL_THRESHOLD_METERS) {
      routeRequestJob?.cancel()
      _routeState.update {
        it.copy(
          selectedMode = mode,
          route = null,
          progress = null,
          isLoading = false,
          statusTurfId = turf.id,
          statusMessage = "You have arrived",
          arrivedBannerVisible = true,
        )
      }
      return
    }

    routeRequestJob?.cancel()
    _routeState.update {
      it.copy(
        selectedMode = mode,
        isLoading = true,
        statusTurfId = turf.id,
        statusMessage = null,
        arrivedBannerVisible = false,
      )
    }

    routeRequestJob =
      viewModelScope.launch {
        val result =
          OpenRouteService.fetchRoute(
            turfId = turf.id,
            turfName = turf.name,
            start = start,
            destination = destination,
            mode = mode,
            ignoreCache = ignoreCache,
          )
        result.fold(
          onSuccess = { computed ->
            val snap = RouteTrackingEngine.evaluateProgress(start, computed)
            if (snap.hasArrived) {
              _routeState.update {
                it.copy(
                  selectedMode = mode,
                  route = null,
                  progress = null,
                  isLoading = false,
                  statusTurfId = turf.id,
                  statusMessage = "You have arrived",
                  arrivedBannerVisible = true,
                )
              }
            } else {
              _routeState.update {
                it.copy(
                  selectedMode = mode,
                  route = computed,
                  progress = snap,
                  isLoading = false,
                  fitNonce = if (fitCamera) System.nanoTime() else it.fitNonce,
                  statusTurfId = turf.id,
                  statusMessage = null,
                  arrivedBannerVisible = false,
                )
              }
            }
          },
          onFailure = { error ->
            val fallback =
              RouteTrackingEngine.buildStraightLineFallback(
                turfId = turf.id,
                turfName = turf.name,
                start = start,
                destination = destination,
                mode = mode,
                nowMillis = System.currentTimeMillis(),
              )
            val snap = RouteTrackingEngine.evaluateProgress(start, fallback)
            _routeState.update {
              it.copy(
                selectedMode = mode,
                route = fallback,
                progress = snap,
                isLoading = false,
                fitNonce = if (fitCamera) System.nanoTime() else it.fitNonce,
                statusTurfId = turf.id,
                statusMessage = OpenRouteService.friendlyMessage(error),
                arrivedBannerVisible = false,
              )
            }
          },
        )
      }
  }

  fun onRouteLocationTick(
    playerLat: Double,
    playerLon: Double,
    nowMillis: Long = System.currentTimeMillis(),
  ) {
    val current = _routeState.value
    val activeRoute = current.route ?: return
    val playerPoint = GeoPoint(playerLat, playerLon)
    val snap = RouteTrackingEngine.evaluateProgress(playerPoint, activeRoute)
    if (snap.hasArrived) {
      routeRequestJob?.cancel()
      _routeState.update {
        it.copy(
          route = null,
          progress = null,
          isLoading = false,
          statusTurfId = activeRoute.turfId,
          statusMessage = "You have arrived",
          arrivedBannerVisible = true,
        )
      }
      return
    }

    _routeState.update { it.copy(progress = snap) }

    if (snap.isOffRoute &&
      !activeRoute.isStraightLineFallback &&
      !current.isLoading &&
      RouteTrackingEngine.canRecalculateOffRoute(current.lastRecalculatedAtMillis, nowMillis) &&
      !OpenRouteService.isRateLimitPaused()
    ) {
      val turf = mapVerifiedListings.value.firstOrNull { it.id == activeRoute.turfId } ?: return
      _routeState.update { it.copy(lastRecalculatedAtMillis = nowMillis) }
      showRouteToTurf(
        turf = turf,
        hasRealLocation = true,
        playerLat = playerLat,
        playerLon = playerLon,
        modeOverride = activeRoute.mode,
        fitCamera = false,
        ignoreCache = true,
      )
    }
  }

  fun clearActiveRoute(keepStatusMessage: Boolean = false) {
    routeRequestJob?.cancel()
    _routeState.update {
      it.copy(
        route = null,
        progress = null,
        isLoading = false,
        statusTurfId = if (keepStatusMessage) it.statusTurfId else null,
        statusMessage = if (keepStatusMessage) it.statusMessage else null,
        arrivedBannerVisible = if (keepStatusMessage) it.arrivedBannerVisible else false,
      )
    }
  }

  fun selectFeedFilter(filter: String) {
    _controls.update { it.copy(selectedFeedFilter = filter) }
  }

  fun requestOpenCreateChallenge(turfName: String? = null, area: String? = null) {
    _controls.update {
      it.copy(
        openCreateChallengeRequested = true,
        prefillChallengeTurfName = turfName,
        prefillChallengeArea = area,
      )
    }
  }

  fun consumeOpenCreateChallengeRequest() {
    _controls.update {
      it.copy(
        openCreateChallengeRequested = false,
        prefillChallengeTurfName = null,
        prefillChallengeArea = null,
      )
    }
  }

  fun selectTournamentTab(tab: String) {
    _controls.update { it.copy(selectedTournamentTab = tab) }
  }

  fun selectTeam(teamId: String) {
    _controls.update { it.copy(selectedTeamId = teamId) }
  }

  fun clearStatusMessage() {
    _controls.update { it.copy(statusMessage = null) }
  }

  fun bookTurf(turf: TurfVenue, dateLabel: String, timeSlot: String) {
    viewModelScope.launch {
      _controls.update { it.copy(isActionBusy = true) }
      try {
        val result = repository.createBooking(turf, dateLabel, timeSlot)
        _controls.update {
          it.copy(
            statusMessage =
              if (result.isSuccess) {
                "Booked ${turf.name} for $dateLabel • $timeSlot"
              } else {
                AppErrorMapper.toUserMessage(result.exceptionOrNull(), TAG, "bookTurf")
              },
          )
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _controls.update {
          it.copy(statusMessage = AppErrorMapper.toUserMessage(e, TAG, "bookTurf"))
        }
      } finally {
        _controls.update { it.copy(isActionBusy = false) }
      }
    }
  }

  fun cancelBooking(bookingId: String) {
    viewModelScope.launch {
      _controls.update { it.copy(isActionBusy = true) }
      try {
        val result = repository.cancelBooking(bookingId)
        _controls.update {
          it.copy(
            statusMessage =
              if (result.isSuccess) "Booking cancelled."
              else AppErrorMapper.toUserMessage(result.exceptionOrNull(), TAG, "cancelBooking"),
          )
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _controls.update {
          it.copy(statusMessage = AppErrorMapper.toUserMessage(e, TAG, "cancelBooking"))
        }
      } finally {
        _controls.update { it.copy(isActionBusy = false) }
      }
    }
  }

  fun registerForTournament(tournament: Tournament, teamName: String) {
    viewModelScope.launch {
      _controls.update { it.copy(isActionBusy = true) }
      try {
        val result = repository.registerForTournament(tournament, teamName)
        _controls.update {
          it.copy(
            statusMessage =
              if (result.isSuccess) "Registered $teamName for ${tournament.title}!"
              else AppErrorMapper.toUserMessage(result.exceptionOrNull(), TAG, "registerForTournament"),
          )
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _controls.update {
          it.copy(statusMessage = AppErrorMapper.toUserMessage(e, TAG, "registerForTournament"))
        }
      } finally {
        _controls.update { it.copy(isActionBusy = false) }
      }
    }
  }

  fun observeOwnerTournamentRegistrations(
    tournamentId: String
  ): Flow<UiState<List<TeamTournamentRegistration>>> =
    repository
      .observeTournamentRegistrations(tournamentId)
      .map<List<TeamTournamentRegistration>, UiState<List<TeamTournamentRegistration>>> {
        UiState.Success(it)
      }
      .catch { error ->
        emit(UiState.Error(unwrapFirestoreMessage(error, "Failed to load registrations")))
      }

  fun observeOwnerTournamentMatches(
    tournamentId: String
  ): Flow<UiState<List<TournamentMatch>>> =
    repository
      .observeTournamentMatches(tournamentId)
      .map<List<TournamentMatch>, UiState<List<TournamentMatch>>> {
        UiState.Success(it)
      }
      .catch { error ->
        emit(UiState.Error(unwrapFirestoreMessage(error, "Failed to load fixtures")))
      }

  fun observePlayerTournamentMatches(
    tournamentId: String
  ): Flow<UiState<List<TournamentMatch>>> =
    repository
      .observeTournamentMatches(tournamentId)
      .map<List<TournamentMatch>, UiState<List<TournamentMatch>>> {
        UiState.Success(it)
      }
      .catch { error ->
        emit(UiState.Error(unwrapFirestoreMessage(error, "Failed to load matches")))
      }

  fun saveOwnerTournament(
    turf: TurfListing,
    existingTournament: TurfTournament?,
    name: String,
    bannerPhoto: String,
    format: String = "knockout",
    startDate: String,
    endDate: String,
    registrationDeadline: String,
    maxTeams: Long,
    entryFee: Long,
    prizeText: String,
    rules: String,
    publishNow: Boolean,
    onResult: (Result<String>) -> Unit,
  ) {
    viewModelScope.launch {
      _controls.update { it.copy(isActionBusy = true) }
      var deliveredResult: Result<String>? = null
      try {
        val result =
          repository.saveTournament(
            turf = turf,
            existingTournament = existingTournament,
            name = name,
            bannerPhoto = bannerPhoto,
            format = format,
            startDate = startDate,
            endDate = endDate,
            registrationDeadline = registrationDeadline,
            maxTeams = maxTeams,
            entryFee = entryFee,
            prizeText = prizeText,
            rules = rules,
            publishNow = publishNow,
          )
        if (result.isSuccess) {
          _controls.update {
            it.copy(
              statusMessage =
                if (publishNow) "Tournament published!" else "Tournament saved as draft.",
            )
          }
        } else {
          AppErrorMapper.logError(TAG, "saveOwnerTournament", result.exceptionOrNull())
        }
        deliveredResult = result
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        AppErrorMapper.logError(TAG, "saveOwnerTournament", e)
        deliveredResult = Result.failure(e)
      } finally {
        _controls.update { it.copy(isActionBusy = false) }
      }
      deliveredResult?.let(onResult)
    }
  }

  fun publishOwnerDraftTournament(tournamentId: String) {
    viewModelScope.launch {
      _controls.update { it.copy(isActionBusy = true) }
      try {
        val result = repository.publishDraftTournament(tournamentId)
        _controls.update {
          it.copy(
            statusMessage =
              if (result.isSuccess) "Tournament published! Players can now see and register."
              else AppErrorMapper.toUserMessage(result.exceptionOrNull(), TAG, "publishOwnerDraftTournament"),
          )
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _controls.update {
          it.copy(statusMessage = AppErrorMapper.toUserMessage(e, TAG, "publishOwnerDraftTournament"))
        }
      } finally {
        _controls.update { it.copy(isActionBusy = false) }
      }
    }
  }

  fun updateOwnerTournamentStatus(
    tournamentId: String,
    newStatus: String,
    winnerTeamName: String? = null,
  ) {
    viewModelScope.launch {
      _controls.update { it.copy(isActionBusy = true) }
      try {
        val result = repository.updateTournamentStatus(tournamentId, newStatus, winnerTeamName)
        _controls.update {
          it.copy(
            statusMessage =
              if (result.isSuccess) "Tournament marked as ${GambianSlotTimeHelper.tournamentStatusLabel(newStatus)}."
              else AppErrorMapper.toUserMessage(result.exceptionOrNull(), TAG, "updateOwnerTournamentStatus"),
          )
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _controls.update {
          it.copy(statusMessage = AppErrorMapper.toUserMessage(e, TAG, "updateOwnerTournamentStatus"))
        }
      } finally {
        _controls.update { it.copy(isActionBusy = false) }
      }
    }
  }

  fun decideOwnerTournamentRegistration(
    tournamentId: String,
    registration: TeamTournamentRegistration,
    newStatus: String,
  ) {
    viewModelScope.launch {
      _controls.update { it.copy(isActionBusy = true) }
      try {
        val result = repository.updateTeamRegistrationDecision(tournamentId, registration, newStatus)
        _controls.update {
          it.copy(
            statusMessage =
              if (result.isSuccess) {
                if (newStatus == "approved") "${registration.teamName} approved."
                else "${registration.teamName} rejected."
              } else {
                AppErrorMapper.toUserMessage(result.exceptionOrNull(), TAG, "decideOwnerTournamentRegistration")
              },
          )
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _controls.update {
          it.copy(
            statusMessage = AppErrorMapper.toUserMessage(e, TAG, "decideOwnerTournamentRegistration")
          )
        }
      } finally {
        _controls.update { it.copy(isActionBusy = false) }
      }
    }
  }

  fun toggleOwnerRegistrationPaid(
    tournamentId: String,
    registrationId: String,
    paid: Boolean,
  ) {
    viewModelScope.launch {
      val result = repository.toggleTeamRegistrationPaid(tournamentId, registrationId, paid)
      if (result.isFailure) {
        _controls.update {
          it.copy(
            statusMessage = AppErrorMapper.toUserMessage(result.exceptionOrNull(), TAG, "toggleOwnerRegistrationPaid")
          )
        }
      }
    }
  }

  fun generateOwnerTournamentFixtures(
    tournamentId: String,
    format: String = "knockout",
    groupCount: Int? = null,
    advancePerGroup: Int? = null,
    onResult: (Result<Unit>) -> Unit = {},
  ) {
    viewModelScope.launch {
      _controls.update { it.copy(isActionBusy = true) }
      var delivered: Result<Unit>? = null
      try {
        val result =
          repository.generateFixtures(
            tournamentId = tournamentId,
            format = format,
            groupCount = groupCount,
            advancePerGroup = advancePerGroup,
          )
        val formatLabel =
          when (format) {
            "league" -> "league"
            "groups_knockout" -> "group-stage"
            else -> "knockout"
          }
        _controls.update {
          it.copy(
            statusMessage =
              if (result.isSuccess) "Registration closed and $formatLabel fixtures generated!"
              else AppErrorMapper.toUserMessage(result.exceptionOrNull(), TAG, "generateOwnerTournamentFixtures")
          )
        }
        delivered = result
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _controls.update {
          it.copy(
            statusMessage = AppErrorMapper.toUserMessage(e, TAG, "generateOwnerTournamentFixtures")
          )
        }
        delivered = Result.failure(e)
      } finally {
        _controls.update { it.copy(isActionBusy = false) }
      }
      delivered?.let(onResult)
    }
  }

  fun shuffleOwnerTournamentDraw(tournamentId: String) {
    viewModelScope.launch {
      _controls.update { it.copy(isActionBusy = true) }
      try {
        val result = repository.shuffleDraw(tournamentId)
        _controls.update {
          it.copy(
            statusMessage =
              if (result.isSuccess) "Draw shuffled! New matchups are ready."
              else AppErrorMapper.toUserMessage(result.exceptionOrNull(), TAG, "shuffleOwnerTournamentDraw")
          )
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _controls.update {
          it.copy(
            statusMessage = AppErrorMapper.toUserMessage(e, TAG, "shuffleOwnerTournamentDraw")
          )
        }
      } finally {
        _controls.update { it.copy(isActionBusy = false) }
      }
    }
  }

  fun cancelOwnerTournament(tournamentId: String) {
    viewModelScope.launch {
      _controls.update { it.copy(isActionBusy = true) }
      try {
        val result = repository.cancelTournament(tournamentId)
        _controls.update {
          it.copy(
            statusMessage =
              if (result.isSuccess) "Tournament cancelled and reserved pitch times freed."
              else AppErrorMapper.toUserMessage(result.exceptionOrNull(), TAG, "cancelOwnerTournament")
          )
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _controls.update {
          it.copy(
            statusMessage = AppErrorMapper.toUserMessage(e, TAG, "cancelOwnerTournament")
          )
        }
      } finally {
        _controls.update { it.copy(isActionBusy = false) }
      }
    }
  }

  fun observeOwnerDayScheduleForDate(turfId: String, dateIso: String): Flow<TurfDaySchedule?> =
    repository.observeDaySchedule(turfId, dateIso).catch { emit(null) }

  fun scheduleOwnerTournamentMatch(
    turfId: String,
    tournamentId: String,
    matchId: String,
    dateIso: String,
    startMinute: Int,
    durationMinutes: Int,
    onResult: (Result<Unit>) -> Unit = {},
  ) {
    viewModelScope.launch {
      _controls.update { it.copy(isActionBusy = true) }
      var delivered: Result<Unit>? = null
      try {
        val result =
          repository.scheduleTournamentMatch(
            turfId = turfId,
            tournamentId = tournamentId,
            matchId = matchId,
            dateIso = dateIso,
            startMinute = startMinute,
            durationMinutes = durationMinutes,
          )
        if (result.isSuccess) {
          val start12 =
            GambianSlotTimeHelper.formatHhMmTo12Hour(GambianSlotTimeHelper.minutesToHhMm(startMinute))
          val dateText = GambianSlotTimeHelper.formatTournamentSingleDate(dateIso)
          _controls.update {
            it.copy(statusMessage = "Match scheduled for $dateText • $start12 GMT.")
          }
        } else {
          AppErrorMapper.logError(TAG, "scheduleOwnerTournamentMatch", result.exceptionOrNull())
        }
        delivered = result
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        AppErrorMapper.logError(TAG, "scheduleOwnerTournamentMatch", e)
        delivered = Result.failure(e)
      } finally {
        _controls.update { it.copy(isActionBusy = false) }
      }
      delivered?.let(onResult)
    }
  }

  fun startOwnerTournamentMatch(
    tournamentId: String,
    matchId: String,
    onResult: (Result<Unit>) -> Unit = {},
  ) {
    viewModelScope.launch {
      _controls.update { it.copy(isActionBusy = true) }
      var delivered: Result<Unit>? = null
      try {
        val result = repository.startTournamentMatch(tournamentId, matchId)
        if (result.isSuccess) {
          liveScoreMutex.withLock {
            _liveGoalHistory.update { it - matchId }
            _optimisticLiveScores.update { it - matchId }
            lastKnownLiveScores[matchId] = 0 to 0
          }
          _controls.update { it.copy(statusMessage = "Match is now LIVE!") }
        } else {
          AppErrorMapper.logError(TAG, "startOwnerTournamentMatch", result.exceptionOrNull())
        }
        delivered = result
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        AppErrorMapper.logError(TAG, "startOwnerTournamentMatch", e)
        delivered = Result.failure(e)
      } finally {
        _controls.update { it.copy(isActionBusy = false) }
      }
      delivered?.let(onResult)
    }
  }

  fun adjustOwnerLiveMatchScore(
    tournamentId: String,
    matchId: String,
    snapshotHome: Int,
    snapshotAway: Int,
    deltaHome: Int,
    deltaAway: Int,
    onError: (String) -> Unit = {},
  ) {
    viewModelScope.launch {
      liveScoreMutex.withLock {
        val base = lastKnownLiveScores[matchId] ?: (snapshotHome to snapshotAway)
        val nextHome = (base.first + deltaHome).coerceIn(0, 99)
        val nextAway = (base.second + deltaAway).coerceIn(0, 99)
        if (nextHome == base.first && nextAway == base.second) return@withLock

        val nextPair = nextHome to nextAway
        lastKnownLiveScores[matchId] = nextPair
        liveInFlightCounts[matchId] = (liveInFlightCounts[matchId] ?: 0) + 1
        _liveGoalHistory.update { map ->
          map + (matchId to (map[matchId].orEmpty() + base))
        }
        _optimisticLiveScores.update { it + (matchId to nextPair) }

        try {
          val result =
            repository.updateLiveTournamentMatchScore(
              tournamentId = tournamentId,
              matchId = matchId,
              homeScore = nextHome,
              awayScore = nextAway,
            )
          if (result.isFailure) {
            lastKnownLiveScores[matchId] = base
            _liveGoalHistory.update { map ->
              val current = map[matchId].orEmpty()
              if (current.isNotEmpty()) map + (matchId to current.dropLast(1)) else map
            }
            val msg =
              AppErrorMapper.toUserMessage(
                result.exceptionOrNull(),
                TAG,
                "adjustOwnerLiveMatchScore",
              )
            onError(msg)
          }
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          lastKnownLiveScores[matchId] = base
          onError(AppErrorMapper.toUserMessage(e, TAG, "adjustOwnerLiveMatchScore"))
        } finally {
          val remaining = ((liveInFlightCounts[matchId] ?: 1) - 1).coerceAtLeast(0)
          if (remaining == 0) {
            liveInFlightCounts.remove(matchId)
            _optimisticLiveScores.update { it - matchId }
          } else {
            liveInFlightCounts[matchId] = remaining
          }
        }
      }
    }
  }

  fun undoOwnerLastLiveGoal(
    tournamentId: String,
    matchId: String,
    onError: (String) -> Unit = {},
  ) {
    viewModelScope.launch {
      liveScoreMutex.withLock {
        val stack = _liveGoalHistory.value[matchId].orEmpty()
        if (stack.isEmpty()) return@withLock
        val prevPair = stack.last()
        val beforeUndo = lastKnownLiveScores[matchId]
        lastKnownLiveScores[matchId] = prevPair
        liveInFlightCounts[matchId] = (liveInFlightCounts[matchId] ?: 0) + 1
        _liveGoalHistory.update { it + (matchId to stack.dropLast(1)) }
        _optimisticLiveScores.update { it + (matchId to prevPair) }

        try {
          val result =
            repository.updateLiveTournamentMatchScore(
              tournamentId = tournamentId,
              matchId = matchId,
              homeScore = prevPair.first,
              awayScore = prevPair.second,
            )
          if (result.isFailure) {
            if (beforeUndo != null) lastKnownLiveScores[matchId] = beforeUndo
            _liveGoalHistory.update { it + (matchId to stack) }
            onError(
              AppErrorMapper.toUserMessage(
                result.exceptionOrNull(),
                TAG,
                "undoOwnerLastLiveGoal",
              )
            )
          }
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          if (beforeUndo != null) lastKnownLiveScores[matchId] = beforeUndo
          _liveGoalHistory.update { it + (matchId to stack) }
          onError(AppErrorMapper.toUserMessage(e, TAG, "undoOwnerLastLiveGoal"))
        } finally {
          val remaining = ((liveInFlightCounts[matchId] ?: 1) - 1).coerceAtLeast(0)
          if (remaining == 0) {
            liveInFlightCounts.remove(matchId)
            _optimisticLiveScores.update { it - matchId }
          } else {
            liveInFlightCounts[matchId] = remaining
          }
        }
      }
    }
  }

  fun saveOwnerTournamentMatchResult(
    tournamentId: String,
    matchId: String,
    homeScore: Int,
    awayScore: Int,
    decidedOnPenalties: Boolean = false,
    penaltyWinner: String? = null,
    walkoverWinner: String? = null,
    onResult: (Result<Unit>) -> Unit = {},
  ) {
    viewModelScope.launch {
      _controls.update { it.copy(isActionBusy = true) }
      var delivered: Result<Unit>? = null
      try {
        val result =
          repository.saveMatchResult(
            tournamentId = tournamentId,
            matchId = matchId,
            homeScore = homeScore,
            awayScore = awayScore,
            decidedOnPenalties = decidedOnPenalties,
            penaltyWinner = penaltyWinner,
            walkoverWinner = walkoverWinner,
          )
        if (result.isSuccess) {
          liveScoreMutex.withLock {
            _liveGoalHistory.update { it - matchId }
            _optimisticLiveScores.update { it - matchId }
            lastKnownLiveScores.remove(matchId)
          }
          _controls.update { it.copy(statusMessage = "Match result saved.") }
        } else {
          AppErrorMapper.logError(TAG, "saveOwnerTournamentMatchResult", result.exceptionOrNull())
        }
        delivered = result
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        AppErrorMapper.logError(TAG, "saveOwnerTournamentMatchResult", e)
        delivered = Result.failure(e)
      } finally {
        _controls.update { it.copy(isActionBusy = false) }
      }
      delivered?.let(onResult)
    }
  }

  fun resolveOwnerLeagueChampionTie(
    tournamentId: String,
    championTeamName: String,
    onResult: (Result<Unit>) -> Unit = {},
  ) {
    viewModelScope.launch {
      _controls.update { it.copy(isActionBusy = true) }
      var delivered: Result<Unit>? = null
      try {
        val result = repository.resolveLeagueChampionTie(tournamentId, championTeamName)
        _controls.update {
          it.copy(
            statusMessage =
              if (result.isSuccess) "$championTeamName crowned champion!"
              else AppErrorMapper.toUserMessage(result.exceptionOrNull(), TAG, "resolveOwnerLeagueChampionTie"),
          )
        }
        delivered = result
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _controls.update {
          it.copy(statusMessage = AppErrorMapper.toUserMessage(e, TAG, "resolveOwnerLeagueChampionTie"))
        }
        delivered = Result.failure(e)
      } finally {
        _controls.update { it.copy(isActionBusy = false) }
      }
      delivered?.let(onResult)
    }
  }

  fun confirmOwnerGroupQualifiers(
    tournamentId: String,
    tieDecisions: Map<String, List<String>> = emptyMap(),
    onResult: (Result<Unit>) -> Unit = {},
  ) {
    viewModelScope.launch {
      _controls.update { it.copy(isActionBusy = true) }
      var delivered: Result<Unit>? = null
      try {
        val result =
          repository.confirmGroupQualifiersAndGenerateKnockout(
            tournamentId = tournamentId,
            tieDecisions = tieDecisions,
          )
        _controls.update {
          it.copy(
            statusMessage =
              if (result.isSuccess) "Qualifiers confirmed and knockout bracket generated!"
              else AppErrorMapper.toUserMessage(result.exceptionOrNull(), TAG, "confirmOwnerGroupQualifiers"),
          )
        }
        delivered = result
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _controls.update {
          it.copy(statusMessage = AppErrorMapper.toUserMessage(e, TAG, "confirmOwnerGroupQualifiers"))
        }
        delivered = Result.failure(e)
      } finally {
        _controls.update { it.copy(isActionBusy = false) }
      }
      delivered?.let(onResult)
    }
  }

  fun registerForPublishedTournament(
    tournament: TurfTournament,
    teamName: String,
    captainName: String,
    captainPhone: String,
    onResult: (Result<String>) -> Unit = {},
  ) {
    viewModelScope.launch {
      _controls.update { it.copy(isActionBusy = true) }
      var deliveredResult: Result<String>? = null
      try {
        val result =
          repository.registerForPublishedTournament(
            tournament = tournament,
            teamName = teamName,
            captainName = captainName,
            captainPhone = captainPhone,
          )
        if (result.isSuccess) {
          _controls.update {
            it.copy(statusMessage = "Registered $teamName for ${tournament.name}!")
          }
        } else {
          AppErrorMapper.logError(TAG, "registerForPublishedTournament", result.exceptionOrNull())
        }
        deliveredResult = result
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        AppErrorMapper.logError(TAG, "registerForPublishedTournament", e)
        deliveredResult = Result.failure(e)
      } finally {
        _controls.update { it.copy(isActionBusy = false) }
      }
      deliveredResult?.let(onResult)
    }
  }

  fun observeChallengeContact(challengeId: String, contactId: String): Flow<ChallengeContact?> =
    repository.observeChallengeContact(challengeId, contactId)

  fun createChallenge(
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
    onResult: (Result<String>) -> Unit = {},
  ) {
    viewModelScope.launch {
      _controls.update { it.copy(isActionBusy = true) }
      var deliveredResult: Result<String>? = null
      try {
        val result =
          repository.createChallenge(
            hostTeamName = hostTeamName,
            hostCaptainName = hostCaptainName,
            hostPhone = hostPhone,
            format = format,
            whereType = whereType,
            selectedTurfId = selectedTurfId,
            areaInput = areaInput,
            scheduledAtMillis = scheduledAtMillis,
            feeRule = feeRule,
            note = note,
          )
        if (result.isSuccess) {
          _controls.update {
            it.copy(statusMessage = "Challenge posted! Captains can now accept it.")
          }
        } else {
          AppErrorMapper.logError(TAG, "createChallenge", result.exceptionOrNull())
        }
        deliveredResult = result
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        AppErrorMapper.logError(TAG, "createChallenge", e)
        deliveredResult = Result.failure(e)
      } finally {
        _controls.update { it.copy(isActionBusy = false) }
      }
      deliveredResult?.let(onResult)
    }
  }

  fun acceptChallenge(
    challengeId: String,
    acceptedTeamName: String,
    acceptedCaptainName: String,
    acceptedPhone: String,
    onResult: (Result<Unit>) -> Unit = {},
  ) {
    viewModelScope.launch {
      _controls.update { it.copy(isActionBusy = true) }
      var deliveredResult: Result<Unit>? = null
      try {
        val result =
          repository.acceptChallenge(
            challengeId = challengeId,
            acceptedTeamName = acceptedTeamName,
            acceptedCaptainName = acceptedCaptainName,
            acceptedPhone = acceptedPhone,
          )
        if (result.isSuccess) {
          _controls.update {
            it.copy(statusMessage = "Challenge accepted! Check My Challenges for captain contact.")
          }
        } else {
          AppErrorMapper.logError(TAG, "acceptChallenge", result.exceptionOrNull())
        }
        deliveredResult = result
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        AppErrorMapper.logError(TAG, "acceptChallenge", e)
        deliveredResult = Result.failure(e)
      } finally {
        _controls.update { it.copy(isActionBusy = false) }
      }
      deliveredResult?.let(onResult)
    }
  }

  fun cancelChallenge(
    challengeId: String,
    onResult: (Result<Unit>) -> Unit = {},
  ) {
    viewModelScope.launch {
      _controls.update { it.copy(isActionBusy = true) }
      var deliveredResult: Result<Unit>? = null
      try {
        val result = repository.cancelChallenge(challengeId)
        if (result.isSuccess) {
          _controls.update { it.copy(statusMessage = "Challenge cancelled.") }
        } else {
          _controls.update {
            it.copy(statusMessage = AppErrorMapper.toUserMessage(result.exceptionOrNull(), TAG, "cancelChallenge"))
          }
        }
        deliveredResult = result
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _controls.update {
          it.copy(statusMessage = AppErrorMapper.toUserMessage(e, TAG, "cancelChallenge"))
        }
        deliveredResult = Result.failure(e)
      } finally {
        _controls.update { it.copy(isActionBusy = false) }
      }
      deliveredResult?.let(onResult)
    }
  }

  fun markChallengeCompleted(
    challengeId: String,
    onResult: (Result<Unit>) -> Unit = {},
  ) {
    viewModelScope.launch {
      _controls.update { it.copy(isActionBusy = true) }
      var deliveredResult: Result<Unit>? = null
      try {
        val result = repository.markChallengeCompleted(challengeId)
        if (result.isSuccess) {
          _controls.update { it.copy(statusMessage = "Challenge marked completed.") }
        } else {
          _controls.update {
            it.copy(
              statusMessage = AppErrorMapper.toUserMessage(result.exceptionOrNull(), TAG, "markChallengeCompleted")
            )
          }
        }
        deliveredResult = result
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _controls.update {
          it.copy(statusMessage = AppErrorMapper.toUserMessage(e, TAG, "markChallengeCompleted"))
        }
        deliveredResult = Result.failure(e)
      } finally {
        _controls.update { it.copy(isActionBusy = false) }
      }
      deliveredResult?.let(onResult)
    }
  }

  fun toggleFavoriteTurf(turf: TurfVenue, currentlyFavorited: Boolean) {
    viewModelScope.launch {
      val result = repository.toggleFavorite(turf.id, "turf", currentlyFavorited)
      if (result.isSuccess) {
        _controls.update {
          it.copy(
            statusMessage =
              if (currentlyFavorited) "Removed ${turf.name} from saved turfs"
              else "Saved ${turf.name} to favorites"
          )
        }
      } else {
        _controls.update {
          it.copy(
            statusMessage = AppErrorMapper.toUserMessage(result.exceptionOrNull(), TAG, "toggleFavoriteTurf")
          )
        }
      }
    }
  }

  fun toggleFollowTeam(team: FootballTeam, currentlyFollowing: Boolean) {
    viewModelScope.launch {
      val result = repository.toggleFavorite(team.id, "team", currentlyFollowing)
      if (result.isSuccess) {
        _controls.update {
          it.copy(
            statusMessage =
              if (currentlyFollowing) "Unfollowed ${team.name}"
              else "Following ${team.name}"
          )
        }
      } else {
        _controls.update {
          it.copy(
            statusMessage = AppErrorMapper.toUserMessage(result.exceptionOrNull(), TAG, "toggleFollowTeam")
          )
        }
      }
    }
  }

  fun updateProfile(displayName: String, handle: String, city: String) {
    viewModelScope.launch {
      _controls.update { it.copy(isActionBusy = true) }
      try {
        val result = repository.updatePlayerProfile(displayName, handle, city)
        _controls.update {
          it.copy(
            selectedCity = city.ifEmpty { it.selectedCity },
            statusMessage =
              if (result.isSuccess) "Player profile updated!"
              else AppErrorMapper.toUserMessage(result.exceptionOrNull(), TAG, "updateProfile"),
          )
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _controls.update {
          it.copy(statusMessage = AppErrorMapper.toUserMessage(e, TAG, "updateProfile"))
        }
      } finally {
        _controls.update { it.copy(isActionBusy = false) }
      }
    }
  }

  private companion object {
    const val TAG = "FootballHubVM"
    const val STOP_TIMEOUT_MS = 5000L
  }
}
