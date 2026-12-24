package com.example.frogreader.engine

import androidx.annotation.Keep

/** Paper grain for the background of the app. Names and signatures are part of the JNI ABI. */
@Keep
internal object RustGrainNative {
    /** [size] x [size] grey pixels around 128 with a deviation of 32. Blurs are in pixels. */
    @Keep
    external fun tile(size: Int, fine: Float, coarse: Float): ByteArray?
}
