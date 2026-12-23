package org.w3c.dom

import org.xml.sax.SAXException

/** The part of the DOM the lyrics readers walk, over a small non-validating parser that refuses DTDs. */
open class Node internal constructor(val nodeType: Short, val nodeName: String, val nodeValue: String?) {
    var parentNode: Node? = null
        internal set
    val localName: String? get() = nodeName.substringAfter(':')
    internal val children = ArrayList<Node>()
    val childNodes = NodeList(children)
    val firstChild: Node? get() = children.firstOrNull()
    val textContent: String get() = nodeValue ?: children.joinToString("") { it.textContent }

    companion object {
        const val ELEMENT_NODE: Short = 1
        const val ATTRIBUTE_NODE: Short = 2
        const val TEXT_NODE: Short = 3
        const val CDATA_SECTION_NODE: Short = 4
    }
}

class NodeList internal constructor(private val nodes: List<Node>) {
    val length get() = nodes.size
    fun item(index: Int): Node = nodes[index]
}

class Element internal constructor(val tagName: String, attributes: List<Node>) : Node(ELEMENT_NODE, tagName, null) {
    val attributes: NodeList? = NodeList(attributes)
    private val named = attributes
    fun getAttribute(name: String): String = named.firstOrNull { it.nodeName == name }?.nodeValue.orEmpty()
    fun hasAttribute(name: String) = named.any { it.nodeName == name }
    fun getElementsByTagName(name: String): NodeList {
        val found = ArrayList<Node>()
        fun walk(e: Node) { e.children.forEach { if (it is Element && (name == "*" || it.tagName == name)) found += it; walk(it) } }
        walk(this)
        return NodeList(found)
    }
}

class Document internal constructor(val documentElement: Element?)

internal class XmlReader(private val s: String) {
    private var i = 0
    private fun fail(why: String): Nothing = throw SAXException("$why at $i")
    private fun until(end: String): String {
        val at = s.indexOf(end, i); if (at < 0) fail("Missing $end")
        return s.substring(i, at).also { i = at + end.length }
    }
    private fun blank() { while (i < s.length && s[i].isWhitespace()) i++ }
    private fun name(): String { val from = i; while (i < s.length && !s[i].isWhitespace() && s[i] !in "=/><\"'") i++; if (i == from) fail("Expected a name"); return s.substring(from, i) }

    private fun decode(t: String): String {
        if ('&' !in t) return t
        val out = StringBuilder(); var k = 0
        while (k < t.length) {
            if (t[k] != '&') { out.append(t[k++]); continue }
            val end = t.indexOf(';', k); if (end < 0) fail("Unfinished entity")
            when (val e = t.substring(k + 1, end)) {
                "amp" -> out.append('&'); "lt" -> out.append('<'); "gt" -> out.append('>'); "quot" -> out.append('"'); "apos" -> out.append('\'')
                else -> {
                    val code = if (e.startsWith("#x")) e.drop(2).toIntOrNull(16) else if (e.startsWith("#")) e.drop(1).toIntOrNull() else null
                    out.append(kotlin.Character.toChars(code?.takeIf { it in 1..0x10FFFF } ?: fail("Unknown entity $e")).concatToString())
                }
            }
            k = end + 1
        }
        return out.toString()
    }

    fun document(): Document {
        if (s.startsWith('\uFEFF')) i = 1
        var root: Element? = null
        val open = ArrayList<Element>()
        fun add(n: Node) { val p = open.last(); n.parentNode = p; p.children += n }
        while (i < s.length) {
            if (s[i] != '<') {
                val at = s.indexOf('<', i).let { if (it < 0) s.length else it }
                val text = s.substring(i, at); i = at
                if (open.isEmpty()) { if (text.isNotBlank()) fail("Text outside the root") } else add(Node(Node.TEXT_NODE, "#text", decode(text.replace("\r\n", "\n"))))
            } else if (s.startsWith("<!--", i)) { i += 4; until("-->") }
            else if (s.startsWith("<![CDATA[", i)) { i += 9; val t = until("]]>"); if (open.isEmpty()) fail("Text outside the root"); add(Node(Node.CDATA_SECTION_NODE, "#cdata-section", t)) }
            else if (s.startsWith("<?", i)) { i += 2; until("?>") }
            else if (s.startsWith("<!", i)) fail("DTDs are not supported")
            else if (s.startsWith("</", i)) {
                i += 2; val n = name(); blank(); if (i >= s.length || s[i] != '>') fail("Expected >"); i++
                if (open.isEmpty() || open.removeAt(open.lastIndex).tagName != n) fail("Unexpected </$n>")
            } else {
                i++; val n = name(); val attributes = ArrayList<Node>()
                while (true) {
                    blank(); if (i >= s.length) fail("Unfinished <$n")
                    if (s[i] == '>' || s[i] == '/') break
                    val a = name(); blank(); if (i >= s.length || s[i] != '=') fail("Expected ="); i++; blank()
                    val q = s.getOrNull(i); if (q != '"' && q != '\'') fail("Expected a quote"); i++
                    if (attributes.any { it.nodeName == a }) fail("Repeated $a")
                    attributes += Node(Node.ATTRIBUTE_NODE, a, decode(until(q.toString())))
                }
                val e = Element(n, attributes)
                if (open.isNotEmpty()) add(e) else if (root == null) root = e else fail("Second root")
                if (s[i] == '/') { if (s.getOrNull(i + 1) != '>') fail("Expected />"); i += 2 } else { i++; open += e }
            }
        }
        if (open.isNotEmpty()) fail("Unclosed <${open.last().tagName}>")
        if (root == null) fail("No root")
        return Document(root)
    }
}
