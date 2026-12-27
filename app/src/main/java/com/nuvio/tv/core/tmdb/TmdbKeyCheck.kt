package com.nuvio.tv.core.tmdb

import com.nuvio.tv.data.local.TmdbSettingsDataStore
import com.nuvio.tv.data.remote.api.TmdbApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** Saves a typed or pasted TMDB key once TMDB has taken it. One key is for the whole TV, so every profile gets it. */
class TmdbKeyCheck @Inject constructor(
    private val api: TmdbApi,
    private val settings: TmdbSettingsDataStore
) {
    enum class Result { SAVED, WRONG_SHAPE, REFUSED, NO_ANSWER }

    /** An empty [typed] takes the key away. */
    suspend fun save(typed: String): Result {
        val key = TmdbKey.clean(typed)
        val result = when {
            key.isEmpty() -> Result.SAVED
            !TmdbKey.looksRight(key) -> Result.WRONG_SHAPE
            else -> ask(key)
        }
        if (result != Result.SAVED) return result
        withContext(Dispatchers.IO) { TmdbKey.save(key) }
        if (key.isNotEmpty()) settings.setEnabled(true)
        return result
    }

    private suspend fun ask(key: String): Result = try {
        val answer = api.getMovieGenres(key)
        when {
            answer.isSuccessful -> Result.SAVED
            answer.code() == 401 -> Result.REFUSED
            else -> Result.NO_ANSWER
        }
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        Result.NO_ANSWER
    }
}
