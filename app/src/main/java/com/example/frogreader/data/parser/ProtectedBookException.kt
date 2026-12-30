package com.example.frogreader.data.parser

import java.io.IOException

/** The text of the book is locked by the shop that sold it. */
class ProtectedBookException(message: String) : IOException(message)
