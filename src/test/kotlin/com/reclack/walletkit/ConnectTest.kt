package com.reclack.walletkit

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

/** A wallet that answers from a script, so the connect surface can be
 * exercised without a device or a wallet app. */
private class FakeConnector(
    private val balance: String? = null,
    private val rejects: Boolean = false,
) : WalletConnector {
    override val address: String? = "0xabc"
    override val chain: String? = "eip155:8453"
    override val name: String = "Test Wallet"

    override suspend fun connect(): WalletConnection {
        if (rejects) {
            throw WalletKitException(
                WalletKitReason.WALLET_REJECTED,
                "The person closed the sheet.",
            )
        }
        return WalletConnection("0xabc", "eip155:8453", "Test Wallet")
    }

    override suspend fun disconnect() {}

    override suspend fun signPersonalMessage(message: String): String = "0xsig"

    override suspend fun ethCall(to: String, data: String): String =
        balance ?: throw WalletKitException(
            WalletKitReason.UNAVAILABLE,
            "No node.",
        )
}

class ConnectTest {
    @Test
    fun `a family knows its namespace`() {
        assertEquals("eip155", ChainFamily.EVM.namespace)
        assertEquals("solana", ChainFamily.SVM.namespace)
    }

    /** Asking for a balance with nothing to read reads nothing, rather than
     * reporting an empty wallet. */
    @Test
    fun `balance without an asset is not wanted`() {
        val bare = ConnectRequest(
            intent = listOf(ConnectIntent.ADDRESS, ConnectIntent.BALANCE),
        )
        assertTrue(!bare.wantsBalance)
    }

    @Test
    fun `a balance is read for each asset asked for`() = runTest {
        val wallet = FakeConnector(
            balance = "0x00000000000000000000000000000000000000000000000000000000017d7840"
        )
        val result = wallet.open(
            ConnectRequest(
                intent = listOf(ConnectIntent.ADDRESS, ConnectIntent.BALANCE),
                assets = listOf(
                    ConnectAsset(chainId = 8453, token = "0xusdc", decimals = 6),
                ),
            )
        )

        assertEquals("0xabc", result?.address)
        assertEquals(BigInteger.valueOf(25_000_000), result?.balances?.first()?.amount)
    }

    /** One unreachable node is not a failed connection, and an unread asset
     * must not come back as zero. */
    @Test
    fun `an asset that does not answer is absent, not zero`() = runTest {
        val result = FakeConnector().open(
            ConnectRequest(
                intent = listOf(ConnectIntent.BALANCE),
                assets = listOf(
                    ConnectAsset(chainId = 8453, token = "0xusdc", decimals = 6),
                ),
            )
        )

        assertEquals("0xabc", result?.address)
        assertTrue(result?.balances?.isEmpty() == true)
    }

    /** Closing the sheet is a choice, not a fault. */
    @Test
    fun `a rejection is a cancel, not an error`() = runTest {
        var cancelled = false
        var errored: String? = null

        val result = FakeConnector(rejects = true).open(
            onCancel = { cancelled = true },
            onError = { errored = it },
        )

        assertNull(result)
        assertTrue(cancelled)
        assertNull(errored)
    }
}
