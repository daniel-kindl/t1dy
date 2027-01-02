package org.t1dy.share

/** The owner's own Dexcom login. [toString] never shows it. */
public class Credentials(
    public val username: String,
    public val password: String,
) {
    override fun equals(other: Any?): Boolean = other is Credentials && other.username == username && other.password == password

    override fun hashCode(): Int = username.hashCode()

    override fun toString(): String = "Credentials(redacted)"
}

/** Keeps the login on the phone. */
public interface ShareAccount {
    /** The login, or null when nobody is logged in or Share rejected it. */
    public suspend fun usableCredentials(): Credentials?

    /** Share rejected [credentials]: T1Dy must not send them again, or Share locks the account. */
    public suspend fun markRejected(credentials: Credentials)
}

/** The result of a first login. */
public enum class LoginResult { ACCEPTED, WRONG_LOGIN, LOCKED, UNREACHABLE, BUSY, SHARE_PROBLEM }
