package dev.dimension.flare.common

import coil3.ImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.asImage
import coil3.decode.DecodeResult
import coil3.decode.Decoder
import coil3.decode.ImageSource
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import com.github.penfeizhou.animation.apng.APNGDrawable
import com.github.penfeizhou.animation.apng.decode.APNGParser
import okio.ByteString.Companion.decodeHex

internal class AnimatedPngDecoder(
    private val source: ImageSource,
) : Decoder {
    @OptIn(ExperimentalCoilApi::class)
    override suspend fun decode(): DecodeResult =
        DecodeResult(
            image = APNGDrawable.fromFile(source.file().toString()).asImage(),
            isSampled = false,
        )

    class Factory : Decoder.Factory {
        override fun create(
            result: SourceFetchResult,
            options: Options,
            imageLoader: ImageLoader,
        ): Decoder? {
            // Probe without consuming bytes or copying unrelated image streams to disk.
            val source = result.source.source()
            if (!source.rangeEquals(0, PNG_SIGNATURE)) return null
            // APNG requires acTL before the first IDAT. The fixed-size IHDR ends at byte 33.
            if (source.rangeEquals(8, IHDR_HEADER) && source.rangeEquals(37, IDAT)) return null
            return if (APNGParser.isAPNG(result.source.file().toString())) {
                AnimatedPngDecoder(result.source)
            } else {
                null
            }
        }

        private companion object {
            private val PNG_SIGNATURE = "89504e470d0a1a0a".decodeHex()
            private val IHDR_HEADER = "0000000d49484452".decodeHex()
            private val IDAT = "49444154".decodeHex()
        }
    }
}
