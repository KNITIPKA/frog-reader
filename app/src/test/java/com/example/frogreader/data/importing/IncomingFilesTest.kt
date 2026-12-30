package com.example.frogreader.data.importing

import android.content.Intent
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Any app can start this one, so what it hands over is not trusted. */
@RunWith(RobolectricTestRunner::class)
class IncomingFilesTest {
    private val own = "knitipka.frogreader"
    private val book = Uri.parse("content://com.android.providers.downloads.documents/document/12")
    private val other = Uri.parse("content://org.telegram.messenger.provider/media/war.fb2")

    private fun files(intent: Intent) = incomingFiles(intent, own)

    @Test
    fun `open with and share bring the file`() {
        assertEquals(listOf(book), files(Intent(Intent.ACTION_VIEW, book)))
        assertEquals(listOf(book), files(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, book)))
        assertEquals(
            listOf(book, other),
            files(Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(book, other, book))),
        )
    }

    @Test
    fun `private files of the app cannot be asked for`() {
        listOf(
            "file:///data/data/$own/files/databases/frogreader.db",
            "content://$own.bookfiles/books/a.epub",
            "content://0@$own.bookfiles/books/a.epub",
            "content:///books/a.epub",
            "http://example.com/a.epub",
        ).forEach { address ->
            assertEquals(address, emptyList<Uri>(), files(Intent(Intent.ACTION_VIEW, Uri.parse(address))))
            assertEquals(address, emptyList<Uri>(), files(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, Uri.parse(address))))
        }
    }

    @Test
    fun `text shared without a file and other intents bring nothing`() {
        assertEquals(emptyList<Uri>(), files(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, "hello")))
        assertEquals(emptyList<Uri>(), files(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, "not an address")))
        assertEquals(emptyList<Uri>(), files(Intent(Intent.ACTION_MAIN)))
    }

    @Test fun `extras of a type only the sender knows neither stop the app nor the file`() {
        val file = Uri.parse("content://files.example/book.epub")
        val intent = object : Intent(ACTION_VIEW, file) {
            override fun removeExtra(name: String?) = throw android.os.BadParcelableException("foreign")
        }
        assertEquals(listOf(file), incomingFiles(intent, "knitipka.frogreader"))
        intent.forgetExtra("any")
        val shared = object : Intent(ACTION_SEND) {
            override fun <T : Any?> getParcelableExtra(name: String?, type: Class<T>): T? = throw android.os.BadParcelableException("foreign")
            @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
            override fun <T : android.os.Parcelable?> getParcelableExtra(name: String?): T? = throw android.os.BadParcelableException("foreign")
        }
        assertEquals(emptyList<Uri>(), incomingFiles(shared, "knitipka.frogreader"))
    }
}
