package com.reclack.walletkit.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One live session, for the Security screen. */
@Serializable
data class SessionInfo(
    val id: String,
    @SerialName("device_name") val deviceName: String = "",
    @SerialName("expires_at") val expiresAt: String,
    @SerialName("created_at") val createdAt: String,
)
