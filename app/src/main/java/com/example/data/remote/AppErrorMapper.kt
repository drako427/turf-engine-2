package com.example.data.remote

import android.util.Log
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.firestore.FirebaseFirestoreException
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import retrofit2.HttpException

open class AppDomainException(
  message: String,
  cause: Throwable? = null,
) : RuntimeException(message, cause)

class TimeTakenException(
  message: String = AppErrorMapper.MSG_TIME_TAKEN,
  cause: Throwable? = null,
) : AppDomainException(message, cause)

class BookingLimitReachedException(
  message: String = AppErrorMapper.MSG_BOOKING_LIMIT,
  cause: Throwable? = null,
) : AppDomainException(message, cause)

class TimeUnavailableException(
  message: String = AppErrorMapper.MSG_TIME_UNAVAILABLE,
  cause: Throwable? = null,
) : AppDomainException(message, cause)

class FriendlyDomainException(
  message: String,
  cause: Throwable? = null,
) : AppDomainException(message, cause)

class ChallengeAlreadyAcceptedException(
  message: String = AppErrorMapper.MSG_CHALLENGE_ALREADY_ACCEPTED,
  cause: Throwable? = null,
) : AppDomainException(message, cause)

class ChallengeQuotaLimitException(
  message: String = AppErrorMapper.MSG_CHALLENGE_QUOTA_LIMIT,
  cause: Throwable? = null,
) : AppDomainException(message, cause)

class ChallengeTimePassedException(
  message: String = AppErrorMapper.MSG_CHALLENGE_TIME_PASSED,
  cause: Throwable? = null,
) : AppDomainException(message, cause)

class ChallengeWindowException(
  message: String = AppErrorMapper.MSG_CHALLENGE_POST_WINDOW,
  cause: Throwable? = null,
) : AppDomainException(message, cause)

/**
 * Single central error-to-message helper used across all screens.
 * Converts any technical/domain throwable into a short, calm human message while
 * preserving the full technical error and stack trace in Logcat.
 */
object AppErrorMapper {
  const val DEFAULT_LOG_TAG = "FootballHubError"

  const val MSG_TIME_TAKEN = "Sorry, that time was just taken. Please pick another time."
  const val MSG_BOOKING_LIMIT = "You already have 2 active bookings. Cancel one to book another."
  const val MSG_CHALLENGE_ALREADY_ACCEPTED = "Already accepted"
  const val MSG_CHALLENGE_QUOTA_LIMIT = "You already have 3 open challenges. Cancel one to post another."
  const val MSG_CHALLENGE_TIME_PASSED = "That time has passed. Please pick a later time."
  const val MSG_CHALLENGE_POST_WINDOW = "Pick a kickoff time within the next 30 days."
  const val MSG_TIME_UNAVAILABLE = "That time isn't available. Please pick a later time."
  const val MSG_NO_CONNECTION = "No connection. Check your internet and try again."
  const val MSG_NOT_ALLOWED = "You don't have permission to do that."
  const val MSG_UNKNOWN = "Something went wrong. Please try again."

  private val forbiddenTechnicalTokens =
    listOf(
      "INTERNAL",
      "PERMISSION_DENIED",
      "UNAVAILABLE",
      "DEADLINE_EXCEEDED",
      "UNAUTHENTICATED",
      "FAILED_PRECONDITION",
      "Exception",
      "Throwable",
      "\tat ",
      "com.google.",
      "java.lang.",
    )

  private val abortedRegex = Regex("""\bABORTED\b""")

  internal var logSink: (tag: String, message: String, throwable: Throwable?) -> Unit =
    { tag, msg, throwable ->
      try {
        Log.e(tag, msg, throwable)
      } catch (_: RuntimeException) {
        // JVM unit tests do not mock android.util.Log by default.
      }
    }

  fun logError(
    tag: String = DEFAULT_LOG_TAG,
    context: String? = null,
    error: Throwable?,
  ) {
    val label = context?.takeIf { it.isNotBlank() }?.let { "[$it] " }.orEmpty()
    val detail = error?.let { "${it::class.java.simpleName}: ${it.message}" } ?: "null error"
    logSink(tag, "${label}$detail", error)
  }

  fun toUserMessage(
    error: Throwable?,
    logTag: String = DEFAULT_LOG_TAG,
    context: String? = null,
  ): String {
    if (error == null) {
      logError(logTag, context, null)
      return MSG_UNKNOWN
    }

    logError(logTag, context, error)

    val causes = collectCauseChain(error)

    // 1. Explicit typed domain exceptions
    for (cause in causes) {
      when (cause) {
        is BookingLimitReachedException -> return MSG_BOOKING_LIMIT
        is ChallengeAlreadyAcceptedException -> return MSG_CHALLENGE_ALREADY_ACCEPTED
        is ChallengeQuotaLimitException -> return MSG_CHALLENGE_QUOTA_LIMIT
        is ChallengeTimePassedException -> return MSG_CHALLENGE_TIME_PASSED
        is ChallengeWindowException -> return MSG_CHALLENGE_POST_WINDOW
        is TimeTakenException -> return MSG_TIME_TAKEN
        is TimeUnavailableException -> return MSG_TIME_UNAVAILABLE
        is FriendlyDomainException -> {
          val safe = cause.message?.trim().orEmpty()
          if (safe.isNotEmpty() && !containsTechnicalLeak(safe)) {
            return safe
          }
          return MSG_UNKNOWN
        }
      }
    }

    // 2. Firebase Firestore structured status codes
    val firestoreException = causes.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
    if (firestoreException != null) {
      return classifyFirestoreCodeName(firestoreException.code.name, causes)
    }

    // 3. Standard network, auth, security, and HTTP exceptions
    for (cause in causes) {
      when (cause) {
        is FileNotFoundException -> return MSG_UNKNOWN
        is FirebaseNetworkException,
        is UnknownHostException,
        is SocketTimeoutException,
        is ConnectException,
        is NoRouteToHostException,
        is SocketException,
        is SSLException,
        is InterruptedIOException,
        is IOException -> return MSG_NO_CONNECTION
        is SecurityException -> return MSG_NOT_ALLOWED
        is HttpException -> {
          return when (cause.code()) {
            408, 502, 503, 504 -> MSG_NO_CONNECTION
            401, 403 -> MSG_NOT_ALLOWED
            else -> MSG_UNKNOWN
          }
        }
        is FirebaseAuthException -> {
          return when (cause.errorCode) {
            "ERROR_NETWORK_REQUEST_FAILED" -> MSG_NO_CONNECTION
            "ERROR_USER_DISABLED",
            "ERROR_USER_TOKEN_EXPIRED",
            "ERROR_INVALID_USER_TOKEN",
            "ERROR_REQUIRES_RECENT_LOGIN" -> MSG_NOT_ALLOWED
            else -> MSG_UNKNOWN
          }
        }
      }
    }

    // 4. Keyword match on wrapped messages (never returning raw message text)
    classifyFromMessageText(causes)?.let { return it }

    // 5. Fallback for anything unknown
    return MSG_UNKNOWN
  }

  internal fun classifyFirestoreCodeName(
    codeName: String,
    causes: List<Throwable> = emptyList(),
  ): String {
    return when (codeName) {
      "ABORTED" -> MSG_TIME_TAKEN
      "UNAVAILABLE",
      "DEADLINE_EXCEEDED" -> MSG_NO_CONNECTION
      "PERMISSION_DENIED",
      "UNAUTHENTICATED" -> MSG_NOT_ALLOWED
      "FAILED_PRECONDITION",
      "ALREADY_EXISTS" -> classifyFromMessageText(causes) ?: MSG_UNKNOWN
      else -> MSG_UNKNOWN
    }
  }

  private fun collectCauseChain(root: Throwable): List<Throwable> {
    val visited = linkedSetOf<Throwable>()
    val queue = ArrayDeque<Throwable>()
    queue.addLast(root)
    while (queue.isNotEmpty() && visited.size < 16) {
      val current = queue.removeFirst()
      if (!visited.add(current)) continue
      current.cause?.let { queue.addLast(it) }
      current.suppressed.forEach { sup -> queue.addLast(sup) }
    }
    return visited.toList()
  }

  private fun classifyFromMessageText(causes: List<Throwable>): String? {
    for (cause in causes) {
      val msg = cause.message ?: continue
      val lower = msg.lowercase()

      if (
        lower.contains("already accepted") ||
          lower.contains("challenge is no longer open")
      ) {
        return MSG_CHALLENGE_ALREADY_ACCEPTED
      }

      if (
        lower.contains("3 open challenges") ||
          lower.contains("challenge_quotas") ||
          lower.contains("challenge quota")
      ) {
        return MSG_CHALLENGE_QUOTA_LIMIT
      }

      if (
        lower.contains("that time has passed") ||
          lower.contains("kickoff time has already passed") ||
          (lower.contains("challenge") && (lower.contains("passed") || lower.contains("in the past")))
      ) {
        return MSG_CHALLENGE_TIME_PASSED
      }

      if (
        lower.contains("within 30 days") ||
          lower.contains("next 30 days") ||
          lower.contains("kickoff time between now and 30 days")
      ) {
        return MSG_CHALLENGE_POST_WINDOW
      }

      if (
        lower.contains("2 active") ||
          lower.contains("booking limit") ||
          lower.contains("quota")
      ) {
        return MSG_BOOKING_LIMIT
      }

      if (
        lower.contains("just taken") ||
          lower.contains("just booked") ||
          lower.contains("booked or blocked") ||
          lower.contains("another session is already in progress") ||
          lower.contains("overlaps") ||
          lower.contains("already in use") ||
          lower.contains("already booked") ||
          abortedRegex.containsMatchIn(msg)
      ) {
        return MSG_TIME_TAKEN
      }

      if (
        lower.contains("in the past") ||
          lower.contains("past closing") ||
          lower.contains("closing time") ||
          lower.contains("turf hours") ||
          lower.contains("within opening") ||
          lower.contains("after closing") ||
          lower.contains("not open") ||
          lower.contains("turf closed")
      ) {
        return MSG_TIME_UNAVAILABLE
      }

      if (
        lower.contains("unavailable") ||
          lower.contains("deadline_exceeded") ||
          lower.contains("deadline exceeded") ||
          lower.contains("unable to resolve host") ||
          lower.contains("failed to connect") ||
          lower.contains("timed out") ||
          lower.contains("timeout") ||
          lower.contains("network error") ||
          lower.contains("network is unreachable") ||
          lower.contains("offline") ||
          lower.contains("no address associated") ||
          lower.contains("connection reset") ||
          lower.contains("connection abort") ||
          lower.contains("broken pipe") ||
          lower.contains("econnrefused") ||
          lower.contains("enetunreach")
      ) {
        return MSG_NO_CONNECTION
      }

      if (
        lower.contains("permission_denied") ||
          lower.contains("permission denied") ||
          lower.contains("missing or insufficient permissions") ||
          lower.contains("unauthenticated") ||
          lower.contains("not allowed") ||
          lower.contains("unauthorized")
      ) {
        return MSG_NOT_ALLOWED
      }
    }
    return null
  }

  private fun containsTechnicalLeak(text: String): Boolean =
    forbiddenTechnicalTokens.any { token -> text.contains(token) }
}
