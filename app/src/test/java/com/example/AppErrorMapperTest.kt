package com.example

import com.example.data.remote.AppErrorMapper
import com.example.data.remote.BookingLimitReachedException
import com.example.data.remote.ChallengeAlreadyAcceptedException
import com.example.data.remote.ChallengeQuotaLimitException
import com.example.data.remote.ChallengeTimePassedException
import com.example.data.remote.ChallengeWindowException
import com.example.data.remote.FriendlyDomainException
import com.example.data.remote.TimeTakenException
import com.example.data.remote.TimeUnavailableException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

class AppErrorMapperTest {

  private data class LoggedEntry(
    val tag: String,
    val message: String,
    val throwable: Throwable?,
  )

  private val loggedEntries = mutableListOf<LoggedEntry>()
  private lateinit var originalLogSink: (String, String, Throwable?) -> Unit

  @Before
  fun setUp() {
    originalLogSink = AppErrorMapper.logSink
    loggedEntries.clear()
    AppErrorMapper.logSink = { tag, msg, throwable ->
      loggedEntries += LoggedEntry(tag, msg, throwable)
    }
  }

  @After
  fun tearDown() {
    AppErrorMapper.logSink = originalLogSink
  }

  @Test
  fun timeTakenBySomeoneElse_returnsFriendlyMessage_andLogsRealError() {
    val rawContention =
      IllegalStateException("ABORTED: Transaction lock contention on day_schedules/2026-11-27")
    val domainTaken = TimeTakenException(cause = rawContention)
    val legacyConflict =
      IllegalStateException("That time window was just booked or blocked. Please choose another free window.")

    val msgFromCode = AppErrorMapper.classifyFirestoreCodeName("ABORTED")
    val msgFromAbortedMsg = AppErrorMapper.toUserMessage(rawContention, "BookingPopup", "aborted")
    val msgFromDomain = AppErrorMapper.toUserMessage(domainTaken, "BookingPopup", "domain")
    val msgFromConflict = AppErrorMapper.toUserMessage(legacyConflict, "BookingPopup", "conflict")

    val expected = "Sorry, that time was just taken. Please pick another time."
    assertEquals(expected, msgFromCode)
    assertEquals(expected, msgFromAbortedMsg)
    assertEquals(expected, msgFromDomain)
    assertEquals(expected, msgFromConflict)
    assertNoTechnicalTokens(msgFromDomain)
    assertEquals(3, loggedEntries.size)
    assertSame(rawContention, loggedEntries[0].throwable)
    assertTrue(loggedEntries[0].message.contains("ABORTED"))
  }

  @Test
  fun bookingLimitReached_returnsFriendlyMessage_andLogsRealError() {
    val limitEx = BookingLimitReachedException()
    val wrappedLimit = RuntimeException("Player exceeded 2 active bookings quota", limitEx)
    val preconditionMsg =
      IllegalStateException("FAILED_PRECONDITION: quota exceeded for 2 active bookings")

    val expected = "You already have 2 active bookings. Cancel one to book another."
    val msg1 = AppErrorMapper.toUserMessage(limitEx, "BookingPopup", "limit")
    val msg2 = AppErrorMapper.toUserMessage(wrappedLimit, "BookingPopup", "wrappedLimit")
    val msg3 = AppErrorMapper.toUserMessage(preconditionMsg, "BookingPopup", "quotaRule")
    val msg4 =
      AppErrorMapper.classifyFirestoreCodeName("FAILED_PRECONDITION", listOf(preconditionMsg))

    assertEquals(expected, msg1)
    assertEquals(expected, msg2)
    assertEquals(expected, msg3)
    assertEquals(expected, msg4)
    assertNoTechnicalTokens(msg1)
    assertSame(limitEx, loggedEntries[0].throwable)
    assertSame(preconditionMsg, loggedEntries[2].throwable)
  }

  @Test
  fun timeInPastOrTurfClosed_returnsFriendlyMessage_andLogsRealError() {
    val domainUnavailable = TimeUnavailableException()
    val pastEx = IllegalArgumentException("Booking start time must be in the future (in the past).")
    val closingEx = IllegalStateException("Cannot delay booking past closing time.")

    val expected = "That time isn't available. Please pick a later time."
    val msg1 = AppErrorMapper.toUserMessage(domainUnavailable, "BookingPopup", "pastOrClosed")
    val msg2 = AppErrorMapper.toUserMessage(pastEx, "BookingPopup", "past")
    val msg3 = AppErrorMapper.toUserMessage(closingEx, "OwnerNewSession", "closing")

    assertEquals(expected, msg1)
    assertEquals(expected, msg2)
    assertEquals(expected, msg3)
    assertNoTechnicalTokens(msg1)
    assertSame(domainUnavailable, loggedEntries[0].throwable)
  }

  @Test
  fun noInternetOrWeakConnection_returnsFriendlyMessage_andLogsRealError() {
    val unavailableText =
      RuntimeException("UNAVAILABLE: Unable to resolve host firestore.googleapis.com")
    val deadlineText = RuntimeException("DEADLINE_EXCEEDED: Waited 10s")
    val unknownHost = UnknownHostException("Unable to resolve host \"nominatim.openstreetmap.org\"")
    val timeout = SocketTimeoutException("connect timed out")
    val wrappedIo = RuntimeException("Upload failed", IOException("Connection reset by peer"))
    val gatewayTimeout =
      HttpException(Response.error<String>(504, "Gateway Timeout".toResponseBody("text/plain".toMediaType())))

    val expected = "No connection. Check your internet and try again."
    assertEquals(expected, AppErrorMapper.classifyFirestoreCodeName("UNAVAILABLE"))
    assertEquals(expected, AppErrorMapper.classifyFirestoreCodeName("DEADLINE_EXCEEDED"))
    listOf(unavailableText, deadlineText, unknownHost, timeout, wrappedIo, gatewayTimeout).forEach { err ->
      val actual = AppErrorMapper.toUserMessage(err, "Network", "test")
      assertEquals(expected, actual)
      assertNoTechnicalTokens(actual)
    }
    assertEquals(6, loggedEntries.size)
    assertSame(unavailableText, loggedEntries[0].throwable)
    assertTrue(loggedEntries[0].message.contains("UNAVAILABLE"))
  }

  @Test
  fun notAllowed_returnsFriendlyMessage_andLogsRealError() {
    val permissionText =
      RuntimeException(
        "PERMISSION_DENIED: Missing or insufficient permissions on turfs/abc/day_schedules/2026-11-27"
      )
    val unauthenticatedText = RuntimeException("UNAUTHENTICATED: Auth token expired")
    val secEx = SecurityException("Caller lacks permission")
    val forbiddenHttp =
      HttpException(Response.error<String>(403, "Forbidden".toResponseBody("text/plain".toMediaType())))

    val expected = "You don't have permission to do that."
    assertEquals(expected, AppErrorMapper.classifyFirestoreCodeName("PERMISSION_DENIED"))
    assertEquals(expected, AppErrorMapper.classifyFirestoreCodeName("UNAUTHENTICATED"))
    listOf(permissionText, unauthenticatedText, secEx, forbiddenHttp).forEach { err ->
      val actual = AppErrorMapper.toUserMessage(err, "Security", "test")
      assertEquals(expected, actual)
      assertNoTechnicalTokens(actual)
    }
    assertSame(permissionText, loggedEntries[0].throwable)
    assertTrue(loggedEntries[0].message.contains("PERMISSION_DENIED"))
  }

  @Test
  fun unknownFailure_returnsFriendlyMessage_neverLeaksCodesOrStack_andLogsRealError() {
    val internalEx =
      RuntimeException(
        "INTERNAL: java.lang.IllegalStateException at com.google.firebase.firestore.Internal\n\tat Foo.bar(Foo.kt:42)"
      )
    val npe = NullPointerException("Attempt to invoke virtual method on a null object reference")
    val leakedFriendly = FriendlyDomainException("INTERNAL: PERMISSION_DENIED stack leak")

    val expected = "Something went wrong. Please try again."
    assertEquals(expected, AppErrorMapper.classifyFirestoreCodeName("INTERNAL"))
    assertEquals(expected, AppErrorMapper.toUserMessage(internalEx, "Unknown", "internal"))
    assertEquals(expected, AppErrorMapper.toUserMessage(npe, "Unknown", "npe"))
    assertEquals(expected, AppErrorMapper.toUserMessage(null, "Unknown", "null"))
    assertEquals(expected, AppErrorMapper.toUserMessage(leakedFriendly, "Unknown", "leak"))

    assertNoTechnicalTokens(expected)
    assertSame(internalEx, loggedEntries[0].throwable)
    assertTrue(loggedEntries[0].message.contains("INTERNAL"))
  }

  @Test
  fun challengeErrors_returnFriendlyMessages_andDoNotMisclassifyChallengeQuota() {
    val acceptedEx = ChallengeAlreadyAcceptedException()
    val acceptedWrapped = IllegalStateException("This challenge is no longer open.")
    assertEquals("Already accepted", AppErrorMapper.toUserMessage(acceptedEx, "AcceptSheet", "domain"))
    assertEquals("Already accepted", AppErrorMapper.toUserMessage(acceptedWrapped, "AcceptSheet", "msg"))

    val quotaEx = ChallengeQuotaLimitException()
    val quotaWrapped = RuntimeException("FAILED_PRECONDITION: challenge_quotas max 3 reached")
    val quotaMsg = AppErrorMapper.toUserMessage(quotaEx, "CreateChallenge", "quota")
    val quotaWrappedMsg = AppErrorMapper.toUserMessage(quotaWrapped, "CreateChallenge", "quotaMsg")
    val expectedQuota = "You already have 3 open challenges. Cancel one to post another."
    assertEquals(expectedQuota, quotaMsg)
    assertEquals(expectedQuota, quotaWrappedMsg)
    assertFalse(quotaWrappedMsg.contains("2 active bookings"))
    assertNoTechnicalTokens(quotaWrappedMsg)

    val passedEx = ChallengeTimePassedException()
    val passedMsgEx = IllegalStateException("That challenge kickoff time has already passed.")
    val expectedPassed = "That time has passed. Please pick a later time."
    assertEquals(expectedPassed, AppErrorMapper.toUserMessage(passedEx, "CreateChallenge", "passed"))
    assertEquals(expectedPassed, AppErrorMapper.toUserMessage(passedMsgEx, "AcceptChallenge", "passedMsg"))
    assertNoTechnicalTokens(expectedPassed)

    val windowEx = ChallengeWindowException()
    val windowMsgEx = IllegalArgumentException("Kickoff must be within 30 days ahead.")
    val expectedWindow = "Pick a kickoff time within the next 30 days."
    assertEquals(expectedWindow, AppErrorMapper.toUserMessage(windowEx, "CreateChallenge", "window"))
    assertEquals(expectedWindow, AppErrorMapper.toUserMessage(windowMsgEx, "CreateChallenge", "windowMsg"))
    assertNoTechnicalTokens(expectedWindow)
  }

  private fun assertNoTechnicalTokens(userMessage: String) {
    val forbidden =
      listOf(
        "INTERNAL",
        "PERMISSION_DENIED",
        "UNAVAILABLE",
        "ABORTED",
        "DEADLINE_EXCEEDED",
        "UNAUTHENTICATED",
        "FAILED_PRECONDITION",
        "Exception",
        "Throwable",
        "com.google.",
        "\tat ",
      )
    for (token in forbidden) {
      assertFalse(
        "User message '$userMessage' must never expose technical token '$token'",
        userMessage.contains(token),
      )
    }
  }
}
