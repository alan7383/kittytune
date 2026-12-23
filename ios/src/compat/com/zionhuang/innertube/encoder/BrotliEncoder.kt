package com.zionhuang.innertube.encoder

import io.ktor.client.plugins.compression.ContentEncodingConfig

/** Nothing to install: NSURLSession asks for brotli and decodes it by itself. */
@Suppress("UnusedReceiverParameter")
fun ContentEncodingConfig.brotli(quality: Float? = null) = Unit
