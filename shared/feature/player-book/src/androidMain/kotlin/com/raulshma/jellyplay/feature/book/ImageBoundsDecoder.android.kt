package com.raulshma.jellyplay.feature.book

import android.graphics.BitmapFactory
import java.io.InputStream

internal actual fun platformImageBoundsDecoder(): ImageBoundsDecoder = AndroidImageBoundsDecoder

internal object AndroidImageBoundsDecoder : ImageBoundsDecoder {
    override fun readBounds(stream: InputStream): PageDimensions? = runCatching {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeStream(stream, null, opts)
        if (opts.outWidth > 0 && opts.outHeight > 0) {
            PageDimensions(opts.outWidth, opts.outHeight)
        } else {
            null
        }
    }.getOrNull()
}
