package com.reclack.walletkit.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The client's list envelope. */
@Serializable
data class Page<T>(val data: List<T> = emptyList())
