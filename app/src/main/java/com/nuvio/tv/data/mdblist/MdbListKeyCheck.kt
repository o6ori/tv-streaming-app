package com.nuvio.tv.data.mdblist

import com.nuvio.tv.core.server.SetupAnswer
import com.nuvio.tv.data.local.MDBListSettingsDataStore
import com.nuvio.tv.data.remote.api.MDBListApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/** A key typed on the phone: tried first, and only one that works is kept. Saving it also turns the scores on. */
class MdbListKeyCheck @Inject constructor(
    private val api: MDBListApi,
    private val settings: MDBListSettingsDataStore
) {
    suspend fun has(): Boolean = settings.settings.first().apiKey.isNotBlank()

    suspend fun save(key: String): SetupAnswer {
        val trimmed = key.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return SetupAnswer.WRONG_SHAPE
        val code = try {
            api.getUser(trimmed).code()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return SetupAnswer.UNREACHABLE
        }
        return when (code) {
            in 200..299 -> {
                settings.setApiKey(trimmed)
                settings.setEnabled(true)
                SetupAnswer.SAVED
            }
            401, 403 -> SetupAnswer.REFUSED
            else -> SetupAnswer.UNREACHABLE
        }
    }
}
