package com.reclack.walletkit.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** An address this account has proved it holds. */
@Serializable
data class Wallet(
    val id: String,
    val address: String,
    @SerialName("chain_family") val chainFamily: String = "evm",
    val label: String = "",
    /** Which wallet app signed, for the person's recognition only. */
    val connector: String = "",
    @SerialName("verified_at") val verifiedAt: String,
    @SerialName("last_used_at") val lastUsedAt: String? = null,
) {
    /** 0x1234…abcd, the form an address is shown in. */
    val short: String
        get() = if (address.length <= 10) address
        else "${address.take(6)}…${address.takeLast(4)}"
}
