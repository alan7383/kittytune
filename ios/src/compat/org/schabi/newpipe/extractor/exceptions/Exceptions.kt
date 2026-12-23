package org.schabi.newpipe.extractor.exceptions

open class ExtractionException(message: String?, cause: Throwable? = null) : Exception(message, cause)
open class ParsingException(message: String?, cause: Throwable? = null) : ExtractionException(message, cause)
class ContentNotAvailableException(message: String?) : ParsingException(message)
