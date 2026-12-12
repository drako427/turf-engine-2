package com.example.data.repository

import android.content.Context
import com.example.R
import android.os.SystemClock
import com.example.data.catalog.ActiveSlotSession
import com.example.data.catalog.GambianFootballCatalog
import com.example.data.catalog.GambianSlotTimeHelper
import com.example.data.catalog.GeneratedMatchSeed
import com.example.data.catalog.KnockoutTournamentEngine
import com.example.data.catalog.LeagueAndGroupEngine
import com.example.data.catalog.ServerClock
import com.example.data.model.BusyRange
import com.example.data.model.Challenge
import com.example.data.model.ChallengeContact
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
import com.example.data.remote.BookingLimitReachedException
import com.example.data.remote.ChallengeAlreadyAcceptedException
import com.example.data.remote.ChallengeQuotaLimitException
import com.example.data.remote.ChallengeTimePassedException
import com.example.data.remote.ChallengeWindowException
import com.example.data.remote.FriendlyDomainException
import com.example.data.remote.OperationType
import com.example.data.remote.TimeTakenException
import com.example.data.remote.TimeUnavailableException
import com.example.data.remote.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class FootballHubRepository(private val db: FirebaseFirestore) {

  constructor(
    context: Context
  ) : this(
    FirebaseFirestore.getInstance(
      context.applicationContext.getString(R.string.firestore_database_id)
    )
  )

  private val auth = Firebase.auth

  private fun requireUserId(): String {
    return auth.currentUser?.uid
      ?: throw IllegalStateException("User must be signed in before accessing Football Hub data.")
  }

  private fun <T> wrapSnapshotCatch(
    source: Flow<T>,
    uid: String,
    operationType: OperationType,
    path: String,
  ): Flow<T> =
    source.catch { error ->
      val firestoreError =
        generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
      if (firestoreError == null && error is CancellationException) throw error
      val exceptionToLog = firestoreError ?: (error as? Exception)
      if (exceptionToLog != null && auth.currentUser?.uid == uid) {
        handleFirestoreError(exceptionToLog, operationType, path)
      }
      throw error
    }

  fun observePlayerProfile(userId: String): Flow<PlayerProfile?> = flow {
    val path = "users/$userId"
    emitAll(
      wrapSnapshotCatch(
        db.collection("users").document(userId).snapshots().map { snapshot ->
          snapshot.toObject(
            PlayerProfile::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
          )
        },
        userId,
        OperationType.GET,
        path,
      )
    )
  }

  suspend fun ensurePlayerProfile(displayName: String?, preferredCity: String = "Banjul"): Result<Unit> {
    return try {
      val uid = requireUserId()
      val docRef = db.collection("users").document(uid)
      val existing = docRef.get().await()
      if (!existing.exists()) {
        val cleanName = displayName?.trim()?.takeIf { it.isNotEmpty() }?.take(50) ?: "Drako"
        val cleanHandle =
          "@" + cleanName.lowercase().replace(Regex("[^a-z0-9]"), "").ifEmpty { "player" }.take(18) + "427"
        val payload =
          mapOf(
            "userId" to uid,
            "role" to "player",
            "displayName" to cleanName,
            "handle" to cleanHandle,
            "city" to preferredCity,
            "position" to "Forward",
            "favoriteTeamId" to "brikama_warriors",
            "onboardingCompleted" to false,
            "matchesPlayed" to 24L,
            "wins" to 16L,
            "trophies" to 4L,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        docRef.set(payload).await()
      }
      runCatching {
        val t0 = SystemClock.elapsedRealtime()
        val serverDoc = docRef.get(Source.SERVER).await()
        val t1 = SystemClock.elapsedRealtime()
        serverDoc.getTimestamp("updatedAt")?.toDate()?.time?.let { serverMs ->
          ServerClock.sync(serverMs, (t0 + t1) / 2L)
        }
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, "users/${auth.currentUser?.uid}")
      Result.failure(e)
    }
  }

  suspend fun calibrateServerClock(): Long {
    val uid = auth.currentUser?.uid ?: return ServerClock.nowMillis()
    return runCatching {
      val userRef = db.collection("users").document(uid)
      val t0 = SystemClock.elapsedRealtime()
      userRef.update("updatedAt", FieldValue.serverTimestamp()).await()
      val snap = userRef.get(Source.SERVER).await()
      val t1 = SystemClock.elapsedRealtime()
      val serverMs = snap.getTimestamp("updatedAt")?.toDate()?.time
      if (serverMs != null) {
        ServerClock.sync(serverMs, (t0 + t1) / 2L)
      }
      ServerClock.nowMillis()
    }.getOrElse { err ->
      AppErrorMapper.logError("FootballHubRepo", "calibrateServerClock", err)
      ServerClock.nowMillis()
    }
  }

  suspend fun completeOnboarding(
    displayName: String,
    handle: String,
    city: String,
    position: String,
    favoriteTeamId: String,
  ): Result<Unit> {
    return try {
      val uid = requireUserId()
      val docRef = db.collection("users").document(uid)
      val cleanName = displayName.trim().take(50).ifEmpty { "Drako" }
      val formattedHandle =
        handle.trim().let { if (it.startsWith("@")) it else "@$it" }.take(40).ifEmpty { "@drako427" }
      val cleanCity = city.trim().take(50).ifEmpty { "Banjul" }
      val cleanPos = position.trim().take(30).ifEmpty { "Forward" }
      val cleanTeam = favoriteTeamId.trim().take(64).ifEmpty { "brikama_warriors" }

      val existing = docRef.get().await()
      if (!existing.exists()) {
        docRef
          .set(
            mapOf(
              "userId" to uid,
              "role" to "player",
              "displayName" to cleanName,
              "handle" to formattedHandle,
              "city" to cleanCity,
              "position" to cleanPos,
              "favoriteTeamId" to cleanTeam,
              "onboardingCompleted" to true,
              "matchesPlayed" to 24L,
              "wins" to 16L,
              "trophies" to 4L,
              "createdAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          )
          .await()
      } else {
        docRef
          .update(
            mapOf(
              "displayName" to cleanName,
              "handle" to formattedHandle,
              "city" to cleanCity,
              "position" to cleanPos,
              "favoriteTeamId" to cleanTeam,
              "onboardingCompleted" to true,
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          )
          .await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, "users/${auth.currentUser?.uid}")
      Result.failure(e)
    }
  }

  suspend fun updatePlayerCity(city: String): Result<Unit> {
    return try {
      val uid = requireUserId()
      val docRef = db.collection("users").document(uid)
      docRef.update(mapOf("city" to city.take(50), "updatedAt" to FieldValue.serverTimestamp())).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, "users/${auth.currentUser?.uid}")
      Result.failure(e)
    }
  }

  suspend fun updatePlayerProfile(displayName: String, handle: String, city: String): Result<Unit> {
    return try {
      val uid = requireUserId()
      val cleanName = displayName.trim().take(50).ifEmpty { "Drako" }
      val formattedHandle =
        handle.trim().let { if (it.startsWith("@")) it else "@$it" }.take(40).ifEmpty { "@drako427" }
      val docRef = db.collection("users").document(uid)
      docRef
        .update(
          mapOf(
            "displayName" to cleanName,
            "handle" to formattedHandle,
            "city" to city.trim().take(50).ifEmpty { "Banjul" },
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        )
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, "users/${auth.currentUser?.uid}")
      Result.failure(e)
    }
  }

  fun observeVerifiedTurfListings(): Flow<List<TurfListing>> = flow {
    val uid = auth.currentUser?.uid.orEmpty()
    val path = "turfs"
    emitAll(
      wrapSnapshotCatch(
        db.collection("turfs")
          .whereEqualTo("verificationStatus", "verified")
          .snapshots()
          .map { snapshot -> snapshot.documents.mapNotNull { it.toTurfListing() } },
        uid,
        OperationType.LIST,
        path,
      )
    )
  }

  suspend fun fetchVerifiedTurfListingsOnce(): Result<List<TurfListing>> {
    return try {
      requireUserId()
      val snapshot =
        db.collection("turfs")
          .whereEqualTo("verificationStatus", "verified")
          .get()
          .await()
      val list = snapshot.documents.mapNotNull { it.toTurfListing() }
      Result.success(list)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      AppErrorMapper.logError("FootballHubRepo", "fetchVerifiedTurfListingsOnce", e)
      Result.failure(e)
    }
  }

  fun observeVerifiedTurfs(): Flow<List<TurfVenue>> =
    observeVerifiedTurfListings().map { listings -> listings.map { it.toTurfVenue() } }

  fun observeOwnerTurfs(ownerId: String): Flow<List<TurfListing>> = flow {
    val path = "turfs"
    emitAll(
      wrapSnapshotCatch(
        db.collection("turfs")
          .whereEqualTo("ownerId", ownerId)
          .snapshots()
          .map { snapshot -> snapshot.documents.mapNotNull { it.toTurfListing() } },
        ownerId,
        OperationType.LIST,
        path,
      )
    )
  }

  suspend fun verifyOwnerMembershipCode(code: String): Result<Unit> {
    return try {
      val cleanCode = code.trim()
      require(cleanCode.length in 4..64) { "Invalid membership code." }
      val checkId = "chk_${System.currentTimeMillis()}_${(1000..9999).random()}"
      val payload =
        mapOf(
          "code" to cleanCode,
          "createdAt" to FieldValue.serverTimestamp(),
        )
      db.collection("code_checks").document(checkId).set(payload).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      AppErrorMapper.logError("FootballHubRepo", "verifyOwnerMembershipCode", e)
      Result.failure(e)
    }
  }

  suspend fun submitOwnerOnboarding(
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
  ): Result<String> {
    return try {
      val uid = requireUserId()
      val cleanCode = membershipCode.trim().take(64)
      require(cleanCode.length >= 4) { "Invalid membership code." }
      val cleanOwnerName = ownerName.trim().take(50).ifEmpty { "Turf Owner" }
      val cleanPhone = contactPhone.trim().take(30)
      val cleanTurfName = turfName.trim().take(80)
      require(cleanTurfName.length >= 2) { "Please enter your turf name." }

      val (cleanArea, cleanCityLabel) = deriveAreaAndCity(area)
      val cleanFormat = primaryFormat.trim().take(30).ifEmpty { "7-a-side" }
      val safePrice = pricePerHour.coerceIn(50L, 50000L)
      val cleanDesc = description.trim().take(500)
      val cleanOpen =
        GambianSlotTimeHelper.normalizeTimeOrDefault(openTime, GambianSlotTimeHelper.DEFAULT_OPEN_TIME)
      val cleanClose =
        GambianSlotTimeHelper.normalizeTimeOrDefault(closeTime, GambianSlotTimeHelper.DEFAULT_CLOSE_TIME)
      val handleSlug =
        "@" +
          cleanOwnerName
            .lowercase()
            .replace(Regex("[^a-z0-9]"), "")
            .ifEmpty { "owner" }
            .take(18) +
          "_turf"

      val turfId = "turf_${uid.take(12)}_${System.currentTimeMillis()}"
      val fallbackPoint = GambianFootballCatalog.resolveAreaPoint(cleanArea)
      val safeLat = latitude?.takeIf { it in -90.0..90.0 } ?: fallbackPoint.latitude
      val safeLon = longitude?.takeIf { it in -180.0..180.0 } ?: fallbackPoint.longitude

      val amenities =
        if (facilities.isNotEmpty()) {
          (listOf(cleanFormat) + facilities).map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(12)
        } else {
          buildList {
            add(cleanFormat)
            if (hasFloodlights) add("Floodlights")
            add("Changing rooms")
          }
        }
      val generatedSlots =
        GambianSlotTimeHelper.generateSlotWindows(
            cleanOpen,
            cleanClose,
            GambianSlotTimeHelper.DEFAULT_SLOT_MINUTES,
          )
          .map { "${it.startTime}–${it.endTime}" }
          .take(24)
          .ifEmpty { listOf("16:00–17:00", "17:00–18:00", "18:00–19:00") }

      val cleanPhotos = photos.filter { it.isNotBlank() && it.length <= 140_000 }.take(6)

      val userRef = db.collection("users").document(uid)
      val turfRef = db.collection("turfs").document(turfId)

      val userPayload =
        mapOf(
          "userId" to uid,
          "role" to "owner_pending",
          "membershipCode" to cleanCode,
          "primaryTurfId" to turfId,
          "contactPhone" to cleanPhone,
          "displayName" to cleanOwnerName,
          "handle" to handleSlug,
          "city" to cleanArea.take(50),
          "onboardingCompleted" to true,
          "matchesPlayed" to 0L,
          "wins" to 0L,
          "trophies" to 0L,
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )

      val turfPayload =
        mapOf(
          "ownerId" to uid,
          "name" to cleanTurfName,
          "area" to cleanArea,
          "city" to cleanCityLabel,
          "latitude" to safeLat,
          "longitude" to safeLon,
          "pricePerHour" to safePrice,
          "primaryFormat" to cleanFormat,
          "amenities" to amenities,
          "timeSlots" to generatedSlots,
          "openTime" to cleanOpen,
          "closeTime" to cleanClose,
          "slotMinutes" to GambianSlotTimeHelper.DEFAULT_SLOT_MINUTES,
          "maxBookingMinutes" to GambianSlotTimeHelper.DEFAULT_MAX_BOOKING_MINUTES,
          "photos" to cleanPhotos,
          "description" to cleanDesc,
          "contactPhone" to cleanPhone,
          "verificationStatus" to "pending",
          "isOpen" to true,
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )

      val batch = db.batch()
      batch.set(userRef, userPayload)
      batch.set(turfRef, turfPayload)
      batch.commit().await()
      Result.success(turfId)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, "users/${auth.currentUser?.uid}")
      Result.failure(e)
    }
  }

  private fun deriveAreaAndCity(rawAddress: String): Pair<String, String> {
    val cleanAddress = rawAddress.trim().take(80).ifEmpty { "Serrekunda, The Gambia" }
    val firstSegment = cleanAddress.split(",").firstOrNull()?.trim().orEmpty()
    val area =
      when {
        firstSegment.length >= 2 -> firstSegment.take(60)
        cleanAddress.length >= 2 -> cleanAddress.take(60)
        else -> "Serrekunda"
      }
    val city =
      if (cleanAddress.length >= 2) cleanAddress.take(80)
      else "$area, The Gambia".take(80)
    return area to city
  }

  suspend fun saveTurfDetails(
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
  ): Result<Unit> {
    return try {
      requireUserId()
      val cleanName = turfName.trim().take(80)
      require(cleanName.length >= 2) { "Please enter your turf name." }
      val (cleanArea, cleanCity) = deriveAreaAndCity(address)
      val cleanFormat = primaryFormat.trim().take(30).ifEmpty { "7-a-side" }
      val safePrice = pricePerHour.coerceIn(50L, 50000L)
      val cleanOpen =
        GambianSlotTimeHelper.normalizeTimeOrDefault(openTime, GambianSlotTimeHelper.DEFAULT_OPEN_TIME)
      val cleanClose =
        GambianSlotTimeHelper.normalizeTimeOrDefault(closeTime, GambianSlotTimeHelper.DEFAULT_CLOSE_TIME)
      val openMins = GambianSlotTimeHelper.parseHhMmToMinutes(cleanOpen) ?: (8 * 60)
      val closeMins = GambianSlotTimeHelper.parseHhMmToMinutes(cleanClose) ?: (23 * 60)
      require(closeMins > openMins) { "Closing time must be after opening time." }
      val safeDuration = GambianSlotTimeHelper.normalizeSlotMinutes(slotMinutes)
      val safeMaxBookingMinutes = GambianSlotTimeHelper.normalizeMaxBookingMinutes(maxBookingMinutes)
      val amenities =
        (listOf(cleanFormat) + facilities)
          .map { it.trim() }
          .filter { it.isNotEmpty() }
          .distinct()
          .take(12)
      val timeSlots =
        GambianSlotTimeHelper.generateSlotWindows(cleanOpen, cleanClose, safeDuration)
          .map { "${it.startTime}–${it.endTime}" }
          .take(24)
          .ifEmpty { listOf("16:00–17:00") }
      val cleanPhotos = photos.filter { it.isNotBlank() && it.length <= 140_000 }.take(6)

      db.collection("turfs")
        .document(turfId)
        .update(
          mapOf(
            "name" to cleanName,
            "area" to cleanArea,
            "city" to cleanCity,
            "latitude" to latitude.coerceIn(-90.0, 90.0),
            "longitude" to longitude.coerceIn(-180.0, 180.0),
            "pricePerHour" to safePrice,
            "primaryFormat" to cleanFormat,
            "amenities" to amenities,
            "timeSlots" to timeSlots,
            "openTime" to cleanOpen,
            "closeTime" to cleanClose,
            "slotMinutes" to safeDuration,
            "maxBookingMinutes" to safeMaxBookingMinutes,
            "photos" to cleanPhotos,
            "description" to description.trim().take(500),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        )
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, "turfs/$turfId")
      Result.failure(e)
    }
  }

  suspend fun ensureTurfScheduleDefaults(turfId: String): Result<Unit> {
    return try {
      val turfRef = db.collection("turfs").document(turfId)
      val doc = turfRef.get().await()
      if (!doc.exists()) return Result.success(Unit)

      val timeRegex = Regex("^(([01][0-9]|2[0-3]):[0-5][0-9]|24:00)$")
      val updates = mutableMapOf<String, Any>()
      val existingOpen = doc.getString("openTime")
      if (existingOpen.isNullOrBlank() || !existingOpen.matches(timeRegex)) {
        updates["openTime"] = GambianSlotTimeHelper.DEFAULT_OPEN_TIME
      }
      val existingClose = doc.getString("closeTime")
      if (existingClose.isNullOrBlank() || !existingClose.matches(timeRegex)) {
        updates["closeTime"] = GambianSlotTimeHelper.DEFAULT_CLOSE_TIME
      }
      val existingDuration = doc.getLong("slotMinutes")
      if (existingDuration != 60L && existingDuration != 90L) {
        updates["slotMinutes"] = GambianSlotTimeHelper.DEFAULT_SLOT_MINUTES
      }
      val existingMaxBooking = doc.getLong("maxBookingMinutes")
      if (existingMaxBooking == null || !GambianSlotTimeHelper.MAX_BOOKING_DURATION_OPTIONS.contains(existingMaxBooking)) {
        updates["maxBookingMinutes"] = GambianSlotTimeHelper.DEFAULT_MAX_BOOKING_MINUTES
      }
      val existingPrice = doc.getLong("pricePerHour")
      if (existingPrice == null || existingPrice < 50L) {
        updates["pricePerHour"] = 400L
      }
      if (updates.isNotEmpty()) {
        updates["updatedAt"] = FieldValue.serverTimestamp()
        turfRef.update(updates).await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, "turfs/$turfId")
      Result.failure(e)
    }
  }

  suspend fun updateTurfSettings(
    turfId: String,
    openTime: String,
    closeTime: String,
    slotMinutes: Long,
    pricePerHour: Long,
    maxBookingMinutes: Long = GambianSlotTimeHelper.DEFAULT_MAX_BOOKING_MINUTES,
  ): Result<Unit> {
    return try {
      requireUserId()
      val cleanOpen =
        GambianSlotTimeHelper.normalizeTimeOrDefault(openTime, GambianSlotTimeHelper.DEFAULT_OPEN_TIME)
      val cleanClose =
        GambianSlotTimeHelper.normalizeTimeOrDefault(closeTime, GambianSlotTimeHelper.DEFAULT_CLOSE_TIME)
      val openMins = GambianSlotTimeHelper.parseHhMmToMinutes(cleanOpen) ?: (8 * 60)
      val closeMins = GambianSlotTimeHelper.parseHhMmToMinutes(cleanClose) ?: (23 * 60)
      require(closeMins > openMins) { "Closing time must be after opening time." }
      val safeDuration = GambianSlotTimeHelper.normalizeSlotMinutes(slotMinutes)
      val safePrice = pricePerHour.coerceIn(50L, 50000L)
      val safeMaxBooking = GambianSlotTimeHelper.normalizeMaxBookingMinutes(maxBookingMinutes)

      db.collection("turfs")
        .document(turfId)
        .update(
          mapOf(
            "openTime" to cleanOpen,
            "closeTime" to cleanClose,
            "slotMinutes" to safeDuration,
            "maxBookingMinutes" to safeMaxBooking,
            "pricePerHour" to safePrice,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        )
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, "turfs/$turfId")
      Result.failure(e)
    }
  }

  private fun openingHoursFromTurfSnapIfPresent(turfSnap: DocumentSnapshot): TurfOpeningHours? {
    @Suppress("UNCHECKED_CAST")
    val map = turfSnap.get("openingHours") as? Map<String, Any?> ?: return null
    val mode = (map["mode"] as? String).orEmpty()
    if (mode != TurfOpeningHours.MODE_24_7 && mode != TurfOpeningHours.MODE_CUSTOM) return null
    val open = (map["openTime"] as? String).orEmpty()
    val close = (map["closeTime"] as? String).orEmpty()
    return TurfOpeningHours(mode = mode, openTime = open, closeTime = close).normalized()
  }

  private fun DocumentSnapshot.toTurfListing(): TurfListing? {
    val base =
      toObject(TurfListing::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        ?: return null
    val parsedHours = openingHoursFromTurfSnapIfPresent(this)
    return if (parsedHours != null && parsedHours != base.openingHours) {
      base.copy(openingHours = parsedHours)
    } else {
      base
    }
  }

  private fun openingHoursFromTurfSnap(
    turfSnap: DocumentSnapshot,
    fallbackOpen: String = GambianSlotTimeHelper.DEFAULT_OPEN_TIME,
    fallbackClose: String = GambianSlotTimeHelper.DEFAULT_CLOSE_TIME,
  ): TurfOpeningHours {
    openingHoursFromTurfSnapIfPresent(turfSnap)?.let { return it }
    val openStr = turfSnap.getString("openTime") ?: fallbackOpen
    val closeStr = turfSnap.getString("closeTime") ?: fallbackClose
    return TurfOpeningHours(
      mode = TurfOpeningHours.MODE_CUSTOM,
      openTime = openStr,
      closeTime = closeStr,
    ).normalized()
  }

  /**
   * Saves the dedicated `openingHours` field on `turfs/{turfId}` without touching
   * turf card/form fields or existing bookings.
   */
  suspend fun updateTurfOpeningHours(
    turfId: String,
    openingHours: TurfOpeningHours,
  ): Result<Unit> {
    return try {
      requireUserId()
      val norm = openingHours.normalized()
      if (!norm.is24Hours()) {
        val bands = GambianSlotTimeHelper.openMinuteBands(norm)
        if (bands.isEmpty()) {
          return Result.failure(FriendlyDomainException("Closing time must be different from opening time."))
        }
      }
      db.collection("turfs")
        .document(turfId)
        .update(
          mapOf(
            "openingHours" to
              mapOf(
                "mode" to norm.mode,
                "openTime" to norm.openTime,
                "closeTime" to norm.closeTime,
              ),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        )
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, "turfs/$turfId")
      Result.failure(e)
    }
  }


  fun observeTurfBookings(turfId: String): Flow<List<TurfVenueBooking>> = flow {
    val uid = auth.currentUser?.uid.orEmpty()
    val path = "turfs/$turfId/bookings"
    emitAll(
      wrapSnapshotCatch(
        db.collection("turfs")
          .document(turfId)
          .collection("bookings")
          .snapshots()
          .map { snapshot ->
            snapshot
              .toObjects(
                TurfVenueBooking::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
              )
              .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
          },
        uid,
        OperationType.LIST,
        path,
      )
    )
  }


  fun observeBookings(userId: String): Flow<List<TurfBooking>> = flow {
    val path = "users/$userId/bookings"
    emitAll(
      wrapSnapshotCatch(
        db.collection("users").document(userId).collection("bookings").snapshots().map { snapshot ->
          snapshot.toObjects(
            TurfBooking::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
          )
        },
        userId,
        OperationType.LIST,
        path,
      )
    )
  }

  suspend fun createBooking(
    turf: TurfVenue,
    dateLabel: String,
    timeSlot: String,
    pitchFormat: String = turf.primaryFormat,
  ): Result<String> {
    return try {
      val uid = requireUserId()
      val docRef = db.collection("users").document(uid).collection("bookings").document()
      val payload =
        mapOf(
          "userId" to uid,
          "turfId" to turf.id,
          "turfName" to turf.name,
          "turfLocation" to turf.city,
          "pricePerHour" to turf.pricePerHour.toLong(),
          "dateLabel" to dateLabel,
          "timeSlot" to timeSlot,
          "pitchFormat" to pitchFormat,
          "status" to "confirmed",
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      docRef.set(payload).await()
      Result.success(docRef.id)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, "users/${auth.currentUser?.uid}/bookings")
      Result.failure(e)
    }
  }

  suspend fun cancelBooking(bookingId: String): Result<Unit> {
    return try {
      val uid = requireUserId()
      val docRef = db.collection("users").document(uid).collection("bookings").document(bookingId)
      docRef.update(mapOf("status" to "cancelled", "updatedAt" to FieldValue.serverTimestamp())).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, "users/${auth.currentUser?.uid}/bookings/$bookingId")
      Result.failure(e)
    }
  }

  fun observeRegistrations(userId: String): Flow<List<TournamentRegistration>> = flow {
    val path = "users/$userId/registrations"
    emitAll(
      wrapSnapshotCatch(
        db.collection("users").document(userId).collection("registrations").snapshots().map { snapshot ->
          snapshot.toObjects(
            TournamentRegistration::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
          )
        },
        userId,
        OperationType.LIST,
        path,
      )
    )
  }

  suspend fun registerForTournament(tournament: Tournament, teamName: String): Result<String> {
    return try {
      val uid = requireUserId()
      val docRef = db.collection("users").document(uid).collection("registrations").document(tournament.id)
      val existing = docRef.get().await()
      if (existing.exists() && existing.getString("status") == "registered") {
        return Result.success(docRef.id)
      }
      val payload =
        mapOf(
          "userId" to uid,
          "tournamentId" to tournament.id,
          "tournamentTitle" to tournament.title,
          "teamName" to teamName.trim().take(80).ifEmpty { "Brikama Warriors" },
          "location" to tournament.location,
          "dateRange" to tournament.dateRange,
          "prizePool" to tournament.prizePool,
          "status" to "registered",
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      docRef.set(payload).await()
      Result.success(docRef.id)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, "users/${auth.currentUser?.uid}/registrations")
      Result.failure(e)
    }
  }

  fun observeOwnerTournaments(ownerId: String): Flow<List<TurfTournament>> = flow {
    val path = "tournaments"
    emitAll(
      wrapSnapshotCatch(
        db.collection(path)
          .whereEqualTo("ownerId", ownerId)
          .snapshots()
          .map { snapshot ->
            snapshot
              .toObjects(
                TurfTournament::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
              )
              .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
          },
        ownerId,
        OperationType.LIST,
        path,
      )
    )
  }

  fun observePublicTournaments(): Flow<List<TurfTournament>> = flow {
    val uid = requireUserId()
    val path = "tournaments"
    emitAll(
      wrapSnapshotCatch(
        db.collection(path)
          .whereIn("status", listOf("open", "ongoing", "completed"))
          .snapshots()
          .map { snapshot ->
            snapshot
              .toObjects(
                TurfTournament::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
              )
              .sortedWith(
                compareBy<TurfTournament> {
                  when (it.status) {
                    "open" -> 0
                    "ongoing" -> 1
                    else -> 2
                  }
                }.thenByDescending { it.createdAt?.toDate()?.time ?: 0L }
              )
          },
        uid,
        OperationType.LIST,
        path,
      )
    )
  }

  fun observeTournamentMatches(tournamentId: String): Flow<List<TournamentMatch>> = flow {
    val uid = requireUserId()
    val path = "tournaments/$tournamentId/matches"
    emitAll(
      wrapSnapshotCatch(
        db.collection("tournaments")
          .document(tournamentId)
          .collection("matches")
          .orderBy("round", Query.Direction.ASCENDING)
          .orderBy("matchNumber", Query.Direction.ASCENDING)
          .snapshots()
          .map { snapshot ->
            snapshot.toObjects(
              TournamentMatch::class.java,
              DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            )
          },
        uid,
        OperationType.LIST,
        path,
      )
    )
  }

  fun observeTournamentRegistrations(tournamentId: String): Flow<List<TeamTournamentRegistration>> = flow {
    val uid = requireUserId()
    val path = "tournaments/$tournamentId/registrations"
    emitAll(
      wrapSnapshotCatch(
        db.collection("tournaments")
          .document(tournamentId)
          .collection("registrations")
          .snapshots()
          .map { snapshot ->
            snapshot
              .toObjects(
                TeamTournamentRegistration::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
              )
              .sortedBy { it.createdAt?.toDate()?.time ?: 0L }
          },
        uid,
        OperationType.LIST,
        path,
      )
    )
  }

  suspend fun saveTournament(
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
  ): Result<String> {
    return try {
      val uid = requireUserId()
      if (turf.verificationStatus != "verified" || turf.ownerId != uid) {
        return Result.failure(
          FriendlyDomainException("Only a verified owner of a verified turf can create tournaments.")
        )
      }
      val cleanName = name.trim().take(80)
      val cleanPrize = prizeText.trim().take(120)
      val cleanRules = rules.trim().take(2000)
      val cleanBanner = bannerPhoto.trim().take(140000)
      val cleanFormat =
        format.trim().takeIf { it in listOf("knockout", "league", "groups_knockout") }
          ?: return Result.failure(FriendlyDomainException("Select Knockout, League, or Groups + Knockout."))
      val cleanTurfName = turf.name.trim().take(80).ifEmpty { "Verified Turf" }
      val cleanTurfArea = turf.area.ifBlank { turf.city }.trim().take(60).ifEmpty { "The Gambia" }

      if (cleanName.length < 2) {
        return Result.failure(FriendlyDomainException("Enter a tournament name (at least 2 characters)."))
      }
      if (!GambianSlotTimeHelper.isValidIsoDate(startDate) ||
        !GambianSlotTimeHelper.isValidIsoDate(endDate) ||
        !GambianSlotTimeHelper.isValidIsoDate(registrationDeadline)
      ) {
        return Result.failure(FriendlyDomainException("Use YYYY-MM-DD format for all tournament dates."))
      }
      if (endDate < startDate) {
        return Result.failure(FriendlyDomainException("End date cannot be before start date."))
      }
      if (cleanPrize.isEmpty()) {
        return Result.failure(FriendlyDomainException("Enter a prize description."))
      }
      if (maxTeams !in listOf(4L, 8L, 16L)) {
        return Result.failure(FriendlyDomainException("Max teams must be 4, 8, or 16."))
      }
      if (entryFee !in 0L..100000L) {
        return Result.failure(FriendlyDomainException("Entry fee must be between D0 and D100,000."))
      }

      if (existingTournament == null) {
        val docRef = db.collection("tournaments").document()
        val payload =
          mapOf(
            "ownerId" to uid,
            "turfId" to turf.id,
            "turfName" to cleanTurfName,
            "turfArea" to cleanTurfArea,
            "name" to cleanName,
            "bannerPhoto" to cleanBanner,
            "format" to cleanFormat,
            "stage" to "registration",
            "startDate" to startDate.trim(),
            "endDate" to endDate.trim(),
            "registrationDeadline" to registrationDeadline.trim(),
            "maxTeams" to maxTeams,
            "entryFee" to entryFee,
            "prizeText" to cleanPrize,
            "rules" to cleanRules,
            "status" to if (publishNow) "open" else "draft",
            "approvedCount" to 0L,
            "pendingCount" to 0L,
            "registeredTeamsCount" to 0L,
            "approvedTeamNames" to emptyList<String>(),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        docRef.set(payload).await()
        Result.success(docRef.id)
      } else {
        if (!existingTournament.canEditFeeAndMaxTeams() &&
          (entryFee != existingTournament.entryFee || maxTeams != existingTournament.maxTeams)
        ) {
          return Result.failure(
            FriendlyDomainException("Entry fee and max teams cannot change after teams have registered.")
          )
        }
        val effectiveMaxTeams =
          if (!existingTournament.canEditFeeAndMaxTeams()) existingTournament.maxTeams else maxTeams
        val effectiveEntryFee =
          if (!existingTournament.canEditFeeAndMaxTeams()) existingTournament.entryFee else entryFee
        val effectiveFormat =
          if (existingTournament.canEditFormatSetup()) cleanFormat else existingTournament.format
        val nextStatus =
          if (publishNow && existingTournament.status == "draft") "open"
          else existingTournament.status
        val docRef = db.collection("tournaments").document(existingTournament.id)
        docRef
          .update(
            mapOf(
              "turfName" to cleanTurfName,
              "turfArea" to cleanTurfArea,
              "name" to cleanName,
              "bannerPhoto" to cleanBanner,
              "format" to effectiveFormat,
              "startDate" to startDate.trim(),
              "endDate" to endDate.trim(),
              "registrationDeadline" to registrationDeadline.trim(),
              "maxTeams" to effectiveMaxTeams,
              "entryFee" to effectiveEntryFee,
              "prizeText" to cleanPrize,
              "rules" to cleanRules,
              "status" to nextStatus,
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          )
          .await()
        Result.success(existingTournament.id)
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, "tournaments")
      Result.failure(e)
    }
  }

  /**
   * Publish strictly transitions status from 'draft' to 'open' on the single existing document.
   */
  suspend fun publishDraftTournament(tournamentId: String): Result<Unit> {
    return try {
      requireUserId()
      db.collection("tournaments")
        .document(tournamentId)
        .update(
          mapOf(
            "status" to "open",
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        )
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, "tournaments/$tournamentId")
      Result.failure(e)
    }
  }

  suspend fun updateTournamentStatus(
    tournamentId: String,
    newStatus: String,
    winnerTeamName: String? = null,
  ): Result<Unit> {
    return try {
      requireUserId()
      val updates = mutableMapOf<String, Any>(
        "status" to newStatus,
        "updatedAt" to FieldValue.serverTimestamp(),
      )
      val cleanWinner = winnerTeamName?.trim()?.take(80).orEmpty()
      if (cleanWinner.isNotEmpty()) {
        updates["winnerTeamName"] = cleanWinner
      }
      db.collection("tournaments").document(tournamentId).update(updates).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, "tournaments/$tournamentId")
      Result.failure(e)
    }
  }

  suspend fun registerForPublishedTournament(
    tournament: TurfTournament,
    teamName: String,
    captainName: String,
    captainPhone: String,
  ): Result<String> {
    return try {
      val uid = requireUserId()
      val cleanTeam = teamName.trim().take(80)
      val cleanCaptain = captainName.trim().take(60)
      val cleanPhone = captainPhone.trim().take(30)
      if (cleanTeam.isEmpty()) {
        return Result.failure(FriendlyDomainException("Enter your squad name."))
      }
      if (cleanCaptain.isEmpty()) {
        return Result.failure(FriendlyDomainException("Enter the captain name."))
      }
      if (cleanPhone.length < 4) {
        return Result.failure(FriendlyDomainException("Enter a valid captain phone number."))
      }

      val tourRef = db.collection("tournaments").document(tournament.id)
      val teamRegRef = tourRef.collection("registrations").document(uid)
      val userRegRef = db.collection("users").document(uid).collection("registrations").document(tournament.id)

      db.runTransaction { tx ->
        val tourSnap = tx.get(tourRef)
        val existingTeamReg = tx.get(teamRegRef)
        val existingUserReg = tx.get(userRegRef)

        if (existingTeamReg.exists()) {
          throw FriendlyDomainException("You have already submitted a registration for this tournament.")
        }
        if (tourSnap.getString("format").isNullOrBlank() ||
          tourSnap.getLong("approvedCount") == null ||
          tourSnap.getLong("pendingCount") == null
        ) {
          throw FriendlyDomainException(
            "This tournament uses an older format. Ask the turf owner to recreate it."
          )
        }
        val liveStatus = tourSnap.getString("status") ?: "draft"
        if (liveStatus != "open") {
          throw FriendlyDomainException("Registration is no longer open for this tournament.")
        }
        val liveDeadline = tourSnap.getString("registrationDeadline") ?: tournament.registrationDeadline
        if (liveDeadline < GambianSlotTimeHelper.todayIsoDateGmt()) {
          throw FriendlyDomainException("The registration deadline has passed for this tournament.")
        }
        val currentApproved = tourSnap.getLong("approvedCount") ?: 0L
        val currentPending = tourSnap.getLong("pendingCount") ?: 0L
        val maxTeams = tourSnap.getLong("maxTeams") ?: tournament.maxTeams
        if (currentApproved >= maxTeams) {
          throw FriendlyDomainException("All $maxTeams team spots are already approved.")
        }

        val liveTurfId = tourSnap.getString("turfId") ?: tournament.turfId
        val liveOwnerId = tourSnap.getString("ownerId") ?: tournament.ownerId

        tx.set(
          teamRegRef,
          mapOf(
            "userId" to uid,
            "tournamentId" to tournament.id,
            "turfId" to liveTurfId,
            "ownerId" to liveOwnerId,
            "teamName" to cleanTeam,
            "captainName" to cleanCaptain,
            "captainPhone" to cleanPhone,
            "status" to "pending",
            "paid" to false,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        )
        tx.update(
          tourRef,
          mapOf(
            "pendingCount" to (currentPending + 1L),
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        )
        if (!existingUserReg.exists()) {
          tx.set(
            userRegRef,
            mapOf(
              "userId" to uid,
              "tournamentId" to tournament.id,
              "tournamentTitle" to (tourSnap.getString("name") ?: tournament.name).take(100),
              "teamName" to cleanTeam,
              "location" to "${tournament.turfName} • ${tournament.turfArea}".take(80),
              "dateRange" to GambianSlotTimeHelper.formatTournamentDateRange(
                tournament.startDate,
                tournament.endDate,
              ).take(60),
              "prizePool" to tournament.prizeText.take(40).ifEmpty { "Trophy" },
              "status" to "registered",
              "createdAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            ),
          )
        }
      }.await()

      Result.success(tournament.id)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, "tournaments/${tournament.id}/registrations")
      Result.failure(e)
    }
  }

  suspend fun updateTeamRegistrationDecision(
    tournamentId: String,
    registration: TeamTournamentRegistration,
    newStatus: String,
  ): Result<Unit> {
    return try {
      requireUserId()
      val tourRef = db.collection("tournaments").document(tournamentId)
      val regRef = tourRef.collection("registrations").document(registration.id)

      db.runTransaction { tx ->
        val tourSnap = tx.get(tourRef)
        val regSnap = tx.get(regRef)
        if (!regSnap.exists()) {
          throw FriendlyDomainException("Registration record not found.")
        }
        val prevStatus = regSnap.getString("status") ?: "pending"
        if (prevStatus == newStatus) return@runTransaction

        val currentApproved = tourSnap.getLong("approvedCount") ?: 0L
        val currentPending = tourSnap.getLong("pendingCount") ?: 0L
        val maxTeams = tourSnap.getLong("maxTeams") ?: 16L
        val currentApprovedNames =
          (tourSnap.get("approvedTeamNames") as? List<*>).orEmpty().filterIsInstance<String>()
        val teamName = regSnap.getString("teamName") ?: registration.teamName

        val decision =
          try {
            TurfTournament.computeRegistrationDecision(
              currentApprovedCount = currentApproved,
              currentPendingCount = currentPending,
              currentApprovedNames = currentApprovedNames,
              maxTeams = maxTeams,
              teamName = teamName,
              prevStatus = prevStatus,
              newStatus = newStatus,
            ) ?: return@runTransaction
          } catch (e: IllegalStateException) {
            throw FriendlyDomainException(e.message ?: "Cannot approve: all $maxTeams spots are already approved.")
          }

        tx.update(
          regRef,
          mapOf(
            "status" to newStatus,
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        )
        tx.update(
          tourRef,
          mapOf(
            "approvedCount" to decision.approvedCount,
            "pendingCount" to decision.pendingCount,
            "registeredTeamsCount" to decision.approvedCount,
            "approvedTeamNames" to decision.approvedTeamNames,
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        )
      }.await()

      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, "tournaments/$tournamentId/registrations/${registration.id}")
      Result.failure(e)
    }
  }

  suspend fun toggleTeamRegistrationPaid(
    tournamentId: String,
    registrationId: String,
    paid: Boolean,
  ): Result<Unit> {
    return try {
      requireUserId()
      db.collection("tournaments")
        .document(tournamentId)
        .collection("registrations")
        .document(registrationId)
        .update(
          mapOf(
            "paid" to paid,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        )
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, "tournaments/$tournamentId/registrations/$registrationId")
      Result.failure(e)
    }
  }

  fun tournamentRangeId(tournamentId: String, matchId: String): String =
    "tour_${tournamentId}_${matchId}".take(128)

  private fun matchSeedToFirestoreMap(
    seed: GeneratedMatchSeed,
    createdAtValue: Any = FieldValue.serverTimestamp(),
  ): Map<String, Any?> =
    mapOf(
      "round" to seed.round.toLong(),
      "matchNumber" to seed.matchNumber.toLong(),
      "stage" to seed.stage,
      "group" to seed.group,
      "matchday" to seed.matchday?.toLong(),
      "homeTeam" to seed.homeTeam,
      "awayTeam" to seed.awayTeam,
      "status" to seed.status,
      "scheduledAtMillis" to null,
      "durationMinutes" to null,
      "homeScore" to null,
      "awayScore" to null,
      "decidedOnPenalties" to false,
      "penaltyWinner" to null,
      "walkover" to false,
      "winner" to seed.winner,
      "nextMatchId" to seed.nextMatchId,
      "slot" to seed.slot,
      "createdAt" to createdAtValue,
      "updatedAt" to FieldValue.serverTimestamp(),
    )

  suspend fun generateKnockoutFixtures(
    tournamentId: String,
    shuffle: Boolean = false,
  ): Result<Unit> =
    generateFixtures(
      tournamentId = tournamentId,
      format = "knockout",
      shuffle = shuffle,
    )

  /**
   * Closes registration (`status -> "ongoing"`) and generates the initial match schedule
   * for Knockout, League, or Groups + Knockout inside one atomic transaction.
   */
  suspend fun generateFixtures(
    tournamentId: String,
    format: String,
    groupCount: Int? = null,
    advancePerGroup: Int? = null,
    shuffle: Boolean = false,
  ): Result<Unit> {
    return try {
      requireUserId()
      val cleanFormat =
        format.trim().takeIf { it in listOf("knockout", "league", "groups_knockout") }
          ?: return Result.failure(FriendlyDomainException("Select Knockout, League, or Groups + Knockout."))

      val tourRef = db.collection("tournaments").document(tournamentId)
      val matchesCol = tourRef.collection("matches")

      val existingMatchSnap = matchesCol.limit(1).get().await()
      if (!existingMatchSnap.isEmpty) {
        return Result.failure(
          FriendlyDomainException("Fixtures have already been generated for this tournament.")
        )
      }

      db.runTransaction { tx ->
        val tourSnap = tx.get(tourRef)
        if (!tourSnap.exists()) {
          throw FriendlyDomainException("Tournament not found.")
        }
        val liveStatus = tourSnap.getString("status") ?: "draft"
        if (liveStatus !in listOf("open", "closed")) {
          throw FriendlyDomainException("Fixtures can only be generated while registration is open or closed.")
        }
        val approvedNames =
          (tourSnap.get("approvedTeamNames") as? List<*>).orEmpty()
            .filterIsInstance<String>()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        if (approvedNames.size < 2) {
          throw FriendlyDomainException("Approve at least 2 teams before generating fixtures.")
        }

        val generatedSeeds: List<GeneratedMatchSeed>
        val tourUpdates = mutableMapOf<String, Any?>(
          "format" to cleanFormat,
          "status" to "ongoing",
          "groupQualifiers" to emptyMap<String, List<String>>(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )

        when (cleanFormat) {
          "knockout" -> {
            generatedSeeds =
              KnockoutTournamentEngine.generateKnockoutBracket(
                approvedTeamNames = approvedNames,
                shuffle = shuffle,
              )
            tourUpdates["stage"] = "knockout"
            tourUpdates["groupCount"] = null
            tourUpdates["advancePerGroup"] = null
            tourUpdates["groups"] = emptyMap<String, List<String>>()
          }
          "league" -> {
            generatedSeeds =
              LeagueAndGroupEngine.generateRoundRobinMatches(
                teamNames = approvedNames,
                stage = "league",
                group = null,
                shuffle = shuffle,
              )
            tourUpdates["stage"] = "league"
            tourUpdates["groupCount"] = null
            tourUpdates["advancePerGroup"] = null
            tourUpdates["groups"] = emptyMap<String, List<String>>()
          }
          else -> {
            val gCount = groupCount ?: 2
            val adv = advancePerGroup ?: 2
            val validation =
              LeagueAndGroupEngine.validateGroupsKnockoutSetup(
                approvedTeamCount = approvedNames.size,
                groupCount = gCount,
                advancePerGroup = adv,
              )
            if (!validation.isValid) {
              throw FriendlyDomainException(validation.errorReason ?: "Invalid Groups + Knockout setup.")
            }
            val assignedGroups =
              LeagueAndGroupEngine.assignBalancedGroups(
                approvedTeamNames = approvedNames,
                groupCount = gCount,
                advancePerGroup = adv,
                shuffle = shuffle,
              )
            generatedSeeds = LeagueAndGroupEngine.generateAllGroupStageMatches(assignedGroups)
            tourUpdates["stage"] = "groups"
            tourUpdates["groupCount"] = gCount.toLong()
            tourUpdates["advancePerGroup"] = adv.toLong()
            tourUpdates["groups"] = assignedGroups
          }
        }

        val firstSeedId = generatedSeeds.first().id
        if (tx.get(matchesCol.document(firstSeedId)).exists()) {
          throw FriendlyDomainException("Fixtures have already been generated for this tournament.")
        }

        generatedSeeds.forEach { seed ->
          tx.set(matchesCol.document(seed.id), matchSeedToFirestoreMap(seed))
        }
        tx.update(tourRef, tourUpdates)
        null
      }.await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, "tournaments/$tournamentId/matches")
      Result.failure(e)
    }
  }

  /**
   * Re-randomizes matchups ONLY before any non-BYE match has been scheduled, started, or completed
   * (and before group qualifiers are confirmed into knockout).
   */
  suspend fun shuffleDraw(tournamentId: String): Result<Unit> {
    return try {
      requireUserId()
      val tourRef = db.collection("tournaments").document(tournamentId)
      val matchesCol = tourRef.collection("matches")
      val existingQuerySnap = matchesCol.get().await()
      val existingIds = existingQuerySnap.documents.map { it.id }

      db.runTransaction { tx ->
        val tourSnap = tx.get(tourRef)
        if (!tourSnap.exists()) {
          throw FriendlyDomainException("Tournament not found.")
        }
        val liveStatus = tourSnap.getString("status") ?: "draft"
        if (liveStatus != "ongoing") {
          throw FriendlyDomainException("Shuffle Draw is available once fixtures are generated and while the tournament is ongoing.")
        }
        val liveFormat = tourSnap.getString("format") ?: "knockout"
        val liveStage = tourSnap.getString("stage") ?: ""
        if (liveFormat == "groups_knockout" && liveStage in listOf("knockout", "completed")) {
          throw FriendlyDomainException("Cannot shuffle group draw after knockout qualifiers have been confirmed.")
        }

        val existingDocs = existingIds.associateWith { id -> tx.get(matchesCol.document(id)) }
        val existingMatches =
          existingDocs.values.mapNotNull { snap ->
            if (snap.exists()) snap.toObject(TournamentMatch::class.java) else null
          }
        if (existingMatches.isEmpty()) {
          throw FriendlyDomainException("No fixtures exist yet to shuffle.")
        }
        val hasScheduledOrPlayed =
          existingMatches.any { m ->
            m.scheduledAtMillis != null ||
              m.status == "live" ||
              (m.status == "completed" && m.awayTeam != KnockoutTournamentEngine.BYE_LABEL)
          }
        if (hasScheduledOrPlayed) {
          throw FriendlyDomainException("Draw cannot be shuffled after any match has been scheduled or played.")
        }

        val approvedNames =
          (tourSnap.get("approvedTeamNames") as? List<*>).orEmpty()
            .filterIsInstance<String>()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        if (approvedNames.size < 2) {
          throw FriendlyDomainException("At least 2 approved teams are required to shuffle the draw.")
        }

        val newSeeds: List<GeneratedMatchSeed>
        var updatedGroups: Map<String, List<String>>? = null
        when (liveFormat) {
          "knockout" -> {
            newSeeds =
              KnockoutTournamentEngine.generateKnockoutBracket(
                approvedTeamNames = approvedNames,
                shuffle = true,
              )
          }
          "league" -> {
            newSeeds =
              LeagueAndGroupEngine.generateRoundRobinMatches(
                teamNames = approvedNames,
                stage = "league",
                group = null,
                shuffle = true,
              )
          }
          else -> {
            val gCount = (tourSnap.getLong("groupCount") ?: 2L).toInt()
            val adv = (tourSnap.getLong("advancePerGroup") ?: 2L).toInt()
            val assignedGroups =
              LeagueAndGroupEngine.assignBalancedGroups(
                approvedTeamNames = approvedNames,
                groupCount = gCount,
                advancePerGroup = adv,
                shuffle = true,
              )
            updatedGroups = assignedGroups
            newSeeds = LeagueAndGroupEngine.generateAllGroupStageMatches(assignedGroups)
          }
        }

        val newIds = newSeeds.map { it.id }.toSet()
        existingDocs.forEach { (oldId, oldSnap) ->
          if (oldSnap.exists() && oldId !in newIds) {
            tx.delete(matchesCol.document(oldId))
          }
        }
        newSeeds.forEach { seed ->
          val prevCreatedAt = existingDocs[seed.id]?.takeIf { it.exists() }?.getTimestamp("createdAt")
          tx.set(
            matchesCol.document(seed.id),
            matchSeedToFirestoreMap(
              seed = seed,
              createdAtValue = prevCreatedAt ?: FieldValue.serverTimestamp(),
            ),
          )
        }
        if (updatedGroups != null) {
          tx.update(
            tourRef,
            mapOf(
              "groups" to updatedGroups,
              "updatedAt" to FieldValue.serverTimestamp(),
            ),
          )
        }
        null
      }.await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, "tournaments/$tournamentId/matches")
      Result.failure(e)
    }
  }

  /**
   * Marks the tournament as `cancelled` and frees every reserved `tournament` range
   * belonging to this tournament in `turfs/{turfId}/day_schedules/{dateIso}` without touching
   * any player bookings, walk-ins, or blocks.
   */
  suspend fun cancelTournament(tournamentId: String): Result<Unit> {
    return try {
      requireUserId()
      val tourRef = db.collection("tournaments").document(tournamentId)
      val tourSnap = tourRef.get().await()
      if (!tourSnap.exists()) {
        return Result.failure(FriendlyDomainException("Tournament not found."))
      }
      val liveStatus = tourSnap.getString("status") ?: "draft"
      if (liveStatus == "completed") {
        return Result.failure(FriendlyDomainException("Completed tournaments cannot be cancelled."))
      }
      val turfId = tourSnap.getString("turfId").orEmpty()
      val matchesSnap = tourRef.collection("matches").get().await()
      val matches = matchesSnap.toObjects(TournamentMatch::class.java)

      if (liveStatus != "cancelled") {
        tourRef
          .update(
            mapOf(
              "status" to "cancelled",
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          )
          .await()
      }

      if (turfId.isNotBlank()) {
        val rangePairs = linkedSetOf<Pair<String, String>>()
        val candidateDates = linkedSetOf<String>()
        matches.forEach { m ->
          val startMs = m.scheduledAtMillis
          if (startMs != null && startMs > 0L) {
            val dateIso = GambianSlotTimeHelper.todayIsoDateGmt(startMs)
            candidateDates += dateIso
            rangePairs += dateIso to tournamentRangeId(tournamentId, m.id)
          }
        }
        val prefix = "tour_${tournamentId}_"
        candidateDates.forEach { dateIso ->
          val schedSnap =
            db.collection("turfs")
              .document(turfId)
              .collection("day_schedules")
              .document(dateIso)
              .get()
              .await()
          if (schedSnap.exists()) {
            val schedule = schedSnap.toObject(TurfDaySchedule::class.java)
            schedule?.ranges?.keys?.filter { it.startsWith(prefix) }?.forEach { key ->
              rangePairs += dateIso to key
            }
          }
        }

        // Remove one range key per transaction to strictly satisfy day_schedules single-key removal rule
        rangePairs.forEach { (dateIso, rangeId) ->
          val schedRef =
            db.collection("turfs")
              .document(turfId)
              .collection("day_schedules")
              .document(dateIso)
          db.runTransaction { tx ->
            val schedSnap = tx.get(schedRef)
            val schedule = schedSnap.toObject(TurfDaySchedule::class.java) ?: return@runTransaction null
            val map = schedule.ranges.toMutableMap()
            if (!map.containsKey(rangeId)) return@runTransaction null
            map.remove(rangeId)
            tx.update(
              schedRef,
              mapOf(
                "date" to dateIso,
                "ranges" to rangesMapToFirestore(map),
                "lastChangedRangeId" to rangeId,
                "updatedAt" to FieldValue.serverTimestamp(),
              ),
            )
            null
          }.await()
        }
      }

      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, "tournaments/$tournamentId")
      Result.failure(e)
    }
  }

  /**
   * Schedules or reschedules a tournament match for [dateIso] at [startMinute] for [durationMinutes].
   * Atomically reserves `tour_${tournamentId}_${matchId}` in `turfs/{turfId}/day_schedules/{dateIso}`,
   * rejects clashes against bookings/walk-ins/blocks/other matches with a friendly message listing
   * nearby free windows, and frees the previous date's range if the match moves across days.
   */
  suspend fun scheduleTournamentMatch(
    turfId: String,
    tournamentId: String,
    matchId: String,
    dateIso: String,
    startMinute: Int,
    durationMinutes: Int,
  ): Result<Unit> {
    return try {
      requireUserId()
      if (!GambianSlotTimeHelper.isValidIsoDate(dateIso)) {
        return Result.failure(FriendlyDomainException("Pick a valid match date."))
      }
      if (durationMinutes !in 15..240) {
        return Result.failure(FriendlyDomainException("Match duration must be between 15 and 240 minutes."))
      }
      val nowMs =
        if (!ServerClock.isSynced()) calibrateServerClock() else ServerClock.nowMillis()

      val endMinute = startMinute + durationMinutes
      val dayStartMs = GambianSlotTimeHelper.dayStartEpochMillisGmt(dateIso)
      val startAtMillis = dayStartMs + startMinute * 60_000L
      val endAtMillis = dayStartMs + endMinute * 60_000L
      if (startAtMillis <= nowMs) {
        return Result.failure(FriendlyDomainException("Please pick an upcoming kickoff time in the future."))
      }

      val turfRef = db.collection("turfs").document(turfId)
      val tourRef = db.collection("tournaments").document(tournamentId)
      val matchRef = tourRef.collection("matches").document(matchId)
      val newSchedRef = turfRef.collection("day_schedules").document(dateIso)
      val rangeId = tournamentRangeId(tournamentId, matchId)

      db.runTransaction { tx ->
        val turfSnap = tx.get(turfRef)
        val tourSnap = tx.get(tourRef)
        val matchSnap = tx.get(matchRef)

        if (!turfSnap.exists()) {
          throw FriendlyDomainException("Turf not found.")
        }
        if (!tourSnap.exists()) {
          throw FriendlyDomainException("Tournament not found.")
        }
        if (!matchSnap.exists()) {
          throw FriendlyDomainException("Match not found.")
        }
        val tourStatus = tourSnap.getString("status").orEmpty()
        if (tourStatus != "ongoing") {
          throw FriendlyDomainException("Match times can only be set while the tournament is ongoing.")
        }
        val tourTurfId = tourSnap.getString("turfId").orEmpty()
        if (tourTurfId != turfId) {
          throw FriendlyDomainException("This match belongs to another turf.")
        }

        val match = matchSnap.toObject(TournamentMatch::class.java)
          ?: throw FriendlyDomainException("Match not found.")
        if (match.awayTeam == KnockoutTournamentEngine.BYE_LABEL ||
          match.homeTeam == KnockoutTournamentEngine.BYE_LABEL
        ) {
          throw FriendlyDomainException("BYE matches advance automatically and do not need pitch time.")
        }
        if (match.status == "completed") {
          throw FriendlyDomainException("Completed matches cannot be rescheduled.")
        }

        val openingHours = openingHoursFromTurfSnap(turfSnap)
        if (!GambianSlotTimeHelper.isRangeWithinOpeningHours(startMinute, endMinute, openingHours)) {
          val hoursLabel = GambianSlotTimeHelper.formatOpeningHoursLabel(openingHours)
          throw FriendlyDomainException("Match would run past closing time ($hoursLabel GMT).")
        }

        val oldScheduledMs = matchSnap.getLong("scheduledAtMillis")
        val oldDateIso =
          oldScheduledMs
            ?.takeIf { it > 0L }
            ?.let { GambianSlotTimeHelper.todayIsoDateGmt(it) }
        val isMovingDate = oldDateIso != null && oldDateIso != dateIso

        val newSchedSnap = tx.get(newSchedRef)
        val oldSchedSnap =
          if (isMovingDate && oldDateIso != null) {
            tx.get(turfRef.collection("day_schedules").document(oldDateIso))
          } else {
            null
          }

        val newSchedule =
          if (newSchedSnap.exists()) {
            newSchedSnap.toObject(TurfDaySchedule::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
          } else null
        val newRanges = newSchedule?.ranges?.toMutableMap() ?: mutableMapOf()

        val otherBlockingRanges =
          newRanges.values.filter { r ->
            r.id != rangeId && r.isBlockingAvailability(nowMs)
          }
        val clash =
          otherBlockingRanges.firstOrNull { r ->
            r.effectiveStartMillis() < endAtMillis && r.effectiveEndMillis() > startAtMillis
          }
        if (clash != null) {
          val clashKind =
            when (clash.kind) {
              "player" -> "a player booking"
              "walk_in" -> "a walk-in session"
              "block" -> "a blocked slot"
              "tournament" -> "another tournament match"
              else -> "an existing booking"
            }
          val clashStart12 = GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(clash.effectiveStartMillis())
          val clashEnd12 = GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(clash.effectiveEndMillis())
          val freeWindows =
            GambianSlotTimeHelper.calculateFreeWindows(
              dateIso = dateIso,
              openingHours = openingHours,
              activeRanges = otherBlockingRanges,
              nowMillis = nowMs,
              trimToNow = true,
            ).filter { (it.endMinute - it.startMinute) >= durationMinutes }
          val dateText = GambianSlotTimeHelper.formatTournamentSingleDate(dateIso)
          val freeSummary =
            if (freeWindows.isEmpty()) {
              "No free ${durationMinutes}-min windows remain on $dateText."
            } else {
              val windowsText =
                freeWindows.take(4).joinToString(", ") { w ->
                  val wStart = GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(w.startAtMillis)
                  val wEnd = GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(w.endAtMillis)
                  "$wStart–$wEnd"
                }
              "Free windows on $dateText: $windowsText."
            }
          throw FriendlyDomainException(
            "Clashes with $clashKind ($clashStart12–$clashEnd12 GMT). $freeSummary"
          )
        }

        // Free old date's range if moving to a different day
        if (isMovingDate && oldDateIso != null && oldSchedSnap != null && oldSchedSnap.exists()) {
          val oldSchedule =
            oldSchedSnap.toObject(TurfDaySchedule::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
          val oldRanges = oldSchedule?.ranges?.toMutableMap() ?: mutableMapOf()
          if (oldRanges.remove(rangeId) != null) {
            tx.update(
              turfRef.collection("day_schedules").document(oldDateIso),
              mapOf(
                "date" to oldDateIso,
                "ranges" to rangesMapToFirestore(oldRanges),
                "lastChangedRangeId" to rangeId,
                "updatedAt" to FieldValue.serverTimestamp(),
              ),
            )
          }
        }

        // Reserve new range (overwrites in place if same day)
        newRanges[rangeId] =
          BusyRange(
            id = rangeId,
            kind = "tournament",
            status = "booked",
            startMinute = startMinute.toLong(),
            endMinute = endMinute.toLong(),
            startAtMillis = startAtMillis,
            endAtMillis = endAtMillis,
            durationMinutes = durationMinutes.toLong(),
          )
        val schedPayload =
          mapOf(
            "date" to dateIso,
            "ranges" to rangesMapToFirestore(newRanges),
            "lastChangedRangeId" to rangeId,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        if (newSchedSnap.exists()) {
          tx.update(newSchedRef, schedPayload)
        } else {
          tx.set(newSchedRef, schedPayload)
        }

        tx.update(
          matchRef,
          mapOf(
            "scheduledAtMillis" to startAtMillis,
            "durationMinutes" to durationMinutes.toLong(),
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        )
        null
      }.await()

      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, "tournaments/$tournamentId/matches/$matchId")
      Result.failure(e)
    }
  }

  /**
   * Starts a scheduled tournament match (allowed from 15 minutes before kick-off).
   * Sets status='live', homeScore=0, awayScore=0, and updatedAt=serverTimestamp() so
   * elapsed live minutes can be computed from server time without schema changes.
   */
  suspend fun startTournamentMatch(
    tournamentId: String,
    matchId: String,
  ): Result<Unit> {
    return try {
      requireUserId()
      val nowMs =
        if (!ServerClock.isSynced()) calibrateServerClock() else ServerClock.nowMillis()
      val tourRef = db.collection("tournaments").document(tournamentId)
      val matchRef = tourRef.collection("matches").document(matchId)

      db.runTransaction { tx ->
        val tourSnap = tx.get(tourRef)
        val matchSnap = tx.get(matchRef)
        if (!tourSnap.exists()) {
          throw FriendlyDomainException("Tournament not found.")
        }
        if (!matchSnap.exists()) {
          throw FriendlyDomainException("Match not found.")
        }
        val tourStatus = tourSnap.getString("status").orEmpty()
        if (tourStatus != "ongoing") {
          throw FriendlyDomainException("Matches can only start while the tournament is ongoing.")
        }
        val tourStage = tourSnap.getString("stage").orEmpty()
        val match = matchSnap.toObject(TournamentMatch::class.java)
          ?: throw FriendlyDomainException("Match not found.")
        val stage = match.effectiveStage()
        if (stage == "group" && tourStage in listOf("knockout", "completed")) {
          throw FriendlyDomainException("Group matches are locked now that knockout qualifiers are confirmed.")
        }
        if (match.awayTeam == KnockoutTournamentEngine.BYE_LABEL ||
          match.homeTeam == KnockoutTournamentEngine.BYE_LABEL
        ) {
          throw FriendlyDomainException("BYE matches advance automatically.")
        }
        if (match.homeTeam.startsWith("Winner ") || match.awayTeam.startsWith("Winner ")) {
          throw FriendlyDomainException("Both teams must advance before starting this match.")
        }
        if (match.status == "live") {
          throw FriendlyDomainException("This match is already live.")
        }
        if (match.status == "completed") {
          throw FriendlyDomainException("Completed matches cannot be started.")
        }
        val scheduledMs = match.scheduledAtMillis
        if (scheduledMs == null || scheduledMs <= 0L) {
          throw FriendlyDomainException("Set a kick-off time before starting this match.")
        }
        if (nowMs < scheduledMs - 15 * 60_000L) {
          throw FriendlyDomainException("Available starting 15 minutes before kick-off.")
        }

        tx.update(
          matchRef,
          mapOf(
            "status" to "live",
            "homeScore" to 0L,
            "awayScore" to 0L,
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        )
        null
      }.await()

      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, "tournaments/$tournamentId/matches/$matchId")
      Result.failure(e)
    }
  }

  /**
   * Saves a live score change while status == 'live'.
   * Leaves `updatedAt` untouched so elapsed minutes remain anchored to the match start server timestamp.
   */
  suspend fun updateLiveTournamentMatchScore(
    tournamentId: String,
    matchId: String,
    homeScore: Int,
    awayScore: Int,
  ): Result<Unit> {
    return try {
      requireUserId()
      if (homeScore !in 0..99 || awayScore !in 0..99) {
        return Result.failure(FriendlyDomainException("Scores must be between 0 and 99."))
      }
      val tourRef = db.collection("tournaments").document(tournamentId)
      val matchRef = tourRef.collection("matches").document(matchId)

      db.runTransaction { tx ->
        val tourSnap = tx.get(tourRef)
        val matchSnap = tx.get(matchRef)
        if (!tourSnap.exists()) {
          throw FriendlyDomainException("Tournament not found.")
        }
        if (!matchSnap.exists()) {
          throw FriendlyDomainException("Match not found.")
        }
        if (tourSnap.getString("status").orEmpty() != "ongoing") {
          throw FriendlyDomainException("Tournament is no longer ongoing.")
        }
        val match = matchSnap.toObject(TournamentMatch::class.java)
          ?: throw FriendlyDomainException("Match not found.")
        if (match.status != "live") {
          throw FriendlyDomainException("Live score updates are only allowed while the match is live.")
        }
        tx.update(
          matchRef,
          mapOf(
            "homeScore" to homeScore.toLong(),
            "awayScore" to awayScore.toLong(),
          ),
        )
        null
      }.await()

      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, "tournaments/$tournamentId/matches/$matchId")
      Result.failure(e)
    }
  }

  /**
   * Saves or edits a match result inside one atomic transaction:
   * - Enforces progression locks (post-KO group lock, post-league completion lock, KO next-match scheduled/started lock)
   * - Validates penalties (knockout draws only) and walkovers (locks score to 3-0 / 0-3)
   * - Advances knockout winners into `nextMatchId` or completes the tournament on the Final
   * - For leagues, auto-completes once all league matches finish (unless tied at 1st on Pts, GD & GF)
   */
  suspend fun saveMatchResult(
    tournamentId: String,
    matchId: String,
    homeScore: Int,
    awayScore: Int,
    decidedOnPenalties: Boolean = false,
    penaltyWinner: String? = null,
    walkoverWinner: String? = null,
  ): Result<Unit> {
    return try {
      requireUserId()
      val tourRef = db.collection("tournaments").document(tournamentId)
      val matchesCol = tourRef.collection("matches")
      val matchRef = matchesCol.document(matchId)

      val preMatchIds = matchesCol.get().await().documents.map { it.id }

      db.runTransaction { tx ->
        val tourSnap = tx.get(tourRef)
        val matchSnap = tx.get(matchRef)
        if (!tourSnap.exists()) {
          throw FriendlyDomainException("Tournament not found.")
        }
        if (!matchSnap.exists()) {
          throw FriendlyDomainException("Match not found.")
        }
        val tourStatus = tourSnap.getString("status").orEmpty()
        if (tourStatus == "completed") {
          throw FriendlyDomainException("This tournament is completed. Match results are locked.")
        }
        if (tourStatus == "cancelled") {
          throw FriendlyDomainException("This tournament has been cancelled.")
        }
        if (tourStatus != "ongoing") {
          throw FriendlyDomainException("Generate fixtures before saving match results.")
        }

        val match = matchSnap.toObject(TournamentMatch::class.java)
          ?: throw FriendlyDomainException("Match not found.")
        val stage = match.effectiveStage()
        val tourStage = tourSnap.getString("stage").orEmpty()

        if (stage == "group" && tourStage in listOf("knockout", "completed")) {
          throw FriendlyDomainException("Group match results are locked now that knockout qualifiers are confirmed.")
        }
        if (match.awayTeam == KnockoutTournamentEngine.BYE_LABEL ||
          match.homeTeam == KnockoutTournamentEngine.BYE_LABEL
        ) {
          throw FriendlyDomainException("BYE matches advance automatically.")
        }
        if (stage == "knockout" &&
          (match.homeTeam.startsWith("Winner ") || match.awayTeam.startsWith("Winner "))
        ) {
          throw FriendlyDomainException("Both teams must advance before entering a result.")
        }

        val nextMatchSnap =
          if (stage == "knockout" && !match.nextMatchId.isNullOrBlank()) {
            tx.get(matchesCol.document(match.nextMatchId))
          } else null

        val otherLeagueSnaps =
          if (stage == "league") {
            preMatchIds.filter { it != matchId }.associateWith { id -> tx.get(matchesCol.document(id)) }
          } else emptyMap()

        if (stage == "knockout" && match.status == "completed" && nextMatchSnap != null && nextMatchSnap.exists()) {
          val nextScheduled = nextMatchSnap.getLong("scheduledAtMillis")
          val nextStatus = nextMatchSnap.getString("status").orEmpty()
          if ((nextScheduled != null && nextScheduled > 0L) || nextStatus in listOf("live", "completed")) {
            throw FriendlyDomainException("This result is locked because the next-round match is already scheduled or played.")
          }
        }

        val eval =
          try {
            LeagueAndGroupEngine.evaluateMatchResult(
              homeTeam = match.homeTeam,
              awayTeam = match.awayTeam,
              stage = stage,
              homeScore = homeScore,
              awayScore = awayScore,
              decidedOnPenalties = decidedOnPenalties,
              penaltyWinner = penaltyWinner,
              walkoverWinner = walkoverWinner,
            )
          } catch (e: IllegalArgumentException) {
            throw FriendlyDomainException(e.message ?: "Check the match score and try again.")
          }

        tx.update(
          matchRef,
          mapOf(
            "status" to "completed",
            "homeScore" to eval.homeScore.toLong(),
            "awayScore" to eval.awayScore.toLong(),
            "decidedOnPenalties" to eval.decidedOnPenalties,
            "penaltyWinner" to eval.penaltyWinner,
            "walkover" to eval.walkover,
            "winner" to eval.winner,
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        )

        if (stage == "knockout") {
          val nextId = match.nextMatchId
          val nextSlot = match.slot
          if (!nextId.isNullOrBlank() && !nextSlot.isNullOrBlank() && eval.winner != null) {
            val teamField = if (nextSlot == "home") "homeTeam" else "awayTeam"
            tx.update(
              matchesCol.document(nextId),
              mapOf(
                teamField to eval.winner,
                "updatedAt" to FieldValue.serverTimestamp(),
              ),
            )
          } else if (nextId.isNullOrBlank()) {
            tx.update(
              tourRef,
              mapOf(
                "status" to "completed",
                "stage" to "completed",
                "winnerTeamName" to (eval.winner ?: ""),
                "updatedAt" to FieldValue.serverTimestamp(),
              ),
            )
          }
        } else if (stage == "league") {
          val updatedMatch =
            match.copy(
              status = "completed",
              homeScore = eval.homeScore.toLong(),
              awayScore = eval.awayScore.toLong(),
              decidedOnPenalties = eval.decidedOnPenalties,
              penaltyWinner = eval.penaltyWinner,
              walkover = eval.walkover,
              winner = eval.winner,
            )
          val allLeagueMatches =
            otherLeagueSnaps.values.mapNotNull { snap ->
              if (snap.exists()) snap.toObject(TournamentMatch::class.java) else null
            }.filter { it.effectiveStage() == "league" } + updatedMatch

          if (allLeagueMatches.isNotEmpty() && allLeagueMatches.all { it.status == "completed" }) {
            val approvedNames =
              (tourSnap.get("approvedTeamNames") as? List<*>).orEmpty()
                .filterIsInstance<String>()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            val standings = LeagueAndGroupEngine.computeStandings(approvedNames, allLeagueMatches)
            val tiePrompt = LeagueAndGroupEngine.detectCutoffTie(standings, cutoff = 1, scopeLabel = "League")
            if (tiePrompt == null && standings.isNotEmpty()) {
              tx.update(
                tourRef,
                mapOf(
                  "status" to "completed",
                  "stage" to "completed",
                  "winnerTeamName" to standings.first().teamName,
                  "updatedAt" to FieldValue.serverTimestamp(),
                ),
              )
            }
          }
        }
        null
      }.await()

      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, "tournaments/$tournamentId/matches/$matchId")
      Result.failure(e)
    }
  }

  /**
   * Resolves a first-place tie on Points, GD, and GF after all league matches finish
   * and completes the tournament with [championTeamName].
   */
  suspend fun resolveLeagueChampionTie(
    tournamentId: String,
    championTeamName: String,
  ): Result<Unit> {
    return try {
      requireUserId()
      val cleanChampion = championTeamName.trim()
      if (cleanChampion.isEmpty()) {
        return Result.failure(FriendlyDomainException("Select the champion team."))
      }
      val tourRef = db.collection("tournaments").document(tournamentId)
      val matchesCol = tourRef.collection("matches")
      val preMatchIds = matchesCol.get().await().documents.map { it.id }

      db.runTransaction { tx ->
        val tourSnap = tx.get(tourRef)
        if (!tourSnap.exists()) {
          throw FriendlyDomainException("Tournament not found.")
        }
        val status = tourSnap.getString("status").orEmpty()
        val format = tourSnap.getString("format").orEmpty()
        if (format != "league" || status != "ongoing") {
          throw FriendlyDomainException("Champion tie resolution applies only to ongoing league tournaments.")
        }
        val matchSnaps = preMatchIds.map { id -> tx.get(matchesCol.document(id)) }
        val leagueMatches =
          matchSnaps.mapNotNull { snap ->
            if (snap.exists()) snap.toObject(TournamentMatch::class.java) else null
          }.filter { it.effectiveStage() == "league" }

        if (leagueMatches.isEmpty() || leagueMatches.any { it.status != "completed" }) {
          throw FriendlyDomainException("Complete all league matches before deciding the champion.")
        }
        val approvedNames =
          (tourSnap.get("approvedTeamNames") as? List<*>).orEmpty()
            .filterIsInstance<String>()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val standings = LeagueAndGroupEngine.computeStandings(approvedNames, leagueMatches)
        val tiePrompt = LeagueAndGroupEngine.detectCutoffTie(standings, cutoff = 1, scopeLabel = "League")
        val validCandidates =
          if (tiePrompt != null) tiePrompt.tiedCandidates.map { it.teamName }.toSet()
          else setOfNotNull(standings.firstOrNull()?.teamName)
        if (cleanChampion !in validCandidates) {
          throw FriendlyDomainException("Choose one of the tied top teams as champion.")
        }

        tx.update(
          tourRef,
          mapOf(
            "status" to "completed",
            "stage" to "completed",
            "winnerTeamName" to cleanChampion,
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        )
        null
      }.await()

      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, "tournaments/$tournamentId")
      Result.failure(e)
    }
  }

  /**
   * Confirms the group-stage qualifiers (using [tieDecisions] for any group tied at the qualification line),
   * transitions `stage -> "knockout"` (locking all group results), and writes the cross-group knockout bracket.
   */
  suspend fun confirmGroupQualifiersAndGenerateKnockout(
    tournamentId: String,
    tieDecisions: Map<String, List<String>> = emptyMap(),
  ): Result<Unit> {
    return try {
      requireUserId()
      val tourRef = db.collection("tournaments").document(tournamentId)
      val matchesCol = tourRef.collection("matches")
      val preMatchIds = matchesCol.get().await().documents.map { it.id }

      db.runTransaction { tx ->
        val tourSnap = tx.get(tourRef)
        if (!tourSnap.exists()) {
          throw FriendlyDomainException("Tournament not found.")
        }
        val tourStatus = tourSnap.getString("status").orEmpty()
        val tourFormat = tourSnap.getString("format").orEmpty()
        val tourStage = tourSnap.getString("stage").orEmpty()
        if (tourStatus != "ongoing" || tourFormat != "groups_knockout") {
          throw FriendlyDomainException("Qualifiers can only be confirmed on ongoing Groups + Knockout tournaments.")
        }
        if (tourStage !in listOf("groups", "qualifiers_pending")) {
          throw FriendlyDomainException("Knockout bracket has already been generated.")
        }

        val matchSnaps = preMatchIds.map { id -> tx.get(matchesCol.document(id)) }
        val allMatches =
          matchSnaps.mapNotNull { snap ->
            if (snap.exists()) snap.toObject(TournamentMatch::class.java) else null
          }
        if (allMatches.any { it.effectiveStage() == "knockout" }) {
          throw FriendlyDomainException("Knockout bracket already exists.")
        }
        val groupMatches = allMatches.filter { it.effectiveStage() == "group" }
        if (groupMatches.isEmpty() || groupMatches.any { it.status != "completed" }) {
          throw FriendlyDomainException("Complete every group match before confirming qualifiers.")
        }

        @Suppress("UNCHECKED_CAST")
        val rawGroups = tourSnap.get("groups") as? Map<String, Any?> ?: emptyMap()
        val groupsMap = linkedMapOf<String, List<String>>()
        LeagueAndGroupEngine.GROUP_LABELS.forEach { key ->
          val list = (rawGroups[key] as? List<*>)?.filterIsInstance<String>().orEmpty()
          if (list.isNotEmpty()) {
            groupsMap[key] = list
          }
        }
        val advancePerGroup = (tourSnap.getLong("advancePerGroup") ?: 2L).toInt()
        if (groupsMap.isEmpty()) {
          throw FriendlyDomainException("Group assignments were not found.")
        }

        val standingsByGroup = LeagueAndGroupEngine.computeAllGroupStandings(groupsMap, groupMatches)
        val qualifiers =
          try {
            LeagueAndGroupEngine.resolveQualifiersWithTieDecisions(
              standingsByGroup = standingsByGroup,
              advancePerGroup = advancePerGroup,
              tieDecisions = tieDecisions,
            )
          } catch (e: IllegalArgumentException) {
            throw FriendlyDomainException(e.message ?: "Resolve all qualification-line ties first.")
          }

        val koSeeds =
          LeagueAndGroupEngine.generateKnockoutFromQualifiers(
            groupQualifiers = qualifiers,
            standingsByGroup = standingsByGroup,
          )
        koSeeds.forEach { seed ->
          tx.set(matchesCol.document(seed.id), matchSeedToFirestoreMap(seed))
        }
        tx.update(
          tourRef,
          mapOf(
            "stage" to "knockout",
            "groupQualifiers" to qualifiers,
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        )
        null
      }.await()

      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, "tournaments/$tournamentId")
      Result.failure(e)
    }
  }

  fun observeOpenChallenges(userId: String): Flow<List<Challenge>> = flow {
    val path = "challenges"
    val nowMs =
      if (!ServerClock.isSynced()) calibrateServerClock() else ServerClock.nowMillis()
    val acceptedCutoff =
      Timestamp(Date(nowMs - Challenge.FEED_ACCEPTED_QUERY_WINDOW_MILLIS))

    val openFutureFlow =
      wrapSnapshotCatch(
        db.collection("challenges")
          .whereEqualTo("status", "open")
          .whereGreaterThan("scheduledAtMillis", nowMs)
          .orderBy("scheduledAtMillis", Query.Direction.ASCENDING)
          .limit(Challenge.CHALLENGE_FEED_LIMIT)
          .snapshots()
          .map { snapshot ->
            snapshot.toObjects(
              Challenge::class.java,
              DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            )
          },
        userId,
        OperationType.LIST,
        path,
      )

    val recentAcceptedFlow =
      wrapSnapshotCatch(
        db.collection("challenges")
          .whereEqualTo("status", "accepted")
          .whereGreaterThanOrEqualTo("acceptedAt", acceptedCutoff)
          .orderBy("acceptedAt", Query.Direction.DESCENDING)
          .limit(Challenge.CHALLENGE_FEED_LIMIT)
          .snapshots()
          .map { snapshot ->
            snapshot.toObjects(
              Challenge::class.java,
              DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            )
          },
        userId,
        OperationType.LIST,
        path,
      )

    emitAll(
      combine(openFutureFlow, recentAcceptedFlow) { openList, recentAcceptedList ->
        (openList + recentAcceptedList)
          .distinctBy { it.id }
          .sortedBy { it.scheduledAtMillis }
          .take(Challenge.CHALLENGE_FEED_LIMIT.toInt())
      }
    )
  }

  fun observeMyPostedChallenges(userId: String): Flow<List<Challenge>> = flow {
    val path = "challenges(host=$userId)"
    emitAll(
      wrapSnapshotCatch(
        db.collection("challenges")
          .whereEqualTo("hostUserId", userId)
          .orderBy("scheduledAtMillis", Query.Direction.DESCENDING)
          .limit(Challenge.CHALLENGE_FEED_LIMIT)
          .snapshots()
          .map { snapshot ->
            snapshot.toObjects(
              Challenge::class.java,
              DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            )
          },
        userId,
        OperationType.LIST,
        path,
      )
    )
  }

  fun observeMyAcceptedChallenges(userId: String): Flow<List<Challenge>> = flow {
    val path = "challenges(accepted=$userId)"
    emitAll(
      wrapSnapshotCatch(
        db.collection("challenges")
          .whereEqualTo("acceptedByUserId", userId)
          .orderBy("scheduledAtMillis", Query.Direction.DESCENDING)
          .limit(Challenge.CHALLENGE_FEED_LIMIT)
          .snapshots()
          .map { snapshot ->
            snapshot.toObjects(
              Challenge::class.java,
              DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            )
          },
        userId,
        OperationType.LIST,
        path,
      )
    )
  }

  fun observeChallengeContact(challengeId: String, contactId: String): Flow<ChallengeContact?> =
    db.collection("challenges")
      .document(challengeId)
      .collection("contacts")
      .document(contactId)
      .snapshots()
      .map { snapshot ->
        if (!snapshot.exists()) null
        else {
          snapshot.toObject(
            ChallengeContact::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
          )
        }
      }
      .catch { error ->
        if (error is CancellationException) throw error
        AppErrorMapper.logError("FootballHubRepo", "observeChallengeContact($challengeId/$contactId)", error)
        emit(null)
      }

  suspend fun cleanupFreedChallengeQuota(): Result<Unit> {
    return try {
      val uid = auth.currentUser?.uid ?: return Result.success(Unit)
      val nowMs =
        if (!ServerClock.isSynced()) calibrateServerClock() else ServerClock.nowMillis()
      val quotaRef = db.collection("challenge_quotas").document(uid)
      val challengesCol = db.collection("challenges")

      db.runTransaction { tx ->
        val quotaSnap = tx.get(quotaRef)
        if (!quotaSnap.exists()) return@runTransaction null
        @Suppress("UNCHECKED_CAST")
        val rawMap = quotaSnap.get("activeChallenges") as? Map<String, Any?> ?: emptyMap()
        if (rawMap.isEmpty()) return@runTransaction null

        val cSnaps = rawMap.keys.associateWith { cId -> tx.get(challengesCol.document(cId)) }
        val retained = linkedMapOf<String, Long>()
        for ((cId, rawMs) in rawMap) {
          val storedMs = (rawMs as? Number)?.toLong() ?: continue
          if (storedMs <= nowMs) continue
          val cSnap = cSnaps[cId] ?: continue
          if (!cSnap.exists()) continue
          val cStatus = cSnap.getString("status").orEmpty()
          val docMs = cSnap.getLong("scheduledAtMillis") ?: storedMs
          if (cStatus == "open" && docMs > nowMs) {
            retained[cId] = storedMs
          }
        }
        if (retained.size != rawMap.size) {
          tx.update(
            quotaRef,
            mapOf(
              "activeChallenges" to retained,
              "lastChallengeId" to "none",
              "updatedAt" to FieldValue.serverTimestamp(),
            ),
          )
        }
        null
      }.await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      AppErrorMapper.logError("FootballHubRepo", "cleanupFreedChallengeQuota", e)
      Result.failure(e)
    }
  }

  suspend fun createChallenge(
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
  ): Result<String> {
    return try {
      val uid = requireUserId()
      val nowMs =
        if (!ServerClock.isSynced()) calibrateServerClock() else ServerClock.nowMillis()
      val cleanTeam = hostTeamName.trim().take(80)
      if (cleanTeam.length < 2) {
        return Result.failure(FriendlyDomainException("Enter your team name."))
      }
      val cleanCaptain = hostCaptainName.trim().take(60)
      if (cleanCaptain.length < 2) {
        return Result.failure(FriendlyDomainException("Enter the captain's name."))
      }
      val cleanPhone = hostPhone.trim().take(30)
      if (cleanPhone.length < 4) {
        return Result.failure(FriendlyDomainException("Please enter your contact phone number."))
      }
      val safeFormat =
        if (format in setOf("5-a-side", "7-a-side", "11-a-side")) format else "7-a-side"
      val safeWhereType = if (whereType == "area") "area" else "turf"
      val safeFeeRule =
        if (feeRule in setOf("loser_pays", "split", "host_pays")) feeRule else "loser_pays"

      if (scheduledAtMillis <= nowMs + 30_000L) {
        return Result.failure(ChallengeTimePassedException())
      }
      if (scheduledAtMillis > nowMs + GambianSlotTimeHelper.MAX_CHALLENGE_HORIZON_MILLIS - 30_000L) {
        return Result.failure(ChallengeWindowException())
      }

      if (safeWhereType == "turf" && selectedTurfId.isNullOrBlank()) {
        return Result.failure(FriendlyDomainException("Please pick a verified turf."))
      }

      cleanupFreedChallengeQuota()

      val challengesCol = db.collection("challenges")
      val challengeRef = challengesCol.document()
      val challengeId = challengeRef.id
      val hostContactRef = challengeRef.collection("contacts").document("host")
      val quotaRef = db.collection("challenge_quotas").document(uid)
      val turfRef =
        if (safeWhereType == "turf") db.collection("turfs").document(selectedTurfId!!) else null

      val cleanNote = note.trim().take(240)
      val cleanAreaFallback = areaInput.trim().take(80).ifEmpty { "Serrekunda" }
      val scheduleLabel =
        GambianSlotTimeHelper.formatChallengeKickoffLabelGmt(scheduledAtMillis, nowMs)
          .take(60)

      db.runTransaction { tx ->
        val quotaSnap = tx.get(quotaRef)
        val turfSnap = turfRef?.let { tx.get(it) }

        @Suppress("UNCHECKED_CAST")
        val rawQuotaMap =
          (quotaSnap.get("activeChallenges") as? Map<String, Any?>).orEmpty()
        val existingChallengeSnaps =
          rawQuotaMap.keys.associateWith { cId -> tx.get(challengesCol.document(cId)) }

        val retained = linkedMapOf<String, Long>()
        for ((cId, rawMs) in rawQuotaMap) {
          val storedMs = (rawMs as? Number)?.toLong() ?: continue
          if (storedMs <= nowMs) continue
          val cSnap = existingChallengeSnaps[cId] ?: continue
          if (!cSnap.exists()) continue
          val cStatus = cSnap.getString("status").orEmpty()
          val docMs = cSnap.getLong("scheduledAtMillis") ?: storedMs
          if (cStatus == "open" && docMs > nowMs) {
            retained[cId] = storedMs
          }
        }
        if (retained.size >= 3) {
          throw ChallengeQuotaLimitException()
        }

        val challengePayload =
          mutableMapOf<String, Any>(
            "hostUserId" to uid,
            "hostTeamName" to cleanTeam,
            "hostCaptainName" to cleanCaptain,
            "hostTeamVerified" to false,
            "format" to safeFormat,
            "whereType" to safeWhereType,
            "feeRule" to safeFeeRule,
            "scheduledAtMillis" to scheduledAtMillis,
            "scheduleLabel" to scheduleLabel,
            "status" to "open",
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )

        if (safeWhereType == "turf") {
          if (
            turfSnap == null ||
              !turfSnap.exists() ||
              turfSnap.getString("verificationStatus") != "verified"
          ) {
            throw FriendlyDomainException("Please pick a verified turf.")
          }
          val turfName = turfSnap.getString("name").orEmpty()
          val turfArea = turfSnap.getString("area").orEmpty()
          val turfLat = turfSnap.getDouble("latitude")
          val turfLon = turfSnap.getDouble("longitude")
          val turfPrice = turfSnap.getLong("pricePerHour") ?: 0L
          challengePayload["turfId"] = turfSnap.id
          challengePayload["turfName"] = turfName
          challengePayload["turfVerified"] = true
          challengePayload["area"] = turfArea.ifEmpty { "Serrekunda" }
          challengePayload["pitchPricePerHour"] = turfPrice
          if (turfLat != null && turfLon != null) {
            challengePayload["latitude"] = turfLat
            challengePayload["longitude"] = turfLon
          }
        } else {
          val areaPoint = GambianFootballCatalog.resolveAreaPoint(cleanAreaFallback)
          challengePayload["turfVerified"] = false
          challengePayload["area"] = cleanAreaFallback
          challengePayload["latitude"] = areaPoint.latitude
          challengePayload["longitude"] = areaPoint.longitude
        }

        if (cleanNote.isNotEmpty()) {
          challengePayload["note"] = cleanNote
        }

        val contactPayload =
          mapOf(
            "userId" to uid,
            "teamName" to cleanTeam,
            "captainName" to cleanCaptain,
            "phone" to cleanPhone,
            "createdAt" to FieldValue.serverTimestamp(),
          )

        val nextQuotaMap = retained + (challengeId to scheduledAtMillis)
        val quotaPayload =
          mapOf(
            "activeChallenges" to nextQuotaMap,
            "lastChallengeId" to challengeId,
            "updatedAt" to FieldValue.serverTimestamp(),
          )

        tx.set(challengeRef, challengePayload)
        tx.set(hostContactRef, contactPayload)
        if (quotaSnap.exists()) {
          tx.update(quotaRef, quotaPayload)
        } else {
          tx.set(quotaRef, quotaPayload)
        }
        null
      }.await()

      // Save captain's contact phone on their private profile for future prefill
      runCatching {
        db.collection("users")
          .document(uid)
          .update(
            mapOf(
              "contactPhone" to cleanPhone,
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          )
          .await()
      }

      Result.success(challengeId)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, "challenges")
      if (e is FirebaseFirestoreException && e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
        val refreshedNow = calibrateServerClock()
        if (scheduledAtMillis <= refreshedNow) {
          return Result.failure(ChallengeTimePassedException(cause = e))
        }
        if (scheduledAtMillis > refreshedNow + GambianSlotTimeHelper.MAX_CHALLENGE_HORIZON_MILLIS) {
          return Result.failure(ChallengeWindowException(cause = e))
        }
      }
      Result.failure(e)
    }
  }

  suspend fun acceptChallenge(
    challengeId: String,
    acceptedTeamName: String,
    acceptedCaptainName: String,
    acceptedPhone: String,
  ): Result<Unit> {
    return try {
      val uid = requireUserId()
      val nowMs =
        if (!ServerClock.isSynced()) calibrateServerClock() else ServerClock.nowMillis()
      val cleanTeam = acceptedTeamName.trim().take(80)
      if (cleanTeam.length < 2) {
        return Result.failure(FriendlyDomainException("Enter your team name."))
      }
      val cleanCaptain = acceptedCaptainName.trim().take(60)
      if (cleanCaptain.length < 2) {
        return Result.failure(FriendlyDomainException("Enter the captain's name."))
      }
      val cleanPhone = acceptedPhone.trim().take(30)
      if (cleanPhone.length < 4) {
        return Result.failure(FriendlyDomainException("Please enter your contact phone number."))
      }

      val challengeRef = db.collection("challenges").document(challengeId)
      val acceptedContactRef = challengeRef.collection("contacts").document("accepted")

      db.runTransaction { tx ->
        val cSnap = tx.get(challengeRef)
        if (!cSnap.exists()) {
          throw ChallengeAlreadyAcceptedException()
        }
        val status = cSnap.getString("status").orEmpty()
        if (status != "open") {
          throw ChallengeAlreadyAcceptedException()
        }
        val hostUid = cSnap.getString("hostUserId").orEmpty()
        if (hostUid == uid) {
          throw FriendlyDomainException("You cannot accept your own challenge.")
        }
        val scheduledMs = cSnap.getLong("scheduledAtMillis") ?: 0L
        if (scheduledMs <= nowMs) {
          throw ChallengeTimePassedException()
        }

        tx.update(
          challengeRef,
          mapOf(
            "status" to "accepted",
            "acceptedByUserId" to uid,
            "acceptedTeamName" to cleanTeam,
            "acceptedCaptainName" to cleanCaptain,
            "acceptedAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        )
        tx.set(
          acceptedContactRef,
          mapOf(
            "userId" to uid,
            "teamName" to cleanTeam,
            "captainName" to cleanCaptain,
            "phone" to cleanPhone,
            "createdAt" to FieldValue.serverTimestamp(),
          ),
        )
        null
      }.await()

      runCatching {
        db.collection("users")
          .document(uid)
          .update(
            mapOf(
              "contactPhone" to cleanPhone,
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          )
          .await()
      }

      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, "challenges/$challengeId")
      Result.failure(e)
    }
  }

  suspend fun cancelChallenge(challengeId: String): Result<Unit> {
    return try {
      val uid = requireUserId()
      val challengeRef = db.collection("challenges").document(challengeId)
      val quotaRef = db.collection("challenge_quotas").document(uid)

      db.runTransaction { tx ->
        val cSnap = tx.get(challengeRef)
        val qSnap = tx.get(quotaRef)
        if (!cSnap.exists()) {
          throw FriendlyDomainException("Challenge not found.")
        }
        val hostUid = cSnap.getString("hostUserId").orEmpty()
        if (hostUid != uid) {
          throw FriendlyDomainException("Only the host captain can cancel this challenge.")
        }
        val status = cSnap.getString("status").orEmpty()
        if (status != "open" && status != "accepted") {
          throw FriendlyDomainException("This challenge can no longer be cancelled.")
        }

        if (qSnap.exists()) {
          @Suppress("UNCHECKED_CAST")
          val rawMap = qSnap.get("activeChallenges") as? Map<String, Any?> ?: emptyMap()
          if (rawMap.containsKey(challengeId)) {
            val retained = rawMap - challengeId
            tx.update(
              quotaRef,
              mapOf(
                "activeChallenges" to retained,
                "lastChallengeId" to "none",
                "updatedAt" to FieldValue.serverTimestamp(),
              ),
            )
          }
        }

        tx.update(
          challengeRef,
          mapOf(
            "status" to "cancelled",
            "cancelledBy" to "host",
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        )
        null
      }.await()

      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, "challenges/$challengeId")
      Result.failure(e)
    }
  }

  suspend fun markChallengeCompleted(challengeId: String): Result<Unit> {
    return try {
      val uid = requireUserId()
      val nowMs =
        if (!ServerClock.isSynced()) calibrateServerClock() else ServerClock.nowMillis()
      val challengeRef = db.collection("challenges").document(challengeId)

      db.runTransaction { tx ->
        val cSnap = tx.get(challengeRef)
        if (!cSnap.exists()) {
          throw FriendlyDomainException("Challenge not found.")
        }
        val status = cSnap.getString("status").orEmpty()
        if (status != "accepted") {
          throw FriendlyDomainException("Only accepted challenges can be marked completed.")
        }
        val hostUid = cSnap.getString("hostUserId").orEmpty()
        val acceptedUid = cSnap.getString("acceptedByUserId").orEmpty()
        if (uid != hostUid && uid != acceptedUid) {
          throw FriendlyDomainException("Only the match captains can mark this completed.")
        }
        val scheduledMs = cSnap.getLong("scheduledAtMillis") ?: 0L
        if (scheduledMs > nowMs) {
          throw FriendlyDomainException("You can mark this completed after kickoff time passes.")
        }

        tx.update(
          challengeRef,
          mapOf(
            "status" to "completed",
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        )
        null
      }.await()

      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, "challenges/$challengeId")
      Result.failure(e)
    }
  }

  fun observeFavorites(userId: String): Flow<List<PlayerFavorite>> = flow {
    val path = "users/$userId/favorites"
    emitAll(
      wrapSnapshotCatch(
        db.collection("users").document(userId).collection("favorites").snapshots().map { snapshot ->
          snapshot.toObjects(
            PlayerFavorite::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
          )
        },
        userId,
        OperationType.LIST,
        path,
      )
    )
  }

  suspend fun toggleFavorite(
    targetId: String,
    targetType: String,
    currentlyFavorited: Boolean,
  ): Result<Unit> {
    return try {
      val uid = requireUserId()
      val docId = "${targetType}_$targetId"
      val docRef = db.collection("users").document(uid).collection("favorites").document(docId)
      if (currentlyFavorited) {
        docRef.delete().await()
      } else {
        docRef
          .set(
            mapOf(
              "userId" to uid,
              "targetId" to targetId,
              "targetType" to targetType,
              "createdAt" to FieldValue.serverTimestamp(),
            )
          )
          .await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, "users/${auth.currentUser?.uid}/favorites")
      Result.failure(e)
    }
  }

  // =========================================================================
  // FLEXIBLE AVAILABILITY / BUSY TIME RANGES (day_schedules + TRANSACTIONS)
  // =========================================================================

  fun observeDaySchedule(turfId: String, dateIso: String): Flow<TurfDaySchedule?> = flow {
    val uid = auth.currentUser?.uid.orEmpty()
    val path = "turfs/$turfId/day_schedules/$dateIso"
    emitAll(
      wrapSnapshotCatch(
        db.collection("turfs")
          .document(turfId)
          .collection("day_schedules")
          .document(dateIso)
          .snapshots()
          .map { snapshot ->
            if (!snapshot.exists()) null
            else snapshot.toObject(
              TurfDaySchedule::class.java,
              DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            )
          },
        uid,
        OperationType.GET,
        path,
      )
    )
  }

  suspend fun fetchDayScheduleOnce(turfId: String, dateIso: String): Result<TurfDaySchedule?> {
    return try {
      requireUserId()
      val snap =
        db.collection("turfs")
          .document(turfId)
          .collection("day_schedules")
          .document(dateIso)
          .get()
          .await()
      val schedule =
        if (!snap.exists()) null
        else snap.toObject(TurfDaySchedule::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
      Result.success(schedule)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      AppErrorMapper.logError("FootballHubRepo", "fetchDayScheduleOnce($turfId/$dateIso)", e)
      Result.failure(e)
    }
  }

  private fun busyRangeToFirestoreMap(
    range: BusyRange,
    startedAtOverride: Any? = null,
    endsAtOverride: Any? = null,
    includeDelayField: Boolean = true,
  ): Map<String, Any?> {
    val map = mutableMapOf<String, Any?>(
      "id" to range.id,
      "kind" to range.kind,
      "status" to range.status,
      "startMinute" to range.startMinute,
      "endMinute" to range.endMinute,
      "startAtMillis" to range.startAtMillis,
      "endAtMillis" to range.endAtMillis,
      "durationMinutes" to range.durationMinutes,
    )
    val startedVal: Any? = startedAtOverride ?: range.startedAt
    val endsVal: Any? = endsAtOverride ?: range.endsAt
    if (startedVal != null) map["startedAt"] = startedVal
    if (endsVal != null) map["endsAt"] = endsVal
    if (includeDelayField && range.delayedFromMillis != null) {
      map["delayedFromMillis"] = range.delayedFromMillis
    }
    return map
  }

  private fun rangesMapToFirestore(
    ranges: Map<String, BusyRange>,
    overrides: Map<String, Map<String, Any?>> = emptyMap(),
  ): Map<String, Map<String, Any?>> {
    val out = linkedMapOf<String, Map<String, Any?>>()
    ranges.forEach { (id, range) ->
      out[id] = overrides[id] ?: busyRangeToFirestoreMap(range)
    }
    overrides.forEach { (id, map) ->
      if (!out.containsKey(id)) out[id] = map
    }
    return out
  }

  /**
   * Ensures a day_schedule doc exists for the owner for [dateIso] without touching /slots.
   */
  suspend fun initializeOwnerDaySchedule(
    turfId: String,
    dateIso: String,
  ): Result<Unit> {
    return try {
      requireUserId()
      val schedRef = db.collection("turfs").document(turfId).collection("day_schedules").document(dateIso)
      val snap = schedRef.get().await()
      if (snap.exists()) return Result.success(Unit)
      schedRef.set(
        mapOf(
          "date" to dateIso,
          "ranges" to emptyMap<String, Any>(),
          "lastChangedRangeId" to "init",
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, "turfs/$turfId/day_schedules/$dateIso")
      Result.failure(e)
    }
  }

  /**
   * Removes freed booking entries (expired, owner-cancelled, player-cancelled, or no-show)
   * from `/users/{uid}/quotas/bookings` so players are never blocked by past or cancelled bookings.
   */
  suspend fun cleanupFreedBookingQuota(): Result<Unit> {
    return try {
      val uid = auth.currentUser?.uid ?: return Result.success(Unit)
      val nowMs =
        if (!ServerClock.isSynced()) calibrateServerClock() else ServerClock.nowMillis()
      val quotaRef = db.collection("users").document(uid).collection("quotas").document("bookings")
      val userBookingsCol = db.collection("users").document(uid).collection("bookings")

      db.runTransaction { tx ->
        val quotaSnap = tx.get(quotaRef)
        if (!quotaSnap.exists()) return@runTransaction null
        @Suppress("UNCHECKED_CAST")
        val rawMap = quotaSnap.get("activeBookings") as? Map<String, Any?> ?: emptyMap()
        if (rawMap.isEmpty()) return@runTransaction null

        val bookingSnaps = rawMap.keys.associateWith { bId -> tx.get(userBookingsCol.document(bId)) }
        val retained = linkedMapOf<String, Long>()
        for ((bId, rawEnd) in rawMap) {
          val storedEndMs = (rawEnd as? Number)?.toLong() ?: continue
          if (storedEndMs <= nowMs) continue
          val bSnap = bookingSnaps[bId] ?: continue
          if (!bSnap.exists()) continue
          val bStatus = bSnap.getString("status").orEmpty()
          val docEndMs = bSnap.getLong("endAtMillis") ?: storedEndMs
          if (bStatus == "confirmed" && docEndMs > nowMs) {
            retained[bId] = storedEndMs
          }
        }
        if (retained.size != rawMap.size) {
          tx.update(
            quotaRef,
            mapOf(
              "activeBookings" to retained,
              "lastBookingId" to "none",
              "updatedAt" to FieldValue.serverTimestamp(),
            ),
          )
        }
        null
      }.await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      AppErrorMapper.logError("FootballHubRepo", "cleanupFreedBookingQuota", e)
      Result.failure(e)
    }
  }

  /**
   * Atomic player booking via Firestore runTransaction:
   * - Cleans freed quota entries first, enforces max 2 active confirmed bookings via `/users/{uid}/quotas/bookings`.
   * - Validates 30-min step, >= 60m duration, <= turf.maxBookingMinutes, future start, <= closeTime/24:00, whole-dalasi price.
   * - Checks overlap inside the transaction against day_schedules/{dateIso} active ranges.
   * - Stores player phone ONLY in `turfs/{id}/bookings/{bookingId}` (never in day_schedules or users/{uid}/bookings).
   */
  suspend fun createPlayerFlexibleBooking(
    turf: TurfVenue,
    dateIso: String,
    dateLabel: String,
    startMinute: Int,
    durationMinutes: Int,
    customerName: String,
    customerPhone: String,
    pitchFormat: String = turf.primaryFormat,
  ): Result<String> {
    return try {
      val uid = requireUserId()
      val nowMs =
        if (!ServerClock.isSynced()) calibrateServerClock() else ServerClock.nowMillis()
      val cleanName = customerName.trim().take(80).ifEmpty { "Player" }
      val cleanPhone = customerPhone.trim().take(30)
      if (cleanPhone.length < 4) {
        return Result.failure(FriendlyDomainException("Please enter your contact phone number."))
      }
      if (!GambianSlotTimeHelper.isValidIsoDate(dateIso)) {
        return Result.failure(TimeUnavailableException())
      }
      if (startMinute % 30 != 0 || durationMinutes < 60 || durationMinutes % 30 != 0) {
        return Result.failure(TimeUnavailableException())
      }

      // Clean up any freed entries (expired, owner-cancelled, no-show) right before booking
      cleanupFreedBookingQuota()

      val endMinute = startMinute + durationMinutes
      val dayStartMs = GambianSlotTimeHelper.dayStartEpochMillisGmt(dateIso)
      val startAtMillis = dayStartMs + startMinute * 60_000L
      val endAtMillis = dayStartMs + endMinute * 60_000L
      if (startAtMillis <= nowMs) {
        return Result.failure(TimeUnavailableException())
      }

      val startHhMm = GambianSlotTimeHelper.minutesToHhMm(startMinute)
      val endHhMm = GambianSlotTimeHelper.minutesToHhMm(endMinute)

      val turfRef = db.collection("turfs").document(turf.id)
      val schedRef = turfRef.collection("day_schedules").document(dateIso)
      val bookingId = turfRef.collection("bookings").document().id
      val turfBookingRef = turfRef.collection("bookings").document(bookingId)
      val userBookingsCol = db.collection("users").document(uid).collection("bookings")
      val userBookingRef = userBookingsCol.document(bookingId)
      val quotaRef = db.collection("users").document(uid).collection("quotas").document("bookings")

      db.runTransaction { tx ->
        val turfSnap = tx.get(turfRef)
        if (!turfSnap.exists()) throw TimeUnavailableException()
        val status = turfSnap.getString("verificationStatus") ?: "pending"
        if (status != "verified") throw TimeUnavailableException()
        val ownerId = turfSnap.getString("ownerId").orEmpty()
        val serverPricePerHour = turfSnap.getLong("pricePerHour") ?: turf.pricePerHour.toLong()
        val openingHours = openingHoursFromTurfSnap(turfSnap, turf.openTime, turf.closeTime)
        val maxBookMins = GambianSlotTimeHelper.normalizeMaxBookingMinutes(turfSnap.getLong("maxBookingMinutes"))

        if (!GambianSlotTimeHelper.isRangeWithinOpeningHours(startMinute, endMinute, openingHours)) {
          throw TimeUnavailableException()
        }
        if (maxBookMins != 0L && durationMinutes > maxBookMins) {
          throw FriendlyDomainException(
            "Maximum booking duration for this turf is ${GambianSlotTimeHelper.formatMaxBookingMinutesLabel(maxBookMins)}."
          )
        }

        val schedSnap = tx.get(schedRef)
        val quotaSnap = tx.get(quotaRef)
        @Suppress("UNCHECKED_CAST")
        val existingQuotaRaw =
          if (quotaSnap.exists()) {
            quotaSnap.get("activeBookings") as? Map<String, Any?> ?: emptyMap()
          } else {
            emptyMap()
          }
        val existingQuotaBookingSnaps =
          existingQuotaRaw.keys.associateWith { existingId ->
            tx.get(userBookingsCol.document(existingId))
          }

        val txNowMs = ServerClock.nowMillis()
        val retainedQuota = linkedMapOf<String, Long>()
        for ((existingId, rawEnd) in existingQuotaRaw) {
          val storedEndMs = (rawEnd as? Number)?.toLong() ?: continue
          if (storedEndMs <= txNowMs) continue
          val bSnap = existingQuotaBookingSnaps[existingId] ?: continue
          if (!bSnap.exists()) continue
          val bStatus = bSnap.getString("status").orEmpty()
          val docEndMs = bSnap.getLong("endAtMillis") ?: storedEndMs
          if (bStatus == "confirmed" && docEndMs > txNowMs) {
            retainedQuota[existingId] = storedEndMs
          }
        }
        if (retainedQuota.size >= 2) {
          throw BookingLimitReachedException()
        }

        val existingSchedule =
          if (schedSnap.exists()) {
            schedSnap.toObject(TurfDaySchedule::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
          } else null
        val currentRanges = existingSchedule?.ranges?.toMutableMap() ?: mutableMapOf()

        val conflict =
          currentRanges.values.firstOrNull { r ->
            r.isBlockingAvailability(txNowMs) &&
              r.effectiveStartMillis() < endAtMillis &&
              r.effectiveEndMillis() > startAtMillis
          }
        if (conflict != null) {
          throw TimeTakenException()
        }

        val totalPrice = GambianSlotTimeHelper.calculatePriceDalasi(durationMinutes, serverPricePerHour)
        val newRange =
          BusyRange(
            id = bookingId,
            kind = "player",
            status = "booked",
            startMinute = startMinute.toLong(),
            endMinute = endMinute.toLong(),
            startAtMillis = startAtMillis,
            endAtMillis = endAtMillis,
            durationMinutes = durationMinutes.toLong(),
          )
        currentRanges[bookingId] = newRange

        val schedPayload =
          mapOf(
            "date" to dateIso,
            "ranges" to rangesMapToFirestore(currentRanges),
            "lastChangedRangeId" to bookingId,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        if (schedSnap.exists()) {
          tx.update(schedRef, schedPayload)
        } else {
          tx.set(schedRef, schedPayload)
        }

        tx.set(
          turfBookingRef,
          mapOf(
            "source" to "player",
            "playerUserId" to uid,
            "customerName" to cleanName,
            "phone" to cleanPhone,
            "date" to dateIso,
            "startTime" to startHhMm,
            "endTime" to endHhMm,
            "hours" to (durationMinutes / 60.0),
            "totalPrice" to totalPrice,
            "paymentMethod" to "cash",
            "paid" to false,
            "rangeId" to bookingId,
            "startAtMillis" to startAtMillis,
            "endAtMillis" to endAtMillis,
            "durationMinutes" to durationMinutes.toLong(),
            "turfId" to turf.id,
            "ownerId" to ownerId,
            "status" to "confirmed",
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        )

        tx.set(
          userBookingRef,
          mapOf(
            "userId" to uid,
            "turfId" to turf.id,
            "turfName" to turf.name,
            "turfLocation" to turf.city,
            "pricePerHour" to serverPricePerHour,
            "totalPrice" to totalPrice,
            "dateLabel" to dateLabel,
            "dateIso" to dateIso,
            "timeSlot" to "$startHhMm–$endHhMm",
            "startAtMillis" to startAtMillis,
            "endAtMillis" to endAtMillis,
            "durationMinutes" to durationMinutes.toLong(),
            "rangeId" to bookingId,
            "pitchFormat" to pitchFormat,
            "status" to "confirmed",
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        )

        retainedQuota[bookingId] = endAtMillis
        val quotaPayload =
          mapOf(
            "activeBookings" to retainedQuota,
            "lastBookingId" to bookingId,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        if (quotaSnap.exists()) {
          tx.update(quotaRef, quotaPayload)
        } else {
          tx.set(quotaRef, quotaPayload)
        }
        bookingId
      }.await()

      // Save contactPhone on private user profile so future bookings prefill automatically
      runCatching {
        db.collection("users")
          .document(uid)
          .update(
            mapOf(
              "contactPhone" to cleanPhone,
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          )
          .await()
      }

      Result.success(bookingId)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, "turfs/${turf.id}/day_schedules/$dateIso")
      Result.failure(e)
    }
  }

  /**
   * Atomically cancels a player's flexible booking across their profile copy, private turf copy,
   * day_schedule range, and `/users/{uid}/quotas/bookings` in a single transaction.
   */
  suspend fun cancelPlayerFlexibleBooking(booking: TurfBooking): Result<Unit> {
    if (booking.dateIso.isBlank() || booking.rangeId.isBlank() || booking.turfId.isBlank()) {
      return cancelBooking(booking.id)
    }
    return try {
      val uid = requireUserId()
      val turfRef = db.collection("turfs").document(booking.turfId)
      val schedRef = turfRef.collection("day_schedules").document(booking.dateIso)
      val turfBookingRef = turfRef.collection("bookings").document(booking.rangeId)
      val userBookingRef = db.collection("users").document(uid).collection("bookings").document(booking.id)
      val quotaRef = db.collection("users").document(uid).collection("quotas").document("bookings")

      db.runTransaction { tx ->
        val schedSnap = tx.get(schedRef)
        val turfBookingSnap = tx.get(turfBookingRef)
        val userSnap = tx.get(userBookingRef)
        val quotaSnap = tx.get(quotaRef)

        if (userSnap.exists() && userSnap.getString("status") == "cancelled") {
          return@runTransaction null
        }

        if (schedSnap.exists()) {
          val schedule =
            schedSnap.toObject(TurfDaySchedule::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
          val ranges = schedule?.ranges?.toMutableMap() ?: mutableMapOf()
          val existingRange = ranges[booking.rangeId]
          if (existingRange != null && existingRange.status == "booked") {
            ranges[booking.rangeId] = existingRange.copy(status = "cancelled")
            tx.update(
              schedRef,
              mapOf(
                "date" to booking.dateIso,
                "ranges" to rangesMapToFirestore(ranges),
                "lastChangedRangeId" to booking.rangeId,
                "updatedAt" to FieldValue.serverTimestamp(),
              ),
            )
          }
        }
        if (turfBookingSnap.exists() && turfBookingSnap.getString("status") == "confirmed") {
          tx.update(
            turfBookingRef,
            mapOf(
              "status" to "cancelled",
              "cancelledBy" to "player",
              "cancelReason" to "Cancelled by player",
              "updatedAt" to FieldValue.serverTimestamp(),
            ),
          )
        }
        tx.update(
          userBookingRef,
          mapOf(
            "status" to "cancelled",
            "cancelledBy" to "player",
            "cancelReason" to "Cancelled by player",
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        )
        if (quotaSnap.exists()) {
          @Suppress("UNCHECKED_CAST")
          val prevQuota = quotaSnap.get("activeBookings") as? Map<String, Any?> ?: emptyMap()
          val nextQuota = linkedMapOf<String, Long>()
          prevQuota.forEach { (k, v) ->
            if (k != booking.rangeId && k != booking.id) {
              val endMs = (v as? Number)?.toLong()
              if (endMs != null) nextQuota[k] = endMs
            }
          }
          if (nextQuota.size != prevQuota.size) {
            tx.update(
              quotaRef,
              mapOf(
                "activeBookings" to nextQuota,
                "lastBookingId" to "none",
                "updatedAt" to FieldValue.serverTimestamp(),
              ),
            )
          }
        }
        null
      }.await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, "users/${auth.currentUser?.uid}/bookings/${booking.id}")
      Result.failure(e)
    }
  }

  /**
   * Owner flexible session creation (scheduled walk-in or instant Start Now walk-in).
   * Walk-ins can start at the exact current minute (`startNow = true`) or any open time window.
   */
  suspend fun createFlexibleSessionBooking(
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
  ): Result<String> {
    return try {
      val uid = requireUserId()
      val cleanName = customerName.trim().take(80)
      val cleanPhone = phone.trim().take(30)
      require(cleanName.isNotEmpty()) { "Please enter the customer or team name." }
      require(cleanPhone.isNotEmpty()) { "Please enter a phone number." }
      require(durationMinutes >= 30 && durationMinutes <= 16 * 60) { "Duration must be between 30 min and 16 hrs." }

      val nowMs =
        if (startNow) {
          if (!ServerClock.isSynced()) calibrateServerClock() else ServerClock.nowMillis()
        } else {
          ServerClock.nowMillis()
        }
      val cleanMethod = if (paymentMethod.equals("wave", ignoreCase = true)) "wave" else "cash"
      val safeTotal = totalPrice.coerceIn(0L, 500_000L)

      val turfRef = db.collection("turfs").document(turfId)
      val schedRef = turfRef.collection("day_schedules").document(dateIso)
      val bookingRef = turfRef.collection("bookings").document()
      val rangeId = bookingRef.id

      val createdEndMs =
        db.runTransaction { tx ->
          val turfSnap = tx.get(turfRef)
          val openingHours = openingHoursFromTurfSnap(turfSnap)
          val bands = GambianSlotTimeHelper.openMinuteBands(openingHours)
          val dayStartMs = GambianSlotTimeHelper.dayStartEpochMillisGmt(dateIso)

          val targetBand =
            if (startNow) {
              val nowMin = GambianSlotTimeHelper.minuteOfDayGmt(dateIso, nowMs)
              bands.firstOrNull { (s, e) -> nowMin in s until e }
                ?: throw TimeUnavailableException()
            } else {
              bands.firstOrNull { (s, e) -> startMinute in s until e }
                ?: throw TimeUnavailableException()
            }
          val openMins = targetBand.first
          val closeMins = targetBand.second
          val dayOpenMs = dayStartMs + openMins * 60_000L
          val closeEpoch = dayStartMs + closeMins * 60_000L

          val schedSnap = tx.get(schedRef)
          val existingSchedule =
            if (schedSnap.exists()) {
              schedSnap.toObject(TurfDaySchedule::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            } else null
          val currentRanges = existingSchedule?.ranges?.toMutableMap() ?: mutableMapOf()

          val nextBookingSnap =
            if (!delayNextBookingId.isNullOrBlank()) {
              tx.get(turfRef.collection("bookings").document(delayNextBookingId))
            } else null

          val effectiveStartMs: Long
          val effectiveEndMs: Long
          if (startNow) {
            effectiveStartMs = maxOf(nowMs, dayOpenMs)
            val fullEnd = (effectiveStartMs + durationMinutes * 60_000L).coerceAtMost(closeEpoch)
            effectiveEndMs = capEndsAtMillis?.coerceAtMost(fullEnd) ?: fullEnd
          } else {
            effectiveStartMs = (dayStartMs + startMinute * 60_000L).coerceAtLeast(dayOpenMs)
            effectiveEndMs = (effectiveStartMs + durationMinutes * 60_000L).coerceAtMost(closeEpoch)
          }
          if (effectiveEndMs <= effectiveStartMs) {
            throw TimeUnavailableException()
          }

          val effDurMins = ((effectiveEndMs - effectiveStartMs) / 60_000L).toInt().coerceAtLeast(1)
          val sMin = GambianSlotTimeHelper.minuteOfDayGmt(dateIso, effectiveStartMs).coerceAtLeast(openMins)
          val eMin = GambianSlotTimeHelper.minuteOfDayCeilGmt(dateIso, effectiveEndMs).coerceIn(sMin + 1, closeMins)

          val collision =
            GambianSlotTimeHelper.inspectFlexibleStartOverlap(
              activeRanges = currentRanges.values.toList(),
              dateIso = dateIso,
              startMillis = effectiveStartMs,
              durationMillis = (effectiveEndMs - effectiveStartMs),
              openingHours = openingHours,
              ownRangeId = rangeId,
              nowMillis = nowMs,
            )
          if (collision.hasInProgressConflict) {
            throw TimeTakenException()
          }
          if (collision.hasCollision && delayNextBookingId.isNullOrBlank()) {
            throw TimeTakenException()
          }

          val newRange =
            BusyRange(
              id = rangeId,
              kind = "walk_in",
              status = if (startNow) "in_progress" else "booked",
              startMinute = sMin.toLong(),
              endMinute = eMin.toLong(),
              startAtMillis = effectiveStartMs,
              endAtMillis = effectiveEndMs,
              durationMinutes = effDurMins.toLong(),
            )
          val overrides = mutableMapOf<String, Map<String, Any?>>()
          overrides[rangeId] =
            busyRangeToFirestoreMap(
              range = newRange,
              startedAtOverride = if (startNow) FieldValue.serverTimestamp() else null,
              endsAtOverride = if (startNow) Timestamp(Date(effectiveEndMs)) else null,
            )

          var secondaryId: String? = null
          if (startNow && !delayNextBookingId.isNullOrBlank() && delayedNextStartMillis != null && delayedNextEndMillis != null) {
            val nextRange = currentRanges[delayNextBookingId]
              ?: throw IllegalStateException("Next booking could not be found to delay.")
            if (nextRange.status != "booked" || nextRange.kind == "block" || nextRange.kind == "tournament") {
              throw IllegalStateException("Only a booked session can be delayed.")
            }
            if (delayedNextEndMillis > closeEpoch) {
              throw TimeUnavailableException()
            }
            val origStart = nextBookingSnap?.getLong("originalStartAtMillis") ?: nextRange.effectiveStartMillis()
            val nsMin = GambianSlotTimeHelper.minuteOfDayGmt(dateIso, delayedNextStartMillis)
            val neMin = GambianSlotTimeHelper.minuteOfDayCeilGmt(dateIso, delayedNextEndMillis).coerceAtMost(closeMins)
            val shiftedRange =
              nextRange.copy(
                startMinute = nsMin.toLong(),
                endMinute = neMin.toLong(),
                startAtMillis = delayedNextStartMillis,
                endAtMillis = delayedNextEndMillis,
                delayedFromMillis = origStart,
              )
            currentRanges[delayNextBookingId] = shiftedRange
            overrides[delayNextBookingId] = busyRangeToFirestoreMap(shiftedRange)
            secondaryId = delayNextBookingId

            val reason =
              "Previous match started late; shifted from ${GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(origStart)} to ${GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(delayedNextStartMillis)} GMT."
            val nStartHhMm = GambianSlotTimeHelper.hhMmFromEpochMillisGmt(delayedNextStartMillis)
            val nEndHhMm = GambianSlotTimeHelper.endHhMmFromEpochMillisGmt(dateIso, delayedNextEndMillis)

            tx.update(
              turfRef.collection("bookings").document(delayNextBookingId),
              mapOf(
                "startTime" to nStartHhMm,
                "endTime" to nEndHhMm,
                "startAtMillis" to delayedNextStartMillis,
                "endAtMillis" to delayedNextEndMillis,
                "originalStartAtMillis" to origStart,
                "wasDelayed" to true,
                "delayReason" to reason,
                "updatedAt" to FieldValue.serverTimestamp(),
              ),
            )
            val nextPlayerUid = nextBookingSnap?.getString("playerUserId").orEmpty()
            if (nextPlayerUid.isNotBlank()) {
              tx.update(
                db.collection("users").document(nextPlayerUid).collection("bookings").document(delayNextBookingId),
                mapOf(
                  "timeSlot" to "$nStartHhMm–$nEndHhMm",
                  "startAtMillis" to delayedNextStartMillis,
                  "endAtMillis" to delayedNextEndMillis,
                  "originalStartAtMillis" to origStart,
                  "wasDelayed" to true,
                  "delayReason" to reason,
                  "updatedAt" to FieldValue.serverTimestamp(),
                ),
              )
            }
          }

          val schedPayload = mutableMapOf<String, Any>(
            "date" to dateIso,
            "ranges" to rangesMapToFirestore(currentRanges, overrides),
            "lastChangedRangeId" to rangeId,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
          if (secondaryId != null) {
            schedPayload["secondaryChangedRangeId"] = secondaryId
          }
          if (schedSnap.exists()) {
            tx.update(schedRef, schedPayload)
          } else {
            tx.set(schedRef, schedPayload)
          }

          val startHhMm = GambianSlotTimeHelper.hhMmFromEpochMillisGmt(effectiveStartMs)
          val endHhMm = GambianSlotTimeHelper.endHhMmFromEpochMillisGmt(dateIso, effectiveEndMs)
          tx.set(
            bookingRef,
            mapOf(
              "source" to "walk_in",
              "customerName" to cleanName,
              "phone" to cleanPhone,
              "date" to dateIso,
              "startTime" to startHhMm,
              "endTime" to endHhMm,
              "hours" to (effDurMins / 60.0),
              "totalPrice" to safeTotal,
              "paymentMethod" to cleanMethod,
              "paid" to true,
              "rangeId" to rangeId,
              "startAtMillis" to effectiveStartMs,
              "endAtMillis" to effectiveEndMs,
              "durationMinutes" to effDurMins.toLong(),
              "turfId" to turfId,
              "ownerId" to uid,
              "status" to if (startNow) "in_progress" else "confirmed",
              "createdAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            ),
          )
          effectiveEndMs
        }.await()

      if (startNow) {
        alignRangeWithServerStartedAt(
          turfId = turfId,
          dateIso = dateIso,
          rangeId = rangeId,
          bookedDurationMillis = durationMinutes.toLong() * 60_000L,
          capEndsAtMillis = capEndsAtMillis,
          fallbackEndMs = createdEndMs,
        )
      }

      Result.success(rangeId)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, "turfs/$turfId/day_schedules/$dateIso")
      Result.failure(e)
    }
  }

  /**
   * Starts a pre-booked BusyRange at the exact Firestore server timestamp (`startedAt`) with
   * `endsAt = startedAt + bookedDuration` (or capped / delaying immediate next booking without cascading).
   */
  suspend fun startFlexibleSession(
    turfId: String,
    dateIso: String,
    rangeId: String,
    capEndsAtMillis: Long? = null,
    delayNextBookingId: String? = null,
    delayedNextStartMillis: Long? = null,
    delayedNextEndMillis: Long? = null,
  ): Result<Unit> {
    return try {
      requireUserId()
      val serverNowMs =
        if (!ServerClock.isSynced()) calibrateServerClock() else ServerClock.nowMillis()
      val turfRef = db.collection("turfs").document(turfId)
      val schedRef = turfRef.collection("day_schedules").document(dateIso)

      val bookedDurationMs =
        db.runTransaction { tx ->
          val turfSnap = tx.get(turfRef)
          val openingHours = openingHoursFromTurfSnap(turfSnap)
          val bands = GambianSlotTimeHelper.openMinuteBands(openingHours)
          val dayStartMs = GambianSlotTimeHelper.dayStartEpochMillisGmt(dateIso)

          val schedSnap = tx.get(schedRef)
          val schedule =
            schedSnap.toObject(TurfDaySchedule::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
              ?: throw IllegalStateException("Day schedule not found.")
          val currentRanges = schedule.ranges.toMutableMap()
          val target = currentRanges[rangeId]
            ?: throw IllegalStateException("Booking range not found.")
          if (target.status != "booked") {
            throw IllegalStateException("Booking is no longer ready to start (${target.status}).")
          }

          val nowMin = GambianSlotTimeHelper.minuteOfDayGmt(dateIso, serverNowMs)
          val activeBand =
            bands.firstOrNull { (s, e) -> target.startMinute.toInt() in s until e }
              ?: bands.firstOrNull { (s, e) -> nowMin in s until e }
              ?: (0 to 24 * 60)
          val openMins = activeBand.first
          val closeMins = activeBand.second
          val closeEpoch = dayStartMs + closeMins * 60_000L

          val bookingSnap = tx.get(turfRef.collection("bookings").document(rangeId))
          val nextBookingSnap =
            if (!delayNextBookingId.isNullOrBlank()) {
              tx.get(turfRef.collection("bookings").document(delayNextBookingId))
            } else null

          val durMs =
            ((target.endAtMillis - target.startAtMillis).takeIf { it > 0L }
              ?: (target.durationMinutes * 60_000L)).coerceAtLeast(30L * 60_000L)
          val effStartMs = maxOf(serverNowMs, dayStartMs + openMins * 60_000L)
          val rawEnd = (effStartMs + durMs).coerceAtMost(closeEpoch)
          val effEndMs = capEndsAtMillis?.coerceAtMost(rawEnd) ?: rawEnd
          if (effEndMs <= effStartMs) {
            throw TimeUnavailableException()
          }

          val overlap =
            GambianSlotTimeHelper.inspectFlexibleStartOverlap(
              activeRanges = currentRanges.values.toList(),
              dateIso = dateIso,
              startMillis = effStartMs,
              durationMillis = (effEndMs - effStartMs),
              openingHours = openingHours,
              ownRangeId = rangeId,
              nowMillis = serverNowMs,
            )
          if (overlap.hasInProgressConflict) {
            throw TimeTakenException()
          }
          if (overlap.hasCollision && delayNextBookingId.isNullOrBlank()) {
            throw TimeTakenException()
          }

          val sMin = GambianSlotTimeHelper.minuteOfDayGmt(dateIso, effStartMs).coerceAtLeast(openMins)
          val eMin = GambianSlotTimeHelper.minuteOfDayCeilGmt(dateIso, effEndMs).coerceIn(sMin + 1, closeMins)
          val effDurMins = ((effEndMs - effStartMs) / 60_000L).toInt().coerceAtLeast(1)

          val updatedTarget =
            target.copy(
              status = "in_progress",
              startMinute = sMin.toLong(),
              endMinute = eMin.toLong(),
              startAtMillis = effStartMs,
              endAtMillis = effEndMs,
              durationMinutes = effDurMins.toLong(),
            )
          val overrides = mutableMapOf<String, Map<String, Any?>>()
          overrides[rangeId] =
            busyRangeToFirestoreMap(
              range = updatedTarget,
              startedAtOverride = FieldValue.serverTimestamp(),
              endsAtOverride = Timestamp(Date(effEndMs)),
            )

          var secondaryId: String? = null
          if (!delayNextBookingId.isNullOrBlank() && delayedNextStartMillis != null && delayedNextEndMillis != null) {
            val nextRange = currentRanges[delayNextBookingId]
              ?: throw IllegalStateException("Next booking not found.")
            if (nextRange.status != "booked" || nextRange.kind == "block" || nextRange.kind == "tournament") {
              throw IllegalStateException("Only a booked session can be delayed.")
            }
            if (delayedNextEndMillis > closeEpoch) {
              throw TimeUnavailableException()
            }
            val origStart = nextBookingSnap?.getLong("originalStartAtMillis") ?: nextRange.effectiveStartMillis()
            val nsMin = GambianSlotTimeHelper.minuteOfDayGmt(dateIso, delayedNextStartMillis)
            val neMin = GambianSlotTimeHelper.minuteOfDayCeilGmt(dateIso, delayedNextEndMillis).coerceAtMost(closeMins)
            val shifted =
              nextRange.copy(
                startMinute = nsMin.toLong(),
                endMinute = neMin.toLong(),
                startAtMillis = delayedNextStartMillis,
                endAtMillis = delayedNextEndMillis,
                delayedFromMillis = origStart,
              )
            currentRanges[delayNextBookingId] = shifted
            overrides[delayNextBookingId] = busyRangeToFirestoreMap(shifted)
            secondaryId = delayNextBookingId

            val reason =
              "Previous match started late; shifted from ${GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(origStart)} to ${GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(delayedNextStartMillis)} GMT."
            val nStartHhMm = GambianSlotTimeHelper.hhMmFromEpochMillisGmt(delayedNextStartMillis)
            val nEndHhMm = GambianSlotTimeHelper.endHhMmFromEpochMillisGmt(dateIso, delayedNextEndMillis)

            tx.update(
              turfRef.collection("bookings").document(delayNextBookingId),
              mapOf(
                "startTime" to nStartHhMm,
                "endTime" to nEndHhMm,
                "startAtMillis" to delayedNextStartMillis,
                "endAtMillis" to delayedNextEndMillis,
                "originalStartAtMillis" to origStart,
                "wasDelayed" to true,
                "delayReason" to reason,
                "updatedAt" to FieldValue.serverTimestamp(),
              ),
            )
            val nextPlayerUid = nextBookingSnap?.getString("playerUserId").orEmpty()
            if (nextPlayerUid.isNotBlank()) {
              tx.update(
                db.collection("users").document(nextPlayerUid).collection("bookings").document(delayNextBookingId),
                mapOf(
                  "timeSlot" to "$nStartHhMm–$nEndHhMm",
                  "startAtMillis" to delayedNextStartMillis,
                  "endAtMillis" to delayedNextEndMillis,
                  "originalStartAtMillis" to origStart,
                  "wasDelayed" to true,
                  "delayReason" to reason,
                  "updatedAt" to FieldValue.serverTimestamp(),
                ),
              )
            }
          }

          val schedPayload = mutableMapOf<String, Any>(
            "date" to dateIso,
            "ranges" to rangesMapToFirestore(currentRanges, overrides),
            "lastChangedRangeId" to rangeId,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
          if (secondaryId != null) {
            schedPayload["secondaryChangedRangeId"] = secondaryId
          }
          tx.update(schedRef, schedPayload)

          if (bookingSnap.exists()) {
            tx.update(
              turfRef.collection("bookings").document(rangeId),
              mapOf(
                "status" to "in_progress",
                "startTime" to GambianSlotTimeHelper.hhMmFromEpochMillisGmt(effStartMs),
                "endTime" to GambianSlotTimeHelper.endHhMmFromEpochMillisGmt(dateIso, effEndMs),
                "hours" to (effDurMins / 60.0),
                "startAtMillis" to effStartMs,
                "endAtMillis" to effEndMs,
                "durationMinutes" to effDurMins.toLong(),
                "updatedAt" to FieldValue.serverTimestamp(),
              ),
            )
          }
          durMs
        }.await()

      alignRangeWithServerStartedAt(
        turfId = turfId,
        dateIso = dateIso,
        rangeId = rangeId,
        bookedDurationMillis = bookedDurationMs,
        capEndsAtMillis = capEndsAtMillis,
        fallbackEndMs = serverNowMs + bookedDurationMs,
      )
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, "turfs/$turfId/day_schedules/$dateIso")
      Result.failure(e)
    }
  }

  private suspend fun alignRangeWithServerStartedAt(
    turfId: String,
    dateIso: String,
    rangeId: String,
    bookedDurationMillis: Long,
    capEndsAtMillis: Long?,
    fallbackEndMs: Long,
  ) {
    runCatching {
      val turfRef = db.collection("turfs").document(turfId)
      val schedRef = turfRef.collection("day_schedules").document(dateIso)
      val t0 = SystemClock.elapsedRealtime()
      val serverSnap = schedRef.get(Source.SERVER).await()
      val t1 = SystemClock.elapsedRealtime()
      val schedule = serverSnap.toObject(TurfDaySchedule::class.java) ?: return@runCatching
      val range = schedule.ranges[rangeId] ?: return@runCatching
      val serverStartedAt = range.startedAt?.toDate()?.time ?: return@runCatching
      ServerClock.sync(serverStartedAt, (t0 + t1) / 2L)

      val turfSnap = turfRef.get().await()
      val openingHours = openingHoursFromTurfSnap(turfSnap)
      val bands = GambianSlotTimeHelper.openMinuteBands(openingHours)
      val startMinGuess = GambianSlotTimeHelper.minuteOfDayGmt(dateIso, serverStartedAt)
      val activeBand =
        bands.firstOrNull { (s, e) -> range.startMinute.toInt() in s until e }
          ?: bands.firstOrNull { (s, e) -> startMinGuess in s until e }
          ?: (0 to 24 * 60)
      val openMins = activeBand.first
      val closeMins = activeBand.second
      val dayStartMs = GambianSlotTimeHelper.dayStartEpochMillisGmt(dateIso)
      val openEpoch = dayStartMs + openMins * 60_000L
      val closeEpoch = dayStartMs + closeMins * 60_000L
      if (serverStartedAt >= closeEpoch) return@runCatching
      val clampedStartMs = maxOf(serverStartedAt, openEpoch)

      val rawExactEnd = (clampedStartMs + bookedDurationMillis).coerceAtMost(closeEpoch)
      val exactEndMs =
        if (capEndsAtMillis != null) capEndsAtMillis.coerceIn(clampedStartMs + 60_000L, closeEpoch)
        else rawExactEnd
      if (kotlin.math.abs(exactEndMs - fallbackEndMs) < 1500L) return@runCatching

      val sMin =
        GambianSlotTimeHelper.minuteOfDayGmt(dateIso, clampedStartMs)
          .coerceIn(openMins, (closeMins - 1).coerceAtLeast(openMins))
      val eMin = GambianSlotTimeHelper.minuteOfDayCeilGmt(dateIso, exactEndMs).coerceIn(sMin + 1, closeMins)
      val effDurMins = ((exactEndMs - clampedStartMs) / 60_000L).toInt().coerceAtLeast(1)

      db.runTransaction { tx ->
        val snap = tx.get(schedRef)
        val bRef = turfRef.collection("bookings").document(rangeId)
        val bSnap = tx.get(bRef)
        val latest = snap.toObject(TurfDaySchedule::class.java) ?: return@runTransaction null
        val cur = latest.ranges[rangeId] ?: return@runTransaction null
        if (cur.status != "in_progress") return@runTransaction null
        val map = latest.ranges.toMutableMap()
        val updated =
          cur.copy(
            startMinute = sMin.toLong(),
            endMinute = eMin.toLong(),
            startAtMillis = clampedStartMs,
            endAtMillis = exactEndMs,
            durationMinutes = effDurMins.toLong(),
            endsAt = Timestamp(Date(exactEndMs)),
          )
        map[rangeId] = updated
        tx.update(
          schedRef,
          mapOf(
            "date" to dateIso,
            "ranges" to rangesMapToFirestore(map),
            "lastChangedRangeId" to rangeId,
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        )
        if (bSnap.exists()) {
          tx.update(
            bRef,
            mapOf(
              "startTime" to GambianSlotTimeHelper.hhMmFromEpochMillisGmt(clampedStartMs),
              "endTime" to GambianSlotTimeHelper.endHhMmFromEpochMillisGmt(dateIso, exactEndMs),
              "hours" to (effDurMins / 60.0),
              "startAtMillis" to clampedStartMs,
              "endAtMillis" to exactEndMs,
              "durationMinutes" to effDurMins.toLong(),
              "updatedAt" to FieldValue.serverTimestamp(),
            ),
          )
        }
        null
      }.await()
    }
  }

  /**
   * Extends an active flexible session by +30 min (or delaying immediate next booking without cascading).
   */
  suspend fun extendFlexibleSession(
    turfId: String,
    dateIso: String,
    rangeId: String,
    extendMinutes: Int = 30,
    delayNextBookingId: String? = null,
    delayedNextStartMillis: Long? = null,
    delayedNextEndMillis: Long? = null,
  ): Result<Long> {
    return try {
      requireUserId()
      val serverNowMs =
        if (!ServerClock.isSynced()) calibrateServerClock() else ServerClock.nowMillis()
      val turfRef = db.collection("turfs").document(turfId)
      val schedRef = turfRef.collection("day_schedules").document(dateIso)

      val newEndsAtMillis =
        db.runTransaction { tx ->
          val turfSnap = tx.get(turfRef)
          val openingHours = openingHoursFromTurfSnap(turfSnap)
          val bands = GambianSlotTimeHelper.openMinuteBands(openingHours)

          val schedSnap = tx.get(schedRef)
          val schedule =
            schedSnap.toObject(TurfDaySchedule::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
              ?: throw IllegalStateException("Day schedule not found.")
          val map = schedule.ranges.toMutableMap()
          val activeRange = map[rangeId] ?: throw IllegalStateException("Active session not found.")
          if (activeRange.effectiveStatus(serverNowMs) != "in_progress") {
            throw IllegalStateException("Session is no longer in progress.")
          }

          val activeBand =
            bands.firstOrNull { (s, e) -> activeRange.startMinute.toInt() in s until e }
              ?: (0 to 24 * 60)
          val closeMins = activeBand.second
          val closeEpoch = GambianSlotTimeHelper.dayStartEpochMillisGmt(dateIso) + closeMins * 60_000L

          val bookingSnap = tx.get(turfRef.collection("bookings").document(rangeId))
          val nextBookingSnap =
            if (!delayNextBookingId.isNullOrBlank()) {
              tx.get(turfRef.collection("bookings").document(delayNextBookingId))
            } else null

          val check =
            GambianSlotTimeHelper.checkFlexibleExtendSession(
              activeRanges = map.values.toList(),
              dateIso = dateIso,
              activeRange = activeRange,
              extendMinutes = extendMinutes,
              openingHours = openingHours,
              nowMillis = serverNowMs,
            )
          if (!check.canExtendDirectly && delayNextBookingId.isNullOrBlank()) {
            val isClosingReason = check.reason?.contains("closing", ignoreCase = true) == true
            throw if (isClosingReason) TimeUnavailableException() else TimeTakenException()
          }
          val proposedEnd = check.newEndsAtMillis
          if (proposedEnd > closeEpoch) {
            throw TimeUnavailableException()
          }

          val newEndMin =
            GambianSlotTimeHelper.minuteOfDayCeilGmt(dateIso, proposedEnd)
              .coerceIn(activeRange.startMinute.toInt() + 1, closeMins)
          val newDurMins = ((proposedEnd - activeRange.effectiveStartMillis()) / 60_000L).toInt().coerceAtLeast(1)
          val updatedActive =
            activeRange.copy(
              endMinute = newEndMin.toLong(),
              endAtMillis = proposedEnd,
              durationMinutes = newDurMins.toLong(),
              endsAt = Timestamp(Date(proposedEnd)),
            )
          map[rangeId] = updatedActive

          var secondaryId: String? = null
          if (!delayNextBookingId.isNullOrBlank() && delayedNextStartMillis != null && delayedNextEndMillis != null) {
            val nextRange = map[delayNextBookingId] ?: throw IllegalStateException("Next booking not found.")
            if (nextRange.status != "booked" || nextRange.kind == "block" || nextRange.kind == "tournament") {
              throw FriendlyDomainException("Only a booked session can be delayed.")
            }
            if (delayedNextEndMillis > closeEpoch) {
              throw TimeUnavailableException()
            }
            val origStart = nextBookingSnap?.getLong("originalStartAtMillis") ?: nextRange.effectiveStartMillis()
            val nsMin = GambianSlotTimeHelper.minuteOfDayGmt(dateIso, delayedNextStartMillis)
            val neMin = GambianSlotTimeHelper.minuteOfDayCeilGmt(dateIso, delayedNextEndMillis).coerceAtMost(closeMins)
            val shifted =
              nextRange.copy(
                startMinute = nsMin.toLong(),
                endMinute = neMin.toLong(),
                startAtMillis = delayedNextStartMillis,
                endAtMillis = delayedNextEndMillis,
                delayedFromMillis = origStart,
              )
            map[delayNextBookingId] = shifted
            secondaryId = delayNextBookingId

            val reason =
              "Previous match extended 30m; shifted from ${GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(origStart)} to ${GambianSlotTimeHelper.formatEpochMillisTo12HourGmt(delayedNextStartMillis)} GMT."
            val nStartHhMm = GambianSlotTimeHelper.hhMmFromEpochMillisGmt(delayedNextStartMillis)
            val nEndHhMm = GambianSlotTimeHelper.endHhMmFromEpochMillisGmt(dateIso, delayedNextEndMillis)

            tx.update(
              turfRef.collection("bookings").document(delayNextBookingId),
              mapOf(
                "startTime" to nStartHhMm,
                "endTime" to nEndHhMm,
                "startAtMillis" to delayedNextStartMillis,
                "endAtMillis" to delayedNextEndMillis,
                "originalStartAtMillis" to origStart,
                "wasDelayed" to true,
                "delayReason" to reason,
                "updatedAt" to FieldValue.serverTimestamp(),
              ),
            )
            val nextPlayerUid = nextBookingSnap?.getString("playerUserId").orEmpty()
            if (nextPlayerUid.isNotBlank()) {
              tx.update(
                db.collection("users").document(nextPlayerUid).collection("bookings").document(delayNextBookingId),
                mapOf(
                  "timeSlot" to "$nStartHhMm–$nEndHhMm",
                  "startAtMillis" to delayedNextStartMillis,
                  "endAtMillis" to delayedNextEndMillis,
                  "originalStartAtMillis" to origStart,
                  "wasDelayed" to true,
                  "delayReason" to reason,
                  "updatedAt" to FieldValue.serverTimestamp(),
                ),
              )
            }
          }

          val schedPayload = mutableMapOf<String, Any>(
            "date" to dateIso,
            "ranges" to rangesMapToFirestore(map),
            "lastChangedRangeId" to rangeId,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
          if (secondaryId != null) {
            schedPayload["secondaryChangedRangeId"] = secondaryId
          }
          tx.update(schedRef, schedPayload)

          if (bookingSnap.exists()) {
            tx.update(
              turfRef.collection("bookings").document(rangeId),
              mapOf(
                "endTime" to GambianSlotTimeHelper.endHhMmFromEpochMillisGmt(dateIso, proposedEnd),
                "hours" to (newDurMins / 60.0),
                "endAtMillis" to proposedEnd,
                "durationMinutes" to newDurMins.toLong(),
                "updatedAt" to FieldValue.serverTimestamp(),
              ),
            )
          }
          proposedEnd
        }.await()

      Result.success(newEndsAtMillis)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, "turfs/$turfId/day_schedules/$dateIso")
      Result.failure(e)
    }
  }

  /**
   * Ends an active flexible session immediately (`status = "completed"`, end trimmed to now)
   * so remaining time becomes free right away.
   */
  suspend fun endFlexibleSessionEarly(
    turfId: String,
    dateIso: String,
    rangeId: String,
  ): Result<Unit> {
    return try {
      requireUserId()
      val nowMs =
        if (!ServerClock.isSynced()) calibrateServerClock() else ServerClock.nowMillis()
      val turfRef = db.collection("turfs").document(turfId)
      val schedRef = turfRef.collection("day_schedules").document(dateIso)

      db.runTransaction { tx ->
        val dayEndEpoch = GambianSlotTimeHelper.dayStartEpochMillisGmt(dateIso) + 24 * 60 * 60_000L

        val schedSnap = tx.get(schedRef)
        val schedule =
          schedSnap.toObject(TurfDaySchedule::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?: return@runTransaction null
        val map = schedule.ranges.toMutableMap()
        val current = map[rangeId] ?: return@runTransaction null
        val bookingSnap = tx.get(turfRef.collection("bookings").document(rangeId))

        val effStart = current.effectiveStartMillis()
        val trimmedEnd = nowMs.coerceIn(effStart + 1_000L, minOf(current.effectiveEndMillis(), dayEndEpoch))
        val newEndMin =
          GambianSlotTimeHelper.minuteOfDayGmt(dateIso, trimmedEnd)
            .coerceIn(current.startMinute.toInt(), 24 * 60)
        val newDurMins = ((trimmedEnd - effStart) / 60_000L).toInt().coerceAtLeast(1)

        val updated =
          current.copy(
            status = "completed",
            endMinute = newEndMin.toLong(),
            endAtMillis = trimmedEnd,
            durationMinutes = newDurMins.toLong(),
            endsAt = Timestamp(Date(trimmedEnd)),
          )
        map[rangeId] = updated
        tx.update(
          schedRef,
          mapOf(
            "date" to dateIso,
            "ranges" to rangesMapToFirestore(map),
            "lastChangedRangeId" to rangeId,
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        )
        if (bookingSnap.exists()) {
          tx.update(
            turfRef.collection("bookings").document(rangeId),
            mapOf(
              "status" to "completed",
              "endTime" to GambianSlotTimeHelper.endHhMmFromEpochMillisGmt(dateIso, trimmedEnd),
              "endAtMillis" to trimmedEnd,
              "durationMinutes" to newDurMins.toLong(),
              "hours" to (newDurMins / 60.0).coerceAtLeast(0.05),
              "updatedAt" to FieldValue.serverTimestamp(),
            ),
          )
        }
        null
      }.await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, "turfs/$turfId/day_schedules/$dateIso")
      Result.failure(e)
    }
  }

  /**
   * Auto-completes any expired `in_progress` ranges on [dateIso] using server-calibrated time.
   */
  suspend fun autoCompleteExpiredFlexibleSessions(
    turfId: String,
    dateIso: String,
    expiredRangeIds: List<String>,
  ): Result<Unit> {
    if (expiredRangeIds.isEmpty()) return Result.success(Unit)
    return try {
      requireUserId()
      val turfRef = db.collection("turfs").document(turfId)
      val schedRef = turfRef.collection("day_schedules").document(dateIso)
      val nowMs = ServerClock.nowMillis()
      for (rangeId in expiredRangeIds) {
        db.runTransaction { tx ->
          val schedSnap = tx.get(schedRef)
          val schedule = schedSnap.toObject(TurfDaySchedule::class.java) ?: return@runTransaction null
          val map = schedule.ranges.toMutableMap()
          val current = map[rangeId] ?: return@runTransaction null
          if (current.status != "in_progress" || current.effectiveEndMillis() > nowMs) {
            return@runTransaction null
          }
          val bookingSnap = tx.get(turfRef.collection("bookings").document(rangeId))
          map[rangeId] = current.copy(status = "completed")
          tx.update(
            schedRef,
            mapOf(
              "date" to dateIso,
              "ranges" to rangesMapToFirestore(map),
              "lastChangedRangeId" to rangeId,
              "updatedAt" to FieldValue.serverTimestamp(),
            ),
          )
          if (bookingSnap.exists()) {
            tx.update(
              turfRef.collection("bookings").document(rangeId),
              mapOf(
                "status" to "completed",
                "updatedAt" to FieldValue.serverTimestamp(),
              ),
            )
          }
          null
        }.await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      AppErrorMapper.logError("FootballHubRepo", "autoCompleteExpiredFlexibleSessions($turfId/$dateIso)", e)
      Result.failure(e)
    }
  }

  suspend fun blockFlexibleRange(
    turfId: String,
    dateIso: String,
    startMinute: Int,
    endMinute: Int,
  ): Result<String> {
    return try {
      requireUserId()
      val turfRef = db.collection("turfs").document(turfId)
      val schedRef = turfRef.collection("day_schedules").document(dateIso)
      val blockId = "blk_${System.currentTimeMillis()}_${(100..999).random()}"
      val dayStartMs = GambianSlotTimeHelper.dayStartEpochMillisGmt(dateIso)

      db.runTransaction { tx ->
        val turfSnap = tx.get(turfRef)
        val openingHours = openingHoursFromTurfSnap(turfSnap)
        val band =
          GambianSlotTimeHelper.openMinuteBands(openingHours).firstOrNull { (s, e) -> startMinute in s until e }
            ?: throw TimeUnavailableException()
        val safeStartMin = startMinute.coerceAtLeast(band.first)
        val safeEndMin = endMinute.coerceAtMost(band.second)
        if (safeEndMin <= safeStartMin) {
          throw TimeUnavailableException()
        }
        val safeStartMs = dayStartMs + safeStartMin * 60_000L
        val safeEndMs = dayStartMs + safeEndMin * 60_000L

        val schedSnap = tx.get(schedRef)
        val schedule =
          if (schedSnap.exists()) schedSnap.toObject(TurfDaySchedule::class.java) else null
        val map = schedule?.ranges?.toMutableMap() ?: mutableMapOf()
        val nowMs = ServerClock.nowMillis()
        val conflict =
          map.values.firstOrNull { r ->
            r.isBlockingAvailability(nowMs) &&
              r.effectiveStartMillis() < safeEndMs &&
              r.effectiveEndMillis() > safeStartMs
          }
        if (conflict != null) {
          throw TimeTakenException()
        }
        map[blockId] =
          BusyRange(
            id = blockId,
            kind = "block",
            status = "blocked",
            startMinute = safeStartMin.toLong(),
            endMinute = safeEndMin.toLong(),
            startAtMillis = safeStartMs,
            endAtMillis = safeEndMs,
            durationMinutes = (safeEndMin - safeStartMin).toLong(),
          )
        val payload =
          mapOf(
            "date" to dateIso,
            "ranges" to rangesMapToFirestore(map),
            "lastChangedRangeId" to blockId,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        if (schedSnap.exists()) tx.update(schedRef, payload) else tx.set(schedRef, payload)
        null
      }.await()
      Result.success(blockId)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, "turfs/$turfId/day_schedules/$dateIso")
      Result.failure(e)
    }
  }

  suspend fun unblockFlexibleRange(
    turfId: String,
    dateIso: String,
    rangeId: String,
  ): Result<Unit> {
    return try {
      requireUserId()
      val schedRef = db.collection("turfs").document(turfId).collection("day_schedules").document(dateIso)
      db.runTransaction { tx ->
        val schedSnap = tx.get(schedRef)
        val schedule = schedSnap.toObject(TurfDaySchedule::class.java) ?: return@runTransaction null
        val map = schedule.ranges.toMutableMap()
        if (!map.containsKey(rangeId)) return@runTransaction null
        map.remove(rangeId)
        tx.update(
          schedRef,
          mapOf(
            "date" to dateIso,
            "ranges" to rangesMapToFirestore(map),
            "lastChangedRangeId" to rangeId,
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        )
        null
      }.await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, "turfs/$turfId/day_schedules/$dateIso")
      Result.failure(e)
    }
  }

  /**
   * Owner cancels any booking (confirmed or in_progress) across day_schedules, private turf booking,
   * and the player's My Bookings copy in ONE atomic transaction.
   */
  suspend fun ownerCancelFlexibleBooking(
    turfId: String,
    dateIso: String,
    rangeId: String,
    cancelReason: String = "",
  ): Result<Unit> =
    applyOwnerBookingTerminalStatus(
      turfId = turfId,
      dateIso = dateIso,
      rangeId = rangeId,
      targetStatus = "cancelled",
      cancelReason = cancelReason,
    )

  suspend fun markFlexibleBookingNoShow(
    turfId: String,
    dateIso: String,
    rangeId: String,
    cancelReason: String = "",
  ): Result<Unit> =
    applyOwnerBookingTerminalStatus(
      turfId = turfId,
      dateIso = dateIso,
      rangeId = rangeId,
      targetStatus = "no_show",
      cancelReason = cancelReason,
    )

  private suspend fun applyOwnerBookingTerminalStatus(
    turfId: String,
    dateIso: String,
    rangeId: String,
    targetStatus: String,
    cancelReason: String = "",
  ): Result<Unit> {
    return try {
      requireUserId()
      val cleanReason = cancelReason.trim().take(200)
      val turfRef = db.collection("turfs").document(turfId)
      val bookingRef = turfRef.collection("bookings").document(rangeId)
      val resolvedDateIso =
        dateIso.takeIf { it.isNotBlank() }
          ?: bookingRef.get().await().getString("date").orEmpty()
      val schedRef =
        resolvedDateIso.takeIf { it.isNotBlank() }?.let {
          turfRef.collection("day_schedules").document(it)
        }

      db.runTransaction { tx ->
        val schedSnap = schedRef?.let { tx.get(it) }
        val bookingSnap = tx.get(bookingRef)
        val playerUid = bookingSnap.getString("playerUserId").orEmpty()
        val userBookingRef =
          playerUid.takeIf { it.isNotBlank() }?.let { uid ->
            db.collection("users").document(uid).collection("bookings").document(rangeId)
          }
        val userBookingSnap = userBookingRef?.let { tx.get(it) }

        if (schedRef != null && schedSnap != null && schedSnap.exists()) {
          val schedule = schedSnap.toObject(TurfDaySchedule::class.java)
          val map = schedule?.ranges?.toMutableMap() ?: mutableMapOf()
          val current = map[rangeId]
          if (current != null && (current.status == "booked" || current.status == "in_progress")) {
            map[rangeId] = current.copy(status = targetStatus)
            tx.update(
              schedRef,
              mapOf(
                "date" to resolvedDateIso,
                "ranges" to rangesMapToFirestore(map),
                "lastChangedRangeId" to rangeId,
                "updatedAt" to FieldValue.serverTimestamp(),
              ),
            )
          }
        }
        if (bookingSnap.exists()) {
          tx.update(
            bookingRef,
            mapOf(
              "status" to targetStatus,
              "cancelledBy" to "owner",
              "cancelReason" to cleanReason,
              "updatedAt" to FieldValue.serverTimestamp(),
            ),
          )
        }
        if (userBookingRef != null && userBookingSnap != null && userBookingSnap.exists() &&
          userBookingSnap.getString("status") == "confirmed"
        ) {
          tx.update(
            userBookingRef,
            mapOf(
              "status" to targetStatus,
              "cancelledBy" to "owner",
              "cancelReason" to cleanReason,
              "updatedAt" to FieldValue.serverTimestamp(),
            ),
          )
        }
        null
      }.await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, "turfs/$turfId/bookings/$rangeId")
      Result.failure(e)
    }
  }
}
