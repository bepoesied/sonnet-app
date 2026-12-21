package pw.kmr.sonnet.shared.data.local

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * Database migration chain:
 *
 * v1 → v2: Add isCompleted to library_items
 * v2 → v3: Add errorMessage to downloads; create downloaded_books, downloaded_chapters,
 *           playback_progress tables
 * v3 → v4: Recreate playback_progress with chapterId and chapterOffsetMillis columns
 *           (using temp table copy pattern)
 * v4 → v5: Add isCompleted column to playback_progress (defensively checking PRAGMA table_info
 *           so devices that previously ran an older v3→v4 migration do not crash)
 * v5 → v6: Add extended metadata & progress/collection columns to library_items;
 *           create collections and collection_items tables
 *
 * New installs get all migrations applied sequentially.
 */

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE library_items ADD COLUMN isCompleted INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE downloads ADD COLUMN errorMessage TEXT")
        connection.execSQL(
            """
            CREATE TABLE IF NOT EXISTS downloaded_books (
                id TEXT NOT NULL PRIMARY KEY,
                title TEXT NOT NULL,
                author TEXT,
                narrator TEXT,
                description TEXT,
                coverFilePath TEXT,
                isCompleted INTEGER NOT NULL,
                downloadedAtEpochMillis INTEGER NOT NULL
            )
            """.trimIndent()
        )
        connection.execSQL(
            """
            CREATE TABLE IF NOT EXISTS downloaded_chapters (
                bookId TEXT NOT NULL,
                id TEXT NOT NULL,
                title TEXT NOT NULL,
                position INTEGER NOT NULL,
                startMs INTEGER,
                endMs INTEGER,
                durationMs INTEGER,
                mediaAssetId TEXT NOT NULL,
                audioFilePath TEXT NOT NULL,
                contentType TEXT,
                PRIMARY KEY(bookId, id)
            )
            """.trimIndent()
        )
        connection.execSQL(
            """
            CREATE TABLE IF NOT EXISTS playback_progress (
                libraryItemId TEXT NOT NULL PRIMARY KEY,
                positionMillis INTEGER NOT NULL DEFAULT 0,
                durationMillis INTEGER,
                updatedAtEpochMillis INTEGER NOT NULL DEFAULT 0,
                pendingSync INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
    }
}

val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            """
            CREATE TABLE IF NOT EXISTS playback_progress_new (
                libraryItemId TEXT NOT NULL PRIMARY KEY,
                chapterId TEXT,
                chapterOffsetMillis INTEGER NOT NULL DEFAULT 0,
                positionMillis INTEGER NOT NULL DEFAULT 0,
                durationMillis INTEGER,
                updatedAtEpochMillis INTEGER NOT NULL DEFAULT 0,
                pendingSync INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        connection.execSQL(
            """
            INSERT OR REPLACE INTO playback_progress_new (
                libraryItemId,
                positionMillis,
                durationMillis,
                updatedAtEpochMillis,
                pendingSync
            )
            SELECT
                libraryItemId,
                positionMillis,
                durationMillis,
                updatedAtEpochMillis,
                pendingSync
            FROM playback_progress
            """.trimIndent()
        )
        connection.execSQL("DROP TABLE playback_progress")
        connection.execSQL("ALTER TABLE playback_progress_new RENAME TO playback_progress")
    }
}

val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(connection: SQLiteConnection) {
        if (!connection.hasColumn(tableName = "playback_progress", columnName = "isCompleted")) {
            connection.execSQL("ALTER TABLE playback_progress ADD COLUMN isCompleted INTEGER NOT NULL DEFAULT 0")
        }
    }
}

val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(connection: SQLiteConnection) {
        if (!connection.hasColumn(tableName = "library_items", columnName = "subtitle")) {
            connection.execSQL("ALTER TABLE library_items ADD COLUMN subtitle TEXT")
        }
        if (!connection.hasColumn(tableName = "library_items", columnName = "narrator")) {
            connection.execSQL("ALTER TABLE library_items ADD COLUMN narrator TEXT")
        }
        if (!connection.hasColumn(tableName = "library_items", columnName = "genresJson")) {
            connection.execSQL("ALTER TABLE library_items ADD COLUMN genresJson TEXT NOT NULL DEFAULT '[]'")
        }
        if (!connection.hasColumn(tableName = "library_items", columnName = "progressPercent")) {
            connection.execSQL("ALTER TABLE library_items ADD COLUMN progressPercent INTEGER NOT NULL DEFAULT 0")
        }
        if (!connection.hasColumn(tableName = "library_items", columnName = "lastPlayedAtEpochMillis")) {
            connection.execSQL("ALTER TABLE library_items ADD COLUMN lastPlayedAtEpochMillis INTEGER")
        }
        if (!connection.hasColumn(tableName = "library_items", columnName = "insertedAtEpochMillis")) {
            connection.execSQL("ALTER TABLE library_items ADD COLUMN insertedAtEpochMillis INTEGER")
        }
        if (!connection.hasColumn(tableName = "library_items", columnName = "collectionsJson")) {
            connection.execSQL("ALTER TABLE library_items ADD COLUMN collectionsJson TEXT NOT NULL DEFAULT '[]'")
        }
        connection.execSQL(
            """
            CREATE TABLE IF NOT EXISTS collections (
                id TEXT NOT NULL PRIMARY KEY,
                name TEXT NOT NULL,
                author TEXT,
                description TEXT,
                coverUrl TEXT,
                previewCoverUrlsJson TEXT NOT NULL,
                parentCollectionIdsJson TEXT NOT NULL,
                isTopLevel INTEGER NOT NULL,
                itemCount INTEGER NOT NULL,
                bookCount INTEGER NOT NULL,
                completedCount INTEGER NOT NULL,
                isCompleted INTEGER NOT NULL,
                insertedAtEpochMillis INTEGER,
                lastPlayedAtEpochMillis INTEGER,
                nextBookId TEXT,
                detailSyncedAtEpochMillis INTEGER,
                updatedAtEpochMillis INTEGER NOT NULL
            )
            """.trimIndent()
        )
        connection.execSQL(
            """
            CREATE TABLE IF NOT EXISTS collection_items (
                collectionId TEXT NOT NULL,
                id TEXT NOT NULL,
                itemType TEXT NOT NULL,
                position INTEGER NOT NULL,
                sequence TEXT,
                sortOrder REAL,
                childCollectionId TEXT,
                bookId TEXT,
                PRIMARY KEY(collectionId, id)
            )
            """.trimIndent()
        )
        connection.execSQL(
            "CREATE INDEX IF NOT EXISTS index_collection_items_bookId ON collection_items (bookId)"
        )
        connection.execSQL(
            "CREATE INDEX IF NOT EXISTS index_collection_items_childCollectionId ON collection_items (childCollectionId)"
        )
    }
}

private fun SQLiteConnection.hasColumn(tableName: String, columnName: String): Boolean {
    prepare("PRAGMA table_info($tableName)").use { statement ->
        while (statement.step()) {
            if (statement.getText(1).equals(columnName, ignoreCase = true)) {
                return true
            }
        }
    }
    return false
}
