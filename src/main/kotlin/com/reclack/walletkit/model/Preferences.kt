package com.reclack.walletkit.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What this account chose. Display state: nothing here authorizes a charge. */
@Serializable
data class Preferences(
    /** The wallet reference a payment sheet opens on, or empty for none chosen. */
    @SerialName("default_wallet") val defaultWallet: String = "",
    @SerialName("chain_id") val chainId: Long = 0,
    @SerialName("token_address") val tokenAddress: String = "",
    @SerialName("token_symbol") val tokenSymbol: String = "",
    val theme: String = "system",
    val notifications: Map<String, Boolean> = emptyMap(),
)
