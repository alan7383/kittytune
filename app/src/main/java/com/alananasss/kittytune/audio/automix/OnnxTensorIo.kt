package com.alananasss.kittytune.audio.automix

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.TensorInfo
import android.util.Log
import java.util.Collections

internal object OnnxTensorIo {

    private const val TAG = "OnnxTensorIo"
    private val warnedRawTypes: MutableSet<OnnxJavaType> =
        Collections.synchronizedSet(HashSet())

    fun floatsOf(tensor: OnnxTensor): FloatArray {
        val type = runCatching { (tensor.info as? TensorInfo)?.type }.getOrNull()
        return when (type) {
            OnnxJavaType.FLOAT -> readFloatBuffer(tensor)
            OnnxJavaType.DOUBLE -> {
                val db = tensor.doubleBuffer
                val base = db.position()
                FloatArray(db.remaining()) { db.get(base + it).toFloat() }
            }
            OnnxJavaType.INT8, OnnxJavaType.UINT8, OnnxJavaType.BOOL -> {
                if (type != OnnxJavaType.BOOL && warnedRawTypes.add(type)) {
                    Log.w(
                        TAG,
                        "ONNX output tensor has raw integer dtype $type without graph DequantizeLinear; " +
                            "values are cast directly to Float without scale/zero-point dequantization"
                    )
                }
                val bb = tensor.byteBuffer
                val base = bb.position()
                if (type == OnnxJavaType.UINT8) {
                    FloatArray(bb.remaining()) { (bb.get(base + it).toInt() and 0xFF).toFloat() }
                } else {
                    FloatArray(bb.remaining()) { bb.get(base + it).toFloat() }
                }
            }
            OnnxJavaType.INT16 -> {
                if (warnedRawTypes.add(type)) {
                    Log.w(TAG, "ONNX output tensor has raw dtype INT16; casting without dequantization")
                }
                val sb = tensor.shortBuffer
                val base = sb.position()
                FloatArray(sb.remaining()) { sb.get(base + it).toFloat() }
            }
            OnnxJavaType.INT32 -> {
                val ib = tensor.intBuffer
                val base = ib.position()
                FloatArray(ib.remaining()) { ib.get(base + it).toFloat() }
            }
            OnnxJavaType.INT64 -> {
                val lb = tensor.longBuffer
                val base = lb.position()
                FloatArray(lb.remaining()) { lb.get(base + it).toFloat() }
            }
            else -> readFloatBuffer(tensor)
        }
    }

    private fun readFloatBuffer(tensor: OnnxTensor): FloatArray {
        val fb = runCatching { tensor.floatBuffer }
            .onFailure { t ->
                Log.w(TAG, "Failed reading floatBuffer from ONNX tensor (${tensor.info}): ${t.message}")
            }
            .getOrNull() ?: return FloatArray(0)
        val out = FloatArray(fb.remaining())
        fb.get(out)
        return out
    }
}
