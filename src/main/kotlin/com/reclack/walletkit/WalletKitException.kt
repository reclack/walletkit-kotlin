package com.reclack.walletkit

/** Why a call failed, as Reclack's own error codes where it has one. */
enum class WalletKitReason {
    /** The sign-in request was never minted, or was already spent. Ask again. */
    CHALLENGE_EXPIRED,

    /** The signature did not recover to the address that claimed it. */
    SIGNATURE_INVALID,

    /** This address already belongs to another account. */
    WALLET_LINKED_ELSEWHERE,

    /** The refresh token was presented twice, so the family was revoked. The
     * person signs in again; there is no recovery that keeps the session. */
    SESSION_REPLAYED,

    /** The session was signed out or the account suspended. */
    SESSION_REVOKED,

    SESSION_EXPIRED,

    /** No session is stored, so there is nothing to authenticate with. */
    NOT_SIGNED_IN,

    /** The person dismissed the wallet prompt, or the wallet refused. */
    WALLET_REJECTED,

    WALLET_NOT_CONNECTED,

    /** Billing has not shipped the endpoint this call needs. Not a failure the
     * person caused, and not one retrying fixes. */
    CONTRACT_MISSING,

    RATE_LIMITED,

    /** The call was wrong before it left: a missing key, a malformed amount. */
    INVALID_REQUEST,

    /** Reclack could not be reached, or answered 5xx. */
    UNAVAILABLE,

    UNKNOWN;
}

/** A failure from the client, a wallet, or this library. */
class WalletKitException(
    val reason: WalletKitReason,
    /** Written for a person where Reclack wrote one. Safe to show. */
    override val message: String,
    /** The client's own error code, where it sent one. */
    val code: String? = null,
    val status: Int? = null,
) : Exception(message) {

    /** Whether signing in again is the only way forward. */
    val needsSignIn: Boolean
        get() = reason == WalletKitReason.SESSION_REPLAYED ||
            reason == WalletKitReason.SESSION_REVOKED ||
            reason == WalletKitReason.SESSION_EXPIRED ||
            reason == WalletKitReason.NOT_SIGNED_IN

    companion object {
        /** Maps Reclack's error code onto a reason. Unknown codes fall through
         * to the status, so a new refusal is still classified as something sensible. */
        fun reasonFor(code: String?, status: Int?): WalletKitReason = when (code) {
            "challenge_expired" -> WalletKitReason.CHALLENGE_EXPIRED
            "signature_invalid" -> WalletKitReason.SIGNATURE_INVALID
            "wallet_linked_elsewhere" -> WalletKitReason.WALLET_LINKED_ELSEWHERE
            "session_replayed" -> WalletKitReason.SESSION_REPLAYED
            "session_revoked" -> WalletKitReason.SESSION_REVOKED
            "session_expired" -> WalletKitReason.SESSION_EXPIRED
            else -> when {
                status == 401 -> WalletKitReason.SESSION_EXPIRED
                status == 429 -> WalletKitReason.RATE_LIMITED
                status != null && status >= 500 -> WalletKitReason.UNAVAILABLE
                else -> WalletKitReason.UNKNOWN
            }
        }
    }
}
