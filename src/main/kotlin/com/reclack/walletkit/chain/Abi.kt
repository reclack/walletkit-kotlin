package com.reclack.walletkit.chain

import com.reclack.walletkit.WalletKitException
import com.reclack.walletkit.WalletKitReason
import java.math.BigInteger

/** Minimal ABI encoding: the four calls Reclack's payment path makes.
 *
 * A port of the web SDK's `abi.ts`, byte for byte. The hosted checkout and
 * this library must produce identical calldata, because they authorize the
 * same contract against the same terms. */
object Abi {
    /** A left-padded 32-byte word. */
    fun word(value: BigInteger): String {
        if (value.signum() < 0) {
            throw WalletKitException(
                WalletKitReason.UNKNOWN,
                "negative values are not encodable here",
            )
        }
        val hex = value.toString(16)
        if (hex.length > 64) {
            throw WalletKitException(
                WalletKitReason.UNKNOWN,
                "value does not fit in a 32-byte word",
            )
        }
        return hex.padStart(64, '0')
    }

    fun word(value: Long): String = word(BigInteger.valueOf(value))

    /** An address as a word, refusing anything that is not one. */
    fun addressWord(address: String): String {
        val bare = address.removePrefix("0x")
        if (bare.length != 40 || !bare.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) {
            throw WalletKitException(
                WalletKitReason.UNKNOWN,
                "invalid address: $address",
            )
        }
        return bare.lowercase().padStart(64, '0')
    }

    /** A bytes32 value, right-padded: the one argument that is not
     * left-aligned. */
    fun bytes32(hex: String): String =
        hex.removePrefix("0x").lowercase().take(64).padEnd(64, '0')

    /** Concatenates a selector and its already-encoded words. */
    fun calldata(selector: String, words: List<String>): String =
        selector + words.joinToString("")

    /** A checkout reference as bytes32, the way the hosted checkout spells
     * it: the ASCII of the reference, right-padded. */
    fun externalRef(reference: String): String = bytes32(
        reference.take(32).toByteArray(Charsets.US_ASCII)
            .joinToString("") { "%02x".format(it) }
    )
}

/** The selectors the payment path uses. */
object Selectors {
    /** transfer(address,uint256) */
    const val TRANSFER = "0xa9059cbb"
    /** approve(address,uint256) */
    const val APPROVE = "0x095ea7b3"
    /** allowance(address,address) */
    const val ALLOWANCE = "0xdd62ed3e"
    /** balanceOf(address) */
    const val BALANCE_OF = "0x70a08231"
    /** subscribeAndPay(address,uint128,uint32,uint48,uint8,uint128,uint16,address,bytes32) */
    const val SUBSCRIBE_AND_PAY = "0xac76a733"
}

/** The contract's Mode enum. */
object ChargeMode {
    const val FIXED = 0L
    const val METERED = 1L
}

/** Where a fee goes when there is no fee: the contract refuses a zero
 * address with a non-zero rate, so this is what a zero rate uses. */
const val NO_FEE_RECIPIENT = "0x0000000000000000000000000000000000000001"
