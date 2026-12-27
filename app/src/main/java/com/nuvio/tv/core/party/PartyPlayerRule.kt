package com.nuvio.tv.core.party

import com.nuvio.tv.data.local.PlayerPreference

/** While a watch party is on, playback stays in the app's own player so the party can follow it. */
object PartyPlayerRule {
    fun preferenceFor(saved: PlayerPreference, partyActive: Boolean): PlayerPreference =
        if (partyActive) PlayerPreference.INTERNAL else saved

    /** Intros and credits set to skip by themselves: in a party only a press skips, for everyone at once. */
    fun skipsByItself(inParty: Boolean): Boolean = !inParty
}
