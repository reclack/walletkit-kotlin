package com.reclack.walletkit.chain

import com.reclack.walletkit.WalletKitException
import com.reclack.walletkit.WalletKitReason
import com.reclack.walletkit.model.Checkout
import com.reclack.walletkit.model.CheckoutNetwork
import java.math.BigInteger

/** One thing the payer's wallet is asked to do. */
data class WalletAction(
    /** `approval` or `payment`, so a screen can say which prompt is which. */
    val kind: String,
    val to: String,
    val data: String,
    /** What to tell the person this prompt is for. */
    val describe: String,
)

/** The calldata a checkout turns into, worked out before anything is
 * signed. */
data class PaymentPlan(
    val actions: List<WalletAction>,
    val network: CheckoutNetwork,
)

/** Turns a checkout into wallet actions.
 *
 * Mirrors the hosted checkout exactly: same selectors, same argument order,
 * same bounded approval. The two must agree, because they authorize the same
 * contract against the same terms. */
class PaymentPlanner {
    /** Plans the transfer and subscription rails.
     *
     * [allowance] is what the manager may already pull, read from the chain
     * before calling: an approval that is already enough is not asked for
     * again. */
    fun plan(
        checkout: Checkout,
        network: CheckoutNetwork,
        allowance: BigInteger,
        now: Long = System.currentTimeMillis() / 1000,
    ): PaymentPlan {
        if (!network.isPayable) {
            throw WalletKitException(
                WalletKitReason.UNKNOWN,
                "This payment is missing the details needed to pay it.",
            )
        }

        // The relayed one-off rail signs an EIP-3009 authorization rather
        // than sending a transaction. Refused outright rather than paid some
        // other way: the merchant's fee comes out of that signature's terms.
        if (checkout.rail == "once") {
            throw WalletKitException(
                WalletKitReason.CONTRACT_MISSING,
                "This payment has to be completed in your browser for now.",
            )
        }

        val settled = amount(network.amountAtomic, checkout.amountAtomic)

        if (checkout.rail == "transfer") {
            return PaymentPlan(
                actions = listOf(
                    WalletAction(
                        kind = "payment",
                        to = network.tokenAddress,
                        data = Abi.calldata(
                            Selectors.TRANSFER,
                            listOf(
                                Abi.addressWord(network.recipient),
                                Abi.word(settled),
                            ),
                        ),
                        describe = "Send ${checkout.amount} ${checkout.currency}",
                    )
                ),
                network = network,
            )
        }

        return PaymentPlan(
            actions = subscription(checkout, network, allowance, settled, now),
            network = network,
        )
    }

    private fun subscription(
        checkout: Checkout,
        network: CheckoutNetwork,
        allowance: BigInteger,
        settled: BigInteger,
        now: Long,
    ): List<WalletAction> {
        if (network.contractAddress.isEmpty()) {
            throw WalletKitException(
                WalletKitReason.UNKNOWN,
                "This subscription cannot be set up on ${network.network} yet.",
            )
        }

        // Twelve is the fallback and a poor one: twelve of anything is twelve
        // days on a daily price and twelve years on a yearly one, which is
        // why billing sends the figure.
        val periods = if (checkout.approvalPeriods > 0) checkout.approvalPeriods else 12
        val required = settled.multiply(BigInteger.valueOf(periods.toLong()))
        val actions = mutableListOf<WalletAction>()

        // Bounded, never unlimited: an unlimited allowance on a recurring
        // authorization means a contract bug or a stolen key drains the
        // wallet, where a bounded one caps the loss at what was agreed.
        if (allowance < required) {
            actions.add(
                WalletAction(
                    kind = "approval",
                    to = network.tokenAddress,
                    data = Abi.calldata(
                        Selectors.APPROVE,
                        listOf(
                            Abi.addressWord(network.contractAddress),
                            Abi.word(required),
                        ),
                    ),
                    describe = "Allow up to $periods payments",
                )
            )
        }

        // An offset from now, not a timestamp: the term runs from the charge
        // this transaction makes. Zero is the contract's spelling for no end.
        val endAt = if (checkout.termSeconds > 0) now + checkout.termSeconds else 0L
        val metered = checkout.mode == "metered"
        val feeTo =
            if (network.feeBps == 0L && network.feeRecipient.isEmpty()) NO_FEE_RECIPIENT
            else network.feeRecipient

        actions.add(
            WalletAction(
                kind = "payment",
                to = network.contractAddress,
                data = Abi.calldata(
                    Selectors.SUBSCRIBE_AND_PAY,
                    listOf(
                        Abi.addressWord(network.recipient),
                        Abi.word(settled),
                        Abi.word(checkout.intervalSeconds),
                        Abi.word(endAt),
                        Abi.word(if (metered) ChargeMode.METERED else ChargeMode.FIXED),
                        // Fixed must equal the amount; metered may be less.
                        Abi.word(if (metered) BigInteger.ZERO else settled),
                        Abi.word(network.feeBps),
                        Abi.addressWord(feeTo),
                        Abi.externalRef(checkout.reference),
                    ),
                ),
                describe = "Subscribe and pay ${checkout.amount} ${checkout.currency}",
            )
        )

        return actions
    }

    private fun amount(chainAmount: String, fallback: String): BigInteger {
        val raw = chainAmount.ifEmpty { fallback }
        val parsed = raw.toBigIntegerOrNull()
        if (parsed == null || parsed <= BigInteger.ZERO) {
            throw WalletKitException(
                WalletKitReason.UNKNOWN,
                "This payment has no amount to charge.",
            )
        }
        return parsed
    }

    private fun String.toBigIntegerOrNull(): BigInteger? =
        runCatching { BigInteger(this) }.getOrNull()
}
