package com.nate.core.data.auth

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.nate.core.common.AppLogger
import com.nate.core.domain.model.Favorite
import com.nate.core.domain.model.PlaybackResume
import com.nate.core.domain.model.WatchHistory
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

private val Context.authDataStore: DataStore<Preferences> by preferencesDataStore(name = "nati_auth_prefs")

@Immutable
data class AuthSession(
    val hasChosenMode: Boolean = false,
    val isGuest: Boolean = false,
    val userId: String = "",
    val email: String = "",
    val accessToken: String = "",
    val refreshToken: String = "",
    val expiresAtSec: Long = 0L
) {
    val isSignedIn: Boolean
        get() = !isGuest && userId.isNotBlank() && refreshToken.isNotBlank()
}

sealed interface AuthResult {
    data class Success(val session: AuthSession) : AuthResult
    data class NeedsConfirmation(val email: String) : AuthResult
    data class Error(val message: String) : AuthResult
}

@Singleton
class AuthSessionManager @Inject constructor(
    @ApplicationContext private val context: Context,
    @Named("sharedBaseClient") private val sharedBaseClient: OkHttpClient
) {
    companion object {
        private const val SUPABASE_URL = "https://ygyzvdtpsorhdhdweovw.supabase.co"
        private const val SUPABASE_API_KEY = "sb_publishable_yfcI2LlHgakZDrL0c8m66w_H4fv5Fp4"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }

    private object Keys {
        val HAS_CHOSEN_MODE = booleanPreferencesKey("has_chosen_mode")
        val IS_GUEST = booleanPreferencesKey("is_guest")
        val USER_ID = stringPreferencesKey("user_id")
        val EMAIL = stringPreferencesKey("email")
        val ACCESS_TOKEN = stringPreferencesKey("access_token")
        val REFRESH_TOKEN = stringPreferencesKey("refresh_token")
        val EXPIRES_AT_SEC = longPreferencesKey("expires_at_sec")
        val PROJECT_URL = stringPreferencesKey("project_url")
    }

    private val refreshMutex = Mutex()

    private val client: OkHttpClient by lazy {
        sharedBaseClient.newBuilder()
            .protocols(listOf(Protocol.HTTP_1_1))
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    val sessionFlow: Flow<AuthSession> = context.authDataStore.data.map { prefs ->
        AuthSession(
            hasChosenMode = prefs[Keys.HAS_CHOSEN_MODE] ?: false,
            isGuest = prefs[Keys.IS_GUEST] ?: false,
            userId = prefs[Keys.USER_ID] ?: "",
            email = prefs[Keys.EMAIL] ?: "",
            accessToken = prefs[Keys.ACCESS_TOKEN] ?: "",
            refreshToken = prefs[Keys.REFRESH_TOKEN] ?: "",
            expiresAtSec = prefs[Keys.EXPIRES_AT_SEC] ?: 0L
        )
    }

    suspend fun getCurrentSession(): AuthSession = sessionFlow.first()

    /**
     * Automatically clears any stale session cached from a previous Supabase project URL
     * so upgrading to a new Supabase backend never carries over invalid tokens or old user IDs.
     * Returns true if a stale session was cleared.
     */
    suspend fun clearStaleSessionIfProjectChanged(): Boolean {
        val prefs = context.authDataStore.data.first()
        val storedUrl = prefs[Keys.PROJECT_URL]
        val hasSignedInTokens = !prefs[Keys.USER_ID].isNullOrBlank() || !prefs[Keys.REFRESH_TOKEN].isNullOrBlank()
        if (storedUrl != SUPABASE_URL && hasSignedInTokens) {
            AppLogger.w("AUTH", "Supabase project changed ($storedUrl -> $SUPABASE_URL). Clearing stale session.")
            context.authDataStore.edit { p ->
                p[Keys.HAS_CHOSEN_MODE] = false
                p[Keys.IS_GUEST] = false
                p[Keys.USER_ID] = ""
                p[Keys.EMAIL] = ""
                p[Keys.ACCESS_TOKEN] = ""
                p[Keys.REFRESH_TOKEN] = ""
                p[Keys.EXPIRES_AT_SEC] = 0L
                p[Keys.PROJECT_URL] = SUPABASE_URL
            }
            return true
        }
        if (storedUrl != SUPABASE_URL) {
            context.authDataStore.edit { p ->
                p[Keys.PROJECT_URL] = SUPABASE_URL
            }
        }
        return false
    }

    suspend fun enterGuestMode() {
        context.authDataStore.edit { prefs ->
            prefs[Keys.HAS_CHOSEN_MODE] = true
            prefs[Keys.IS_GUEST] = true
            prefs[Keys.USER_ID] = ""
            prefs[Keys.EMAIL] = ""
            prefs[Keys.ACCESS_TOKEN] = ""
            prefs[Keys.REFRESH_TOKEN] = ""
            prefs[Keys.EXPIRES_AT_SEC] = 0L
            prefs[Keys.PROJECT_URL] = SUPABASE_URL
        }
    }

    suspend fun signOut() {
        val current = getCurrentSession()
        if (current.accessToken.isNotBlank()) {
            withContext(Dispatchers.IO) {
                runCatching {
                    val req = Request.Builder()
                        .url("$SUPABASE_URL/auth/v1/logout")
                        .header("apikey", SUPABASE_API_KEY)
                        .header("Authorization", "Bearer ${current.accessToken}")
                        .post("{}".toRequestBody(JSON_MEDIA_TYPE))
                        .build()
                    client.newCall(req).execute().close()
                }
            }
        }
        context.authDataStore.edit { prefs ->
            prefs[Keys.HAS_CHOSEN_MODE] = false
            prefs[Keys.IS_GUEST] = false
            prefs[Keys.USER_ID] = ""
            prefs[Keys.EMAIL] = ""
            prefs[Keys.ACCESS_TOKEN] = ""
            prefs[Keys.REFRESH_TOKEN] = ""
            prefs[Keys.EXPIRES_AT_SEC] = 0L
        }
    }

    suspend fun signIn(emailInput: String, password: String): AuthResult = withContext(Dispatchers.IO) {
        val email = emailInput.trim().lowercase()
        if (email.isBlank() || !email.contains("@")) {
            return@withContext AuthResult.Error("Please enter a valid email address.")
        }
        if (password.length < 6) {
            return@withContext AuthResult.Error("Password must be at least 6 characters.")
        }

        try {
            val payload = JSONObject()
                .put("email", email)
                .put("password", password)
                .toString()

            val req = Request.Builder()
                .url("$SUPABASE_URL/auth/v1/token?grant_type=password")
                .header("apikey", SUPABASE_API_KEY)
                .header("Content-Type", "application/json")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext AuthResult.Error(parseAuthError(body, "Sign in failed (${resp.code})"))
                }
                val session = parseAndSaveSession(body, fallbackEmail = email)
                if (session != null) AuthResult.Success(session)
                else AuthResult.Error("Invalid response from server.")
            }
        } catch (e: Exception) {
            AppLogger.e("AUTH", "Sign in error", e)
            AuthResult.Error("Network error. Check your Wi-Fi connection.")
        }
    }

    suspend fun signUp(emailInput: String, password: String): AuthResult = withContext(Dispatchers.IO) {
        val email = emailInput.trim().lowercase()
        if (email.isBlank() || !email.contains("@")) {
            return@withContext AuthResult.Error("Please enter a valid email address.")
        }
        if (password.length < 6) {
            return@withContext AuthResult.Error("Password must be at least 6 characters.")
        }

        try {
            val payload = JSONObject()
                .put("email", email)
                .put("password", password)
                .toString()

            val req = Request.Builder()
                .url("$SUPABASE_URL/auth/v1/signup")
                .header("apikey", SUPABASE_API_KEY)
                .header("Content-Type", "application/json")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext AuthResult.Error(parseAuthError(body, "Sign up failed (${resp.code})"))
                }
                val json = JSONObject(body)
                if (json.has("access_token") && json.optString("access_token").isNotBlank()) {
                    val session = parseAndSaveSession(body, fallbackEmail = email)
                    if (session != null) return@withContext AuthResult.Success(session)
                }
                // Email confirmation is enabled on the Supabase project
                AuthResult.NeedsConfirmation(email)
            }
        } catch (e: Exception) {
            AppLogger.e("AUTH", "Sign up error", e)
            AuthResult.Error("Network error. Check your Wi-Fi connection.")
        }
    }

    private suspend fun parseAndSaveSession(body: String, fallbackEmail: String): AuthSession? {
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return null
        val accessToken = json.optString("access_token")
        val refreshToken = json.optString("refresh_token")
        if (accessToken.isBlank() || refreshToken.isBlank()) return null

        val expiresIn = json.optLong("expires_in", 3600L)
        val expiresAt = json.optLong("expires_at", (System.currentTimeMillis() / 1000L) + expiresIn)
        val userObj = json.optJSONObject("user")
        val userId = userObj?.optString("id").orEmpty()
        val email = userObj?.optString("email").orEmpty().ifBlank { fallbackEmail }

        val session = AuthSession(
            hasChosenMode = true,
            isGuest = false,
            userId = userId,
            email = email,
            accessToken = accessToken,
            refreshToken = refreshToken,
            expiresAtSec = expiresAt
        )
        context.authDataStore.edit { prefs ->
            prefs[Keys.HAS_CHOSEN_MODE] = true
            prefs[Keys.IS_GUEST] = false
            prefs[Keys.USER_ID] = session.userId
            prefs[Keys.EMAIL] = session.email
            prefs[Keys.ACCESS_TOKEN] = session.accessToken
            prefs[Keys.REFRESH_TOKEN] = session.refreshToken
            prefs[Keys.EXPIRES_AT_SEC] = session.expiresAtSec
            prefs[Keys.PROJECT_URL] = SUPABASE_URL
        }
        return session
    }

    private fun parseAuthError(body: String, fallback: String): String {
        return runCatching {
            val json = JSONObject(body)
            val msg = json.optString("msg")
                .ifBlank { json.optString("error_description") }
                .ifBlank { json.optString("message") }
            when {
                msg.contains("Invalid login credentials", ignoreCase = true) ->
                    "Wrong email or password."
                msg.contains("Email not confirmed", ignoreCase = true) ->
                    "Please confirm your email first, then sign in."
                msg.contains("User already registered", ignoreCase = true) ->
                    "This email already has an account. Try Sign In."
                msg.isNotBlank() -> msg
                else -> fallback
            }
        }.getOrDefault(fallback)
    }

    private suspend fun getValidAuth(): Pair<String, String>? = withContext(Dispatchers.IO) {
        refreshMutex.withLock {
            val current = getCurrentSession()
            if (!current.isSignedIn) return@withLock null

            val nowSec = System.currentTimeMillis() / 1000L
            if (current.accessToken.isNotBlank() && current.expiresAtSec > nowSec + 60L) {
                return@withLock current.userId to current.accessToken
            }

            // Auto-refresh expired token so user stays signed in forever until manual Sign Out.
            // Mutex prevents parallel sync calls from racing on Supabase's rotating refresh token.
            return@withLock try {
                val payload = JSONObject()
                    .put("refresh_token", current.refreshToken)
                    .toString()
                val req = Request.Builder()
                    .url("$SUPABASE_URL/auth/v1/token?grant_type=refresh_token")
                    .header("apikey", SUPABASE_API_KEY)
                    .header("Content-Type", "application/json")
                    .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        AppLogger.w("AUTH", "Token refresh failed HTTP ${resp.code}")
                        return@withLock null
                    }
                    val refreshed = parseAndSaveSession(resp.body?.string().orEmpty(), current.email)
                    if (refreshed != null) refreshed.userId to refreshed.accessToken else null
                }
            } catch (e: Exception) {
                AppLogger.w("AUTH", "Token refresh error: ${e.message}")
                null
            }
        }
    }

    // ── Cloud Sync: Watch History ──────────────────────────────────────────────

    suspend fun fetchWatchHistory(): List<WatchHistory>? = withContext(Dispatchers.IO) {
        val (userId, token) = getValidAuth() ?: return@withContext null
        runCatching {
            val req = Request.Builder()
                .url("$SUPABASE_URL/rest/v1/natitv_watch_history?user_id=eq.$userId&order=last_watched_time.desc")
                .header("apikey", SUPABASE_API_KEY)
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val arr = JSONArray(resp.body?.string().orEmpty())
                (0 until arr.length()).mapNotNull { idx ->
                    val o = arr.optJSONObject(idx) ?: return@mapNotNull null
                    WatchHistory(
                        tmdbId = o.optString("tmdb_id"),
                        title = o.optString("title"),
                        posterPath = o.optString("poster_path").ifBlank { null },
                        mediaType = o.optString("media_type", "movie"),
                        lastWatchedTime = o.optLong("last_watched_time"),
                        isFinished = o.optBoolean("is_finished", false)
                    )
                }
            }
        }.getOrNull()
    }

    suspend fun upsertWatchHistory(item: WatchHistory) = withContext(Dispatchers.IO) {
        val (userId, token) = getValidAuth() ?: return@withContext
        runCatching {
            val payload = JSONObject()
                .put("user_id", userId)
                .put("tmdb_id", item.tmdbId)
                .put("title", item.title)
                .put("poster_path", item.posterPath ?: JSONObject.NULL)
                .put("media_type", item.mediaType)
                .put("last_watched_time", item.lastWatchedTime)
                .put("is_finished", item.isFinished)
                .toString()
            val req = Request.Builder()
                .url("$SUPABASE_URL/rest/v1/natitv_watch_history?on_conflict=user_id,tmdb_id")
                .header("apikey", SUPABASE_API_KEY)
                .header("Authorization", "Bearer $token")
                .header("Content-Type", "application/json")
                .header("Prefer", "resolution=merge-duplicates,return=minimal")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            client.newCall(req).execute().close()
        }
    }

    suspend fun deleteWatchHistory(tmdbId: String) = withContext(Dispatchers.IO) {
        val (userId, token) = getValidAuth() ?: return@withContext
        runCatching {
            val req = Request.Builder()
                .url("$SUPABASE_URL/rest/v1/natitv_watch_history?user_id=eq.$userId&tmdb_id=eq.$tmdbId")
                .header("apikey", SUPABASE_API_KEY)
                .header("Authorization", "Bearer $token")
                .delete()
                .build()
            client.newCall(req).execute().close()
        }
    }

    suspend fun clearWatchHistory() = withContext(Dispatchers.IO) {
        val (userId, token) = getValidAuth() ?: return@withContext
        runCatching {
            val req = Request.Builder()
                .url("$SUPABASE_URL/rest/v1/natitv_watch_history?user_id=eq.$userId")
                .header("apikey", SUPABASE_API_KEY)
                .header("Authorization", "Bearer $token")
                .delete()
                .build()
            client.newCall(req).execute().close()
        }
    }

    // ── Cloud Sync: Favorites (My List) ────────────────────────────────────────

    suspend fun fetchFavorites(): List<Favorite>? = withContext(Dispatchers.IO) {
        val (userId, token) = getValidAuth() ?: return@withContext null
        runCatching {
            val req = Request.Builder()
                .url("$SUPABASE_URL/rest/v1/natitv_favorites?user_id=eq.$userId&order=added_at.desc")
                .header("apikey", SUPABASE_API_KEY)
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val arr = JSONArray(resp.body?.string().orEmpty())
                (0 until arr.length()).mapNotNull { idx ->
                    val o = arr.optJSONObject(idx) ?: return@mapNotNull null
                    Favorite(
                        tmdbId = o.optString("tmdb_id"),
                        title = o.optString("title"),
                        posterPath = o.optString("poster_path").ifBlank { null },
                        mediaType = o.optString("media_type", "movie"),
                        addedAt = o.optLong("added_at")
                    )
                }
            }
        }.getOrNull()
    }

    suspend fun upsertFavorite(item: Favorite) = withContext(Dispatchers.IO) {
        val (userId, token) = getValidAuth() ?: return@withContext
        runCatching {
            val payload = JSONObject()
                .put("user_id", userId)
                .put("tmdb_id", item.tmdbId)
                .put("title", item.title)
                .put("poster_path", item.posterPath ?: JSONObject.NULL)
                .put("media_type", item.mediaType)
                .put("added_at", item.addedAt)
                .toString()
            val req = Request.Builder()
                .url("$SUPABASE_URL/rest/v1/natitv_favorites?on_conflict=user_id,tmdb_id")
                .header("apikey", SUPABASE_API_KEY)
                .header("Authorization", "Bearer $token")
                .header("Content-Type", "application/json")
                .header("Prefer", "resolution=merge-duplicates,return=minimal")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            client.newCall(req).execute().close()
        }
    }

    suspend fun deleteFavorite(tmdbId: String) = withContext(Dispatchers.IO) {
        val (userId, token) = getValidAuth() ?: return@withContext
        runCatching {
            val req = Request.Builder()
                .url("$SUPABASE_URL/rest/v1/natitv_favorites?user_id=eq.$userId&tmdb_id=eq.$tmdbId")
                .header("apikey", SUPABASE_API_KEY)
                .header("Authorization", "Bearer $token")
                .delete()
                .build()
            client.newCall(req).execute().close()
        }
    }

    // ── Cloud Sync: Playback Resume ────────────────────────────────────────────

    suspend fun fetchAllPlaybackResumes(): List<PlaybackResume>? = withContext(Dispatchers.IO) {
        val (userId, token) = getValidAuth() ?: return@withContext null
        runCatching {
            val req = Request.Builder()
                .url("$SUPABASE_URL/rest/v1/natitv_playback_resume?user_id=eq.$userId&order=updated_at.desc")
                .header("apikey", SUPABASE_API_KEY)
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val arr = JSONArray(resp.body?.string().orEmpty())
                (0 until arr.length()).mapNotNull { idx ->
                    val o = arr.optJSONObject(idx) ?: return@mapNotNull null
                    PlaybackResume(
                        tmdbId = o.optString("tmdb_id"),
                        seasonNumber = o.optInt("season_number", 0),
                        episodeNumber = o.optInt("episode_number", 0),
                        positionMs = o.optLong("position_ms", 0L),
                        durationMs = o.optLong("duration_ms", 0L),
                        updatedAt = o.optLong("updated_at", 0L)
                    )
                }
            }
        }.getOrNull()
    }

    suspend fun upsertPlaybackResume(item: PlaybackResume) = withContext(Dispatchers.IO) {
        val (userId, token) = getValidAuth() ?: return@withContext
        runCatching {
            val compositeId = "${item.tmdbId}_${item.seasonNumber}_${item.episodeNumber}"
            val payload = JSONObject()
                .put("user_id", userId)
                .put("id", compositeId)
                .put("tmdb_id", item.tmdbId)
                .put("season_number", item.seasonNumber)
                .put("episode_number", item.episodeNumber)
                .put("position_ms", item.positionMs)
                .put("duration_ms", item.durationMs)
                .put("updated_at", item.updatedAt)
                .toString()
            val req = Request.Builder()
                .url("$SUPABASE_URL/rest/v1/natitv_playback_resume?on_conflict=user_id,id")
                .header("apikey", SUPABASE_API_KEY)
                .header("Authorization", "Bearer $token")
                .header("Content-Type", "application/json")
                .header("Prefer", "resolution=merge-duplicates,return=minimal")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            client.newCall(req).execute().close()
        }
    }

    suspend fun deletePlaybackResume(tmdbId: String, season: Int, episode: Int) = withContext(Dispatchers.IO) {
        val (userId, token) = getValidAuth() ?: return@withContext
        val compositeId = "${tmdbId}_${season}_${episode}"
        runCatching {
            val req = Request.Builder()
                .url("$SUPABASE_URL/rest/v1/natitv_playback_resume?user_id=eq.$userId&id=eq.$compositeId")
                .header("apikey", SUPABASE_API_KEY)
                .header("Authorization", "Bearer $token")
                .delete()
                .build()
            client.newCall(req).execute().close()
        }
    }

    suspend fun deleteAllPlaybackResumesForMedia(tmdbId: String) = withContext(Dispatchers.IO) {
        val (userId, token) = getValidAuth() ?: return@withContext
        runCatching {
            val req = Request.Builder()
                .url("$SUPABASE_URL/rest/v1/natitv_playback_resume?user_id=eq.$userId&tmdb_id=eq.$tmdbId")
                .header("apikey", SUPABASE_API_KEY)
                .header("Authorization", "Bearer $token")
                .delete()
                .build()
            client.newCall(req).execute().close()
        }
    }
}
