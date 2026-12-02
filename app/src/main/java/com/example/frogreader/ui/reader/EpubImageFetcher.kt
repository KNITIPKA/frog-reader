package com.example.frogreader.ui.reader

import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.key.Keyer
import coil3.map.Mapper
import coil3.request.Options
import com.example.frogreader.data.parser.EpubArchiveImageRef
import com.example.frogreader.data.parser.ReaderResourceLimits
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.Buffer
import java.io.IOException

/**
 * Source identity attached to [ImageSource.metadata] for EPUB archive entries so
 * [CachedSvgDecoder] can key its raster disk cache against the source `.epub`
 * file's stat metadata and entry name without extracting the SVG to `imagesDir`.
 */
internal class EpubImageSourceMetadata(
    val canonicalRef: String,
    val epubLength: Long,
    val epubLastModified: Long,
) : ImageSource.Metadata()

/** Maps raw `epub-entry://` strings into parsed references for Coil. */
internal class EpubImageStringMapper : Mapper<String, EpubArchiveImageRef.Parsed> {
    override fun map(data: String, options: Options): EpubArchiveImageRef.Parsed? =
        EpubArchiveImageRef.parse(data)
}

/** Stat-aware Coil cache keyer for EPUB archive image references. */
internal class EpubImageKeyer : Keyer<EpubArchiveImageRef.Parsed> {
    override fun key(data: EpubArchiveImageRef.Parsed, options: Options): String {
        val file = data.epubFile
        return "${data.canonicalRef}:${file.length()}:${file.lastModified()}"
    }
}

/**
 * Lazily reads a single image entry directly from an `.epub` ZIP archive via
 * Rust (`epub_zip.rs` + `zlib-rs`) off the main thread and hands its bytes to
 * Coil's decoding pipeline (bitmap, animated GIF/WebP, and [CachedSvgDecoder]).
 */
internal class EpubImageFetcher(
    private val ref: EpubArchiveImageRef.Parsed,
    private val options: Options,
    private val limits: ReaderResourceLimits = ReaderResourceLimits.DEFAULT,
) : Fetcher {
    override suspend fun fetch(): FetchResult = withContext(Dispatchers.IO) {
        val epubFile = ref.epubFile
        val length = epubFile.length()
        val lastModified = epubFile.lastModified()
        val bytes = EpubArchiveImageRef.readBytes(ref, limits)
            ?: throw IOException("Could not read EPUB image entry: ${ref.entryPath}")
        val buffer = Buffer().write(bytes)
        SourceFetchResult(
            source = ImageSource(
                source = buffer,
                fileSystem = options.fileSystem,
                metadata = EpubImageSourceMetadata(
                    canonicalRef = ref.canonicalRef,
                    epubLength = length,
                    epubLastModified = lastModified,
                ),
            ),
            mimeType = ref.mimeType,
            dataSource = DataSource.DISK,
        )
    }

    class Factory(
        private val limits: ReaderResourceLimits = ReaderResourceLimits.DEFAULT,
    ) : Fetcher.Factory<EpubArchiveImageRef.Parsed> {
        override fun create(
            data: EpubArchiveImageRef.Parsed,
            options: Options,
            imageLoader: ImageLoader,
        ): Fetcher = EpubImageFetcher(data, options, limits)
    }
}
