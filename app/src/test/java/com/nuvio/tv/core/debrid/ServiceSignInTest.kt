package com.nuvio.tv.core.debrid

import android.content.Context
import android.content.SharedPreferences
import com.nuvio.tv.data.remote.api.AllDebridApi
import com.nuvio.tv.data.remote.api.DeepbridApi
import com.nuvio.tv.data.remote.api.PremiumizeApi
import com.nuvio.tv.data.remote.api.RealDebridApi
import com.nuvio.tv.data.remote.api.TorboxApi
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Signing in to each service against the answers its guide gives; none of these were tried with a real account. */
class ServiceSignInTest {
    @get:Rule
    val replies = DebridReplies()

    private val signIn by lazy {
        val editor = mockk<SharedPreferences.Editor>(relaxed = true)
        every { editor.putString(any(), any()) } returns editor
        every { editor.putLong(any(), any()) } returns editor
        val prefs = mockk<SharedPreferences> {
            every { edit() } returns editor
            every { getString(any(), any()) } returns null
            every { getLong(any(), any()) } returns 0L
        }
        val context = mockk<Context> { every { getSharedPreferences(any(), any()) } returns prefs }
        val realDebrid = replies.api("https://api.real-debrid.com/rest/1.0/", RealDebridApi::class.java)
        DebridSignIn(
            replies.api("https://api.torbox.app/", TorboxApi::class.java),
            replies.api("https://www.premiumize.me/", PremiumizeApi::class.java),
            realDebrid,
            RealDebridAuth(context, realDebrid),
            replies.api("https://api.alldebrid.com/", AllDebridApi::class.java),
            replies.api("https://www.deepbrid.com/api/v1/", DeepbridApi::class.java)
        )
    }

    private fun check(id: String) = runBlocking { signIn.checkAccount(id, "key") }

    @Test
    fun `TorBox shows a code, waits, and signs in`() = runBlocking {
        replies.on("GET /v1/api/user/auth/device/start", """{"success":true,"data":{"device_code":"dev","code":"ABCD12","verification_url":"https://torbox.app/device","friendly_verification_url":"https://tor.box/link","interval":5,"expires_at":"2026-12-25T06:00:00Z"}}""")
        val session = signIn.startDeviceAuthorization(DebridProviders.TORBOX_ID)!!
        assertEquals("ABCD12", session.userCode)

        replies.on(
            "POST /v1/api/user/auth/device/token",
            reply(400, """{"success":false,"error":"BAD_REQUEST","detail":"Device code has not been used yet."}"""),
            reply(400, """{"success":false,"error":"BAD_REQUEST","detail":"Device code expired."}"""),
            reply(200, """{"success":true,"data":{"access_token":"token"}}""")
        )
        assertEquals(DebridDeviceAuthorizationTokenResult.Pending, signIn.redeemDeviceAuthorization(DebridProviders.TORBOX_ID, "dev"))
        assertEquals(DebridDeviceAuthorizationTokenResult.Expired, signIn.redeemDeviceAuthorization(DebridProviders.TORBOX_ID, "dev"))
        assertEquals(DebridDeviceAuthorizationTokenResult.Authorized("token"), signIn.redeemDeviceAuthorization(DebridProviders.TORBOX_ID, "dev"))
    }

    @Test
    fun `Real-Debrid shows a code, waits, and signs in`() = runBlocking {
        replies.on("GET /oauth/v2/device/code", """{"device_code":"dev","user_code":"WXYZ","interval":5,"expires_in":1800,"verification_url":"https://real-debrid.com/device","direct_verification_url":"https://real-debrid.com/authorize?x=1"}""")
        assertEquals("WXYZ", signIn.startDeviceAuthorization(DebridProviders.REAL_DEBRID_ID)!!.userCode)

        replies.on(
            "GET /oauth/v2/device/credentials",
            reply(403, """{"error":null,"error_code":null}"""),
            reply(200, """{"client_id":"id","client_secret":"secret"}""")
        )
        replies.on("POST /oauth/v2/token", """{"access_token":"a","expires_in":86400,"token_type":"Bearer","refresh_token":"r"}""")
        assertEquals(DebridDeviceAuthorizationTokenResult.Pending, signIn.redeemDeviceAuthorization(DebridProviders.REAL_DEBRID_ID, "dev"))
        val signedIn = signIn.redeemDeviceAuthorization(DebridProviders.REAL_DEBRID_ID, "dev")
        assertTrue(signedIn is DebridDeviceAuthorizationTokenResult.Authorized)
    }

    @Test
    fun `AllDebrid shows a code, waits, and signs in`() = runBlocking {
        replies.on("GET /v4.1/pin/get", """{"status":"success","data":{"pin":"ABCD","check":"c","expires_in":600,"user_url":"https://alldebrid.com/pin/?pin=ABCD","base_url":"https://alldebrid.com/pin/"}}""")
        val session = signIn.startDeviceAuthorization(DebridProviders.ALL_DEBRID_ID)!!
        replies.on(
            "POST /v4/pin/check",
            """{"status":"success","data":{"activated":false,"expires_in":500}}""",
            """{"status":"error","error":{"code":"PIN_EXPIRED","message":"The pin is expired"}}""",
            """{"status":"success","data":{"activated":true,"apikey":"key"}}"""
        )
        assertEquals(DebridDeviceAuthorizationTokenResult.Pending, signIn.redeemDeviceAuthorization(DebridProviders.ALL_DEBRID_ID, session.deviceCode))
        assertEquals(DebridDeviceAuthorizationTokenResult.Expired, signIn.redeemDeviceAuthorization(DebridProviders.ALL_DEBRID_ID, session.deviceCode))
        assertEquals(DebridDeviceAuthorizationTokenResult.Authorized("key"), signIn.redeemDeviceAuthorization(DebridProviders.ALL_DEBRID_ID, session.deviceCode))
    }

    private class Service(val id: String, val call: String, val paid: String, val free: String, val refused: okhttp3.mockwebserver.MockResponse)

    private val services = listOf(
        Service(DebridProviders.TORBOX_ID, "GET /v1/api/user/me", """{"success":true,"data":{"plan":2}}""", """{"success":true,"data":{"plan":0}}""", reply(403, """{"success":false,"error":"BAD_TOKEN"}""")),
        Service(DebridProviders.REAL_DEBRID_ID, "GET /rest/1.0/user", """{"type":"premium","premium":864000}""", """{"type":"free","premium":0}""", reply(401, """{"error":"bad_token","error_code":8}""")),
        Service(DebridProviders.PREMIUMIZE_ID, "GET /api/account/info", """{"status":"success","premium_until":4102444800}""", """{"status":"success","premium_until":1400000000}""", reply(200, """{"status":"error","message":"Not logged in."}""")),
        Service(DebridProviders.ALL_DEBRID_ID, "GET /v4/user", """{"status":"success","data":{"user":{"isPremium":true}}}""", """{"status":"success","data":{"user":{"isPremium":false,"isTrial":false}}}""", reply(200, """{"status":"error","error":{"code":"AUTH_BAD_APIKEY"}}""")),
        Service(DebridProviders.DEEPBRID_ID, "GET /api/v1/user", """{"username":"x","type":"premium"}""", """{"username":"x","type":"free"}""", reply(401, """{"error":401,"message":"Invalid key"}"""))
    )

    @Test
    fun `every service tells a paid, a free, a refused and a silent account apart`() {
        for (service in services) {
            replies.on(service.call, service.paid)
            assertEquals(service.id, DebridAccountCheck.OK, check(service.id))
            replies.on(service.call, service.free)
            assertEquals(service.id, DebridAccountCheck.NO_PAID_PLAN, check(service.id))
            replies.on(service.call, service.refused)
            assertEquals(service.id, DebridAccountCheck.REFUSED, check(service.id))
            replies.on(service.call, reply(503, "busy"))
            assertEquals(service.id, DebridAccountCheck.UNREACHABLE, check(service.id))
        }
    }

    @Test
    fun `an AllDebrid trial counts as paid`() {
        replies.on("GET /v4/user", """{"status":"success","data":{"user":{"isPremium":false,"isTrial":true}}}""")
        assertEquals(DebridAccountCheck.OK, check(DebridProviders.ALL_DEBRID_ID))
    }
}
