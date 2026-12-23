package org.xml.sax

open class SAXException(message: String? = null) : Exception(message)
class InputSource(internal val reader: java.io.Reader)
