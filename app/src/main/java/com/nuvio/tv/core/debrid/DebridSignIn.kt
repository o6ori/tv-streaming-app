package com.nuvio.tv.core.debrid

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.data.remote.api.AllDebridApi
import com.nuvio.tv.data.remote.api.DeepbridApi
import com.nuvio.tv.data.remote.api.PremiumizeApi
import com.nuvio.tv.data.remote.api.RealDebridApi
import com.nuvio.tv.data.remote.api.TorboxApi
import com.nuvio.tv.data.remote.dto.PremiumizeAccountInfoDto
import com.nuvio.tv.data.remote.dto.PremiumizeDeviceTokenDto
import com.nuvio.tv.data.remote.dto.TorboxDeviceTokenDto
import com.nuvio.tv.data.remote.dto.TorboxDeviceTokenRequestDto
import com.nuvio.tv.data.remote.dto.TorboxEnvelopeDto
import kotlinx.coroutines.CancellationException
import okhttp3.ResponseBody
import retrofit2.Response
import javax.inject.Inject
import javax.inject.Singleton

enum class DebridAccountCheck {
    OK,

    /** The key works, but the service says that the account is a free one. Only said when the service says so. */
    NO_PAID_PLAN,
    REFUSED,
    UNREACHABLE
}

/** Signs in to the debrid services: the code shown on the TV, waiting for it to be used, and what the account allows. */
@Singleton
class DebridSignIn @Inject constructor(
    private val torboxApi: TorboxApi,
    private val premiumizeApi: PremiumizeApi,
    private val realDebridApi: RealDebridApi,
    private val realDebridAuth: RealDebridAuth,
    private val allDebridApi: AllDebridApi,
    private val deepbridApi: DeepbridApi
) {
    suspend fun checkAccount(providerId: String, stored: String): DebridAccountCheck = try {
        val authorization = "Bearer $stored"
        when (DebridProviders.byId(providerId)?.id) {
            DebridProviders.TORBOX_ID -> torboxApi.getUser(authorization).judge { answer ->
                answer.get("data").obj()?.number("plan") == 0L
            }
            DebridProviders.PREMIUMIZE_ID -> {
                val response = premiumizeApi.accountInfo(authorization)
                response.errorBody()?.close()
                when {
                    premiumizeAccountAccepted(response) -> {
                        val paidUntil = response.body()?.premiumUntil
                        if (paidUntil != null && paidUntil * 1000L < System.currentTimeMillis()) DebridAccountCheck.NO_PAID_PLAN
                        else DebridAccountCheck.OK
                    }
                    else -> refusedOrUnreachable(response.code())
                }
            }
            DebridProviders.REAL_DEBRID_ID -> {
                val response = realDebridAuth.call(stored) { realDebridApi.getUser(it) }
                response?.judge { it.text("type").equals("free", ignoreCase = true) } ?: DebridAccountCheck.REFUSED
            }
            DebridProviders.ALL_DEBRID_ID -> {
                val response = allDebridApi.getUser(authorization)
                response.errorBody()?.close()
                val envelope = response.body()
                when {
                    !response.isSuccessful || envelope?.isSuccess != true -> refusedOrUnreachable(response.code())
                    envelope.data?.user?.let { it.isPremium == false && it.isTrial != true } == true -> DebridAccountCheck.NO_PAID_PLAN
                    else -> DebridAccountCheck.OK
                }
            }
            DebridProviders.DEEPBRID_ID -> deepbridApi.getUser(authorization).judge { it.text("type").equals("free", ignoreCase = true) }
            else -> DebridAccountCheck.REFUSED
        }
    } catch (error: Exception) {
        if (error is CancellationException) throw error
        DebridAccountCheck.UNREACHABLE
    }

    private fun Response<ResponseBody>.judge(isFree: (JsonObject) -> Boolean): DebridAccountCheck {
        errorBody()?.close()
        val text = body()?.use { it.string() }
        if (!isSuccessful) return refusedOrUnreachable(code())
        val free = runCatching { isFree(JsonParser.parseString(text.orEmpty()).asJsonObject) }.getOrDefault(false)
        return if (free) DebridAccountCheck.NO_PAID_PLAN else DebridAccountCheck.OK
    }

    private fun refusedOrUnreachable(code: Int): DebridAccountCheck =
        if (code == 429 || code >= 500) DebridAccountCheck.UNREACHABLE else DebridAccountCheck.REFUSED

    suspend fun startDeviceAuthorization(providerId: String): DebridDeviceAuthorization? {
        return when (DebridProviders.byId(providerId)?.id) {
            DebridProviders.TORBOX_ID -> {
                val response = torboxApi.startDeviceAuthorization("Nuvio")
                val data = response.body()?.takeIf { response.isSuccessful && it.success != false }?.data
                    ?: return null
                val deviceCode = data.deviceCode?.takeIf { it.isNotBlank() } ?: return null
                val userCode = data.code?.takeIf { it.isNotBlank() } ?: return null
                val verificationUrl = data.verificationUrl?.takeIf { it.isNotBlank() } ?: return null
                DebridDeviceAuthorization(
                    providerId = DebridProviders.TORBOX_ID,
                    deviceCode = deviceCode,
                    userCode = userCode,
                    verificationUrl = verificationUrl,
                    friendlyVerificationUrl = data.friendlyVerificationUrl?.takeIf { it.isNotBlank() } ?: verificationUrl,
                    intervalSeconds = data.interval?.coerceAtLeast(1) ?: 5,
                    expiresAt = data.expiresAt?.takeIf { it.isNotBlank() }
                )
            }
            DebridProviders.PREMIUMIZE_ID -> {
                val clientId = premiumizeClientIdOrThrow()
                val response = premiumizeApi.startDeviceAuthorization(clientId = clientId)
                val data = response.body()?.takeIf { response.isSuccessful } ?: return null
                val deviceCode = data.deviceCode?.takeIf { it.isNotBlank() } ?: return null
                val userCode = data.userCode?.takeIf { it.isNotBlank() } ?: return null
                val verificationUrl = data.verificationUri?.takeIf { it.isNotBlank() } ?: return null
                DebridDeviceAuthorization(
                    providerId = DebridProviders.PREMIUMIZE_ID,
                    deviceCode = deviceCode,
                    userCode = userCode,
                    verificationUrl = verificationUrl,
                    friendlyVerificationUrl = data.verificationUriComplete?.takeIf { it.isNotBlank() } ?: verificationUrl,
                    intervalSeconds = data.interval?.coerceAtLeast(1) ?: 5,
                    expiresAt = data.expiresIn?.takeIf { it > 0 }?.let { "${it}s" }
                )
            }
            DebridProviders.REAL_DEBRID_ID -> {
                val response = realDebridApi.startDeviceAuthorization(RealDebridApi.OPEN_SOURCE_CLIENT_ID)
                val data = response.body()?.takeIf { response.isSuccessful } ?: return null
                val deviceCode = data.deviceCode?.takeIf { it.isNotBlank() } ?: return null
                val userCode = data.userCode?.takeIf { it.isNotBlank() } ?: return null
                val verificationUrl = data.verificationUrl?.takeIf { it.isNotBlank() } ?: return null
                DebridDeviceAuthorization(
                    providerId = DebridProviders.REAL_DEBRID_ID,
                    deviceCode = deviceCode,
                    userCode = userCode,
                    verificationUrl = verificationUrl,
                    friendlyVerificationUrl = data.directVerificationUrl?.takeIf { it.isNotBlank() } ?: verificationUrl,
                    intervalSeconds = data.interval?.coerceAtLeast(1) ?: 5,
                    expiresAt = data.expiresIn?.takeIf { it > 0 }?.let { "${it}s" }
                )
            }
            DebridProviders.ALL_DEBRID_ID -> {
                val response = allDebridApi.getPin()
                val data = response.body()?.takeIf { response.isSuccessful && it.isSuccess }?.data ?: return null
                val pin = data.pin?.takeIf { it.isNotBlank() } ?: return null
                val check = data.check?.takeIf { it.isNotBlank() } ?: return null
                val baseUrl = data.baseUrl?.takeIf { it.isNotBlank() } ?: ALL_DEBRID_PIN_URL
                DebridDeviceAuthorization(
                    providerId = DebridProviders.ALL_DEBRID_ID,
                    deviceCode = "$check|$pin",
                    userCode = pin,
                    verificationUrl = baseUrl,
                    friendlyVerificationUrl = data.userUrl?.takeIf { it.isNotBlank() } ?: baseUrl,
                    intervalSeconds = 5,
                    expiresAt = data.expiresIn?.takeIf { it > 0 }?.let { "${it}s" }
                )
            }
            else -> null
        }
    }

    suspend fun redeemDeviceAuthorization(providerId: String, deviceCode: String): DebridDeviceAuthorizationTokenResult {
        val normalized = deviceCode.trim()
        if (normalized.isBlank()) return DebridDeviceAuthorizationTokenResult.Failed(null)
        return when (DebridProviders.byId(providerId)?.id) {
            DebridProviders.TORBOX_ID -> {
                val response = torboxApi.redeemDeviceAuthorization(TorboxDeviceTokenRequestDto(normalized))
                torboxDeviceAuthorizationTokenResult(response)
            }
            DebridProviders.PREMIUMIZE_ID -> {
                val clientId = premiumizeClientIdOrThrow()
                val response = premiumizeApi.redeemDeviceAuthorization(
                    deviceCode = normalized,
                    clientId = clientId
                )
                premiumizeDeviceAuthorizationTokenResult(response)
            }
            DebridProviders.REAL_DEBRID_ID -> redeemRealDebrid(normalized)
            DebridProviders.ALL_DEBRID_ID -> redeemAllDebrid(normalized)
            else -> DebridDeviceAuthorizationTokenResult.Unsupported
        }
    }

    private suspend fun redeemRealDebrid(deviceCode: String): DebridDeviceAuthorizationTokenResult {
        val credentials = realDebridApi.deviceCredentials(RealDebridApi.OPEN_SOURCE_CLIENT_ID, deviceCode)
        val refusal = credentials.errorBody()?.use { it.string() }.orEmpty().lowercase()
        val issued = credentials.body()?.takeIf { credentials.isSuccessful }
        val clientId = issued?.clientId?.takeIf { it.isNotBlank() }
        val clientSecret = issued?.clientSecret?.takeIf { it.isNotBlank() }
        if (clientId == null || clientSecret == null) {
            return if (refusal.contains("expired")) DebridDeviceAuthorizationTokenResult.Expired
            else DebridDeviceAuthorizationTokenResult.Pending
        }
        val token = realDebridApi.token(clientId = clientId, clientSecret = clientSecret, code = deviceCode)
        token.errorBody()?.close()
        val body = token.body()?.takeIf { token.isSuccessful }
        val accessToken = body?.accessToken?.takeIf { it.isNotBlank() }
        val refreshToken = body?.refreshToken?.takeIf { it.isNotBlank() }
        if (accessToken == null || refreshToken == null) {
            return DebridDeviceAuthorizationTokenResult.Failed(null)
        }
        val stored = RealDebridDeviceCredential(clientId, clientSecret, refreshToken).encode()
        realDebridAuth.remember(stored, accessToken, body.expiresIn)
        return DebridDeviceAuthorizationTokenResult.Authorized(stored)
    }

    private suspend fun redeemAllDebrid(deviceCode: String): DebridDeviceAuthorizationTokenResult {
        val check = deviceCode.substringBefore('|')
        val pin = deviceCode.substringAfter('|', missingDelimiterValue = "")
        if (check.isBlank() || pin.isBlank()) return DebridDeviceAuthorizationTokenResult.Failed(null)
        val response = allDebridApi.checkPin(check = check, pin = pin)
        response.errorBody()?.close()
        val envelope = response.body()
        envelope?.data?.apiKey?.takeIf { envelope.isSuccess && envelope.data.activated == true && it.isNotBlank() }
            ?.let { return DebridDeviceAuthorizationTokenResult.Authorized(it) }
        return when (envelope?.error?.code) {
            "PIN_EXPIRED", "PIN_INVALID" -> DebridDeviceAuthorizationTokenResult.Expired
            else -> DebridDeviceAuthorizationTokenResult.Pending
        }
    }

    private fun premiumizeClientIdOrThrow(): String =
        BuildConfig.PREMIUMIZE_CLIENT_ID.trim().takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Premiumize sign-in is missing PREMIUMIZE_CLIENT_ID.")

    private fun torboxDeviceAuthorizationTokenResult(
        response: retrofit2.Response<TorboxEnvelopeDto<TorboxDeviceTokenDto>>
    ): DebridDeviceAuthorizationTokenResult {
        val envelope = response.body()
        val accessToken = envelope
            ?.takeIf { response.isSuccessful && it.success != false }
            ?.data
            ?.accessToken
            ?.takeIf { it.isNotBlank() }
        if (accessToken != null) {
            return DebridDeviceAuthorizationTokenResult.Authorized(accessToken)
        }
        val message = listOfNotNull(envelope?.error, envelope?.detail, response.errorBody()?.string())
            .joinToString(" ")
            .lowercase()
        return when {
            message.contains("pending") ||
                message.contains("not authorized") ||
                message.contains("not been used") ||
                message.contains("not used yet") ||
                message.contains("scan the code") ->
                DebridDeviceAuthorizationTokenResult.Pending
            message.contains("expired") ->
                DebridDeviceAuthorizationTokenResult.Expired
            response.code() == 404 || response.code() == 409 || response.code() == 425 ->
                DebridDeviceAuthorizationTokenResult.Pending
            response.code() == 410 ->
                DebridDeviceAuthorizationTokenResult.Expired
            else ->
                DebridDeviceAuthorizationTokenResult.Failed(envelope?.detail ?: envelope?.error)
        }
    }

    private fun premiumizeDeviceAuthorizationTokenResult(
        response: retrofit2.Response<PremiumizeDeviceTokenDto>
    ): DebridDeviceAuthorizationTokenResult {
        val body = response.body()
        body?.accessToken?.takeIf { response.isSuccessful && it.isNotBlank() }?.let { accessToken ->
            return DebridDeviceAuthorizationTokenResult.Authorized(accessToken)
        }
        return when (body?.error?.lowercase()) {
            "authorization_pending", "slow_down" -> DebridDeviceAuthorizationTokenResult.Pending
            "invalid_grant", "expired_token" -> DebridDeviceAuthorizationTokenResult.Expired
            "access_denied" -> DebridDeviceAuthorizationTokenResult.Failed(body.errorDescription)
            else -> {
                if (response.code() == 400 && body?.error.isNullOrBlank()) {
                    DebridDeviceAuthorizationTokenResult.Pending
                } else {
                    DebridDeviceAuthorizationTokenResult.Failed(body?.errorDescription ?: body?.error ?: response.errorBody()?.string())
                }
            }
        }
    }

    private companion object {
        const val ALL_DEBRID_PIN_URL = "https://alldebrid.com/pin/"
    }
}

internal fun premiumizeAccountAccepted(response: retrofit2.Response<PremiumizeAccountInfoDto>): Boolean {
    val body = response.body() ?: return false
    return response.isSuccessful && !body.status.equals("error", ignoreCase = true)
}
