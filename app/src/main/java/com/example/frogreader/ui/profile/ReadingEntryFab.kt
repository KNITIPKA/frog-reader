package com.example.frogreader.ui.profile

/** Visual controls recover as dismissal begins; the modal still owns input until it unmounts. */
internal data class ReadingEntrySheetPresentation(val mounted: Boolean, val closing: Boolean) {
    val blocksAppearance get() = mounted && !closing
    val blocksInteraction get() = mounted
}

internal fun readingEntrySheetPresentation(
    editorPresent: Boolean,
    sheetMounted: Boolean,
    dismissalRequested: Boolean,
    sheetHiding: Boolean,
): ReadingEntrySheetPresentation = ReadingEntrySheetPresentation(
    mounted = sheetMounted,
    closing = sheetMounted && (dismissalRequested || !editorPresent || sheetHiding),
)
