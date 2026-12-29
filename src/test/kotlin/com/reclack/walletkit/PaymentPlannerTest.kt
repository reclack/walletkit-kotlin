package com.reclack.walletkit

import com.reclack.walletkit.chain.Abi
import com.reclack.walletkit.chain.PaymentPlanner
import com.reclack.walletkit.chain.Selectors
import com.reclack.walletkit.model.Checkout
import com.reclack.walletkit.model.CheckoutNetwork
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

class PaymentPlannerTest {
    private val usdc = "0x833589fcd6edb6e08f4c7c32d4f71b54bda02913"
    private val merchant = "0x2222222222222222222222222222222222222222"
    private val manager = "0x3333333333333333333333333333333333333333"

    private fun network(contract: String = "") = CheckoutNetwork(
        network = "base",
        chainId = 8453,
        tokenAddress = usdc,
        recipient = merchant,
        amountAtomic = "25000000",
        contractAddress = contract,
    )

    private fun checkout(rail: String, periods: Int = 0) = Checkout(
        reference = "chk_1",
        amount = "25.00",
        amountAtomic = "25000000",
        currency = "USDC",
        rail = rail,
        intervalSeconds = 2_592_000,
        approvalPeriods = periods,
    )

    /** A one-off is one prompt against the token, and nothing else. */
    @Test
    fun `a transfer is one action`() {
        val plan = PaymentPlanner().plan(
            checkout("transfer"), network(), BigInteger.ZERO,
        )

        assertEquals(1, plan.actions.size)
        assertEquals("payment", plan.actions[0].kind)
        assertEquals(usdc, plan.actions[0].to)
        assertTrue(plan.actions[0].data.startsWith(Selectors.TRANSFER))
    }

    /** Bounded, never unlimited: the whole point of the approval step. */
    @Test
    fun `a subscription approves exactly what it needs`() {
        val plan = PaymentPlanner().plan(
            checkout("subscription", periods = 3),
            network(manager),
            BigInteger.ZERO,
        )

        assertEquals(2, plan.actions.size)
        assertEquals("approval", plan.actions[0].kind)
        // 25000000 × 3 = 75000000, which is 0x47868c0.
        assertTrue(plan.actions[0].data.endsWith("47868c0"))
        assertTrue(plan.actions[1].data.startsWith(Selectors.SUBSCRIBE_AND_PAY))
    }

    /** An allowance that already covers it must not prompt again. */
    @Test
    fun `an allowance that covers it skips the approval`() {
        val plan = PaymentPlanner().plan(
            checkout("subscription", periods = 3),
            network(manager),
            BigInteger.valueOf(75_000_000),
        )

        assertEquals(1, plan.actions.size)
        assertEquals("payment", plan.actions[0].kind)
    }

    /** The relayed rail is refused rather than paid another way: the
     * merchant's fee comes out of that signature's terms. */
    @Test
    fun `the relayed rail is refused`() {
        assertThrows(WalletKitException::class.java) {
            PaymentPlanner().plan(checkout("once"), network(), BigInteger.ZERO)
        }
    }

    /** The calldata has to match the hosted checkout byte for byte. */
    @Test
    fun `encoding matches the contract`() {
        assertTrue(Abi.word(BigInteger.valueOf(255)).endsWith("ff"))
        assertEquals(64, Abi.addressWord(usdc).length)
        assertTrue(Abi.bytes32("0xabcd").startsWith("abcd"))
        assertTrue(Abi.externalRef("chk_1").startsWith("63686b5f31"))
    }
}
