package com.raulshma.jellyplay.feature.book

import java.io.InputStream
import javax.imageio.ImageIO

internal actual fun platformImageBoundsDecoder(): ImageBoundsDecoder = JvmImageBoundsDecoder

internal object JvmImageBoundsDecoder : ImageBoundsDecoder {
    override fun readBounds(stream: InputStream): PageDimensions? = runCatching {
        val iis = ImageIO.createImageInputStream(stream) ?: return@runCatching null
        try {
            val readers = ImageIO.getImageReaders(iis)
            if (!readers.hasNext()) return@runCatching null
            val reader = readers.next()
            try {
                reader.input = iis
                val width = reader.getWidth(0)
                val height = reader.getHeight(0)
                if (width > 0 && height > 0) PageDimensions(width, height) else null
            } finally {
                runCatching { reader.dispose() }
            }
        } finally {
            runCatching { iis.close() }
        }
    }.getOrNull()
}
