package com.example.frogreader.data

import com.example.frogreader.data.model.Book

/** A reading begun over a finished or abandoned one. [previous] is the book as it was, so that it can be taken back. */
internal class ReadingRestart(val previous: Book, val readingId: String, val atMillis: Long)
