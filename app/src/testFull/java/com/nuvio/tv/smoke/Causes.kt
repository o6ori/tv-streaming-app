package com.nuvio.tv.smoke

import androidx.compose.runtime.ExperimentalComposeRuntimeApi
import androidx.compose.runtime.RecomposeScope
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.tooling.CompositionObserver
import androidx.compose.runtime.tooling.CompositionObserverHandle
import androidx.compose.runtime.tooling.CompositionRegistrationObserver
import androidx.compose.runtime.tooling.ObservableComposition
import java.util.WeakHashMap

/** Says which value made which part of the screen be built again; for looking into a press with [Rebuilds]. */
@OptIn(ExperimentalComposeRuntimeApi::class)
internal object Causes : CompositionObserver, CompositionRegistrationObserver {
    private val names = WeakHashMap<RecomposeScope, String>()
    private val invalidated = WeakHashMap<RecomposeScope, MutableList<String>>()
    private val handles = mutableListOf<CompositionObserverHandle>()
    private var entering: RecomposeScope? = null
    private val seen = linkedMapOf<String, Int>()

    fun install() {
        Recomposer.runningRecomposers.value.forEach { info -> info.observe(this)?.let(handles::add) }
    }

    fun remove() { handles.forEach { it.dispose() }; handles.clear(); names.clear(); invalidated.clear() }
    fun start() = seen.clear()
    fun stop(): String = seen.entries.joinToString("\n") { "${it.value}x ${it.key}" }

    /** Called by [Rebuilds] with the name of the part that begins. */
    fun begins(name: String) {
        val scope = entering ?: return
        entering = null
        names[scope] = name
        invalidated.remove(scope)?.let { causes -> seen.merge("$name\n     ${causes.distinct().joinToString("\n     ")}", 1, Int::plus) }
    }

    override fun onCompositionRegistered(composition: ObservableComposition) { composition.setObserver(this).let(handles::add) }
    override fun onCompositionUnregistered(composition: ObservableComposition) = Unit
    override fun onBeginComposition(composition: ObservableComposition) = Unit
    override fun onScopeEnter(scope: RecomposeScope) { entering = scope }
    override fun onReadInScope(scope: RecomposeScope, value: Any) = Unit
    override fun onScopeExit(scope: RecomposeScope) { if (entering === scope) entering = null }
    override fun onEndComposition(composition: ObservableComposition) = Unit
    override fun onScopeInvalidated(scope: RecomposeScope, value: Any?) {
        invalidated.getOrPut(scope) { mutableListOf() } += value?.let(::describe) ?: "asked for"
    }

    /** A derived value does not say what it is, but what it was worked out from does. */
    private fun describe(value: Any): String {
        val plain = "${value.javaClass.simpleName} ${value.toString().take(120)}"
        if (value.javaClass.simpleName != "DerivedSnapshotState") return plain
        val from = runCatching {
            val calculation = value.javaClass.declaredFields.first { it.name == "calculation" }.apply { isAccessible = true }.get(value)
            calculation.javaClass.name.removePrefix("com.nuvio.tv.ui.")
        }.getOrDefault("?")
        return "$from $plain"
    }

    override fun onScopeDisposed(scope: RecomposeScope) { names.remove(scope); invalidated.remove(scope) }
}
