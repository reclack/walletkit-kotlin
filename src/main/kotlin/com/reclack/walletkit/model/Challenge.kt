package com.reclack.walletkit.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What the wallet is asked to sign, and the nonce it is bound to. */
@Serializable
data class Challenge(
    /** The exact text to sign. Echoed back to /verify unchanged: Reclack
     * compares it against what it minted, and a rebuilt message will not match. */
    val message: String,
    val nonce: String,
    @SerialName("expires_at") val expiresAt: String,
)
