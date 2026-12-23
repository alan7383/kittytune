package com.google.zxing

class WriterException(message: String?) : Exception(message)
enum class BarcodeFormat { QR_CODE }
enum class EncodeHintType { MARGIN, ERROR_CORRECTION, CHARACTER_SET }
