package com.nuvio.tv.smoke

import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi

/** Writes down which parts of the screen the app builds, as a tree, so that wasted building after a press shows. */
@OptIn(InternalComposeTracingApi::class)
internal object Rebuilds : CompositionTracer {
    private class Node(val name: String) { var count = 0; val children = linkedMapOf<String, Node>() }
    private var root = Node("")
    private val open = ArrayDeque<Node>()
    var on = false

    fun install() = Composer.setTracer(this)
    fun start() { root = Node(""); open.clear(); open.add(root); on = true }

    fun stop(): String {
        on = false
        return StringBuilder().also { out -> root.children.values.forEach { print(it, 0, out) } }.toString()
    }

    fun counts(): Map<String, Int> {
        val all = hashMapOf<String, Int>()
        fun add(node: Node) { all.merge(node.name.substringBefore(' '), node.count, Int::plus); node.children.values.forEach(::add) }
        root.children.values.forEach(::add)
        return all
    }

    private fun print(node: Node, depth: Int, out: StringBuilder) {
        if (node.count > 0) out.append(" ".repeat(depth)).append(node.count).append("x ").append(node.name).append('\n')
        node.children.values.forEach { print(it, depth + 1, out) }
    }

    override fun isTraceInProgress(): Boolean = on
    override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {
        val name = info.removePrefix("com.nuvio.tv.ui.")
        Causes.begins(name)
        val node = open.last().children.getOrPut(name) { Node(name) }
        node.count++
        open.add(node)
    }
    override fun traceEventEnd() { if (open.size > 1) open.removeLast() }
}
