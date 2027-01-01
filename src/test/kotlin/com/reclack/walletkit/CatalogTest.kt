package com.reclack.walletkit

import com.reclack.walletkit.store.InMemorySessionStore
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CatalogTest {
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

    private fun json(body: String, code: Int = 200) = MockResponse.Builder()
        .code(code)
        .addHeader("Content-Type", "application/json")
        .body(body)
        .build()

    private fun rows(vararg wallets: String) = json(
        """{"data":[{"value":[${wallets.joinToString(",")}]}]}"""
    )

    @Test
    fun `it reads the catalogue off the configuration endpoint`() = runTest {
        server.enqueue(
            rows(
                """{"id":"metamask","name":"MetaMask","transport":"walletconnect",
                   "families":["evm"],"schemes":{"ios":"metamask://","android":"metamask://"},
                   "install_url":"https://metamask.io","icon_url":"https://x/i.png"}"""
            )
        )

        val wallets = WalletCatalog(client()).fetch()
        assertEquals(1, wallets.size)
        assertEquals("MetaMask", wallets[0].name)
        assertEquals(WalletTransport.WALLET_CONNECT, wallets[0].transport)
        assertEquals(listOf(ChainFamily.EVM), wallets[0].families)
        assertEquals("metamask://", wallets[0].scheme)
        assertTrue(wallets[0].reachable)

        val request = server.takeRequest()
        assertEquals("/v1/configurations?name=wallets", request.target)
        // The picker opens before anybody has signed in, so this call cannot
        // need a token.
        assertEquals(null, request.headers["Authorization"])
    }

    /** A wallet that publishes no icon is a row to read, not a row to drop. */
    @Test
    fun `a row missing its optional fields still decodes`() = runTest {
        server.enqueue(
            rows("""{"id":"bare","name":"Bare","transport":"coinbase","families":["evm"]}""")
        )

        val wallets = WalletCatalog(client()).fetch()
        assertEquals(1, wallets.size)
        assertEquals("", wallets[0].iconUrl)
        assertEquals("", wallets[0].installUrl)
        assertEquals("", wallets[0].scheme)
    }

    /** Listed and not offered, which beats a decode that drops it silently. */
    @Test
    fun `a transport this build does not have is not reachable`() = runTest {
        server.enqueue(
            rows("""{"id":"future","name":"Future","transport":"telepathy","families":["evm"]}""")
        )

        val wallets = WalletCatalog(client()).fetch()
        assertEquals(1, wallets.size)
        assertEquals(WalletTransport.UNKNOWN, wallets[0].transport)
        assertFalse(wallets[0].reachable)
    }

    @Test
    fun `a nameless row is dropped`() = runTest {
        server.enqueue(
            rows(
                """{"id":"","name":"","transport":"walletconnect","families":["evm"]}""",
                """{"id":"ok","name":"Fine","transport":"walletconnect","families":["evm"]}""",
            )
        )

        val wallets = WalletCatalog(client()).fetch()
        assertEquals(listOf("Fine"), wallets.map { it.name })
    }

    /** An empty catalogue is a working picker with nothing in it rather than a
     * screen that fails to open. */
    @Test
    fun `a refusal reads as an empty catalogue`() = runTest {
        server.enqueue(json("""{"error":{"code":"nope","message":"no"}}""", code = 500))
        assertEquals(emptyList<CatalogWallet>(), WalletCatalog(client()).fetch())
    }

    @Test
    fun `it answers which family a wallet signs for`() {
        val solana = CatalogWallet(
            id = "phantom",
            name = "Phantom",
            transport = WalletTransport.PHANTOM,
            families = listOf(ChainFamily.SVM),
        )
        assertTrue(solana.signs(ChainFamily.SVM))
        assertFalse(solana.signs(ChainFamily.EVM))
    }
}
