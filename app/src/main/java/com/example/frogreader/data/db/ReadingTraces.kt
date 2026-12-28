package com.example.frogreader.data.db

import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query

/** What a [ReadingTrace] tells. Stored by name, so a name may be added but never changed. */
enum class TraceKind {
    /** A stretch of text was read and left behind: [ReadingTrace.words] in [ReadingTrace.millis]. */
    PAGE,
    /** The reader turned back; [ReadingTrace.words] says how far. */
    BACK,
    /** A leap to another place, through the contents, a link or the progress line. */
    JUMP,
    /** The button that leads back after a leap was used. */
    RETURN,
    /** A chapter was read past its end; [ReadingTrace.detail] is its title. */
    CHAPTER,
    /** The book left the screen; [ReadingTrace.detail] says where in the chapter, see [LEFT_AT_EDGE]. */
    LEFT,
    /** The same book is on the screen again; [ReadingTrace.millis] is how long it was away. */
    CAME,
    /** How the page looked while it was read; [ReadingTrace.detail] is the theme. */
    LOOK,
    DEFINE, TRANSLATE, WEB, FIND, NOTE, COPY,
    ;

    companion object {
        const val LEFT_AT_EDGE = "edge"
        const val LEFT_MIDWAY = "midway"
        /** The reader sent a word to a dictionary or another app and has not put the book down. */
        const val LEFT_FOR_WORD = "word"
    }
}

/**
 * One thing that happened while a book was read. Only facts are kept, never a guess about their reason, and they never
 * leave the phone except inside the reader's own backup.
 */
@Entity(
    tableName = "reading_traces",
    indices = [Index("bookId"), Index("at")],
    foreignKeys = [ForeignKey(entity = BookEntity::class, parentColumns = ["id"],
        childColumns = ["bookId"], onDelete = ForeignKey.CASCADE)],
)
data class ReadingTrace(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: String,
    val at: Long,
    val kind: String,
    /** 0..1 in the book. */
    val place: Float,
    val chapter: Int,
    val words: Int = 0,
    val millis: Long = 0,
    val detail: String? = null,
    /** Of [words], those said by somebody in the book. */
    @androidx.room3.ColumnInfo(defaultValue = "0") val spoken: Int = 0,
    /** Sentences that end in this stretch; 0 when nothing is known about its text. */
    @androidx.room3.ColumnInfo(defaultValue = "0") val sentences: Int = 0,
)

/** How often a card of Statistics was seen, so that the same ones do not greet the reader every day. */
@Entity(tableName = "insight_views")
data class InsightView(
    @PrimaryKey val kind: String,
    /** Days on which it was seen. */
    val days: Int,
    val lastDay: String,
    /** Times the reader followed it to the book. */
    val opened: Int = 0,
)

@Dao
interface TraceDao {
    @Insert
    suspend fun append(values: List<ReadingTrace>)

    /** The latest ones, newest first. Bounded, because Statistics keeps them in memory while it counts. */
    @Query("SELECT * FROM reading_traces ORDER BY at DESC, id DESC LIMIT :limit")
    suspend fun latest(limit: Int): List<ReadingTrace>

    @Query("SELECT COALESCE(SUM(words), 0) FROM reading_traces WHERE kind = 'PAGE'")
    suspend fun wordsRead(): Long

    @Query("SELECT * FROM insight_views")
    suspend fun views(): List<InsightView>

    @Query("""INSERT INTO insight_views(kind, days, lastDay, opened) VALUES(:kind, 1, :day, 0)
        ON CONFLICT(kind) DO UPDATE SET days = days + (lastDay <> excluded.lastDay), lastDay = excluded.lastDay""")
    suspend fun seen(kind: String, day: String)

    @Query("UPDATE insight_views SET opened = opened + 1 WHERE kind = :kind")
    suspend fun opened(kind: String)
}
