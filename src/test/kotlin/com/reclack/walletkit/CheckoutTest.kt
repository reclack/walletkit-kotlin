package com.reclack.walletkit

import com.reclack.walletkit.checkout.CheckoutApi
import com.reclack.walletkit.model.CheckoutParams
import com.reclack.walletkit.store.InMemorySessionStore
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CheckoutTest {
    private fun api(publicKey: String? = null) = CheckoutApi(
        client = ReclackClient(
            baseUrl = "https://api.test",
            store = InMemorySessionStore(),
        ),
        origin = "https://pay.test/",
        publicKey = publicKey,
    )

    @Test
    fun `the hosted url carries the theme`() {
        assertEquals("https://pay.test/chk_1", api().url("chk_1"))
        assertEquals(
            "https://pay.test/chk_1?theme=dark",
            api().url("chk_1", WalletKitTheme(mode = ThemeMode.DARK)),
        )
    }

    /** An app bundle is public, so this must fail before a request leaves. */
    @Test
    fun `initialize without a key is refused`() = runTest {
        val failure = assertThrows(WalletKitException::class.java) {
            kotlinx.coroutines.runBlocking {
                api().initialize(CheckoutParams(amount = "20.00"))
            }
        }
        assertEquals(WalletKitReason.INVALID_REQUEST, failure.reason)
    }

    /** A secret key in an app bundle is a secret key in everybody's hands. */
    @Test
    fun `a secret key is refused at construction`() {
        assertThrows(IllegalArgumentException::class.java) {
            Reclack(publicKey = "sk_live_abc")
        }
    }
}
