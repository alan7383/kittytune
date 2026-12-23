package javax.xml.parsers

import org.w3c.dom.Document
import org.w3c.dom.XmlReader
import org.xml.sax.InputSource

class ParserConfigurationException(message: String? = null) : Exception(message)

/** The parser never reads a DTD nor an external entity, so the features that forbid them are already on. */
class DocumentBuilderFactory private constructor() {
    var isNamespaceAware = false
    var isXIncludeAware = false
    fun setExpandEntityReferences(on: Boolean) = Unit
    fun setFeature(name: String, value: Boolean) = Unit
    fun setAttribute(name: String, value: Any) = Unit
    fun newDocumentBuilder() = DocumentBuilder()
    companion object { fun newInstance() = DocumentBuilderFactory() }
}

class DocumentBuilder internal constructor() {
    fun setEntityResolver(resolver: (String?, String?) -> InputSource?) = Unit
    fun parse(source: InputSource): Document = XmlReader(source.reader.readText()).document()
}
