@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.alananasss.kittytune.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.cValue
import platform.AVFoundation.*
import platform.CoreGraphics.CGRect
import platform.UIKit.UIDevice
import platform.UIKit.UIDeviceOrientation
import platform.UIKit.UIView
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue
import platform.darwin.dispatch_get_main_queue

/** The camera, reporting the first QR code it sees, once. The system finds the code itself. */
@Composable
fun QrScannerPreview(onDetected: (String) -> Unit, modifier: Modifier = Modifier) {
    val latest = rememberUpdatedState(onDetected)
    val scanner = remember { Scanner { latest.value(it) } }
    DisposableEffect(scanner) { scanner.start(); onDispose { scanner.stop() } }
    UIKitView(factory = { scanner.view }, modifier = modifier)
}

private class Scanner(private val found: (String) -> Unit) : NSObject(), AVCaptureMetadataOutputObjectsDelegateProtocol {
    private val session = AVCaptureSession()
    private val layer = AVCaptureVideoPreviewLayer(session = session).also { it.videoGravity = AVLayerVideoGravityResizeAspectFill }
    private var done = false
    val view = Preview(layer)

    init {
        val input = AVCaptureDevice.defaultDeviceWithMediaType(AVMediaTypeVideo)?.let { AVCaptureDeviceInput.deviceInputWithDevice(it, null) }
        val output = AVCaptureMetadataOutput()
        if (input != null && session.canAddInput(input) && session.canAddOutput(output)) {
            session.addInput(input); session.addOutput(output)
            output.setMetadataObjectsDelegate(this, dispatch_get_main_queue()); output.metadataObjectTypes = listOf(AVMetadataObjectTypeQRCode)
        }
    }
    // Starting blocks until the camera runs.
    fun start() = dispatch_async(dispatch_get_global_queue(0, 0u)) { session.startRunning() }
    fun stop() = dispatch_async(dispatch_get_global_queue(0, 0u)) { session.stopRunning() }
    override fun captureOutput(output: AVCaptureOutput, didOutputMetadataObjects: List<*>, fromConnection: AVCaptureConnection) {
        val text = didOutputMetadataObjects.firstNotNullOfOrNull { (it as? AVMetadataMachineReadableCodeObject)?.stringValue } ?: return
        if (!done) { done = true; found(text) }
    }
}

private class Preview(private val picture: AVCaptureVideoPreviewLayer) : UIView(cValue<CGRect>()) {
    init { layer.addSublayer(picture) }
    override fun layoutSubviews() {
        super.layoutSubviews(); picture.frame = bounds
        picture.connection?.takeIf { it.supportsVideoOrientation }?.videoOrientation = when (UIDevice.currentDevice.orientation) {
            UIDeviceOrientation.UIDeviceOrientationLandscapeLeft -> AVCaptureVideoOrientationLandscapeRight
            UIDeviceOrientation.UIDeviceOrientationLandscapeRight -> AVCaptureVideoOrientationLandscapeLeft
            else -> AVCaptureVideoOrientationPortrait
        }
    }
}
