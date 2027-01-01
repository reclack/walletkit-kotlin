package com.reclack.walletkit

import android.content.Context
import com.reclack.walletkit.model.AccountSnapshot
import com.reclack.walletkit.model.SignInResult
import com.reclack.walletkit.model.Wallet
import com.reclack.walletkit.store.EncryptedSessionStore
import com.reclack.walletkit.store.SessionStore

/**
 * Reclack Wallet, as one object: connect a wallet, prove it, hold the session.
 *
 * The two halves are separate on purpose. The connector signs and knows nothing
 * about Reclack; the client verifies and knows nothing about wallets.
 * This is the only place that puts the two together.
 */
class ReclackWalletKit(
    val connector: WalletConnector,
    /** Every call to the client, for the screens that need more than sign-in. */
    val client: ReclackClient,
) {
    /** Whether a session is stored. True does not prove it still works: the
     * Reclack decides that on the next call, which is why restore() exists. */
    fun hasSession(): Boolean = client.hasSession()

    /** Connects a wallet if none is connected, then signs in with it. */
    suspend fun connectAndSignIn(): SignInResult {
        val address = connector.address
        val connection = if (address == null) {
            connector.connect()
        } else {
            WalletConnection(
                address = address,
                chain = connector.chain ?: connector.family.namespace,
                connector = connector.name,
                family = connector.family,
            )
        }
        return signIn(connection)
    }

    /**
     * Proves a connected wallet to Reclack and opens a session.
     *
     * The message is signed exactly as it was minted and echoed back unchanged:
     * Reclack compares it against its own copy, so a rebuilt one is refused.
     */
    suspend fun signIn(connection: WalletConnection): SignInResult {
        val challenge = client.challenge(
            address = connection.address,
            chainId = connection.chainId,
            family = connection.family,
            chain = connection.chain,
        )
        val signature = sign(challenge.message)
        return client.verify(
            address = connection.address,
            message = challenge.message,
            signature = signature,
            connector = connection.connector,
        )
    }

    /** Adds another wallet to the account that is already signed in. Takes its
     * own signature, because a session alone is not proof of a second wallet. */
    suspend fun linkConnectedWallet(label: String? = null): Wallet {
        val address = connector.address ?: throw WalletKitException(
            WalletKitReason.WALLET_NOT_CONNECTED,
            "Connect a wallet before adding it.",
        )
        val challenge = client.challenge(
            address = address,
            chainId = connector.chain?.substringAfterLast(':')?.toLongOrNull(),
            family = connector.family,
            chain = connector.chain,
        )
        val signature = sign(challenge.message)
        return client.linkWallet(
            address = address,
            message = challenge.message,
            signature = signature,
            connector = connector.name,
            label = label,
        )
    }

    /**
     * Reads the account behind the stored session, or null when there is none.
     *
     * What a cold start calls: a stored token is not a live session, and this is
     * the call that finds out, refreshing once if it has expired.
     */
    suspend fun restore(): AccountSnapshot? {
        if (!client.hasSession()) return null
        return try {
            client.me()
        } catch (e: WalletKitException) {
            if (e.needsSignIn) null else throw e
        }
    }

    /** Ends the Reclack session, and the wallet connection with it. */
    suspend fun signOut(everywhere: Boolean = false) {
        client.signOut(everywhere)
        runCatching { connector.disconnect() }
    }

    private suspend fun sign(message: String): String = try {
        connector.signPersonalMessage(message)
    } catch (e: WalletKitException) {
        throw e
    } catch (_: Exception) {
        throw WalletKitException(
            WalletKitReason.WALLET_REJECTED,
            "The wallet did not sign. Open it and approve the request.",
        )
    }

    companion object {
        /** The usual construction: an API url, a connector, and the keystore. */
        fun create(
            context: Context,
            baseUrl: String,
            connector: WalletConnector,
            store: SessionStore = EncryptedSessionStore(context),
            appName: String? = null,
        ): ReclackWalletKit = ReclackWalletKit(
            connector = connector,
            client = ReclackClient(baseUrl = baseUrl, store = store, appName = appName),
        )
    }
}
