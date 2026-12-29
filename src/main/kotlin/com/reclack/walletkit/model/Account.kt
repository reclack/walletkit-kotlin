package com.reclack.walletkit.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The signed-in person. */
@Serializable
data class Account(
    val id: String,
    val name: String = "",
    /** Somewhere to send a receipt, never a way to sign in. */
    val email: String = "",
    @SerialName("created_at") val createdAt: String,
)
