package com.nuvio.tv.ui.screens.scout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** What the picks say on screen: this app's own name, and a plain sentence for every reason. */
class ForYouTextTest {
    private val res = listOf(File("src/main/res"), File("app/src/main/res")).first { it.isDirectory }

    private fun texts(folder: File): List<Pair<String, String>> = folder.listFiles().orEmpty()
        .filter { it.extension == "xml" }
        .flatMap { file ->
            val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
            listOf("string", "item").flatMap { tag ->
                val found = root.getElementsByTagName(tag)
                (0 until found.length).map { found.item(it) as Element }.map { element ->
                    val name = element.getAttribute("name").ifEmpty { (element.parentNode as Element).getAttribute("name") }
                    name to element.textContent.replace("\\n", " ")
                }
            }
        }

    @Test
    fun `no text shown calls the app or the picks by another app's name`() {
        val folders = res.listFiles().orEmpty().filter { it.name.startsWith("values") }
        assertTrue(folders.size > 30)
        val wrong = folders.flatMap { folder ->
            texts(folder).filter { (name, text) -> name !in ATTRIBUTION && OTHER_NAMES.containsMatchIn(text) }.map { "${folder.name}/${it.first}" }
        }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test
    fun `every reason is a plain sentence`() {
        val english = texts(File(res, "values")).toMap()
        assertEquals("Because you liked Dune", english.getValue("scout_why_liked").format("Dune"))
        assertEquals("Because you watched Dune", english.getValue("scout_row_because_title").format("Dune"))
        listOf("scout_why_everyone", "scout_why_both", "scout_why_finished", "scout_why_gem", "scout_why_well_rated", "scout_why_new").forEach { name ->
            val sentence = english.getValue(name)
            assertTrue("$name: $sentence", sentence.first().isUpperCase() && sentence.endsWith(".") && ' ' in sentence)
        }
    }

    private companion object {
        val OTHER_NAMES = Regex("(?<![A-Za-z])(Scout|Arc)(?![a-z])")
        /** The licence asks for the first two; the third is a curve of light. */
        val ATTRIBUTION = setOf("about_made_with_love", "licenses_attributions_nuvio_title", "v2_intro_style_arc_of_light")
    }
}
