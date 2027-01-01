package com.reclack.walletkit

import com.reclack.walletkit.store.InMemorySessionStore
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/**
 * What goes up with a challenge request.
 *
 * The engine decides which signature scheme to verify from these fields, so a
 * wrong one is not a cosmetic difference: it is a signature checked the wrong
 * way, which fails for a wallet that did nothing wrong.
 */
class ChallengeTest {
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

    private fun client() = ReclackClient(
        baseUrl = server.url("/").toString().trimEnd('/'),
        store = InMemorySessionStore(),
    )

    private fun enqueueChallenge() {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "application/json")
                .body(
                    """{"message":"sign this","nonce":"n1",
                       "expires_at":"2026-12-31T00:00:00Z"}"""
                )
                .build()
        )
    }

    private fun sentBody(): Map<String, String?> {
        val raw = server.takeRequest().body?.utf8() ?: ""
        return Json.parseToJsonElement(raw).jsonObject
            .mapValues { it.value.jsonPrimitive.content }
    }

    @Test
    fun `an evm challenge carries the family and the numeric id`() = runTest {
        enqueueChallenge()
        client().challenge(
            address = "0xabc", chainId = 8453, family = ChainFamily.EVM
        )

        val body = sentBody()
        assertEquals("0xabc", body["address"])
        assertEquals("evm", body["chain_family"])
        assertEquals("8453", body["chain_id"])
        // CAIP-2 belongs to Solana here: sending both would let the two
        // disagree, and nothing says which the engine should believe.
        assertNull(body["chain"])
    }

    @Test
    fun `a solana challenge carries the cluster and no numeric id`() = runTest {
        enqueueChallenge()
        client().challenge(
            address = "So11", family = ChainFamily.SVM, chain = "solana:mainnet"
        )

        val body = sentBody()
        assertEquals("svm", body["chain_family"])
        assertEquals("solana:mainnet", body["chain"])
        assertNull(body["chain_id"])
    }

    /** Sent on every challenge, so the engine never has to infer the address
     * shape from the address. */
    @Test
    fun `the family is sent even when nothing else is known`() = runTest {
        enqueueChallenge()
        client().challenge(address = "0xabc")

        val body = sentBody()
        assertEquals("evm", body["chain_family"])
        assertNull(body["chain_id"])
        assertNull(body["chain"])
    }

    /** A number on a chain that has no numbers is a number the engine would
     * have to ignore or trust. Neither is better than leaving it out. */
    @Test
    fun `a numeric id offered for solana is left out`() = runTest {
        enqueueChallenge()
        client().challenge(
            address = "So11",
            chainId = 8453,
            family = ChainFamily.SVM,
            chain = "solana:mainnet",
        )

        assertNull(sentBody()["chain_id"])
    }
}
