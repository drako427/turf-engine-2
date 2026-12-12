package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.catalog.GambianFootballCatalog
import com.example.data.catalog.GambianSlotTimeHelper
import com.example.data.catalog.ServerClock
import com.example.data.model.Challenge
import com.example.data.model.ChallengeContact
import com.example.data.model.PlayerProfile
import com.example.data.model.TournamentRegistration
import com.example.data.model.TurfBooking
import com.example.ui.components.VerifiedBadge
import com.example.ui.theme.CrimsonRed
import com.example.ui.theme.CrimsonSubtle
import com.example.ui.theme.EmeraldOpen
import com.example.ui.theme.GoldTrophy
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianCardElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow

@Composable
fun ProfileScreen(
  profile: PlayerProfile?,
  bookings: List<TurfBooking>,
  registrations: List<TournamentRegistration>,
  postedChallenges: List<Challenge>,
  acceptedChallenges: List<Challenge>,
  observeChallengeContact: (challengeId: String, contactId: String) -> Flow<ChallengeContact?>,
  onOpenMyTeam: () -> Unit,
  onOpenNotifications: () -> Unit,
  onCancelBooking: (TurfBooking) -> Unit,
  onCancelChallenge: (Challenge) -> Unit,
  onMarkChallengeCompleted: (Challenge) -> Unit,
  onBookTurfFromChallenge: (turfId: String) -> Unit,
  onUpdateProfile: (displayName: String, handle: String, city: String) -> Unit,
  onSignOut: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var showBookingsDialog by remember { mutableStateOf(false) }
  var showChallengesDialog by remember { mutableStateOf(false) }
  var showTournamentsDialog by remember { mutableStateOf(false) }
  var showHistoryDialog by remember { mutableStateOf(false) }
  var showEditDialog by remember { mutableStateOf(false) }

  val displayName = profile?.displayName ?: "Drako"
  val handle = profile?.handle ?: "@drako427"
  val city = profile?.city ?: "Banjul"
  val position = profile?.position ?: "Forward"
  val myTeam =
    remember(profile?.favoriteTeamId) {
      GambianFootballCatalog.teams.firstOrNull { it.id == profile?.favoriteTeamId }
    }
  val matches = profile?.matchesPlayed ?: 24L
  val wins = profile?.wins ?: 16L
  val trophies = profile?.trophies ?: 4L
  val activeBookingsCount = bookings.count { it.status == "confirmed" }
  val activeChallengesCount =
    remember(postedChallenges, acceptedChallenges) {
      val postedActive = postedChallenges.count { it.status == "open" || it.status == "accepted" }
      val acceptedActive = acceptedChallenges.count { it.status == "accepted" }
      postedActive + acceptedActive
    }
  val completedChallenges =
    remember(postedChallenges, acceptedChallenges) {
      (postedChallenges + acceptedChallenges)
        .distinctBy { it.id }
        .filter { it.status == "completed" }
        .sortedByDescending { it.scheduledAtMillis }
    }

  LazyColumn(
    modifier = modifier.fillMaxSize().background(ObsidianBlack).statusBarsPadding(),
    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 100.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    // Top settings icon
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Player Hub",
          style = MaterialTheme.typography.titleLarge,
          color = TextPrimary,
        )
        IconButton(
          onClick = { showEditDialog = true },
          modifier = Modifier.testTag("profile_settings_button"),
        ) {
          Icon(
            imageVector = Icons.Filled.Settings,
            contentDescription = "Edit profile settings",
            tint = TextPrimary,
          )
        }
      }
    }

    // Player Avatar + Name + Stats
    item {
      Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Box(
          modifier =
            Modifier.size(88.dp)
              .clip(CircleShape)
              .background(ObsidianCardElevated)
              .border(2.5.dp, CrimsonRed, CircleShape),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Filled.Person,
            contentDescription = displayName,
            tint = TextPrimary,
            modifier = Modifier.size(44.dp),
          )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(
            text = displayName,
            style = MaterialTheme.typography.headlineLarge,
            color = TextPrimary,
          )
          Spacer(modifier = Modifier.width(6.dp))
          Icon(
            imageVector = Icons.Filled.WorkspacePremium,
            contentDescription = "Captain crown",
            tint = GoldTrophy,
            modifier = Modifier.size(22.dp),
          )
        }
        Text(
          text = "$handle • $city • $position",
          style = MaterialTheme.typography.bodyMedium,
          color = TextSecondary,
        )

        Spacer(modifier = Modifier.height(18.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
          ProfileStat(matches.toString(), "Matches")
          ProfileStat(wins.toString(), "Wins")
          ProfileStat(trophies.toString(), "Trophies")
        }
      }
    }

    // My Team Card
    item {
      Surface(
        color = ObsidianCard,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, ObsidianBorder),
        modifier =
          Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onOpenMyTeam)
            .testTag("profile_my_team_card"),
      ) {
        Row(
          modifier = Modifier.padding(14.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(
            modifier =
              Modifier.size(48.dp)
                .clip(CircleShape)
                .background(GoldTrophy.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Filled.Shield,
              contentDescription = null,
              tint = GoldTrophy,
              modifier = Modifier.size(26.dp),
            )
          }
          Spacer(modifier = Modifier.width(12.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "My Team",
              style = MaterialTheme.typography.labelSmall,
              color = TextMuted,
            )
            Text(
              text = myTeam?.name ?: "Free Agent",
              style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
              color = TextPrimary,
            )
            Text(
              text = myTeam?.let { "${it.memberCount} Members" } ?: "Open for squad invites",
              style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
              color = TextSecondary,
            )
          }
          Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = "Open team",
            tint = TextSecondary,
          )
        }
      }
    }

    // Profile Menu Rows
    item {
      Surface(
        color = ObsidianCard,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, ObsidianBorder),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column {
          ProfileMenuRow(
            icon = Icons.Filled.CalendarMonth,
            label = "My Bookings",
            badgeCount = activeBookingsCount,
            onClick = { showBookingsDialog = true },
            tag = "menu_my_bookings",
          )
          ProfileMenuRow(
            icon = Icons.Filled.SportsSoccer,
            label = "My Challenges",
            badgeCount = activeChallengesCount,
            onClick = { showChallengesDialog = true },
            tag = "menu_my_challenges",
          )
          ProfileMenuRow(
            icon = Icons.Filled.EmojiEvents,
            label = "My Tournaments",
            badgeCount = registrations.size,
            onClick = { showTournamentsDialog = true },
            tag = "menu_my_tournaments",
          )
          ProfileMenuRow(
            icon = Icons.Filled.History,
            label = "Match History",
            badgeCount = completedChallenges.size,
            onClick = { showHistoryDialog = true },
            tag = "menu_match_history",
          )
          ProfileMenuRow(
            icon = Icons.Filled.NotificationsNone,
            label = "Notifications",
            badgeCount = GambianFootballCatalog.notifications.count { it.isUnread },
            onClick = onOpenNotifications,
            tag = "menu_notifications",
          )
          ProfileMenuRow(
            icon = Icons.Filled.Settings,
            label = "Edit Profile & City",
            badgeCount = 0,
            onClick = { showEditDialog = true },
            tag = "menu_edit_profile",
          )
          ProfileMenuRow(
            icon = Icons.AutoMirrored.Filled.ExitToApp,
            label = "Sign Out",
            badgeCount = 0,
            tint = CrimsonRed,
            onClick = onSignOut,
            tag = "menu_sign_out",
          )
        }
      }
    }
  }

  if (showBookingsDialog) {
    val sortedBookings =
      remember(bookings) {
        bookings.sortedWith(
          compareBy<TurfBooking> { if (it.status == "confirmed") 0 else 1 }
            .thenByDescending { it.startAtMillis.takeIf { ms -> ms > 0L } ?: (it.createdAt?.toDate()?.time ?: 0L) }
        )
      }
    AlertDialog(
      onDismissRequest = { showBookingsDialog = false },
      containerColor = ObsidianCardElevated,
      title = { Text("My Turf Bookings", color = TextPrimary) },
      text = {
        if (sortedBookings.isEmpty()) {
          Text(
            "No turf bookings yet. Pick a turf on Play and tap Book Now!",
            color = TextSecondary,
          )
        } else {
          Column(
            modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            sortedBookings.take(10).forEach { booking ->
              val isOwnerCancelled = booking.status == "cancelled" && booking.cancelledBy == "owner"
              val isNoShow = booking.status == "no_show"
              val statusLabel =
                when {
                  booking.status == "confirmed" -> "CONFIRMED"
                  isNoShow -> "No-show"
                  isOwnerCancelled -> "Cancelled by the turf"
                  booking.status == "cancelled" -> "Cancelled"
                  else -> booking.status.uppercase()
                }
              val statusColor =
                when {
                  booking.status == "confirmed" -> EmeraldOpen
                  isOwnerCancelled || isNoShow -> CrimsonRed
                  else -> TextMuted
                }
              Surface(
                color = ObsidianCard,
                shape = RoundedCornerShape(12.dp),
                border =
                  BorderStroke(
                    1.dp,
                    if (isOwnerCancelled || isNoShow) CrimsonRed.copy(alpha = 0.45f) else ObsidianBorder,
                  ),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth().padding(10.dp),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                      booking.turfName,
                      style = MaterialTheme.typography.titleMedium,
                      color = TextPrimary,
                    )
                    Text(
                      "${booking.dateLabel} • ${booking.timeSlot}",
                      style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                      color = TextSecondary,
                    )
                    val shownPrice = if (booking.totalPrice > 0L) booking.totalPrice else booking.pricePerHour
                    Row(
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                      Text(
                        text = "D$shownPrice",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                      )
                      Surface(
                        color = statusColor.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(50),
                      ) {
                        Text(
                          text = statusLabel,
                          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                          color = statusColor,
                          modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                      }
                    }
                    if (booking.cancelReason.isNotBlank() && (isOwnerCancelled || isNoShow || booking.cancelReason != "Cancelled by player")) {
                      Surface(
                        color = CrimsonSubtle,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, CrimsonRed.copy(alpha = 0.45f)),
                      ) {
                        Text(
                          text = "Reason: ${booking.cancelReason}",
                          style = MaterialTheme.typography.labelSmall,
                          color = TextPrimary,
                          modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                      }
                    }
                    if (booking.wasDelayed && booking.status == "confirmed") {
                      Surface(
                        color = Color(0xFF422607),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.6f)),
                      ) {
                        Text(
                          text = booking.delayReason.ifBlank { "Booking time shifted by turf owner." },
                          style = MaterialTheme.typography.labelSmall,
                          color = Color(0xFFF59E0B),
                          modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                      }
                    }
                  }
                  if (booking.status == "confirmed") {
                    TextButton(onClick = { onCancelBooking(booking) }) {
                      Text("Cancel", color = CrimsonRed)
                    }
                  }
                }
              }
            }
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { showBookingsDialog = false }) {
          Text("Close", color = TextPrimary)
        }
      },
    )
  }

  if (showTournamentsDialog) {
    AlertDialog(
      onDismissRequest = { showTournamentsDialog = false },
      containerColor = ObsidianCardElevated,
      title = { Text("My Tournaments", color = TextPrimary) },
      text = {
        if (registrations.isEmpty()) {
          Text(
            "You haven't registered a squad for any tournaments yet.",
            color = TextSecondary,
          )
        } else {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            registrations.forEach { reg ->
              Surface(
                color = ObsidianCard,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, ObsidianBorder),
              ) {
                Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                  Text(reg.tournamentTitle, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                  Text("Squad: ${reg.teamName}", style = MaterialTheme.typography.bodyMedium, color = GoldTrophy)
                  Text("${reg.dateRange} • ${reg.location}", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                }
              }
            }
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { showTournamentsDialog = false }) {
          Text("Close", color = TextPrimary)
        }
      },
    )
  }

  if (showChallengesDialog) {
    MyChallengesDialog(
      postedChallenges = postedChallenges,
      acceptedChallenges = acceptedChallenges,
      observeChallengeContact = observeChallengeContact,
      onCancelChallenge = onCancelChallenge,
      onMarkChallengeCompleted = onMarkChallengeCompleted,
      onBookTurfFromChallenge = { turfId ->
        showChallengesDialog = false
        onBookTurfFromChallenge(turfId)
      },
      onDismiss = { showChallengesDialog = false },
    )
  }

  if (showHistoryDialog) {
    AlertDialog(
      onDismissRequest = { showHistoryDialog = false },
      containerColor = ObsidianCardElevated,
      title = { Text("Match History", color = TextPrimary) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          if (completedChallenges.isNotEmpty()) {
            completedChallenges.forEach { c ->
              Text(
                "• ${c.hostTeamName} vs ${c.acceptedTeamName ?: "Opponent"} • ${c.whereDisplayLabel()}",
                color = TextPrimary,
                style = MaterialTheme.typography.bodyMedium,
              )
            }
          }
          GambianFootballCatalog.teams.first().recentMatches.forEach { m ->
            Text(
              "• Brikama Warriors ${m.score} ${m.opponent} (${m.outcome})",
              color = TextSecondary,
              style = MaterialTheme.typography.bodyMedium,
            )
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { showHistoryDialog = false }) {
          Text("Close", color = TextPrimary)
        }
      },
    )
  }

  if (showEditDialog) {
    var editName by remember(displayName) { mutableStateOf(displayName) }
    var editHandle by remember(handle) { mutableStateOf(handle) }
    var editCity by remember(city) { mutableStateOf(city) }

    AlertDialog(
      onDismissRequest = { showEditDialog = false },
      containerColor = ObsidianCardElevated,
      title = { Text("Edit Player Profile", color = TextPrimary) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedTextField(
            value = editName,
            onValueChange = { editName = it },
            label = { Text("Player Name") },
            singleLine = true,
            colors =
              OutlinedTextFieldDefaults.colors(
                focusedBorderColor = CrimsonRed,
                unfocusedBorderColor = ObsidianBorder,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
              ),
          )
          OutlinedTextField(
            value = editHandle,
            onValueChange = { editHandle = it },
            label = { Text("Handle") },
            singleLine = true,
            colors =
              OutlinedTextFieldDefaults.colors(
                focusedBorderColor = CrimsonRed,
                unfocusedBorderColor = ObsidianBorder,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
              ),
          )
          OutlinedTextField(
            value = editCity,
            onValueChange = { editCity = it },
            label = { Text("Home City") },
            singleLine = true,
            colors =
              OutlinedTextFieldDefaults.colors(
                focusedBorderColor = CrimsonRed,
                unfocusedBorderColor = ObsidianBorder,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
              ),
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            onUpdateProfile(editName, editHandle, editCity)
            showEditDialog = false
          },
          colors = ButtonDefaults.buttonColors(containerColor = CrimsonRed),
        ) {
          Text("Save")
        }
      },
      dismissButton = {
        TextButton(onClick = { showEditDialog = false }) {
          Text("Cancel", color = TextSecondary)
        }
      },
    )
  }
}

@Composable
private fun ProfileStat(value: String, label: String) {
  Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Text(
      text = value,
      style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
      color = TextPrimary,
    )
    Text(
      text = label,
      style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
      color = TextSecondary,
    )
  }
}

@Composable
private fun ProfileMenuRow(
  icon: ImageVector,
  label: String,
  badgeCount: Int,
  onClick: () -> Unit,
  tag: String,
  tint: Color = TextPrimary,
) {
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .clickable(onClick = onClick)
        .padding(horizontal = 16.dp, vertical = 14.dp)
        .testTag(tag),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = label,
      tint = tint,
      modifier = Modifier.size(20.dp),
    )
    Spacer(modifier = Modifier.width(14.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.bodyLarge,
      color = tint,
      modifier = Modifier.weight(1f),
    )
    if (badgeCount > 0) {
      Surface(
        color = CrimsonRed,
        shape = CircleShape,
      ) {
        Text(
          text = badgeCount.toString(),
          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
          color = Color.White,
          modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
        )
      }
      Spacer(modifier = Modifier.width(8.dp))
    }
    Icon(
      imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
      contentDescription = null,
      tint = TextMuted,
      modifier = Modifier.size(18.dp),
    )
  }
}

@Composable
private fun MyChallengesDialog(
  postedChallenges: List<Challenge>,
  acceptedChallenges: List<Challenge>,
  observeChallengeContact: (challengeId: String, contactId: String) -> Flow<ChallengeContact?>,
  onCancelChallenge: (Challenge) -> Unit,
  onMarkChallengeCompleted: (Challenge) -> Unit,
  onBookTurfFromChallenge: (turfId: String) -> Unit,
  onDismiss: () -> Unit,
) {
  var selectedTab by remember { mutableIntStateOf(0) } // 0 = Posted, 1 = Accepted
  var nowMillis by remember { mutableLongStateOf(ServerClock.nowMillis()) }

  LaunchedEffect(Unit) {
    while (true) {
      delay(30_000L)
      nowMillis = ServerClock.nowMillis()
    }
  }

  val displayedList =
    remember(selectedTab, postedChallenges, acceptedChallenges) {
      val raw = if (selectedTab == 0) postedChallenges else acceptedChallenges
      raw.sortedByDescending {
        it.scheduledAtMillis.takeIf { ms -> ms > 0L } ?: (it.createdAt?.toDate()?.time ?: 0L)
      }
    }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = ObsidianCardElevated,
    title = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("My Challenges", color = TextPrimary)
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          listOf("Posted (${postedChallenges.size})", "Accepted (${acceptedChallenges.size})").forEachIndexed { idx, label ->
            val selected = selectedTab == idx
            Surface(
              color = if (selected) CrimsonRed else ObsidianCard,
              shape = RoundedCornerShape(50),
              border = BorderStroke(1.dp, if (selected) CrimsonRed else ObsidianBorder),
              modifier =
                Modifier.weight(1f)
                  .clip(RoundedCornerShape(50))
                  .clickable { selectedTab = idx }
                  .testTag(if (idx == 0) "my_challenges_tab_posted" else "my_challenges_tab_accepted"),
            ) {
              Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = if (selected) Color.White else TextSecondary,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
              )
            }
          }
        }
      }
    },
    text = {
      if (displayedList.isEmpty()) {
        Text(
          text =
            if (selectedTab == 0) "You haven't posted any challenges yet."
            else "You haven't accepted any challenges yet.",
          color = TextSecondary,
        )
      } else {
        Column(
          modifier = Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          displayedList.forEach { challenge ->
            MyChallengeItemCard(
              challenge = challenge,
              isHostView = selectedTab == 0,
              nowMillis = nowMillis,
              observeChallengeContact = observeChallengeContact,
              onCancelChallenge = { onCancelChallenge(challenge) },
              onMarkCompleted = { onMarkChallengeCompleted(challenge) },
              onBookTurfFromChallenge = {
                challenge.turfId?.takeIf { it.isNotBlank() }?.let(onBookTurfFromChallenge)
              },
            )
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) {
        Text("Close", color = TextPrimary)
      }
    },
  )
}

@Composable
private fun MyChallengeItemCard(
  challenge: Challenge,
  isHostView: Boolean,
  nowMillis: Long,
  observeChallengeContact: (challengeId: String, contactId: String) -> Flow<ChallengeContact?>,
  onCancelChallenge: () -> Unit,
  onMarkCompleted: () -> Unit,
  onBookTurfFromChallenge: () -> Unit,
) {
  val context = LocalContext.current
  val isHostCancelled = challenge.status == "cancelled" && challenge.cancelledBy == "host"
  val isAcceptedOrCompleted = challenge.status == "accepted" || challenge.status == "completed"
  val peerRole = if (isHostView) "accepted" else "host"

  val peerContactFlow =
    remember(challenge.id, peerRole, isAcceptedOrCompleted) {
      if (isAcceptedOrCompleted) observeChallengeContact(challenge.id, peerRole) else null
    }
  val peerContact =
    if (peerContactFlow != null) {
      peerContactFlow.collectAsStateWithLifecycle(initialValue = null).value
    } else {
      null
    }

  val statusLabel =
    when {
      challenge.status == "open" -> "Open"
      challenge.status == "accepted" -> "Accepted"
      challenge.status == "completed" -> "Completed"
      isHostCancelled -> "Cancelled by host"
      challenge.status == "cancelled" -> "Cancelled"
      else -> challenge.status.replaceFirstChar { it.uppercase() }
    }
  val statusColor =
    when {
      challenge.status == "open" -> EmeraldOpen
      challenge.status == "accepted" -> GoldTrophy
      challenge.status == "completed" -> EmeraldOpen
      isHostCancelled -> CrimsonRed
      else -> TextMuted
    }

  val matchTitle =
    if (!challenge.acceptedTeamName.isNullOrBlank()) {
      "${challenge.hostTeamName} vs ${challenge.acceptedTeamName}"
    } else {
      "${challenge.hostTeamName} • ${challenge.format}"
    }

  val kickoffText =
    remember(challenge.scheduledAtMillis, challenge.scheduleLabel, nowMillis) {
      if (challenge.scheduledAtMillis > 0L) {
        GambianSlotTimeHelper.formatChallengeKickoffLabelGmt(challenge.scheduledAtMillis, nowMillis)
      } else {
        challenge.scheduleLabel.ifBlank { "Kickoff TBD" }
      }
    }

  Surface(
    color = ObsidianCard,
    shape = RoundedCornerShape(14.dp),
    border =
      BorderStroke(
        1.dp,
        if (isHostCancelled) CrimsonRed.copy(alpha = 0.5f) else ObsidianBorder,
      ),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = matchTitle,
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
          color = TextPrimary,
          modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Surface(
          color = statusColor.copy(alpha = 0.16f),
          shape = RoundedCornerShape(50),
        ) {
          Text(
            text = statusLabel,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = statusColor,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }

      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          text = "${challenge.format} • ${challenge.whereDisplayLabel()}",
          style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
          color = TextSecondary,
        )
        if (challenge.turfVerified) {
          VerifiedBadge(
            modifier = Modifier.size(14.dp),
            tint = Color(0xFF38BDF8),
          )
        }
      }

      val feeDetail =
        if (challenge.whereType == "turf" && challenge.pitchPricePerHour != null) {
          "$kickoffText • ${challenge.feeRuleLabel()} • Pitch fee: D${challenge.pitchPricePerHour}/hr"
        } else {
          "$kickoffText • ${challenge.feeRuleLabel()}"
        }
      Text(
        text = feeDetail,
        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
        color = TextMuted,
      )

      if (isAcceptedOrCompleted && peerContact != null && peerContact.phone.isNotBlank()) {
        Surface(
          color = ObsidianCardElevated,
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, ObsidianBorder),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text(
              text =
                if (isHostView) "Opponent Captain: ${peerContact.captainName} (${peerContact.teamName})"
                else "Host Captain: ${peerContact.captainName} (${peerContact.teamName})",
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
              color = TextPrimary,
            )
            Text(
              text = peerContact.phone,
              style = MaterialTheme.typography.bodySmall,
              color = TextSecondary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlinedButton(
                onClick = {
                  val telUri = Uri.parse("tel:${peerContact.phone.trim()}")
                  runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, telUri)) }
                },
                border = BorderStroke(1.dp, ObsidianBorder),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("call_peer_${challenge.id}"),
              ) {
                Icon(
                  imageVector = Icons.Filled.Call,
                  contentDescription = "Call captain",
                  tint = TextPrimary,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Call", color = TextPrimary, fontSize = 12.sp)
              }
              OutlinedButton(
                onClick = {
                  val digits = peerContact.phone.filter { it.isDigit() }
                  if (digits.isNotEmpty()) {
                    val waUri = Uri.parse("https://wa.me/$digits")
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, waUri)) }
                  }
                },
                border = BorderStroke(1.dp, EmeraldOpen.copy(alpha = 0.5f)),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("whatsapp_peer_${challenge.id}"),
              ) {
                Icon(
                  imageVector = Icons.Filled.Chat,
                  contentDescription = "WhatsApp captain",
                  tint = EmeraldOpen,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("WhatsApp", color = EmeraldOpen, fontSize = 12.sp)
              }
            }
          }
        }
      }

      if (challenge.status == "accepted" && challenge.whereType == "turf" && !challenge.turfId.isNullOrBlank()) {
        Button(
          onClick = onBookTurfFromChallenge,
          colors = ButtonDefaults.buttonColors(containerColor = CrimsonRed),
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("book_pitch_${challenge.id}"),
        ) {
          Text("Book the pitch", color = Color.White, fontWeight = FontWeight.SemiBold)
        }
      }

      val canComplete = challenge.status == "accepted" && challenge.scheduledAtMillis in 1..nowMillis
      val canHostCancel = isHostView && (challenge.status == "open" || challenge.status == "accepted")
      if (canComplete || canHostCancel) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          if (canComplete) {
            OutlinedButton(
              onClick = onMarkCompleted,
              border = BorderStroke(1.dp, EmeraldOpen),
              contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
              modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("complete_challenge_${challenge.id}"),
            ) {
              Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = "Mark completed",
                tint = EmeraldOpen,
                modifier = Modifier.size(16.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text("Mark Completed", color = EmeraldOpen, fontSize = 12.sp)
            }
          }
          if (canHostCancel) {
            TextButton(
              onClick = onCancelChallenge,
              modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("cancel_challenge_${challenge.id}"),
            ) {
              Text("Cancel challenge", color = CrimsonRed, fontSize = 12.sp)
            }
          }
        }
      }
    }
  }
}
