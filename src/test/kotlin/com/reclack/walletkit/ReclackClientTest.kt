package com.reclack.walletkit

import com.reclack.walletkit.model.Tokens
import com.reclack.walletkit.store.InMemorySessionStore
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger

class ReclackClientTest {
    private lateinit var server: MockWebServer

    @Before
    fun start() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun stop() {
        server.close()
    }

    private fun client(store: InMemorySessionStore) =
        ReclackClient(baseUrl = server.url("/").toString().trimEnd('/'), store = store)

    private fun tokenBody(access: String, refresh: String) = """
        {"access_token":"$access","refresh_token":"$refresh",
         "expires_at":"${Instant.now().plusSeconds(900)}"}
    """.trimIndent()

    private fun expiredTokens() = Tokens(
        accessToken = "stale",
        refreshToken = "refresh-1",
        expiresAt = Instant.now().minusSeconds(60).toString(),
    )

    private val accountJson = """
        {"account":{"id":"acc_1","name":"","email":"","created_at":"2026-12-28T00:00:00Z"},
         "wallets":[],"preferences":{},"active_wallet":""}
    """.trimIndent()

    private fun json(body: String, code: Int = 200) = MockResponse.Builder()
        .code(code)
        .addHeader("Content-Type", "application/json")
        .body(body)
        .build()

    @Test
    fun `a verified signature stores the session`() = runTest {
        server.enqueue(
            json(
                """
                {"account":{"id":"acc_1","name":"","email":"","created_at":"2026-12-28T00:00:00Z"},
                 "wallet":{"id":"wlt_1","address":"0xabc","chain_family":"evm","label":"",
                           "connector":"MetaMask","verified_at":"2026-12-28T00:00:00Z"},
                 "tokens":${tokenBody("access-1", "refresh-1")},
                 "new_account":true}
                """.trimIndent()
            )
        )

        val store = InMemorySessionStore()
        val result = client(store).verify(
            address = "0xabc",
            message = "client.test wants you to sign in",
            signature = "0xsig",
            connector = "MetaMask",
        )

        assertTrue(result.isNewAccount)
        assertEquals("acc_1", result.account.id)
        assertEquals("refresh-1", store.read()?.refreshToken)
    }

    @Test
    fun `a 401 refreshes once and retries the call`() = runTest {
        val meCalls = AtomicInteger()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.url.encodedPath == "/v1/auth/refresh") {
                    return json(tokenBody("access-2", "refresh-2"))
                }
                return if (meCalls.incrementAndGet() == 1) {
                    json("""{"error":{"code":"session_expired","message":"expired"}}""", 401)
                } else {
                    json(accountJson)
                }
            }
        }

        val store = InMemorySessionStore(expiredTokens())
        val snapshot = client(store).me()

        assertEquals("acc_1", snapshot.account.id)
        assertEquals("the call is retried exactly once", 2, meCalls.get())
        assertEquals("access-2", store.read()?.accessToken)
    }

    @Test
    fun `a replayed refresh token signs out and reports why`() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = json(
                """{"error":{"code":"session_replayed","message":"This session was signed out."}}""",
                401,
            )
        }

        val store = InMemorySessionStore(expiredTokens())
        val client = client(store)
        var reported: WalletKitException? = null
        client.onSignedOut = { reported = it }

        runCatching { client.me() }

        assertEquals(WalletKitReason.SESSION_REPLAYED, reported?.reason)
        assertNull("the dead session is dropped", store.read())
    }

    @Test
    fun `two expired calls refresh once between them`() = runTest {
        val refreshes = AtomicInteger()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.url.encodedPath == "/v1/auth/refresh") {
                    refreshes.incrementAndGet()
                    return json(tokenBody("access-2", "refresh-2"))
                }
                return json("""{"data":[]}""")
            }
        }

        val client = client(InMemorySessionStore(expiredTokens()))
        listOf(
            async { client.wallets() },
            async { client.sessions() },
        ).awaitAll()

        assertEquals(
            "a second refresh would present a spent token and revoke the family",
            1,
            refreshes.get(),
        )
    }

    @Test
    fun `an unknown refusal is still classified`() {
        assertEquals(
            WalletKitReason.RATE_LIMITED,
            WalletKitException.reasonFor(null, 429),
        )
        assertEquals(
            WalletKitReason.UNAVAILABLE,
            WalletKitException.reasonFor(null, 503),
        )
        assertEquals(
            WalletKitReason.CHALLENGE_EXPIRED,
            WalletKitException.reasonFor("challenge_expired", 401),
        )
        assertEquals(
            WalletKitReason.UNKNOWN,
            WalletKitException.reasonFor("something_new", 400),
        )
    }

    @Test
    fun `a token near expiry is not fresh`() {
        val nearly = Tokens(
            accessToken = "a",
            refreshToken = "b",
            expiresAt = Instant.now().plusSeconds(5).toString(),
        )
        assertTrue(!nearly.isFresh)
    }
}
