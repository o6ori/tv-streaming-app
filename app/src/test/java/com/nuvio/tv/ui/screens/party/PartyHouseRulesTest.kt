package com.nuvio.tv.ui.screens.party

import com.nuvio.tv.core.party.PartyFriend
import com.nuvio.tv.core.party.PartyIdentity
import com.nuvio.tv.core.party.PartyInvite
import com.nuvio.tv.core.party.PartyInvites
import com.nuvio.tv.core.party.PartyMemberStatus
import com.nuvio.tv.core.party.PartyMemberView
import com.nuvio.tv.core.party.PartyRole
import com.nuvio.tv.core.party.PartyRuntime
import com.nuvio.tv.core.party.PartyState
import com.nuvio.tv.core.party.PartyStatus
import com.nuvio.tv.core.ratinglimit.RatingLimit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.security.SecureRandom

/** What the rules of the house, and the peace of a playing film, ask of parties and friends. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class PartyHouseRulesTest {
    private val box = PartyBox()
    private val alex = PartyIdentity.random()
    private val friend = PartyFriend(key = alex.publicKeyHex, name = "Alex", addedAt = 1_000, lastTogetherAt = 1_000)

    private val withAlex = PartyState(
        status = PartyStatus.ACTIVE,
        role = PartyRole.HOST,
        code = "H7KQ29",
        members = listOf(
            PartyMemberView("me", "Sam", isHost = true, isSelf = true, status = PartyMemberStatus.IN_SYNC),
            PartyMemberView("a", "Alex", isHost = false, isSelf = false, status = PartyMemberStatus.IN_SYNC, friendKey = alex.publicKeyHex),
        ),
    )

    private fun lastTogether() = box.friends.friend(1, alex.publicKeyHex)!!.lastTogetherAt

    /** Alex sends an invite, which arrives from a relay. */
    private fun PartyRuntime.inviteFromAlex(sentSecondsAgo: Long = 0, code: String = "H7KQ29", copies: Int = 1) {
        val now = System.currentTimeMillis() / 1000 - sentSecondsAgo
        val invite = PartyInvite(
            id = "", from = alex.publicKeyHex, name = "Alex", host = "Alex", code = code, title = "The Matrix",
            poster = null, watching = 1, avatarUrl = null, colour = null, sentAt = now,
        )
        val event = PartyInvites.seal(alex, box.friends.identity(1, create = true)!!.publicKeyHex, invite, now, SecureRandom())!!
        repeat(copies) { onInviteEvent(event) }
        box.pass(1)
    }

    private fun listening(): PartyRuntime {
        box.friends.identity(1, create = true)
        box.friends.put(1, friend)
        return box.runtime().also {
            it.setAppVisible(true)
            box.pass(1)
        }
    }

    @Test
    fun `watching privately leaves no last time together`() {
        box.friends.put(1, friend)
        val runtime = box.runtime()
        box.privateViewing.set(true)
        runtime.noteTogether(withAlex)
        assertEquals(1_000, lastTogether())
        box.privateViewing.set(false)
        runtime.noteTogether(withAlex)
        assertTrue(lastTogether() > 1_000)
    }

    @Test
    fun `a kids profile needs the PIN to make friends`() {
        val runtime = box.runtime()
        box.active.value = 2
        box.limits[2] = RatingLimit.KIDS
        box.pass(1)
        assertFalse(runtime.mayAddFriends)
        box.kidsLock.open()
        assertTrue(runtime.mayAddFriends)
        box.active.value = 1
        assertTrue(runtime.mayAddFriends)
    }

    @Test
    fun `an invite shows once, however often it arrives`() {
        val runtime = listening()
        runtime.inviteFromAlex(copies = 2)
        assertEquals("Alex", runtime.invite.value?.invite?.name)
        runtime.dismissInvite()
        box.pass(1)
        assertNull(runtime.invite.value)
    }

    @Test
    fun `an invite waits until the player is closed`() {
        val runtime = listening()
        runtime.setPlayerOpen(true)
        runtime.inviteFromAlex()
        assertNull(runtime.invite.value)
        runtime.setPlayerOpen(false)
        box.pass(1)
        assertNotNull(runtime.invite.value)
    }

    @Test
    fun `an invite that grew old while a film played is not shown`() {
        val runtime = listening()
        runtime.setPlayerOpen(true)
        runtime.inviteFromAlex(sentSecondsAgo = PartyInvites.LIFETIME_SECONDS + 60)
        runtime.setPlayerOpen(false)
        box.pass(1)
        assertNull(runtime.invite.value)
    }

    @Test
    fun `a removed friend takes their invite along`() {
        val runtime = listening()
        runtime.inviteFromAlex()
        assertNotNull(runtime.invite.value)
        runtime.removeFriend(alex.publicKeyHex)
        box.pass(1)
        assertNull(runtime.invite.value)
        runtime.inviteFromAlex(code = "H7KQ34")
        assertNull(runtime.invite.value)
    }

    @Test
    fun `friends belong to the profile that made them`() {
        val runtime = listening()
        assertEquals(listOf("Alex"), runtime.friends.value.map { it.name })
        box.active.value = 2
        box.pass(1)
        assertEquals(emptyList<PartyFriend>(), runtime.friends.value)
    }
}
