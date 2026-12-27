package com.nuvio.tv.core.scout.ask

import android.content.Context
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.ratinglimit.RatingLimit
import com.nuvio.tv.core.ratinglimit.RatingLimitGate
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Asking is not for a profile limited to PG or younger: what an AI writes back has no rating. */
internal fun askSuits(limit: RatingLimit?): Boolean = limit == null || limit.highest > RatingLimit.PG.highest

/**
 * Whether anything may be sent to an AI service: the profile suits, it has a key, and the viewer has read what is sent
 * to that service and pressed OK. The OK is per profile and per service, and goes with the profile.
 */
@Singleton
class AskDoor @Inject constructor(
    @ApplicationContext private val context: Context,
    private val vault: AskKeyVault,
    private val limits: dagger.Lazy<RatingLimitGate>,
    private val profiles: ProfileManager
) {
    private fun file() = File(context.filesDir, "scout/ask_ok_${profiles.activeProfileId.value}.json")

    fun suits(): Boolean = askSuits(limits.get().activeLimit())

    fun config(): AskConfig? = if (suits()) vault.current().activeConfig else null

    /** The service to use without asking first; null means that nothing leaves the box. */
    fun agreedConfig(): AskConfig? = config()?.takeIf { agreed(it.provider) }

    @Synchronized
    fun agreed(provider: AskProvider): Boolean = provider.id in read()

    @Synchronized
    fun agree(provider: AskProvider) = write(read() + provider.id)

    /** With its key gone, a service is a new one again. */
    @Synchronized
    fun withdraw(provider: AskProvider) = write(read() - provider.id)

    private fun read(): Set<String> = runCatching { file().readLines().filter(String::isNotBlank).toSet() }.getOrDefault(emptySet())

    private fun write(ids: Set<String>) {
        file().apply { parentFile?.mkdirs() }.writeText(ids.joinToString("\n"))
    }
}
