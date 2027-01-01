package com.reclack.walletkit

import com.reclack.walletkit.model.Account
import com.reclack.walletkit.model.AccountSnapshot
import com.reclack.walletkit.model.Challenge
import com.reclack.walletkit.model.Checkout
import com.reclack.walletkit.model.CheckoutParams
import com.reclack.walletkit.model.CheckoutSession
import com.reclack.walletkit.model.Confirmation
import com.reclack.walletkit.model.Page
import com.reclack.walletkit.model.Preferences
import com.reclack.walletkit.model.SessionInfo
import com.reclack.walletkit.model.SignInResult
import com.reclack.walletkit.model.Tokens
import com.reclack.walletkit.model.Wallet
import com.reclack.walletkit.store.SessionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * The HTTP half of the kit: every call to the Reclack client, and the session
 * handling around it. Knows nothing about wallets.
 */
class ReclackClient(
    private val baseUrl: String,
    private val store: SessionStore,
    private val http: OkHttpClient = defaultClient(),
    private val appName: String? = null,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

    /** The refresh has to happen once: two callers expiring together would both
     * exchange, the loser would present a spent token, and Reclack would read
     * that as theft and revoke the family. */
    private val refreshLock = Mutex()

    private var tokens: Tokens? = null
    private var loaded = false

    /** Called when a session ends for a reason the person did not ask for. */
    var onSignedOut: ((WalletKitException) -> Unit)? = null

    @Synchronized
    private fun cached(): Tokens? {
        if (!loaded) {
            tokens = store.read()
            loaded = true
        }
        return tokens
    }

    @Synchronized
    private fun remember(next: Tokens) {
        tokens = next
        loaded = true
        store.write(next)
    }

    /** Drops the session locally. Does not tell the client: use signOut for that. */
    @Synchronized
    fun forget() {
        tokens = null
        loaded = true
        store.clear()
    }

    fun hasSession(): Boolean = cached() != null

    // --- auth ----------------------------------------------------------------

    suspend fun challenge(
        address: String,
        chainId: Long? = null,
        family: ChainFamily = ChainFamily.EVM,
        chain: String? = null,
    ): Challenge =
        send(
            method = "POST",
            path = "/v1/auth/challenge",
            body = buildJsonObject {
                put("address", JsonPrimitive(address))
                // Always sent, so the engine knows which address shape it is
                // verifying rather than inferring it from the address.
                put("chain_family", JsonPrimitive(family.wire))
                if (family == ChainFamily.EVM && chainId != null) {
                    put("chain_id", JsonPrimitive(chainId))
                }
                if (family == ChainFamily.SVM && !chain.isNullOrEmpty()) {
                    put("chain", JsonPrimitive(chain))
                }
            },
            authenticated = false,
            serializer = Challenge.serializer(),
        )

    /** The wallets this app can offer, from public configuration.
     *
     * Unauthenticated: the picker opens before anybody has signed in, which is
     * the whole point of it. */
    suspend fun walletCatalog(): List<CatalogWallet> =
        send(
            method = "GET",
            path = "/v1/configurations",
            body = null,
            authenticated = false,
            serializer = CatalogRows.serializer(),
            query = mapOf("name" to "wallets"),
        ).data.firstOrNull()?.value ?: emptyList()

    suspend fun verify(
        address: String,
        message: String,
        signature: String,
        connector: String? = null,
    ): SignInResult {
        val result = send(
            method = "POST",
            path = "/v1/auth/verify",
            body = buildJsonObject {
                put("address", JsonPrimitive(address))
                put("message", JsonPrimitive(message))
                put("signature", JsonPrimitive(signature))
                connector?.let { put("connector", JsonPrimitive(it)) }
            },
            authenticated = false,
            serializer = SignInResult.serializer(),
        )
        remember(result.tokens)
        return result
    }

    /** Ends this session, or every session on the account. */
    suspend fun signOut(everywhere: Boolean = false) {
        try {
            sendUnit(
                "POST",
                "/v1/auth/sign-out",
                buildJsonObject { put("all", JsonPrimitive(everywhere)) },
            )
        } catch (e: WalletKitException) {
            // A session Reclack has already ended is the state being asked for.
            if (!e.needsSignIn) throw e
        } finally {
            forget()
        }
    }

    // --- account --------------------------------------------------------------

    suspend fun me(): AccountSnapshot =
        send("GET", "/v1/account", null, true, AccountSnapshot.serializer())

    suspend fun updateProfile(name: String? = null, email: String? = null): Account =
        send(
            method = "PATCH",
            path = "/v1/account",
            body = buildJsonObject {
                name?.let { put("name", JsonPrimitive(it)) }
                email?.let { put("email", JsonPrimitive(it)) }
            },
            authenticated = true,
            serializer = Account.serializer(),
        )

    suspend fun wallets(): List<Wallet> =
        send(
            "GET", "/v1/wallets", null, true,
            Page.serializer(Wallet.serializer()),
        ).data

    /** Adds a wallet to the signed-in account, on a fresh signature from it. */
    suspend fun linkWallet(
        address: String,
        message: String,
        signature: String,
        connector: String? = null,
        label: String? = null,
    ): Wallet = send(
        method = "POST",
        path = "/v1/wallets",
        body = buildJsonObject {
            put("address", JsonPrimitive(address))
            put("message", JsonPrimitive(message))
            put("signature", JsonPrimitive(signature))
            connector?.let { put("connector", JsonPrimitive(it)) }
            label?.let { put("label", JsonPrimitive(it)) }
        },
        authenticated = true,
        serializer = Wallet.serializer(),
    )

    suspend fun unlinkWallet(reference: String) =
        sendUnit("DELETE", "/v1/wallets/$reference", null)

    suspend fun preferences(): Preferences =
        send("GET", "/v1/account/preferences", null, true, Preferences.serializer())

    suspend fun updatePreferences(
        defaultWallet: String? = null,
        chainId: Long? = null,
        tokenAddress: String? = null,
        tokenSymbol: String? = null,
        theme: String? = null,
        notifications: Map<String, Boolean>? = null,
    ): Preferences = send(
        method = "PATCH",
        path = "/v1/account/preferences",
        body = buildJsonObject {
            defaultWallet?.let { put("default_wallet", JsonPrimitive(it)) }
            chainId?.let { put("chain_id", JsonPrimitive(it)) }
            tokenAddress?.let { put("token_address", JsonPrimitive(it)) }
            tokenSymbol?.let { put("token_symbol", JsonPrimitive(it)) }
            theme?.let { put("theme", JsonPrimitive(it)) }
            notifications?.let { switches ->
                put(
                    "notifications",
                    buildJsonObject {
                        switches.forEach { (key, on) -> put(key, JsonPrimitive(on)) }
                    },
                )
            }
        },
        authenticated = true,
        serializer = Preferences.serializer(),
    )

    suspend fun sessions(): List<SessionInfo> =
        send(
            "GET", "/v1/sessions", null, true,
            Page.serializer(SessionInfo.serializer()),
        ).data

    suspend fun revokeSession(uid: String) =
        sendUnit("DELETE", "/v1/sessions/$uid", null)

    // --- plumbing ---------------------------------------------------------------

    private suspend fun refresh(): Tokens? = refreshLock.withLock {
        val current = cached() ?: return null
        // A refresh that another caller already completed while this one waited
        // for the lock: hand back what it stored rather than spending the token.
        if (current.isFresh && current.refreshToken != refreshedFrom) return current

        val (status, body) = perform(
            "POST",
            "/v1/auth/refresh",
            buildJsonObject { put("refresh_token", JsonPrimitive(current.refreshToken)) },
            null,
        )

        if (status in 200..299) {
            val next = json.decodeFromString(Tokens.serializer(), body)
            refreshedFrom = current.refreshToken
            remember(next)
            return next
        }

        val failure = errorFrom(body, status)
        forget()
        onSignedOut?.invoke(failure)
        return null
    }

    private var refreshedFrom: String? = null

    // --- checkout -------------------------------------------------------

    /** Reads a merchant's payment session.
     *
     * Anonymous: the reference in the link is the capability, so a payment
     * link opens for somebody who has never signed in here. */
    suspend fun checkout(reference: String): Checkout =
        send("GET", "/v1/checkout/$reference", null, false, Checkout.serializer())

    /** Hands over the transaction hash the wallet produced. */
    suspend fun confirmCheckout(
        reference: String,
        txHash: String,
        network: String? = null,
        wallet: String? = null,
    ): Confirmation = send(
        method = "POST",
        path = "/v1/checkout/$reference/confirm",
        body = buildJsonObject {
            put("tx_hash", txHash)
            network?.let { put("network", it) }
            wallet?.let { put("wallet", it) }
        },
        authenticated = false,
        serializer = Confirmation.serializer(),
    )

    /** Creates a checkout with the publishable key. */
    suspend fun createCheckout(
        params: CheckoutParams,
        publicKey: String,
    ): CheckoutSession {
        val body = json.encodeToJsonElement(CheckoutParams.serializer(), params)
        val raw = sendRaw(
            method = "POST",
            path = "/v1/checkouts",
            body = body as JsonObject,
            authenticated = false,
            headers = mapOf("API-Key" to publicKey),
        )
        return json.decodeFromString(CheckoutSession.serializer(), raw)
    }

    private suspend fun <T> send(
        method: String,
        path: String,
        body: JsonObject?,
        authenticated: Boolean,
        serializer: kotlinx.serialization.KSerializer<T>,
        query: Map<String, String> = emptyMap(),
    ): T {
        val raw = sendRaw(method, path, body, authenticated, query = query)
        return json.decodeFromString(serializer, raw)
    }

    private suspend fun sendUnit(method: String, path: String, body: JsonObject?) {
        sendRaw(method, path, body, true)
    }

    private suspend fun sendRaw(
        method: String,
        path: String,
        body: JsonObject?,
        authenticated: Boolean,
        headers: Map<String, String> = emptyMap(),
        query: Map<String, String> = emptyMap(),
    ): String {
        var token: String? = null
        if (authenticated) {
            var current = cached()
            if (current != null && !current.isFresh) current = refresh()
            token = current?.accessToken
                ?: throw WalletKitException(WalletKitReason.NOT_SIGNED_IN, "Sign in to continue.")
        }

        var (status, text) = perform(method, path, body, token, headers, query)

        // A 401 means the access token died in flight, so the session is
        // refreshed and the call retried exactly once. More would be a loop
        // against a session that is simply gone.
        if (status == 401 && authenticated) {
            val refreshed = refresh()
            if (refreshed != null) {
                val retry =
                    perform(method, path, body, refreshed.accessToken, headers, query)
                status = retry.first
                text = retry.second
            }
        }

        if (status !in 200..299) throw errorFrom(text, status)
        return text
    }

    private suspend fun perform(
        method: String,
        path: String,
        body: JsonObject?,
        token: String?,
        headers: Map<String, String> = emptyMap(),
        query: Map<String, String> = emptyMap(),
    ): Pair<Int, String> = withContext(Dispatchers.IO) {
        val payload = body?.let { json.encodeToString(JsonElement.serializer(), it) }
        // Through HttpUrl rather than string concatenation, so a value with a
        // space or an ampersand in it is encoded rather than read as another
        // parameter.
        val url = (baseUrl.trimEnd('/') + path).toHttpUrl().newBuilder()
            .apply { query.forEach { (name, value) -> addQueryParameter(name, value) } }
            .build()

        val request = Request.Builder()
            .url(url)
            .method(
                method,
                if (method == "GET" || method == "DELETE") null
                else (payload ?: "{}").toRequestBody(jsonMedia),
            )
            .apply {
                appName?.let { header("Reclack-Client", it) }
                token?.let { header("Authorization", "Bearer $it") }
                headers.forEach { (name, value) -> header(name, value) }
            }
            .build()

        try {
            http.newCall(request).execute().use { response ->
                response.code to response.body.string()
            }
        } catch (_: IOException) {
            throw WalletKitException(
                WalletKitReason.UNAVAILABLE,
                "Reclack could not be reached. Check your connection and try again.",
            )
        }
    }

    private fun errorFrom(body: String, status: Int): WalletKitException {
        val error = runCatching {
            json.parseToJsonElement(body).jsonObject["error"]?.jsonObject
        }.getOrNull()
        val code = error?.get("code")?.jsonPrimitive?.content
        val message = error?.get("message")?.jsonPrimitive?.content
        return WalletKitException(
            WalletKitException.reasonFor(code, status),
            message ?: "Something went wrong. Please try again.",
            code,
            status,
        )
    }

    companion object {
        private val jsonMedia = "application/json; charset=utf-8".toMediaType()

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }
}
