package com.nuvio.tv.core.profile

import com.nuvio.tv.core.build.AppScope
import com.nuvio.tv.domain.model.AuthState

internal object ProfileStartGate {

    /** How long the start screen waits for a returning account's sign-in before opening with what the box has. */
    const val AUTH_WAIT_MS = 6_000L

    /** Signing out removes PINs that the account keeps. A PIN that lives on this TV always counts. */
    fun signedOut(state: AuthState, accountPins: Boolean = AppScope.ACCOUNT_PINS): Boolean =
        accountPins && state is AuthState.SignedOut

    /** Null while the saved PIN states have not been read yet. */
    fun hasPin(signedOut: Boolean, savedPinStates: Map<Int, Boolean>?, profileId: Int): Boolean? =
        if (signedOut) false else savedPinStates?.let { it[profileId] == true }

    /**
     * The profile list at start: always, also for a single profile. Only a title or link opened from outside
     * ([opensContent]) goes past it, unless there is something to choose, a PIN, or it was asked for. [hasPin] is the real PIN
     * state; a relaxed PIN choice only lets the remembered profile open by itself, which happens before this is read.
     */
    fun showPicker(
        selectedThisSession: Boolean,
        profileCount: Int,
        hasPin: Boolean?,
        pickerRequested: Boolean,
        opensContent: Boolean = false
    ): Boolean = !selectedThisSession && (!opensContent || profileCount > 1 || hasPin == true || pickerRequested)

    /**
     * The start screen stays up until the remembered profile has had its chance to open by itself, so the profile
     * list is not drawn for a frame before Home.
     */
    fun holdStartScreen(
        authLoading: Boolean,
        shownHasPin: Boolean?,
        autoSelectChecked: Boolean,
        authWaitOver: Boolean = false
    ): Boolean = (authLoading && !authWaitOver) || shownHasPin == null || !autoSelectChecked

    /** Whether the PIN is asked when Arc starts; null while the PIN state is not known yet. */
    fun asksAtStart(hasPin: Boolean?, ask: PinAsk?): Boolean? = (ask ?: PinAsk.EVERY_TIME).atStart(hasPin)

    /** [savedHasPin] is for the profile id as saved on disk, which the shown one can lag behind at start. */
    fun canAutoSelect(
        rememberLastProfile: Boolean,
        hasEverSelectedProfile: Boolean,
        shownHasPin: Boolean?,
        savedHasPin: Boolean?
    ): Boolean = rememberLastProfile && hasEverSelectedProfile && shownHasPin == false && savedHasPin == false
}
