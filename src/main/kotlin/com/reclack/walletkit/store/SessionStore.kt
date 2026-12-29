package com.reclack.walletkit.store

import com.reclack.walletkit.model.Tokens

/**
 * Where a session is kept between launches.
 *
 * An interface so a test can run in memory, and so an app with its own keystore
 * wrapper is not forced to take a second one.
 */
interface SessionStore {
    fun read(): Tokens?
    fun write(tokens: Tokens)
    fun clear()
}

/** For tests, and for a host that wants no persistence at all. */
class InMemorySessionStore(private var tokens: Tokens? = null) : SessionStore {
    @Synchronized
    override fun read(): Tokens? = tokens

    @Synchronized
    override fun write(tokens: Tokens) {
        this.tokens = tokens
    }

    @Synchronized
    override fun clear() {
        tokens = null
    }
}
