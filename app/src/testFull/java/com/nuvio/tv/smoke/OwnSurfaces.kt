package com.nuvio.tv.smoke

import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.LayoutInfo
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.SemanticsProperties

/**
 * A part of the picture that Fire OS 7 draws into memory of its own before it reaches the screen, for as long as it is
 * there: everything half see-through (`RenderProperties.promotedToLayer` in Android's drawing code), and whatever asks
 * for it. The memory is counted in blocks of 64 by 64 points, four bytes each.
 */
internal class OwnSurface(val width: Int, val height: Int, val why: String, val where: String) {
    val bytes: Long get() = blocks(width) * blocks(height) * 4
    private fun blocks(px: Int) = (px + 63L) / 64 * 64
    override fun toString() = "%5d kB %4dx%-4d %-22s %s".format(bytes / 1024, width, height, why, where)
}

internal fun View.ownSurfaces(): List<OwnSurface> {
    val found = mutableListOf<OwnSurface>()
    fun views(view: View) {
        if (view.javaClass.name == "androidx.compose.ui.platform.AndroidComposeView") nodes(view.read("getRoot")!!, "", found)
        (view as? ViewGroup)?.let { group -> (0 until group.childCount).forEach { views(group.getChildAt(it)) } }
    }
    views(this)
    return found
}

private fun nodes(node: Any, path: String, found: MutableList<OwnSurface>) {
    node as LayoutInfo
    val words = runCatching {
        node.read("getSemanticsConfiguration")?.let { config ->
            config as androidx.compose.ui.semantics.SemanticsConfiguration
            config.getOrElseNullable(SemanticsProperties.Text) { null }?.joinToString { it.text }
                ?: config.getOrElseNullable(SemanticsProperties.ContentDescription) { null }?.joinToString()
                ?: config.getOrElseNullable(SemanticsProperties.TestTag) { null }
        }
    }.getOrNull()
    val here = if (words == null) path else "$path/${words.take(24)}"
    var coordinator: Any? = node.read("getOuterCoordinator")
    while (coordinator != null) {
        val layer = coordinator.read("getLayer")
        if (layer != null) {
            val graphics = layer.field("graphicsLayer") as GraphicsLayer
            val asks = graphics.compositingStrategy == CompositingStrategy.Offscreen || graphics.blendMode != BlendMode.SrcOver ||
                graphics.colorFilter != null
            val seeThrough = graphics.alpha > 0f && graphics.alpha < 1f && graphics.compositingStrategy != CompositingStrategy.ModulateAlpha
            if ((asks || seeThrough) && graphics.size.width > 0 && graphics.size.height > 0) {
                val at = (coordinator as LayoutCoordinates).takeIf { it.isAttached }?.positionInRoot()
                val why = if (asks) "asks" else "alpha %.2f".format(graphics.alpha)
                found += OwnSurface(
                    graphics.size.width, graphics.size.height, why,
                    "at ${at?.x?.toInt()},${at?.y?.toInt()} $here <${node.getModifierInfo().joinToString(" ") { it.modifier.javaClass.simpleName }.take(160)}>"
                )
            }
        }
        coordinator = coordinator.read("getWrapped")
    }
    val children = node.read("getZSortedChildren") ?: return
    val size = children.read("getSize") as Int
    @Suppress("UNCHECKED_CAST")
    val content = children.javaClass.getField("content").get(children) as Array<Any?>
    repeat(size) { nodes(content[it]!!, here, found) }
}

/** Compose's own names carry its module's name at the end. */
private fun Any.read(name: String): Any? {
    var type: Class<*>? = javaClass
    while (type != null) {
        type.declaredMethods.firstOrNull { it.parameterCount == 0 && !it.isSynthetic && (it.name == name || it.name.startsWith("$name$")) }
            ?.let { return it.apply { isAccessible = true }.invoke(this) }
        type = type.superclass
    }
    error("${javaClass.name} has no $name")
}

private fun Any.field(name: String): Any? = javaClass.getDeclaredField(name).apply { isAccessible = true }.get(this)
