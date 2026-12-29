package com.reclack.walletkit

import com.reclack.walletkit.checkout.CheckoutApi
import com.reclack.walletkit.store.InMemorySessionStore
import okhttp3.OkHttpClient

/** Where the API lives, unless you are pointed at a sandbox. */
const val DEFAULT_API_URL = "https://api.reclack.com"

/** Where the hosted checkout lives. */
const val DEFAULT_CHECKOUT_ORIGIN = "https://pay.reclack.com"

private val SECRET_PREFIXES = listOf("rk_live_", "rk_sandbox_", "sk_")

/** Reclack, as one object: create a checkout, open one, and know how it
 * ended. The same surface as the browser package. */
class Reclack(
    publicKey: String? = null,
    apiUrl: String = DEFAULT_API_URL,
    checkoutOrigin: String = DEFAULT_CHECKOUT_ORIGIN,
    appName: String? = null,
    http: OkHttpClient = OkHttpClient(),
) {
    init {
        val key = publicKey?.trim()
        // Caught here rather than at the API, because by then it has already
        // been sent. An app bundle is readable by anybody who downloads it,
        // so a secret key in one is a secret key in everybody's hands.
        require(key == null || SECRET_PREFIXES.none(key::startsWith)) {
            "That is a secret key. An app bundle is public; use the " +
                "publishable key (pk_...)."
        }
    }

    /** The HTTP client, for calls this package does not wrap. */
    val client: ReclackClient = ReclackClient(
        baseUrl = apiUrl,
        // No session: every call this type makes is anonymous, because a
        // checkout reference is the capability.
        store = InMemorySessionStore(),
        appName = appName,
        http = http,
    )

    /** Creating a checkout, and opening one. */
    val checkout: CheckoutApi = CheckoutApi(
        client = client,
        origin = checkoutOrigin,
        publicKey = publicKey?.trim(),
    )
}
