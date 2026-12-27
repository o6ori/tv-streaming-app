package com.nuvio.tv.core.sports

import android.content.Context
import androidx.core.content.edit
import com.nuvio.tv.core.secret.SecretBox
import com.nuvio.tv.core.server.SetupAnswer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class ScoreChoices(
    val competitions: List<String> = Competitions.DEFAULT.map { it.id },
    /** Teams by their key, with the name they were chosen under. */
    val teams: Map<String, String> = emptyMap(),
    val hideScores: Boolean = false
) {
    fun follows(game: ScheduledGame): Boolean = game.home.key in teams || game.away.key in teams
}

/** Which leagues and teams the owner follows, whether scores are shown, and the key they are asked with. */
class ScoreSettings(context: Context, private val secrets: SecretBox) {
    private val file by lazy { context.getSharedPreferences(STORE, Context.MODE_PRIVATE) }
    private val keyFile by lazy { context.getSharedPreferences(KEY_STORE, Context.MODE_PRIVATE) }
    private val _choices by lazy { MutableStateFlow(saved()) }
    val choices: StateFlow<ScoreChoices> get() = _choices.asStateFlow()
    private val _hasKey by lazy { MutableStateFlow(keyFile.contains(KEY)) }
    val hasKey: StateFlow<Boolean> get() = _hasKey.asStateFlow()

    /** Goes up with every key that is saved, also with the same one again. */
    @Volatile var keySaves = 0
        private set

    suspend fun key(): String? = withContext(Dispatchers.IO) { secrets.open(keyFile.getString(KEY, null)).ifBlank { null } }

    suspend fun saveKey(typed: String): SetupAnswer = withContext(Dispatchers.IO) {
        val key = typed.trim()
        if (!looksLikeKey(key)) return@withContext SetupAnswer.WRONG_SHAPE
        keyFile.edit { putString(KEY, secrets.seal(key)) }
        _hasKey.value = true
        keySaves++
        SetupAnswer.SAVED
    }

    /** Kept in the order they are shown in, whatever order they were picked in. */
    fun setCompetitions(ids: Collection<String>) = change { it.copy(competitions = Competitions.ALL.map { known -> known.id }.filter(ids::contains)) }

    fun setFollowed(team: SportsTeam, followed: Boolean) =
        change { it.copy(teams = if (followed) it.teams + (team.key to team.name) else it.teams - team.key) }

    fun setHideScores(hide: Boolean) = change { it.copy(hideScores = hide) }

    private fun change(how: (ScoreChoices) -> ScoreChoices) {
        _choices.update(how)
        val now = _choices.value
        file.edit {
            putString("competitions", now.competitions.joinToString(","))
            putString("teams", JSONArray(now.teams.map { (key, name) -> JSONObject().put("key", key).put("name", name) }).toString())
            putBoolean("hide_scores", now.hideScores)
        }
    }

    private fun saved() = ScoreChoices(
        competitions = file.getString("competitions", null)?.split(',')?.filter { Competitions.of(it) != null } ?: Competitions.DEFAULT.map { it.id },
        teams = runCatching {
            val list = JSONArray(file.getString("teams", null) ?: "[]")
            (0 until list.length()).map(list::getJSONObject).associate { it.getString("key") to it.getString("name") }
        }.getOrDefault(emptyMap()),
        hideScores = file.getBoolean("hide_scores", false)
    )

    companion object {
        const val STORE = "sports_scores"
        const val KEY_STORE = "sports_score_key"
        private const val KEY = "key"

        /** A header takes plain characters only. */
        fun looksLikeKey(text: String): Boolean = text.isNotEmpty() && text.all { it in '!'..'~' }
    }
}
