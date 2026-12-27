package com.nuvio.tv.core.account

import org.junit.rules.ExternalResource

/** For the tests of the key and link syncing that Curtain has switched off. */
class WithKeysSynced : ExternalResource() {
    // At once, since a test may build what it tests in its own fields.
    init { AccountKeys.synced = true }
    override fun after() { AccountKeys.synced = com.nuvio.tv.core.build.AppScope.ACCOUNT_KEYS }
}
