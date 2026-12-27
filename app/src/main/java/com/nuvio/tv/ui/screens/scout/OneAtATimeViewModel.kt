package com.nuvio.tv.ui.screens.scout

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.privacy.PrivateViewing
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.ratinglimit.ratingLimitGateOrNull
import com.nuvio.tv.core.scout.DiscoverActions
import com.nuvio.tv.core.scout.DiscoverDeck
import com.nuvio.tv.core.scout.ScoutAnswers
import com.nuvio.tv.core.scout.ScoutArtwork
import com.nuvio.tv.core.scout.ScoutPicksFinder
import com.nuvio.tv.core.scout.ScoutRests
import com.nuvio.tv.core.scout.scoutKeepFitting
import com.nuvio.tv.core.scout.scoutOrderPicks
import com.nuvio.tv.core.scout.scoutRowLimit
import com.nuvio.tv.data.local.ScoutStore
import com.nuvio.tv.domain.model.ScoutPick
import com.nuvio.tv.domain.model.ScoutRating
import com.nuvio.tv.ui.components.posteroptions.PosterOptionsController
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class OneAtATimeCard(val shown: ScoutShownPick, val logo: String? = null)

@HiltViewModel
class OneAtATimeViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val finder: ScoutPicksFinder,
    private val artwork: ScoutArtwork,
    private val rests: ScoutRests,
    private val titles: PosterOptionsController,
    private val privateViewing: PrivateViewing,
    private val profiles: ProfileManager,
    store: ScoutStore
) : ViewModel() {
    val deck = DiscoverDeck(viewModelScope, Actions(), writing = CoroutineScope(SupervisorJob() + Dispatchers.Main), load = ::page)

    private val _card = MutableStateFlow<OneAtATimeCard?>(null)
    val card: StateFlow<OneAtATimeCard?> = _card.asStateFlow()

    val liked: StateFlow<Set<String>> = store.profile
        .map { profile -> profile.ratings.values.filter { it.rating != ScoutRating.NOT_FOR_ME }.mapTo(HashSet<String>()) { it.title.name } as Set<String> }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    init {
        viewModelScope.launch {
            deck.current.collectLatest { pick ->
                _card.value = pick?.let { OneAtATimeCard(ScoutShownPick(it)) }
                if (pick != null) fill(pick)
            }
        }
    }

    override fun onCleared() = deck.close()

    private suspend fun fill(pick: ScoutPick) = coroutineScope {
        launch {
            val detail = finder.detail(pick, withRating = false) ?: return@launch
            _card.update { card -> if (card?.shown?.pick?.key == pick.key) card.copy(shown = card.shown.copy(detail = detail)) else card }
        }
        launch {
            val logo = artwork.logoFor(pick) ?: finder.logo(pick) ?: return@launch
            _card.update { card -> if (card?.shown?.pick?.key == pick.key) card.copy(logo = logo) else card }
        }
    }

    /** The profile's own picks first, then more from TMDB. Only an answer without any title counts as "could not ask". */
    private suspend fun page(page: Int): List<ScoutPick>? {
        val gate = ratingLimitGateOrNull(context)
        val limit = scoutRowLimit(gate, family = false)
        val found = if (page == 1) {
            if (finder.pool() == null) finder.refreshPool()
            finder.pool()?.let { it.picked + it.gems + it.newForYou + it.trendingForYou }.orEmpty()
        } else {
            finder.fetch(ScoutAnswers(family = limit != null), page - 1, relaxed = false).ifEmpty { return null }
        }
        val exclusions = finder.exclusions()
        val ordered = withContext(Dispatchers.Default) { scoutOrderPicks(found, finder.pool(), exclusions, System.nanoTime()) }
        return artwork.forPicks(scoutKeepFitting(limit, ordered) { "tmdb:${it.tmdbId}" to if (it.tv) "series" else "movie" })
    }

    /** Written for the profile that opened the page, whoever is active by the time a slow answer is written. */
    private inner class Actions : DiscoverActions {
        private val profileId = profiles.activeProfileId.value
        private fun stillHere() = profiles.activeProfileId.value == profileId

        override suspend fun save(pick: ScoutPick, saved: Boolean): Boolean {
            if (!stillHere()) return false
            rest(pick.key, System.currentTimeMillis().takeIf { saved })
            return titles.setSaved(pick.toPreview(), saved)
        }

        override suspend fun seen(pick: ScoutPick, seen: Boolean): Boolean {
            if (!stillHere()) return false
            rest(pick.key, System.currentTimeMillis().takeIf { seen })
            return titles.setWatched(pick.toPreview(), seen)
        }

        override suspend fun rests(): Map<String, Long> = rests.of(profileId)
        override suspend fun rest(key: String, since: Long?) = rests.set(profileId, key, since)
        override fun private(): Boolean = privateViewing.now
    }
}
