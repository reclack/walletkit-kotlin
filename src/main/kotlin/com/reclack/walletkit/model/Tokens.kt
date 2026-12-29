package com.reclack.walletkit.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One session's tokens. The refresh token is returned once and never again. */
@Serializable
data class Tokens(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("expires_at") val expiresAt: String,
) {
    /** Treated as expired a little early, so a request is not sent with a token
     * that dies in flight. */
    val isFresh: Boolean
        get() = Timestamps.parse(expiresAt) > System.currentTimeMillis() + 30_000
}
