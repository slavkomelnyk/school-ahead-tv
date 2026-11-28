package com.stabrise.school.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import retrofit2.Call
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import java.security.MessageDigest

/** A started QR sign-in: [verificationUrl] goes into the QR code, [deviceCode] stays on the TV. */
data class DeviceLogin(
    @SerializedName("device_code") val deviceCode: String,
    @SerializedName("user_code") val userCode: String,
    @SerializedName("verification_url") val verificationUrl: String,
    @SerializedName("expires_in") val expiresIn: Int,
    val interval: Int
)

data class DeviceCodeBody(@SerializedName("device_code") val deviceCode: String)

/** The answer to a poll; the tokens and the email arrive once [status] is "approved". */
data class DeviceToken(
    val status: String,
    @SerializedName("access_token") val accessToken: String?,
    @SerializedName("refresh_token") val refreshToken: String?,
    val email: String?
)

data class RefreshBody(@SerializedName("refresh_token") val refreshToken: String)

data class TokenPair(
    @SerializedName("access_token") val accessToken: String,
    @SerializedName("refresh_token") val refreshToken: String
)

interface AuthApiService {
    @POST("api/auth/device")
    suspend fun createDeviceLogin(): DeviceLogin

    @POST("api/auth/device/token")
    suspend fun redeemDeviceLogin(@Body body: DeviceCodeBody): DeviceToken

    @POST("api/auth/device/refresh")
    fun refresh(@Body body: RefreshBody): Call<TokenPair>

    @POST("api/auth/device/logout")
    suspend fun logout(@Body body: RefreshBody): Response<Unit>
}

/** An account signed in on this TV. */
data class Account(
    val email: String,
    val name: String?,
    val accessToken: String,
    val refreshToken: String
) {
    /** A TV is seen by everyone in the room: the address is never shown whole. */
    val maskedEmail get() = email.substringBefore('@').take(2) + "…@" + email.substringAfter('@')

    val displayName get() = name?.takeIf(String::isNotBlank) ?: maskedEmail
}

/**
 * The accounts signed in on this TV and the one in use. The file is excluded from backups
 * (res/xml).
 */
object Auth {
    private const val ACCOUNTS = "accounts"
    private const val CURRENT = "current"

    private var prefs: SharedPreferences? = null

    /** Everything stored on this TV, including what must not be shown now. */
    private var saved by mutableStateOf<List<Account>>(emptyList())
    private var current by mutableStateOf<String?>(null)

    /** Accounts the server could not confirm: not shown, as they may have been signed out. */
    private var unconfirmed by mutableStateOf<Set<String>>(emptySet())

    /** True while the sign-ins are being checked: the app is covered and ignores the remote. */
    var checking by mutableStateOf(false)
        private set

    val accounts: List<Account>
        get() = saved.filter { it.email !in unconfirmed }

    /** The email of the profile in use; null while there is none to show. */
    val email: String?
        get() = current?.takeIf { it !in unconfirmed }

    val hasUnconfirmed: Boolean
        get() = saved.any { it.email in unconfirmed }

    val displayName: String?
        get() = account(email)?.displayName

    private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Held while a token is renewed over the network; never taken by the screen. */
    private val renewal = Any()

    /** Call before use. */
    fun init(context: Context) {
        val stored = context.getSharedPreferences("auth", Context.MODE_PRIVATE)
        prefs = stored
        saved = runCatching {
            Gson().fromJson(stored.getString(ACCOUNTS, null), Array<Account>::class.java)?.toList()
        }.getOrNull().orEmpty()
        current = stored.getString(CURRENT, null)
        // The one account saved by the version without profiles.
        val oldEmail = stored.getString("email", null)
        val oldAccess = stored.getString("access_token", null)
        val oldRefresh = stored.getString("refresh_token", null)
        if (saved.isEmpty() && oldEmail != null && oldAccess != null && oldRefresh != null) {
            stored.edit().clear().apply()
            store(listOf(Account(oldEmail, stored.getString("name", null), oldAccess, oldRefresh)), oldEmail)
        }
        lock()
    }

    /** Nothing about the accounts is shown until [checkAll] has asked the server again. */
    fun lock() {
        checking = saved.isNotEmpty()
    }

    fun account(email: String?): Account? = saved.find { it.email == email }

    /** The name of the preferences file [base] for the profile in use. */
    fun historyFile(base: String): String {
        val owner = email ?: return base
        val hash = MessageDigest.getInstance("SHA-256").digest(owner.toByteArray())
        return base + "_" + hash.take(8).joinToString("") { "%02x".format(it) }
    }

    @Synchronized
    private fun store(list: List<Account>, wanted: String?) {
        saved = list
        current = wanted?.takeIf { email -> list.any { it.email == email } } ?: list.firstOrNull()?.email
        prefs?.edit()
            ?.putString(ACCOUNTS, Gson().toJson(list))
            ?.putString(CURRENT, current)
            ?.apply()
    }

    @Synchronized
    private fun update(email: String, change: (Account) -> Account) =
        store(saved.map { if (it.email == email) change(it) else it }, current)

    @Synchronized
    private fun remove(email: String) = store(saved.filter { it.email != email }, current)

    /** Adds the account, or signs it in again, and makes it the one in use. */
    @Synchronized
    fun signIn(email: String, accessToken: String, refreshToken: String) {
        val previous = account(email)
        val added = Account(email, previous?.name, accessToken, refreshToken)
        unconfirmed = unconfirmed - email
        store(
            if (previous == null) saved + added else saved.map { if (it.email == email) added else it },
            email
        )
        // The website lists every sign-in: the replaced one has to go.
        previous?.let { revoke(it.refreshToken) }
    }

    @Synchronized
    fun switchTo(email: String) = store(saved, email)

    /** Removes the profile in use, even when the server cannot be told. */
    @Synchronized
    fun signOut() {
        val account = account(email) ?: return
        remove(account.email)
        revoke(account.refreshToken)
    }

    private fun revoke(refreshToken: String) {
        background.launch {
            try {
                NetworkModule.auth.logout(RefreshBody(refreshToken))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The token expires on its own.
            }
        }
    }

    /**
     * Each time the app comes to the screen, also after the TV was off: renews every sign-in
     * (alive for another 30 days). One signed out on the website is removed; one the server
     * cannot be asked about is kept but not shown.
     */
    suspend fun checkAll() {
        unconfirmed = withContext(Dispatchers.IO) {
            saved.filter { renew(it.email, it.accessToken) == null }.map { it.email }.toSet()
        }
        checking = false
    }

    /** While the app stays open: notices a sign-out, and shows again what can now be confirmed. */
    suspend fun verify() {
        saved.forEach { account ->
            try {
                // A refused request renews, and a refused renewal removes the account.
                NetworkModule.student.meAs(account.email)
                unconfirmed = unconfirmed - account.email
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // A dropped connection hides nothing that is on the screen already.
            }
        }
    }

    /**
     * Reads the name of the profile in use.
     */
    suspend fun loadUser() {
        val wanted = email ?: return
        try {
            val user = NetworkModule.student.me().user
            val full = "${user.firstName.orEmpty()} ${user.lastName.orEmpty()}".trim()
            if (user.email == wanted) update(wanted) { it.copy(name = full) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The email is shown instead.
        }
    }

    /**
     * A new access token of this account in place of [rejected], or null. Blocking, one at a
     * time: every refresh token works once. Removes the profile when the server no longer
     * accepts it; keeps it when the server cannot be reached.
     */
    fun renew(email: String, rejected: String?): String? = synchronized(renewal) {
        val account = account(email) ?: return null
        // Someone else has renewed it while this caller was waiting.
        if (account.accessToken != rejected) return account.accessToken
        val response = try {
            NetworkModule.auth.refresh(RefreshBody(account.refreshToken)).execute()
        } catch (e: Exception) {
            return null
        }
        synchronized(this) {
            // Signed out or in again meanwhile: the answer is about an old sign-in.
            if (account(email)?.refreshToken != account.refreshToken) return null
            val pair = response.body()
            if (pair == null) {
                if (response.code() == 401) remove(email)
                return null
            }
            update(email) { it.copy(accessToken = pair.accessToken, refreshToken = pair.refreshToken) }
            pair.accessToken
        }
    }
}
