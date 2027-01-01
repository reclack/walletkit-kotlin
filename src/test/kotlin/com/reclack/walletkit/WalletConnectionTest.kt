package com.reclack.walletkit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WalletConnectionTest {
    private fun connection(
        chain: String,
        family: ChainFamily = ChainFamily.EVM,
        address: String = "0xabc0000000000000000000000000000000000001",
    ) = WalletConnection(
        address = address, chain = chain, connector = "Test", family = family,
    )

    @Test
    fun `an evm chain yields its numeric id`() {
        assertEquals(8453L, connection("eip155:8453").chainId)
        assertEquals(1L, connection("eip155:1").chainId)
    }

    /** Solana names its clusters, and a Long cannot hold one. Asking for a
     * number here must give nothing rather than a plausible wrong number. */
    @Test
    fun `a solana cluster has no numeric id`() {
        assertNull(
            connection("solana:mainnet", family = ChainFamily.SVM).chainId
        )
    }

    @Test
    fun `an unparseable evm reference has no numeric id`() {
        assertNull(connection("eip155:mainnet").chainId)
    }

    @Test
    fun `it shortens an address for display`() {
        assertEquals("0xabc0…0001", connection("eip155:8453").short)
    }

    @Test
    fun `an address too short to shorten is left alone`() {
        assertEquals("0xabc", connection("eip155:8453", address = "0xabc").short)
    }
}
