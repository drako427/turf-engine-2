package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Publish
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.catalog.GambianSlotTimeHelper
import com.example.data.catalog.TurfPhotoCompressor
import com.example.data.model.TurfListing
import com.example.data.remote.AppErrorMapper
import com.example.data.model.TurfTournament
import com.example.ui.theme.CrimsonGlow
import com.example.ui.theme.CrimsonRed
import com.example.ui.theme.EmeraldOpen
import com.example.ui.theme.EmeraldSubtle
import com.example.ui.theme.GoldTrophy
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianCardElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.UiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
fun OwnerTournamentsTab(
  turf: TurfListing,
  tournamentsState: UiState<List<TurfTournament>>,
  isBusy: Boolean,
  onCreateTournamentClick: () -> Unit,
  onViewTournamentClick: (TurfTournament) -> Unit,
  onQuickPublishDraft: (String) -> Unit,
) {
  LazyColumn(
    modifier = Modifier.fillMaxSize().background(ObsidianBlack),
    contentPadding = PaddingValues(bottom = 28.dp),
  ) {
    item {
      Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "Tournaments",
              style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
              color = TextPrimary,
            )
            Text(
              text = "${turf.name} • Single-source events",
              style = MaterialTheme.typography.bodySmall,
              color = TextSecondary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Button(
            onClick = onCreateTournamentClick,
            enabled = !isBusy,
            colors = ButtonDefaults.buttonColors(containerColor = CrimsonRed, contentColor = Color.White),
            shape = RoundedCornerShape(14.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            modifier = Modifier.testTag("owner_create_tournament_button"),
          ) {
            Text(
              text = "+ Create Tournament",
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
              maxLines = 1,
            )
          }
        }
      }
      HorizontalDivider(color = ObsidianBorder.copy(alpha = 0.5f), thickness = 0.5.dp)
    }

    when (tournamentsState) {
      UiState.Loading -> {
        item {
          Box(
            modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
            contentAlignment = Alignment.Center,
          ) {
            CircularProgressIndicator(color = CrimsonRed)
          }
        }
      }
      is UiState.Error -> {
        item {
          Text(
            text = tournamentsState.message,
            color = CrimsonRed,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(18.dp),
          )
        }
      }
      is UiState.Success -> {
        if (tournamentsState.data.isEmpty()) {
          item {
            Column(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 48.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
            ) {
              Icon(
                imageVector = Icons.Filled.EmojiEvents,
                contentDescription = null,
                tint = GoldTrophy,
                modifier = Modifier.size(44.dp),
              )
              Spacer(modifier = Modifier.height(12.dp))
              Text(
                text = "No tournaments yet",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = TextPrimary,
              )
              Spacer(modifier = Modifier.height(6.dp))
              Text(
                text = "Tap + Create Tournament to launch a 4, 8, or 16-team knockout at ${turf.name}.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
              )
            }
          }
        } else {
          items(tournamentsState.data, key = { it.id }) { tournament ->
            OwnerTournamentFramelessCard(
              tournament = tournament,
              isBusy = isBusy,
              onViewClick = { onViewTournamentClick(tournament) },
              onPublishDraft = { onQuickPublishDraft(tournament.id) },
            )
            HorizontalDivider(color = ObsidianBorder.copy(alpha = 0.45f), thickness = 0.5.dp)
          }
        }
      }
    }
  }
}

@Composable
private fun OwnerTournamentFramelessCard(
  tournament: TurfTournament,
  isBusy: Boolean,
  onViewClick: () -> Unit,
  onPublishDraft: () -> Unit,
) {
  val bannerBitmap =
    remember(tournament.bannerPhoto) {
      tournament.bannerPhoto
        .takeIf { it.isNotBlank() }
        ?.let { TurfPhotoCompressor.decodeDataUriToImageBitmap(it) }
    }
  val (statusBg, statusColor) = tournamentStatusColors(tournament.status)
  val progress =
    if (tournament.maxTeams > 0L) {
      (tournament.effectiveApprovedCount().toFloat() / tournament.maxTeams.toFloat()).coerceIn(0f, 1f)
    } else 0f

  // Frameless card: zero outer border, clean obsidian surface flow with edge-to-edge banner
  Column(
    modifier =
      Modifier.fillMaxWidth()
        .background(ObsidianBlack)
        .clickable(onClick = onViewClick)
        .padding(vertical = 14.dp)
        .testTag("owner_tournament_card_${tournament.id}"),
  ) {
    Box(
      modifier =
        Modifier.fillMaxWidth()
          .height(168.dp)
          .padding(horizontal = 18.dp)
          .clip(RoundedCornerShape(14.dp))
          .background(ObsidianCard),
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
                0.0f to Color.Black.copy(alpha = 0.25f),
                0.55f to Color.Transparent,
                1.0f to ObsidianBlack.copy(alpha = 0.90f),
              )
            )
      )

      // Status Tag
      Surface(
        color = statusBg,
        shape = RoundedCornerShape(50),
        modifier = Modifier.align(Alignment.TopStart).padding(12.dp),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(statusColor))
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = GambianSlotTimeHelper.tournamentStatusLabel(tournament.status),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = Color.White,
          )
        }
      }

      Column(
        modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 14.dp, vertical = 12.dp),
      ) {
        Text(
          text = tournament.name,
          style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
          color = Color.White,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text =
            "${GambianSlotTimeHelper.formatTournamentDateRange(tournament.startDate, tournament.endDate)} • Entry D${tournament.entryFee} • ${tournament.prizeText}",
          style = MaterialTheme.typography.bodySmall,
          color = Color.White.copy(alpha = 0.85f),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }

    Spacer(modifier = Modifier.height(10.dp))

    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Filled.Groups,
            contentDescription = null,
            tint = TextSecondary,
            modifier = Modifier.size(16.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = tournament.teamsCountLabel(),
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = TextPrimary,
          )
        }
        Spacer(modifier = Modifier.height(6.dp))
        LinearProgressIndicator(
          progress = { progress },
          color = CrimsonRed,
          trackColor = ObsidianCardElevated,
          modifier = Modifier.fillMaxWidth(0.88f).height(5.dp).clip(RoundedCornerShape(4.dp)),
        )
      }

      Spacer(modifier = Modifier.width(10.dp))

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (tournament.status == "draft") {
          OutlinedButton(
            onClick = onPublishDraft,
            enabled = !isBusy,
            border = BorderStroke(1.dp, EmeraldOpen),
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            modifier = Modifier.testTag("owner_tournament_quick_publish_${tournament.id}"),
          ) {
            Text(
              text = "Publish",
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
              color = EmeraldOpen,
            )
          }
        }
        Button(
          onClick = onViewClick,
          colors = ButtonDefaults.buttonColors(containerColor = ObsidianCardElevated, contentColor = TextPrimary),
          shape = RoundedCornerShape(12.dp),
          contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
          modifier = Modifier.testTag("owner_tournament_view_${tournament.id}"),
        ) {
          Text(
            text = "View",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OwnerCreateEditTournamentScreen(
  turf: TurfListing,
  existingTournament: TurfTournament?,
  isBusy: Boolean,
  externalErrorMessage: String? = null,
  onBack: () -> Unit,
  onSubmit: (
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
  ) -> Unit,
) {
  BackHandler(onBack = onBack)

  val context = LocalContext.current
  val scope = rememberCoroutineScope()

  var name by remember(existingTournament?.id) {
    mutableStateOf(existingTournament?.name.orEmpty())
  }
  var bannerPhoto by remember(existingTournament?.id) {
    mutableStateOf(existingTournament?.bannerPhoto.orEmpty())
  }
  var format by remember(existingTournament?.id) {
    mutableStateOf(
      existingTournament?.format?.takeIf { it in listOf("knockout", "league", "groups_knockout") }
        ?: "knockout"
    )
  }
  var startDate by remember(existingTournament?.id) {
    mutableStateOf(existingTournament?.startDate?.ifBlank { null } ?: GambianSlotTimeHelper.addDaysIsoGmt(7))
  }
  var endDate by remember(existingTournament?.id) {
    mutableStateOf(existingTournament?.endDate?.ifBlank { null } ?: GambianSlotTimeHelper.addDaysIsoGmt(10))
  }
  var registrationDeadline by remember(existingTournament?.id) {
    mutableStateOf(existingTournament?.registrationDeadline?.ifBlank { null } ?: GambianSlotTimeHelper.addDaysIsoGmt(5))
  }
  var maxTeams by remember(existingTournament?.id) {
    mutableLongStateOf(existingTournament?.maxTeams?.takeIf { it in listOf(4L, 8L, 16L) } ?: 16L)
  }
  var entryFeeInput by remember(existingTournament?.id) {
    mutableStateOf(existingTournament?.entryFee?.toString() ?: "500")
  }
  var prizeText by remember(existingTournament?.id) {
    mutableStateOf(existingTournament?.prizeText.orEmpty())
  }
  var rules by remember(existingTournament?.id) {
    mutableStateOf(existingTournament?.rules.orEmpty())
  }

  var isCompressingBanner by remember { mutableStateOf(false) }
  var validationError by remember { mutableStateOf<String?>(null) }
  var pickingDateFor by remember { mutableStateOf<String?>(null) } // "start" | "end" | "deadline"

  val canEditFeeAndMaxTeams = existingTournament?.canEditFeeAndMaxTeams() ?: true
  val canEditFormatSetup = existingTournament?.canEditFormatSetup() ?: true
  val isEditingPublished = existingTournament != null && existingTournament.status != "draft"

  val bannerLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
      if (uri == null) return@rememberLauncherForActivityResult
      scope.launch {
        isCompressingBanner = true
        validationError = null
        try {
          TurfPhotoCompressor.compressUriToDataUriResult(context, uri)
            .onSuccess { compressed -> bannerPhoto = compressed }
            .onFailure { err ->
              validationError =
                AppErrorMapper.toUserMessage(err, "TournamentBanner", "compressImage")
            }
        } finally {
          isCompressingBanner = false
        }
      }
    }

  val bannerBitmap =
    remember(bannerPhoto) {
      bannerPhoto.takeIf { it.isNotBlank() }?.let { TurfPhotoCompressor.decodeDataUriToImageBitmap(it) }
    }

  fun validateAndDispatch(publishNow: Boolean) {
    val cleanName = name.trim()
    val cleanPrize = prizeText.trim()
    val feeLong = entryFeeInput.trim().toLongOrNull()
    val err =
      when {
        cleanName.length < 2 -> "Enter a tournament name (at least 2 characters)."
        !GambianSlotTimeHelper.isValidIsoDate(startDate) -> "Pick a valid start date."
        !GambianSlotTimeHelper.isValidIsoDate(endDate) -> "Pick a valid end date."
        !GambianSlotTimeHelper.isValidIsoDate(registrationDeadline) -> "Pick a valid registration deadline."
        endDate < startDate -> "End date cannot be earlier than start date."
        feeLong == null || feeLong < 0L -> "Enter a valid entry fee in D (0 or more)."
        cleanPrize.isEmpty() -> "Enter the prize details."
        else -> null
      }
    if (err != null) {
      validationError = err
      return
    }
    validationError = null
    onSubmit(
      cleanName,
      bannerPhoto,
      format,
      startDate.trim(),
      endDate.trim(),
      registrationDeadline.trim(),
      maxTeams,
      feeLong!!,
      cleanPrize,
      rules.trim(),
      publishNow,
    )
  }

  Column(
    modifier = Modifier.fillMaxSize().background(ObsidianBlack),
  ) {
    // Top bar
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(onClick = onBack, modifier = Modifier.testTag("tournament_form_back")) {
        Icon(
          imageVector = Icons.AutoMirrored.Filled.ArrowBack,
          contentDescription = "Back",
          tint = TextPrimary,
        )
      }
      Spacer(modifier = Modifier.width(6.dp))
      Column {
        Text(
          text = if (existingTournament == null) "Create Tournament" else "Edit Tournament",
          style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
          color = TextPrimary,
        )
        Text(
          text = turf.name,
          style = MaterialTheme.typography.bodySmall,
          color = TextSecondary,
        )
      }
    }

    HorizontalDivider(color = ObsidianBorder.copy(alpha = 0.5f), thickness = 0.5.dp)

    Column(
      modifier =
        Modifier.weight(1f)
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 18.dp, vertical = 16.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      // Banner picker
      Text(
        text = "Banner Photo (compressed automatically)",
        style = MaterialTheme.typography.labelLarge,
        color = TextSecondary,
      )
      Box(
        modifier =
          Modifier.fillMaxWidth()
            .height(160.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(ObsidianCard)
            .clickable(enabled = !isCompressingBanner && !isBusy) {
              bannerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
              )
            }
            .testTag("tournament_banner_picker"),
        contentAlignment = Alignment.Center,
      ) {
        if (bannerBitmap != null) {
          Image(
            bitmap = bannerBitmap,
            contentDescription = "Tournament banner",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
          Surface(
            color = ObsidianBlack.copy(alpha = 0.72f),
            shape = RoundedCornerShape(50),
            modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp),
          ) {
            Text(
              text = "Change photo",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
              color = Color.White,
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
          }
        } else {
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
              imageVector = Icons.Filled.AddPhotoAlternate,
              contentDescription = "Upload banner photo",
              tint = CrimsonGlow,
              modifier = Modifier.size(34.dp),
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text = "Tap to upload banner photo",
              style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
              color = TextPrimary,
            )
            Text(
              text = "Compressed to save data • Optional",
              style = MaterialTheme.typography.labelSmall,
              color = TextMuted,
            )
          }
        }
        if (isCompressingBanner) {
          Box(
            modifier = Modifier.fillMaxSize().background(ObsidianBlack.copy(alpha = 0.7f)),
            contentAlignment = Alignment.Center,
          ) {
            CircularProgressIndicator(color = CrimsonRed)
          }
        }
      }

      val shownError = validationError ?: externalErrorMessage
      if (!shownError.isNullOrBlank()) {
        Text(
          text = shownError,
          style = MaterialTheme.typography.bodySmall,
          color = Color(0xFFFCA5A5),
          modifier =
            Modifier.fillMaxWidth()
              .padding(top = 2.dp)
              .testTag("tournament_form_error_text"),
        )
      }

      OutlinedTextField(
        value = name,
        onValueChange = { name = it },
        label = { Text("Tournament Name") },
        placeholder = { Text("e.g., Serrekunda Champions Cup") },
        singleLine = true,
        colors = tournamentFieldColors(),
        modifier = Modifier.fillMaxWidth().testTag("tournament_name_input"),
      )

      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        TournamentDateField(
          label = "Start Date",
          isoDate = startDate,
          onClick = { pickingDateFor = "start" },
          modifier = Modifier.weight(1f).testTag("tournament_start_date"),
        )
        TournamentDateField(
          label = "End Date",
          isoDate = endDate,
          onClick = { pickingDateFor = "end" },
          modifier = Modifier.weight(1f).testTag("tournament_end_date"),
        )
      }

      TournamentDateField(
        label = "Registration Deadline",
        isoDate = registrationDeadline,
        onClick = { pickingDateFor = "deadline" },
        modifier = Modifier.fillMaxWidth().testTag("tournament_deadline_date"),
      )

      if (!canEditFeeAndMaxTeams && existingTournament != null) {
        Surface(
          color = GoldTrophy.copy(alpha = 0.14f),
          shape = RoundedCornerShape(12.dp),
          border = BorderStroke(1.dp, GoldTrophy.copy(alpha = 0.45f)),
          modifier = Modifier.fillMaxWidth().testTag("tournament_locked_banner"),
        ) {
          Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Filled.Lock,
              contentDescription = null,
              tint = GoldTrophy,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text =
                "Entry fee and max teams are locked because ${existingTournament.registeredTeamsCount} team(s) already registered.",
              style = MaterialTheme.typography.bodySmall,
              color = GoldTrophy,
            )
          }
        }
      }

      // Default Format (changeable on Generate Fixtures sheet until fixtures are generated)
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Format",
          style = MaterialTheme.typography.labelLarge,
          color = TextSecondary,
        )
        Text(
          text =
            if (canEditFormatSetup) "Changeable until fixtures generate"
            else "Locked after fixtures start",
          style = MaterialTheme.typography.labelSmall,
          color = TextMuted,
        )
      }
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val formats =
          listOf(
            "knockout" to "Knockout",
            "league" to "League",
            "groups_knockout" to "Groups + KO",
          )
        formats.forEach { (key, label) ->
          val selected = format == key
          Surface(
            color = if (selected) CrimsonRed else ObsidianCard,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, if (selected) CrimsonGlow else ObsidianBorder),
            modifier =
              Modifier.weight(1f)
                .height(44.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable(enabled = canEditFormatSetup) { format = key }
                .testTag("tournament_format_$key"),
          ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
              Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color =
                  when {
                    selected -> Color.White
                    !canEditFormatSetup -> TextMuted
                    else -> TextPrimary
                  },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }

      // Max Teams (4, 8, or 16)
      Text(
        text = "Max Teams",
        style = MaterialTheme.typography.labelLarge,
        color = TextSecondary,
      )
      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(4L, 8L, 16L).forEach { count ->
          val selected = maxTeams == count
          Surface(
            color = if (selected) CrimsonRed else ObsidianCard,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, if (selected) CrimsonGlow else ObsidianBorder),
            modifier =
              Modifier.weight(1f)
                .height(44.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable(enabled = canEditFeeAndMaxTeams) { maxTeams = count }
                .testTag("tournament_max_teams_$count"),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Text(
                text = "$count teams",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color =
                  when {
                    selected -> Color.White
                    !canEditFeeAndMaxTeams -> TextMuted
                    else -> TextPrimary
                  },
              )
            }
          }
        }
      }

      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = entryFeeInput,
          onValueChange = { raw ->
            if (canEditFeeAndMaxTeams) {
              entryFeeInput = raw.filter { it.isDigit() }.take(6)
            }
          },
          enabled = canEditFeeAndMaxTeams,
          label = { Text("Entry Fee (D)") },
          prefix = { Text("D", color = CrimsonGlow, fontWeight = FontWeight.Bold) },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          singleLine = true,
          colors = tournamentFieldColors(),
          modifier = Modifier.weight(0.45f).testTag("tournament_entry_fee_input"),
        )
        OutlinedTextField(
          value = prizeText,
          onValueChange = { prizeText = it },
          label = { Text("Prize") },
          placeholder = { Text("e.g., D15,000 + Trophy") },
          singleLine = true,
          colors = tournamentFieldColors(),
          modifier = Modifier.weight(0.55f).testTag("tournament_prize_input"),
        )
      }

      OutlinedTextField(
        value = rules,
        onValueChange = { rules = it },
        label = { Text("Rules") },
        placeholder = { Text("Squad size, match duration, cards, walkover policy...") },
        minLines = 3,
        maxLines = 6,
        colors = tournamentFieldColors(),
        modifier = Modifier.fillMaxWidth().testTag("tournament_rules_input"),
      )

      Spacer(modifier = Modifier.height(6.dp))

      // Two action buttons: Save draft and Publish
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        if (isEditingPublished) {
          Button(
            onClick = { validateAndDispatch(publishNow = false) },
            enabled = !isBusy && !isCompressingBanner,
            colors = ButtonDefaults.buttonColors(containerColor = CrimsonRed, contentColor = Color.White),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("tournament_save_changes_button"),
          ) {
            Text(
              text = if (isBusy) "Saving..." else "Save changes",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            )
          }
        } else {
          OutlinedButton(
            onClick = { validateAndDispatch(publishNow = false) },
            enabled = !isBusy && !isCompressingBanner,
            border = BorderStroke(1.dp, ObsidianBorder),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.weight(1f).height(50.dp).testTag("tournament_save_draft_button"),
          ) {
            Text(
              text = "Save draft",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
              color = TextPrimary,
            )
          }
          Button(
            onClick = { validateAndDispatch(publishNow = true) },
            enabled = !isBusy && !isCompressingBanner,
            colors = ButtonDefaults.buttonColors(containerColor = CrimsonRed, contentColor = Color.White),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.weight(1f).height(50.dp).testTag("tournament_publish_button"),
          ) {
            Icon(
              imageVector = Icons.Filled.Publish,
              contentDescription = null,
              modifier = Modifier.size(17.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = "Publish",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            )
          }
        }
      }
      Spacer(modifier = Modifier.height(14.dp))
    }
  }

  pickingDateFor?.let { fieldKey ->
    val currentIso =
      when (fieldKey) {
        "start" -> startDate
        "end" -> endDate
        else -> registrationDeadline
      }
    val initialMillis =
      remember(currentIso) {
        runCatching {
          SimpleDateFormat("yyyy-MM-dd", Locale.US)
            .apply { timeZone = GambianSlotTimeHelper.gmtTimeZone }
            .parse(currentIso)
            ?.time
        }.getOrNull() ?: System.currentTimeMillis()
      }
    val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
    DatePickerDialog(
      onDismissRequest = { pickingDateFor = null },
      confirmButton = {
        TextButton(
          onClick = {
            pickerState.selectedDateMillis?.let { millis ->
              val formatted =
                SimpleDateFormat("yyyy-MM-dd", Locale.US)
                  .apply { timeZone = GambianSlotTimeHelper.gmtTimeZone }
                  .format(Date(millis))
              when (fieldKey) {
                "start" -> {
                  startDate = formatted
                  if (endDate < formatted) endDate = formatted
                }
                "end" -> endDate = formatted
                else -> registrationDeadline = formatted
              }
            }
            pickingDateFor = null
          }
        ) {
          Text("OK", color = CrimsonRed, fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        TextButton(onClick = { pickingDateFor = null }) {
          Text("Cancel", color = TextSecondary)
        }
      },
    ) {
      DatePicker(state = pickerState)
    }
  }
}

@Composable
private fun TournamentDateField(
  label: String,
  isoDate: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = ObsidianCard,
    shape = RoundedCornerShape(14.dp),
    border = BorderStroke(1.dp, ObsidianBorder),
    modifier = modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = Icons.Filled.CalendarToday,
        contentDescription = null,
        tint = CrimsonGlow,
        modifier = Modifier.size(16.dp),
      )
      Spacer(modifier = Modifier.width(8.dp))
      Column {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = TextMuted)
        Text(
          text = GambianSlotTimeHelper.formatTournamentSingleDate(isoDate),
          style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
          color = TextPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
internal fun tournamentStatusColors(status: String): Pair<Color, Color> =
  when (status.lowercase()) {
    "open" -> EmeraldSubtle to EmeraldOpen
    "ongoing" -> CrimsonRed.copy(alpha = 0.24f) to CrimsonGlow
    "closed" -> Color(0xFF422607) to Color(0xFFF59E0B)
    "completed" -> ObsidianCardElevated to Color(0xFF38BDF8)
    "cancelled" -> ObsidianCardElevated to CrimsonRed
    else -> ObsidianCardElevated to TextMuted // draft
  }

@Composable
private fun tournamentFieldColors() =
  OutlinedTextFieldDefaults.colors(
    focusedBorderColor = CrimsonRed,
    unfocusedBorderColor = ObsidianBorder,
    disabledBorderColor = ObsidianBorder.copy(alpha = 0.4f),
    focusedLabelColor = CrimsonGlow,
    unfocusedLabelColor = TextSecondary,
    disabledLabelColor = TextMuted,
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
    disabledTextColor = TextMuted,
    cursorColor = CrimsonRed,
  )
