package com.example.frogreader.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.data.ReaderSettings
import com.example.frogreader.data.ReadingMode
import com.example.frogreader.data.model.ReadingProgress
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking

private const val Prose = "Up went a handful of soft snow, and the head turned at once, showing a face which lost its listless look in a minute."

/** Pictures at the side of the text, with short and long paragraphs beside them, in both reading modes. */
internal fun AppDriver.figures(app: FrogReaderApp) {
    writeFigureBook(File(app.filesDir, "books/sample-dune.epub"))
    for (mode in ReadingMode.entries) {
        runBlocking {
            app.bookRepository.saveReaderSettings("dune", ReaderSettings(readingMode = mode))
            app.bookRepository.saveProgress("dune", ReadingProgress(chapterIndex = 0, elementIndex = 0, fraction = 0f, totalPages = 9))
        }
        restart()
        settle(4_000)
        drag(.4f, .885f, .885f, holdMillis = 64, steps = 0)
        settle(3_000)
        // The book may open a few pages in: go back to its first figure.
        if (mode == ReadingMode.PAGES) repeat(4) { swipe(.1f, .9f, .5f); settle(1_200) }
        repeat(6) { step ->
            shot("58_figures_${mode.name.lowercase()}_$step")
            if (mode == ReadingMode.SCROLL) scroll(900f) else swipe(.9f, .1f, .5f)
            settle(1_200)
        }
    }
    runBlocking { app.bookRepository.saveReaderSettings("dune", ReaderSettings()) }
    restart()
}

private fun writeFigureBook(file: File) = ZipOutputStream(file.outputStream()).use { zip ->
    fun entry(path: String, bytes: ByteArray) {
        zip.putNextEntry(ZipEntry(path))
        zip.write(bytes)
        zip.closeEntry()
    }
    fun figure(side: String, image: String, width: Int, height: Int, caption: String = "") =
        """<div class="fig$side" style="width: ${width}px;"><img alt="A tower" src="$image" style="width: ${width}px; height: ${height}px"/>$caption</div>"""
    val talk = listOf("Better, thank you. I've had a bad cold, and been shut up a week.", "I'm sorry. What do you amuse yourself with?",
        "Nothing; it's as dull as tombs up here.", "Don't you read?", "Not much; they won't let me.", "Can't somebody read to you?")
        .joinToString("") { "<p>\"$it\"</p>" }
    entry("META-INF/container.xml", """<container><rootfiles><rootfile full-path="OPS/book.opf"/></rootfiles></container>""".encodeToByteArray())
    entry("OPS/book.opf", """<package xmlns="http://www.idpf.org/2007/opf" version="2.0"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
        <dc:title>Dune</dc:title><dc:language>en</dc:language></metadata><manifest>
        <item id="c1" href="ch1.xhtml" media-type="application/xhtml+xml"/><item id="css" href="book.css" media-type="text/css"/>
        <item id="tall" href="tall.png" media-type="image/png"/><item id="low" href="low.png" media-type="image/png"/>
        </manifest><spine><itemref idref="c1"/></spine></package>""".encodeToByteArray())
    entry("OPS/book.css", """p { margin-top: .5em; margin-bottom: .5em; text-align: justify; text-indent: 1em }
        .figleft { float: left; clear: left; margin: 1em 1em 1em 0; padding: 0; text-align: center }
        .figright { float: right; clear: right; margin: 1em 0 1em 1em; padding: 0; text-align: center }
        .caption { font-size: .8em; text-indent: 0; text-align: center }
        .framed { background-color: #dfe8d8; border: 1px solid #446644; padding: .3em }
        blockquote { margin: 1em 2em }""".encodeToByteArray())
    entry("OPS/tall.png", tower(311, 700))
    entry("OPS/low.png", tower(400, 420))
    entry("OPS/ch1.xhtml", """<html xmlns="http://www.w3.org/1999/xhtml"><head><title/><link rel="stylesheet" href="book.css"/></head><body>
        <h1>Being neighborly</h1><p>$Prose</p>
        ${figure("left", "tall.png", 311, 700)}<p>Laurie opened the window, and croaked out as hoarsely as a raven,</p>$talk<p>$Prose $Prose</p><p>$Prose</p>
        ${figure("right", "low.png", 400, 420, "<p class=\"caption\">The tower.</p>")}<p>Yes.</p><blockquote><p>$Prose</p></blockquote><p class="framed">A line in a frame of its own.</p>$talk
        ${figure("left", "low.png", 400, 420)}<p>Only this stands beside it.</p><h2>And below it a new part</h2>$talk
        ${figure("right", "tall.png", 311, 700)}<p>${"$Prose ".repeat(8)}</p>$talk$talk
        </body></html>""".encodeToByteArray())
}

/** Stripes and a frame: a seam between two parts of the picture would show at once. */
private fun tower(width: Int, height: Int): ByteArray {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(Color.rgb(222, 214, 196))
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(96, 72, 60); strokeWidth = 6f; style = Paint.Style.STROKE }
    canvas.drawRect(3f, 3f, width - 3f, height - 3f, paint)
    for (step in 1..9) canvas.drawLine(0f, height * step / 10f, width.toFloat(), height * (step - 1) / 10f, paint)
    canvas.drawLine(width / 2f, 0f, width / 2f, height.toFloat(), paint)
    return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
}
