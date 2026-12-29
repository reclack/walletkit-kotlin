package com.reclack.walletkit.chain

import com.reclack.walletkit.ReclackClient
import com.reclack.walletkit.WalletConnector
import com.reclack.walletkit.WalletKitException
import com.reclack.walletkit.WalletKitReason
import com.reclack.walletkit.model.Checkout
import com.reclack.walletkit.model.CheckoutNetwork
import com.reclack.walletkit.model.Confirmation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.math.BigInteger

/** Where a payment has got to. */
enum class PaymentStage {
    CHECKING,
    APPROVING,
    WAITING_FOR_APPROVAL,
    SIGNING,
    SUBMITTED,
    CONFIRMING,
    /** Reclack says the merchant has been paid. */
    SETTLED,
}

/** One step of progress, for a screen to narrate. */
data class PaymentProgress(
    val stage: PaymentStage,
    val txHash: String? = null,
    val confirmation: Confirmation? = null,
)

/** Runs a payment: approve if needed, sign, hand the hash to Reclack, and
 * keep asking until it says the chain agrees.
 *
 * The order is the hosted checkout's, because the two sign the same terms
 * against the same contract. */
class PaymentRunner(
    private val connector: WalletConnector,
    private val client: ReclackClient,
    private val planner: PaymentPlanner = PaymentPlanner(),
    private val pollMillis: Long = 3_000,
    private val deadlineMillis: Long = 180_000,
) {
    /** Pays a checkout, reporting each step as it happens.
     *
     * The last value is only [PaymentStage.SETTLED] when Reclack says so. A
     * submitted transaction is never reported as a payment. */
    fun pay(
        checkout: Checkout,
        network: CheckoutNetwork,
        payer: String,
    ): Flow<PaymentProgress> = flow {
        emit(PaymentProgress(PaymentStage.CHECKING))

        var allowance = BigInteger.ZERO
        if (checkout.isSubscription && network.contractAddress.isNotEmpty()) {
            allowance = readAllowance(
                token = network.tokenAddress,
                owner = payer,
                spender = network.contractAddress,
            )
        }

        val plan = planner.plan(checkout, network, allowance)

        var paymentHash: String? = null
        for (action in plan.actions) {
            val approval = action.kind == "approval"
            emit(
                PaymentProgress(
                    if (approval) PaymentStage.APPROVING else PaymentStage.SIGNING
                )
            )

            val hash = connector.sendTransaction(action.to, action.data, null)

            if (approval) {
                // Waited for, not assumed: subscribing against an allowance
                // that has not landed reverts, and the person sees a failure
                // they did nothing to cause.
                emit(PaymentProgress(PaymentStage.WAITING_FOR_APPROVAL, hash))
                if (!mined(hash)) {
                    throw WalletKitException(
                        WalletKitReason.WALLET_REJECTED,
                        "The approval did not go through. Nothing was charged.",
                    )
                }
                continue
            }

            emit(PaymentProgress(PaymentStage.SUBMITTED, hash))
            paymentHash = hash
            if (!mined(hash)) {
                throw WalletKitException(
                    WalletKitReason.UNKNOWN,
                    "The transaction failed onchain. Nothing was charged.",
                )
            }
        }

        val hash = paymentHash ?: throw WalletKitException(
            WalletKitReason.UNKNOWN,
            "This payment had nothing to sign.",
        )

        emit(PaymentProgress(PaymentStage.CONFIRMING, hash))

        val until = System.currentTimeMillis() + deadlineMillis
        while (System.currentTimeMillis() < until) {
            val result = client.confirmCheckout(
                reference = checkout.reference,
                txHash = hash,
                network = network.network,
                wallet = connector.name,
            )
            if (result.settled) {
                emit(PaymentProgress(PaymentStage.SETTLED, hash, result))
                return@flow
            }
            emit(PaymentProgress(PaymentStage.CONFIRMING, hash, result))
            delay(pollMillis)
        }

        // Out of patience, not out of luck: the chain has it, and Reclack
        // will record it. Said that way rather than as a failure.
        throw WalletKitException(
            WalletKitReason.UNKNOWN,
            "Your payment went through, but we are still confirming it. " +
                "It will appear shortly.",
        )
    }

    /** Reads what the manager may already pull from the payer's balance. */
    private suspend fun readAllowance(
        token: String,
        owner: String,
        spender: String,
    ): BigInteger {
        val raw = runCatching {
            connector.ethCall(
                token,
                Abi.calldata(
                    Selectors.ALLOWANCE,
                    listOf(Abi.addressWord(owner), Abi.addressWord(spender)),
                ),
            )
        }.getOrNull() ?: return BigInteger.ZERO

        val hex = raw.removePrefix("0x")
        if (hex.isEmpty()) return BigInteger.ZERO
        return runCatching { BigInteger(hex, 16) }.getOrDefault(BigInteger.ZERO)
    }

    /** Polls for the receipt and reports whether the chain accepted it. */
    private suspend fun mined(hash: String): Boolean {
        val until = System.currentTimeMillis() + deadlineMillis
        while (System.currentTimeMillis() < until) {
            val receipt = runCatching { connector.receipt(hash) }.getOrNull()
            val status = receipt?.get("status")
            if (status != null) {
                // 0x1 succeeded, 0x0 reverted. Anything else is not a yes.
                return status == "0x1" || status == "1"
            }
            delay(pollMillis)
        }
        return false
    }
}
