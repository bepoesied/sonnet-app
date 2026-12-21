package pw.kmr.sonnet.shared.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import pw.kmr.sonnet.shared.data.local.entity.CollectionEntity
import pw.kmr.sonnet.shared.data.local.entity.CollectionItemEntity
import pw.kmr.sonnet.shared.data.local.entity.DownloadEntity
import pw.kmr.sonnet.shared.data.local.entity.DownloadedBookEntity
import pw.kmr.sonnet.shared.data.local.entity.DownloadedChapterEntity
import pw.kmr.sonnet.shared.data.local.entity.LibraryItemEntity
import pw.kmr.sonnet.shared.data.local.entity.PlaybackProgressEntity

data class DownloadedBookDuration(
    val bookId: String,
    val totalDurationMillis: Long
)

@Dao
interface LibraryDao : PlaybackProgressDao {
    @Query("SELECT * FROM library_items ORDER BY title COLLATE NOCASE")
    fun observeLibraryItems(): Flow<List<LibraryItemEntity>>

    @Query("SELECT * FROM library_items WHERE id IN (:bookIds)")
    fun observeLibraryItemsByIds(bookIds: List<String>): Flow<List<LibraryItemEntity>>

    @Query("SELECT * FROM collections ORDER BY name COLLATE NOCASE")
    fun observeCollections(): Flow<List<CollectionEntity>>

    @Query("SELECT * FROM collections WHERE id IN (:collectionIds)")
    fun observeCollectionsByIds(collectionIds: List<String>): Flow<List<CollectionEntity>>

    @Query("SELECT * FROM collections WHERE id = :collectionId")
    fun observeCollection(collectionId: String): Flow<CollectionEntity?>

    @Query("SELECT * FROM collections")
    suspend fun allCollections(): List<CollectionEntity>

    @Query("SELECT * FROM collections WHERE id IN (:collectionIds)")
    suspend fun collectionsByIds(collectionIds: List<String>): List<CollectionEntity>

    @Query("SELECT * FROM collection_items WHERE collectionId = :collectionId ORDER BY position ASC, sortOrder ASC, id ASC")
    fun observeCollectionItems(collectionId: String): Flow<List<CollectionItemEntity>>

    @Query("SELECT * FROM library_items WHERE id = :bookId")
    suspend fun libraryItem(bookId: String): LibraryItemEntity?

    @Query("SELECT * FROM downloads")
    fun observeDownloads(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE libraryItemId IN (:bookIds)")
    fun observeDownloadsByBookIds(bookIds: List<String>): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloaded_books")
    fun observeDownloadedBooks(): Flow<List<DownloadedBookEntity>>

    @Query("SELECT * FROM downloaded_books WHERE id IN (:bookIds)")
    fun observeDownloadedBooksByIds(bookIds: List<String>): Flow<List<DownloadedBookEntity>>

    @Query("SELECT * FROM playback_progress")
    fun observePlaybackProgress(): Flow<List<PlaybackProgressEntity>>

    @Query("SELECT * FROM playback_progress WHERE libraryItemId IN (:bookIds)")
    fun observePlaybackProgressByBookIds(bookIds: List<String>): Flow<List<PlaybackProgressEntity>>

    @Query("SELECT * FROM playback_progress")
    suspend fun allPlaybackProgress(): List<PlaybackProgressEntity>

    @Query(
        """
        SELECT bookId, SUM(CASE WHEN durationMs > 0 THEN durationMs ELSE 0 END) AS totalDurationMillis
        FROM downloaded_chapters
        WHERE durationMs IS NOT NULL AND durationMs > 0
        GROUP BY bookId
        """
    )
    fun observeDownloadedBookDurations(): Flow<List<DownloadedBookDuration>>

    @Query(
        """
        SELECT bookId, SUM(CASE WHEN durationMs > 0 THEN durationMs ELSE 0 END) AS totalDurationMillis
        FROM downloaded_chapters
        WHERE bookId IN (:bookIds) AND durationMs IS NOT NULL AND durationMs > 0
        GROUP BY bookId
        """
    )
    fun observeDownloadedBookDurationsByBookIds(bookIds: List<String>): Flow<List<DownloadedBookDuration>>

    @Query("SELECT * FROM playback_progress WHERE libraryItemId = :bookId")
    override suspend fun playbackProgress(bookId: String): PlaybackProgressEntity?

    @Query("SELECT * FROM playback_progress WHERE pendingSync = 1 ORDER BY updatedAtEpochMillis")
    override suspend fun pendingPlaybackProgress(): List<PlaybackProgressEntity>

    @Upsert
    override suspend fun upsertPlaybackProgress(progress: PlaybackProgressEntity)

    @Query("UPDATE playback_progress SET pendingSync = 0 WHERE libraryItemId = :bookId AND updatedAtEpochMillis = :updatedAtEpochMillis")
    override suspend fun markPlaybackProgressSynced(bookId: String, updatedAtEpochMillis: Long)

    @Query("DELETE FROM playback_progress WHERE libraryItemId = :bookId")
    suspend fun deletePlaybackProgress(bookId: String)

    @Query(
        """
        UPDATE library_items
        SET isCompleted = :isCompleted,
            progressPercent = CASE WHEN :isCompleted THEN 100 ELSE 0 END,
            updatedAtEpochMillis = :updatedAtEpochMillis
        WHERE id = :bookId
        """
    )
    suspend fun updateLibraryItemCompletion(bookId: String, isCompleted: Boolean, updatedAtEpochMillis: Long)

    @Query("UPDATE downloaded_books SET isCompleted = :isCompleted WHERE id = :bookId")
    suspend fun updateDownloadedBookCompletion(bookId: String, isCompleted: Boolean)

    @Transaction
    override suspend fun markBookCompletion(
        bookId: String,
        isCompleted: Boolean,
        positionMillis: Long,
        durationMillis: Long?,
        updatedAtEpochMillis: Long,
        pendingSync: Boolean
    ) {
        if (isCompleted) {
            deletePlaybackProgress(bookId)
        }
        updateLibraryItemCompletion(bookId, isCompleted, updatedAtEpochMillis)
        updateDownloadedBookCompletion(bookId, isCompleted)
        upsertPlaybackProgress(
            PlaybackProgressEntity(
                libraryItemId = bookId,
                positionMillis = positionMillis,
                durationMillis = durationMillis,
                updatedAtEpochMillis = updatedAtEpochMillis,
                isCompleted = isCompleted,
                pendingSync = pendingSync
            )
        )
    }

    @Upsert
    suspend fun upsertLibraryItems(items: List<LibraryItemEntity>)

    @Upsert
    suspend fun upsertLibraryItem(item: LibraryItemEntity)

    @Query("SELECT id FROM library_items")
    suspend fun allLibraryItemIds(): List<String>

    @Query("SELECT id FROM downloaded_books")
    suspend fun allDownloadedBookIds(): List<String>

    @Query("DELETE FROM library_items WHERE id = :bookId")
    suspend fun deleteLibraryItem(bookId: String)

    @Transaction
    suspend fun syncLibraryItems(items: List<LibraryItemEntity>) {
        val remoteIds = items.mapTo(mutableSetOf()) { it.id }
        val downloadedIds = allDownloadedBookIds().toSet()
        val staleIds = allLibraryItemIds().filter { it !in remoteIds && it !in downloadedIds }
        staleIds.forEach { deleteLibraryItem(it) }
        if (items.isNotEmpty()) {
            upsertLibraryItems(items)
        }
    }

    @Upsert
    suspend fun upsertDownload(download: DownloadEntity)

    @Query("SELECT * FROM downloads WHERE libraryItemId = :bookId")
    suspend fun download(bookId: String): DownloadEntity?

    @Query("SELECT libraryItemId FROM downloads WHERE state = 'downloading'")
    suspend fun downloadingBookIds(): List<String>

    @Upsert
    suspend fun upsertDownloadedBook(book: DownloadedBookEntity)

    @Upsert
    suspend fun upsertDownloadedChapters(chapters: List<DownloadedChapterEntity>)

    @Query("DELETE FROM downloaded_books WHERE id = :bookId")
    suspend fun deleteDownloadedBook(bookId: String)

    @Query("DELETE FROM downloaded_chapters WHERE bookId = :bookId")
    suspend fun deleteDownloadedChapters(bookId: String)

    @Query("DELETE FROM downloads WHERE libraryItemId = :bookId")
    suspend fun deleteDownload(bookId: String)

    @Query("SELECT * FROM downloaded_books WHERE id = :bookId")
    suspend fun downloadedBook(bookId: String): DownloadedBookEntity?

    @Query("SELECT * FROM downloaded_chapters WHERE bookId = :bookId ORDER BY position")
    suspend fun downloadedChapters(bookId: String): List<DownloadedChapterEntity>

    @Transaction
    suspend fun replaceDownloadedBook(book: DownloadedBookEntity, chapters: List<DownloadedChapterEntity>) {
        deleteDownloadedChapters(book.id)
        upsertDownloadedBook(book)
        upsertDownloadedChapters(chapters)
    }

    @Transaction
    suspend fun deleteDownloadedBookMetadata(bookId: String) {
        deleteDownloadedChapters(bookId)
        deleteDownloadedBook(bookId)
        deleteDownload(bookId)
    }

    @Upsert
    suspend fun upsertCollections(collections: List<CollectionEntity>)

    @Query("DELETE FROM collections WHERE id = :collectionId")
    suspend fun deleteCollection(collectionId: String)

    @Query("DELETE FROM collection_items WHERE collectionId = :collectionId")
    suspend fun deleteCollectionItems(collectionId: String)

    @Upsert
    suspend fun upsertCollectionItems(items: List<CollectionItemEntity>)

    @Transaction
    suspend fun syncCollections(collections: List<CollectionEntity>) {
        val existingById = allCollections().associateBy { it.id }
        val incomingIds = collections.mapTo(mutableSetOf()) { it.id }
        val staleIds = existingById.keys.filterNot { it in incomingIds }
        staleIds.forEach { staleId ->
            deleteCollectionItems(staleId)
            deleteCollection(staleId)
        }
        if (collections.isNotEmpty()) {
            val merged = collections.map { incoming ->
                val existing = existingById[incoming.id]
                incoming.copy(
                    nextBookId = incoming.nextBookId ?: existing?.nextBookId,
                    detailSyncedAtEpochMillis = incoming.detailSyncedAtEpochMillis
                        ?: existing?.detailSyncedAtEpochMillis
                )
            }
            upsertCollections(merged)
        }
    }

    @Transaction
    suspend fun replaceCollectionDetail(
        collection: CollectionEntity,
        childCollections: List<CollectionEntity>,
        books: List<LibraryItemEntity>,
        items: List<CollectionItemEntity>
    ) {
        val existingById = if (childCollections.isEmpty()) {
            emptyMap()
        } else {
            collectionsByIds(childCollections.map { it.id }).associateBy { it.id }
        }
        val mergedChildren = childCollections.map { child ->
            val existing = existingById[child.id]
            child.copy(
                nextBookId = child.nextBookId ?: existing?.nextBookId,
                detailSyncedAtEpochMillis = child.detailSyncedAtEpochMillis
                    ?: existing?.detailSyncedAtEpochMillis
            )
        }
        upsertCollections(listOf(collection) + mergedChildren)
        if (books.isNotEmpty()) {
            upsertLibraryItems(books)
        }
        deleteCollectionItems(collection.id)
        if (items.isNotEmpty()) {
            upsertCollectionItems(items)
        }
    }

    @Query("DELETE FROM collection_items")
    suspend fun deleteAllCollectionItems()

    @Query("DELETE FROM collections")
    suspend fun deleteAllCollections()

    @Query("DELETE FROM playback_progress")
    suspend fun deleteAllPlaybackProgress()

    @Query("DELETE FROM downloaded_chapters")
    suspend fun deleteAllDownloadedChapters()

    @Query("DELETE FROM downloaded_books")
    suspend fun deleteAllDownloadedBooks()

    @Query("DELETE FROM downloads")
    suspend fun deleteAllDownloads()

    @Query("DELETE FROM library_items")
    suspend fun deleteAllLibraryItems()

    @Transaction
    suspend fun clearLibraryData() {
        deleteAllCollectionItems()
        deleteAllCollections()
        deleteAllPlaybackProgress()
        deleteAllDownloadedChapters()
        deleteAllDownloadedBooks()
        deleteAllDownloads()
        deleteAllLibraryItems()
    }
}
