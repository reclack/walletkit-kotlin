package com.reclack.walletkit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The ordering and the split, which are the part worth being sure about.
 * None of this needs a screen, which is why it is not in the composable. */
class WalletPickerModelTest {
    private fun wallet(
        id: String,
        name: String = id.replaceFirstChar { it.uppercase() },
        transport: WalletTransport = WalletTransport.WALLET_CONNECT,
        families: List<ChainFamily> = listOf(ChainFamily.EVM),
        installUrl: String = "",
    ) = CatalogWallet(
        id = id,
        name = name,
        transport = transport,
        families = families,
        installUrl = installUrl,
    )

    @Test
    fun `it keeps only the family asked for`() {
        val model = WalletPickerModel(
            source = listOf(
                wallet("metamask"),
                wallet("phantom", families = listOf(ChainFamily.SVM)),
            ),
            family = ChainFamily.SVM,
        )
        assertEquals(listOf("phantom"), model.wallets.map { it.id })
    }

    @Test
    fun `no family asked for keeps everything`() {
        val model = WalletPickerModel(
            source = listOf(
                wallet("metamask"),
                wallet("phantom", families = listOf(ChainFamily.SVM)),
            )
        )
        assertEquals(2, model.wallets.size)
    }

    /** Somebody holding a wallet should not scroll past five they do not. */
    @Test
    fun `installed wallets come first, then the rest alphabetically`() {
        val model = WalletPickerModel(
            source = listOf(
                wallet("alpha", "Alpha"),
                wallet("zeta", "Zeta"),
                wallet("mid", "Mid"),
            ),
            installed = setOf("zeta"),
        )
        assertEquals(listOf("Zeta", "Alpha", "Mid"), model.wallets.map { it.name })
    }

    @Test
    fun `it shows five and counts the rest`() {
        val model = WalletPickerModel(
            source = (1..9).map { wallet("w$it", "Wallet $it") }
        )
        assertEquals(5, model.top.size)
        assertEquals(4, model.rest)
    }

    @Test
    fun `fewer than five opens no door`() {
        val model = WalletPickerModel(source = (1..3).map { wallet("w$it") })
        assertEquals(3, model.top.size)
        assertEquals(0, model.rest)
    }

    @Test
    fun `search ignores case and surrounding space`() {
        val model = WalletPickerModel(
            source = listOf(wallet("metamask", "MetaMask"), wallet("rainbow", "Rainbow"))
        )
        assertEquals(listOf("MetaMask"), model.matching("  metaMASK ").map { it.name })
        assertEquals(listOf("Rainbow"), model.matching("rain").map { it.name })
    }

    @Test
    fun `an empty search shows everything`() {
        val model = WalletPickerModel(source = listOf(wallet("a"), wallet("b")))
        assertEquals(2, model.matching("   ").size)
    }

    /** An installed wallet is connected to, never sent to the store: the
     * person already has it, and a trip to the store is a dead end. */
    @Test
    fun `an installed wallet connects even when it has an install link`() {
        val metamask = wallet("metamask", installUrl = "https://metamask.io")
        val model = WalletPickerModel(
            source = listOf(metamask), installed = setOf("metamask")
        )
        assertEquals(
            WalletPickerModel.Choice.Connect(metamask), model.choice(metamask)
        )
    }

    @Test
    fun `a wallet that is not installed is sent to the store`() {
        val metamask = wallet("metamask", installUrl = "https://metamask.io")
        val model = WalletPickerModel(source = listOf(metamask))
        assertEquals(
            WalletPickerModel.Choice.Install("https://metamask.io"),
            model.choice(metamask),
        )
    }

    /** Nowhere to send anybody, so try it: detection is best effort, and a
     * wallet we failed to detect must still be reachable. */
    @Test
    fun `a wallet with nowhere to send anybody is still connected to`() {
        val bare = wallet("bare")
        val model = WalletPickerModel(source = listOf(bare))
        assertEquals(WalletPickerModel.Choice.Connect(bare), model.choice(bare))
    }

    @Test
    fun `a transport this build does not have is drawn and dead`() {
        val future = wallet(
            "future",
            transport = WalletTransport.UNKNOWN,
            installUrl = "https://example.com",
        )
        val model = WalletPickerModel(source = listOf(future))
        assertEquals(WalletPickerModel.Choice.None, model.choice(future))
        assertFalse(future.reachable)
    }

    @Test
    fun `it reports which wallets are installed`() {
        val metamask = wallet("metamask")
        val model = WalletPickerModel(
            source = listOf(metamask), installed = setOf("metamask")
        )
        assertTrue(model.isInstalled(metamask))
        assertFalse(model.isInstalled(wallet("other")))
    }
}
