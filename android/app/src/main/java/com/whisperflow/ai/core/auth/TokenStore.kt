package com.whisperflow.ai.core.auth

/**
 * Abstraction for encrypted auth session persistence so JVM unit tests can swap in [InMemoryTokenStore].
 */
interface TokenStore {
    fun readSession(): AuthSession?
    fun saveSession(session: AuthSession)
    fun clear()

    fun savePendingPkceVerifier(verifier: String?)
    fun consumePendingPkceVerifier(): String?
}

class InMemoryTokenStore(
    initialSession: AuthSession? = null,
) : TokenStore {
    @Volatile
    private var session: AuthSession? = initialSession

    @Volatile
    private var pkceVerifier: String? = null

    override fun readSession(): AuthSession? = session

    override fun saveSession(session: AuthSession) {
        this.session = session
    }

    override fun clear() {
        this.session = null
    }

    override fun savePendingPkceVerifier(verifier: String?) {
        this.pkceVerifier = verifier
    }

    override fun consumePendingPkceVerifier(): String? {
        val current = pkceVerifier
        pkceVerifier = null
        return current
    }
}
