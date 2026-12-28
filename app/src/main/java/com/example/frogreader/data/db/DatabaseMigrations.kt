package com.example.frogreader.data.db

import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import com.example.frogreader.data.search.SearchTextNormalizer

object DatabaseMigrations {
    val MIGRATION_6_7 = object : Migration(6, 7) {
        override suspend fun migrate(connection: SQLiteConnection) {
            connection.execSQL("""CREATE TABLE reading_traces (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, bookId TEXT NOT NULL, at INTEGER NOT NULL,
                kind TEXT NOT NULL, place REAL NOT NULL, chapter INTEGER NOT NULL, words INTEGER NOT NULL,
                millis INTEGER NOT NULL, detail TEXT, spoken INTEGER NOT NULL DEFAULT 0, sentences INTEGER NOT NULL DEFAULT 0,
                FOREIGN KEY(bookId) REFERENCES books(id) ON UPDATE NO ACTION ON DELETE CASCADE)""")
            connection.execSQL("CREATE INDEX index_reading_traces_bookId ON reading_traces(bookId)")
            connection.execSQL("CREATE INDEX index_reading_traces_at ON reading_traces(at)")
            connection.execSQL("""CREATE TABLE insight_views (kind TEXT NOT NULL PRIMARY KEY, days INTEGER NOT NULL,
                lastDay TEXT NOT NULL, opened INTEGER NOT NULL)""")
        }
    }

    val MIGRATION_5_6 = object : Migration(5, 6) {
        override suspend fun migrate(connection: SQLiteConnection) {
            connection.execSQL("ALTER TABLE reading_log ADD COLUMN page_count INTEGER")
        }
    }

    val MIGRATION_4_5 = object : Migration(4, 5) {
        override suspend fun migrate(connection: SQLiteConnection) {
            connection.execSQL("ALTER TABLE shelves ADD COLUMN folder_color TEXT NOT NULL DEFAULT 'DEFAULT'")
        }
    }

    val MIGRATION_3_4 = object : Migration(3, 4) {
        override suspend fun migrate(connection: SQLiteConnection) {
            connection.execSQL("ALTER TABLE books ADD COLUMN archived INTEGER NOT NULL DEFAULT 0")
            connection.execSQL("""CREATE TABLE reading_intervals (
                id TEXT NOT NULL PRIMARY KEY, session TEXT NOT NULL, bookId TEXT NOT NULL,
                readingId TEXT, started INTEGER NOT NULL, ended INTEGER NOT NULL,
                day TEXT NOT NULL, seconds INTEGER NOT NULL, initial REAL NOT NULL, final REAL NOT NULL)""")
            connection.execSQL("CREATE INDEX index_reading_intervals_bookId_started ON reading_intervals(bookId,started)")
            connection.execSQL("CREATE INDEX index_reading_intervals_day ON reading_intervals(day)")
            connection.execSQL("""CREATE TABLE session_marks (
                kind TEXT NOT NULL, passage TEXT NOT NULL, bookId TEXT NOT NULL, readingId TEXT NOT NULL,
                created INTEGER NOT NULL, session TEXT, PRIMARY KEY(kind,passage),
                FOREIGN KEY(bookId) REFERENCES books(id) ON DELETE CASCADE)""")
            connection.execSQL("CREATE INDEX index_session_marks_bookId_created ON session_marks(bookId,created)")
        }
    }

    val MIGRATION_2_3: Migration = object : Migration(2, 3) {
        override suspend fun migrate(connection: SQLiteConnection) {
            connection.execSQL("ALTER TABLE shelves ADD COLUMN sort_mode TEXT NOT NULL DEFAULT 'LAST_READ'")
        }
    }

    // FTS text is derived data, but persisted normalization rules still need a versioned
    // rebuild. Any later normalizer change must add a migration and retain earlier paths.
    /**
     * v2 composes Unicode before normalizing text. Rebuild only the derived FTS rows inside
     * Room's migration transaction; content, immutable doc_ids, and user files stay intact.
     */
    val MIGRATION_1_2: Migration = object : Migration(1, 2) {
        override suspend fun migrate(connection: SQLiteConnection) {
            for (table in DatabaseSearchTables.all) {
                connection.execSQL("DELETE FROM ${table.fts}")
                val columns = table.columns.joinToString(", ")
                val placeholders = List(table.columns.size + 2) { "?" }.joinToString(", ")
                connection.prepare("SELECT doc_id, id, $columns FROM ${table.content}").use { source ->
                    connection.prepare(
                        "INSERT INTO ${table.fts}(rowid, entity_id, $columns) VALUES ($placeholders)",
                    ).use { destination ->
                        while (source.step()) {
                            destination.bindLong(1, source.getLong(0))
                            destination.bindText(2, source.getText(1))
                            table.columns.indices.forEach { index ->
                                val value = if (source.isNull(index + 2)) null else source.getText(index + 2)
                                destination.bindText(index + 3, SearchTextNormalizer.normalize(value))
                            }
                            destination.step()
                            destination.reset()
                            destination.clearBindings()
                        }
                    }
                }
            }
        }
    }
}
