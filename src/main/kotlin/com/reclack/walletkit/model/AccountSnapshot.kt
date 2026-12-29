package com.reclack.walletkit.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Everything the first screen needs, in one read. */
@Serializable
data class AccountSnapshot(
    val account: Account,
    val wallets: List<Wallet> = emptyList(),
    val preferences: Preferences = Preferences(),
    /** The wallet this session was opened with, which is not always the default. */
    @SerialName("active_wallet") val activeWallet: String = "",
)
