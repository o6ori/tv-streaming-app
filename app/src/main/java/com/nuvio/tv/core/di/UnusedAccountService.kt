package com.nuvio.tv.core.di

import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.status.SessionStatus
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * The account service's parts for an app without accounts. Building the real client takes a large share of a cold start
 * and dozens of classes ask for one of its parts, so each part is built only when something really calls it.
 */
internal object UnusedAccountService {
    inline fun <reified T : Any> onFirstUse(noinline build: () -> T): T = onFirstUse(T::class.java, { null }, build)

    /** Always signed out, which the real one also says at once when nothing is stored. */
    fun signedOutAuth(build: () -> Auth): Auth {
        val status = MutableStateFlow<SessionStatus>(SessionStatus.NotAuthenticated())
        val signedOut = setOf(
            "currentSessionOrNull", "currentUserOrNull", "currentAccessTokenOrNull", "currentIdentitiesOrNull"
        )
        return onFirstUse(
            Auth::class.java,
            { method ->
                when (method.name) {
                    "getSessionStatus" -> Answer(status)
                    in signedOut -> Answer(null)
                    else -> null
                }
            },
            build
        )
    }

    class Answer(val value: Any?)

    fun <T : Any> onFirstUse(type: Class<T>, answer: (Method) -> Answer?, build: () -> T): T {
        val real = lazy(build)
        val proxy = Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { self, method, args ->
            if (method.declaringClass == Any::class.java) {
                when (method.name) {
                    "equals" -> self === args[0]
                    "hashCode" -> System.identityHashCode(self)
                    else -> "${type.simpleName}, built on first use"
                }
            } else {
                val known = answer(method)
                if (known != null) known.value
                else try {
                    method.invoke(real.value, *(args ?: emptyArray()))
                } catch (e: InvocationTargetException) {
                    throw e.targetException
                }
            }
        }
        return type.cast(proxy)!!
    }
}
