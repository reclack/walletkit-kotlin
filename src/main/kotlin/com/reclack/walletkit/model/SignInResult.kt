package com.reclack.walletkit.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What a sign-in produced. */
@Serializable
data class SignInResult(
    val account: Account,
    val wallet: Wallet,
    val tokens: Tokens,
    @SerialName("new_account") val isNewAccount: Boolean = false,
)
