package com.example.frogreader.data.db

import androidx.room3.*
import java.time.Instant
import java.time.ZoneId

/** An active slice of a session. Breaks never contribute to duration or hourly totals. */
@Entity(tableName = "reading_intervals", indices = [Index("bookId", "started"), Index("day")])
data class ReadingInterval(
    @PrimaryKey val id: String,
    val session: String,
    val bookId: String,
    val readingId: String?,
    val started: Long,
    val ended: Long,
    val day: String,
    val seconds: Long,
    val initial: Float,
    val final: Float,
) {
    fun continues(book: String, reading: String?, start: Long): Boolean =
        bookId == book && readingId == reading && start - ended in -999L until 300_000L // drainSeconds carries fractional seconds across flushes
}

// A passage can be saved before the first timed flush. Keep its reading identity
// immediately, then resolve the session atomically when the interval arrives.
@Entity(tableName = "session_marks", primaryKeys = ["kind", "passage"],
    indices = [Index("bookId", "created")],
    foreignKeys = [ForeignKey(entity = BookEntity::class, parentColumns = ["id"],
        childColumns = ["bookId"], onDelete = ForeignKey.CASCADE)])
data class SessionMark(
    val kind: String, val passage: String, val bookId: String, val readingId: String,
    val created: Long, val session: String?,
)

data class BookReadingTime(val bookId: String, val title: String, val author: String?, val seconds: Long)

@Dao
interface IntervalDao {
    @Query("""SELECT i.bookId, b.title, b.author, SUM(i.seconds) AS seconds
        FROM reading_intervals i JOIN books b ON b.id = i.bookId
        WHERE i.day <= :throughDay GROUP BY i.bookId
        ORDER BY SUM(i.seconds) DESC, i.bookId LIMIT 5""")
    suspend fun mostRead(throughDay: String): List<BookReadingTime>

    @Query("""SELECT m.* FROM session_marks m WHERE m.session IN
        (SELECT session FROM reading_intervals WHERE day = :day)
        AND NOT EXISTS (SELECT 1 FROM reading_intervals n WHERE n.bookId = m.bookId AND n.session = m.session
          AND n.day > :day AND n.started <= m.created)""")
    suspend fun marksOn(day: String): List<SessionMark>

    @Upsert
    suspend fun mark(value: SessionMark)

    @Query("DELETE FROM session_marks WHERE kind = :kind AND passage = :id")
    suspend fun unmark(kind: String, id: String)

    @Query("SELECT * FROM session_marks WHERE (:book IS NULL OR bookId = :book) AND session IS NOT NULL")
    suspend fun marks(book: String?): List<SessionMark>

    @Query("""SELECT session FROM reading_intervals WHERE bookId = :book AND readingId = :reading
        AND started <= :created AND ended >= :created - 999 ORDER BY started DESC LIMIT 1""")
    suspend fun sessionAt(book: String, reading: String, created: Long): String?

    @Query("""UPDATE session_marks SET session = :session WHERE session IS NULL AND bookId = :book
        AND readingId = :reading AND created BETWEEN :start - 999 AND :end""")
    suspend fun resolve(book: String, reading: String, start: Long, end: Long, session: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun append(value: ReadingInterval): Long

    @Query("SELECT * FROM reading_intervals WHERE bookId = :book ORDER BY started DESC LIMIT 1")
    suspend fun last(book: String): ReadingInterval?

    @Query("SELECT * FROM reading_intervals WHERE day = :day ORDER BY started ASC")
    suspend fun onDay(day: String): List<ReadingInterval>

    @Query("SELECT * FROM reading_intervals WHERE day BETWEEN :from AND :through ORDER BY started ASC")
    suspend fun between(from: String, through: String): List<ReadingInterval>

    @Query("SELECT * FROM reading_intervals ORDER BY started ASC")
    suspend fun history(): List<ReadingInterval>

    @Query("SELECT * FROM reading_intervals WHERE bookId = :book ORDER BY started ASC")
    suspend fun forBook(book: String): List<ReadingInterval>

    @Query("DELETE FROM reading_intervals WHERE bookId = :book")
    suspend fun forget(book: String)
}

/** Resolve day boundaries in the reader's current zone, including 23/25-hour days. */
internal fun ReadingInterval.splitDays(zone: ZoneId): List<ReadingInterval> = buildList {
    var cursor = started
    while (cursor < ended) {
        val local = Instant.ofEpochMilli(cursor).atZone(zone).toLocalDate()
        val boundary = local.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val stop = minOf(ended, ((boundary + 999 - started) / 1000) * 1000 + started)
        add(copy(id = "$id:$cursor", started = cursor, ended = stop, day = local.toString(),
            seconds = (stop - cursor) / 1000,
            initial = if (cursor == started) initial else initial + (final - initial) * ((cursor - started).toFloat() / (ended - started)),
            final = if (stop == ended) final else initial + (final - initial) * ((stop - started).toFloat() / (ended - started))))
        cursor = stop
    }
}
