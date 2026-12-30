package com.example.frogreader.ui.reader

import java.util.concurrent.ConcurrentHashMap
import android.annotation.SuppressLint
import android.content.Context
import android.view.View
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.BasicFileAttributeView
import java.nio.file.attribute.FileTime
import java.security.MessageDigest
import kotlin.coroutines.resume

internal enum class MermaidTheme(val cacheBucket: String, val jsTheme: String) {
    LIGHT("light", "default"),
    BEIGE("beige", "neutral"),
    DARK("dark", "dark"),
}

private const val MERMAID_MAX_SOURCE_LENGTH = 16_384
private const val MERMAID_MAX_SVG_BYTES = 1_048_576
private const val MERMAID_CACHE_BYTES = 32L * 1024 * 1024

internal fun mermaidSvgCacheKey(source: String, theme: MermaidTheme): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(source.encodeToByteArray())
    val hex = buildString(digest.size * 2) {
        for (byte in digest) {
            val value = byte.toInt() and 0xff
            append("0123456789abcdef"[value ushr 4])
            append("0123456789abcdef"[value and 0xf])
        }
    }
    // Bump the bucket revision when the vendored engine or SVG conversion changes.
    val revision = if (theme == MermaidTheme.DARK) 5 else 4
    return "${hex}_${theme.cacheBucket}-v$revision.svg"
}

internal class MermaidSvgCache(
    private val directory: File,
    private val maxBytes: Long = MERMAID_CACHE_BYTES,
) {
    private var lastAccessMillis = 0L

    @Synchronized
    fun read(key: String): File? {
        val file = File(directory, key)
        if (!file.isFile || file.length() !in 1..MERMAID_MAX_SVG_BYTES.toLong()) return null
        touch(file)
        return file
    }

    @Synchronized
    fun write(key: String, svg: String): File? {
        val content = svg.encodeToByteArray()
        if (content.isEmpty() || content.size > MERMAID_MAX_SVG_BYTES || content.size > maxBytes) return null
        return try {
            if (!directory.isDirectory && !directory.mkdirs()) return null
            // A previous Android process can die between writing and publishing a file.
            directory.listFiles { file -> file.extension == "tmp" }?.forEach(File::delete)
            val target = File(directory, key)
            val staging = File.createTempFile("mermaid-", ".tmp", directory)
            try {
                staging.writeBytes(content)
                Files.move(
                    staging.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING,
                )
                touch(target)
                trim(target)
                target
            } finally {
                staging.delete()
            }
        } catch (_: IOException) {
            null
        }
    }

    private fun touch(file: File) {
        lastAccessMillis = maxOf(System.currentTimeMillis(), lastAccessMillis + 1L)
        try {
            // Coil's raster key uses mtime. Updating access time preserves it.
            Files.getFileAttributeView(file.toPath(), BasicFileAttributeView::class.java)
                .setTimes(null, FileTime.fromMillis(lastAccessMillis), null)
        } catch (_: IOException) {
            // Android can reclaim the cached file at any time.
        }
    }

    private fun trim(newest: File) {
        val entries = directory.listFiles { file -> file.extension == "svg" && file.isFile }.orEmpty()
        var total = entries.sumOf(File::length)
        if (total <= maxBytes) return
        for (file in entries.sortedBy(::lastAccess)) {
            if (file == newest) continue
            val size = file.length()
            if (file.delete()) total -= size
            if (total <= maxBytes) return
        }
    }

    private fun lastAccess(file: File): Long = try {
        Files.getFileAttributeView(file.toPath(), BasicFileAttributeView::class.java)
            .readAttributes().lastAccessTime().toMillis()
    } catch (_: IOException) {
        file.lastModified()
    }
}

internal class MermaidSvgRenderer(
    private val cache: MermaidSvgCache,
    private val renderSvg: suspend (String, MermaidTheme) -> String?,
) {
    constructor(context: Context) : this(
        cache = MermaidSvgCache(File(context.cacheDir, "mermaid_svg")),
        renderSvg = MermaidWebView(context.applicationContext)::render,
    )

    private val renderLock = Mutex()

    /** Diagrams that came to nothing. The second try is for a phone that was slow to start its browser. */
    private val failures = ConcurrentHashMap<String, Int>()

    suspend fun render(source: String, theme: MermaidTheme): File? {
        if (source.isBlank() || source.length > MERMAID_MAX_SOURCE_LENGTH) return null
        return withContext(Dispatchers.IO) {
            val key = mermaidSvgCacheKey(source, theme)
            cache.read(key) ?: renderLock.withLock {
                cache.read(key) ?: if ((failures[key] ?: 0) >= 2) null else {
                    renderAndCache(source, theme, key).also { if (it == null) failures.merge(key, 1, Int::plus) }
                }
            }
        }
    }

    private suspend fun renderAndCache(source: String, theme: MermaidTheme, key: String): File? = try {
        val svg = withTimeoutOrNull(5_000L) { renderSvg(source, theme) }
        svg?.takeIf { it.startsWith("<svg ") && it.endsWith("</svg>") }?.let { cache.write(key, it) }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: RuntimeException) {
        // WebView can be unavailable on devices where its provider is disabled.
        null
    }
}

private const val MERMAID_ORIGIN = "https://appassets.androidplatform.net/mermaid/"
private const val MERMAID_PAGE = "${MERMAID_ORIGIN}mermaid_render.html"

/** Detached from the view hierarchy with a dedicated, allowlisted local HTTPS origin. */
private class MermaidWebView(private val context: Context) {
    @SuppressLint("SetJavaScriptEnabled")
    suspend fun render(source: String, theme: MermaidTheme): String? = withContext(Dispatchers.Main.immediate) {
        val loaded = CompletableDeferred<Boolean>()
        var rendererGone = false
        val view = WebView(context)
        try {
            view.settings.apply {
                javaScriptEnabled = true
                blockNetworkLoads = true
                allowFileAccess = false
                allowContentAccess = false
                domStorageEnabled = false
                javaScriptCanOpenWindowsAutomatically = false
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                cacheMode = WebSettings.LOAD_NO_CACHE
            }
            view.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
                    val url = request.url.toString()
                    val mimeType = when (url) {
                        MERMAID_PAGE -> "text/html"
                        "${MERMAID_ORIGIN}mermaid.min.js", "${MERMAID_ORIGIN}mermaid_render.js" -> "text/javascript"
                        else -> null
                    }
                    if (request.method == "GET" && mimeType != null) {
                        try {
                            return WebResourceResponse(mimeType, "UTF-8", context.assets.open("mermaid/${url.substringAfterLast('/')}"))
                        } catch (_: IOException) {
                            // A missing packaged asset takes the code fallback.
                        }
                    }
                    return WebResourceResponse("text/plain", "UTF-8", 403, "Forbidden", emptyMap(), null)
                }

                override fun onPageFinished(view: WebView, url: String) {
                    loaded.complete(url == MERMAID_PAGE)
                }

                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                    if (request.isForMainFrame) loaded.complete(false)
                }

                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                    rendererGone = true
                    loaded.complete(false)
                    view.destroy()
                    return true
                }
            }

            // Give Chromium a viewport even though this WebView is never attached.
            val width = 960
            val height = 720
            view.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
            )
            view.layout(0, 0, width, height)
            view.loadUrl(MERMAID_PAGE)
            if (!loaded.await() || rendererGone) return@withContext null
            val sourceArg = JSONObject.quote(source)
                .replace("\u2028", "\\u2028")
                .replace("\u2029", "\\u2029")
            val started = view.evaluate("typeof renderMermaid === 'function' && renderMermaid($sourceArg, '${theme.jsTheme}')")
            if (started != "true") return@withContext null
            readSvgResult(view) { rendererGone }
        } finally {
            if (!rendererGone) view.destroy()
        }
    }

    private suspend fun readSvgResult(view: WebView, rendererGone: () -> Boolean): String? {
        while (!rendererGone()) {
            val value = view.evaluate("globalThis.mermaidSvgResult")
            if (value != "null") return (JSONTokener(value).nextValue() as? String)?.takeIf(String::isNotEmpty)
            delay(40L)
        }
        return null
    }

    private suspend fun WebView.evaluate(script: String): String = suspendCancellableCoroutine { continuation ->
        evaluateJavascript(script) { result ->
            if (continuation.isActive) continuation.resume(result ?: "null")
        }
    }
}
