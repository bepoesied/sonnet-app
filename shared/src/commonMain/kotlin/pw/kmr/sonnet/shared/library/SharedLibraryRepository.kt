@file:OptIn(kotlin.time.ExperimentalTime::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package pw.kmr.sonnet.shared.library

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import pw.kmr.sonnet.shared.data.local.dao.LibraryDao
import pw.kmr.sonnet.shared.data.local.entity.CollectionEntity
import pw.kmr.sonnet.shared.data.local.entity.CollectionItemEntity
import pw.kmr.sonnet.shared.data.local.entity.DownloadEntity
import pw.kmr.sonnet.shared.data.local.entity.DownloadedBookEntity
import pw.kmr.sonnet.shared.data.local.entity.DownloadedChapterEntity
import pw.kmr.sonnet.shared.data.local.entity.LibraryItemEntity
import pw.kmr.sonnet.shared.data.local.entity.PlaybackProgressEntity
import pw.kmr.sonnet.shared.model.BookChapter
import pw.kmr.sonnet.shared.model.BookDetail
import pw.kmr.sonnet.shared.model.BookSummary
import pw.kmr.sonnet.shared.model.CollectionDetail
import pw.kmr.sonnet.shared.model.CollectionDetailItem
import pw.kmr.sonnet.shared.model.CollectionSummary
import pw.kmr.sonnet.shared.model.DownloadStatus
import pw.kmr.sonnet.shared.model.DownloadedBook
import pw.kmr.sonnet.shared.model.DownloadedChapter
import pw.kmr.sonnet.shared.model.LibraryBook
import pw.kmr.sonnet.shared.model.LibraryCollection
import pw.kmr.sonnet.shared.model.ProjectedCollectionDetail
import pw.kmr.sonnet.shared.remote.ApiException
import pw.kmr.sonnet.shared.remote.BooksRemoteDataSource
import pw.kmr.sonnet.shared.sync.ProgressSyncer
import kotlin.time.Clock

class SharedLibraryRepository(
    private val booksApiClient: BooksRemoteDataSource,
    private val libraryDao: LibraryDao,
    private val progressSyncer: ProgressSyncer = ProgressSyncer(booksApiClient, libraryDao),
    private val nowMillis: () -> Long = ::currentTimeMillis
) {
    val libraryItems: Flow<List<LibraryBook>> = combine(
        libraryDao.observeLibraryItems(),
        libraryDao.observeDownloads(),
        libraryDao.observeDownloadedBooks(),
        libraryDao.observePlaybackProgress(),
        libraryDao.observeDownloadedBookDurations()
    ) { items, downloads, downloadedBooks, progress, durations ->
        LibraryProjector.project(
            items = items,
            downloads = downloads,
            downloadedBooks = downloadedBooks,
            progress = progress,
            downloadedDurations = durations.associate { it.bookId to it.totalDurationMillis }
        )
    }

    val collections: Flow<List<LibraryCollection>> = libraryDao.observeCollections()
        .map { entities -> ShelfProjector.projectCollections(entities) }

    fun observeCollectionDetail(collectionId: String): Flow<ProjectedCollectionDetail?> = combine(
        libraryDao.observeCollection(collectionId),
        libraryDao.observeCollectionItems(collectionId)
    ) { collectionEntity, itemEntities ->
        collectionEntity to itemEntities
    }.flatMapLatest { (collectionEntity, itemEntities) ->
        if (collectionEntity == null) {
            flowOf(null)
        } else if (collectionEntity.detailSyncedAtEpochMillis == null) {
            // Best-effort offline/pre-sync graph derivation from cached books + collections until
            // GET /api/collections/:id provides exact custom ordering and nextBookId.
            combine(collections, libraryItems) { allCollections, allBooks ->
                ShelfProjector.projectFallbackCollectionDetail(
                    collectionEntity = collectionEntity,
                    allCollections = allCollections,
                    allBooks = allBooks
                )
            }
        } else {
            val childCollectionIds = itemEntities
                .mapNotNull { it.childCollectionId }
                .distinct()
            val bookIds = buildList {
                itemEntities.mapNotNullTo(this) { it.bookId }
                collectionEntity.nextBookId?.let(::add)
            }.distinct()

            val childCollectionsFlow: Flow<List<LibraryCollection>> =
                if (childCollectionIds.isEmpty()) {
                    flowOf(emptyList())
                } else {
                    libraryDao.observeCollectionsByIds(childCollectionIds)
                        .map { ShelfProjector.projectCollections(it) }
                }

            val scopedBooksFlow: Flow<List<LibraryBook>> =
                if (bookIds.isEmpty()) {
                    flowOf(emptyList())
                } else {
                    combine(
                        libraryDao.observeLibraryItemsByIds(bookIds),
                        libraryDao.observeDownloadsByBookIds(bookIds),
                        libraryDao.observeDownloadedBooksByIds(bookIds),
                        libraryDao.observePlaybackProgressByBookIds(bookIds),
                        libraryDao.observeDownloadedBookDurationsByBookIds(bookIds)
                    ) { items, downloads, downloadedBooks, progress, durations ->
                        LibraryProjector.project(
                            items = items,
                            downloads = downloads,
                            downloadedBooks = downloadedBooks,
                            progress = progress,
                            downloadedDurations = durations.associate { it.bookId to it.totalDurationMillis }
                        )
                    }
                }

            combine(childCollectionsFlow, scopedBooksFlow) { childCollections, scopedBooks ->
                ShelfProjector.projectCollectionDetail(
                    collectionEntity = collectionEntity,
                    itemEntities = itemEntities,
                    allCollections = childCollections,
                    allBooks = scopedBooks
                )
            }
        }
    }.distinctUntilChanged()

    suspend fun refresh() {
        // Push local pending progress/completions first so server state reflects offline actions.
        progressSyncer.syncPending()
        val remoteBooks = booksApiClient.books()
        val now = nowMillis()
        libraryDao.syncLibraryItems(remoteBooks.map { it.toEntity(now) })
        reconcileLocalProgressWithRemoteBooks(remoteBooks)
        // Books are already persisted; keep transient collection errors from failing the whole refresh.
        try {
            refreshCollectionsIfSupported(now)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            // Preserve previously cached collections on transient failures.
        }
    }

    suspend fun refreshCollection(collectionId: String) {
        progressSyncer.syncPending()
        val detail = booksApiClient.collection(collectionId)
        val now = nowMillis()
        persistCollectionDetail(detail, now)
    }

    suspend fun setCollectionCompletion(
        collectionId: String,
        isCompleted: Boolean,
        refreshDetailIds: Set<String> = setOf(collectionId)
    ) {
        // Flush pending local progress first so offline listening cannot overwrite server completion.
        progressSyncer.syncPending()
        if (isCompleted) {
            booksApiClient.markCollectionComplete(collectionId)
        } else {
            booksApiClient.markCollectionIncomplete(collectionId)
        }
        val now = nowMillis()
        val remoteBooks = booksApiClient.books()
        libraryDao.syncLibraryItems(remoteBooks.map { it.toEntity(now) })
        reconcileLocalProgressWithRemoteBooks(remoteBooks)
        refreshCollectionsIfSupported(now)
        for (detailId in refreshDetailIds) {
            try {
                val detail = booksApiClient.collection(detailId)
                persistCollectionDetail(detail, now)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                // Detail refresh is best-effort after summary sync succeeded.
            }
        }
    }

    private suspend fun reconcileLocalProgressWithRemoteBooks(remoteBooks: List<BookSummary>) {
        val remoteById = remoteBooks.associateBy { it.id }
        val localProgressRows = libraryDao.allPlaybackProgress()
        for (local in localProgressRows) {
            if (local.pendingSync) continue
            val remote = remoteById[local.libraryItemId] ?: continue
            val serverFlippedCompletion = remote.isCompleted != local.isCompleted
            val serverResetProgress = !remote.isCompleted && remote.progressPercent == 0
            if (serverFlippedCompletion || serverResetProgress) {
                libraryDao.updateDownloadedBookCompletion(remote.id, remote.isCompleted)
                libraryDao.deletePlaybackProgress(remote.id)
            }
        }
    }

    private suspend fun refreshCollectionsIfSupported(now: Long) {
        try {
            val remoteCollections = booksApiClient.collections()
            libraryDao.syncCollections(remoteCollections.map { it.toEntity(now) })
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (apiException: ApiException) {
            if (apiException.statusCode == 404) {
                // Pre-collections Sonnet servers return 404 for /api/collections.
                libraryDao.syncCollections(emptyList())
            } else {
                throw apiException
            }
        }
    }

    private suspend fun persistCollectionDetail(detail: CollectionDetail, now: Long) {
        val childCollections = detail.items
            .filterIsInstance<CollectionDetailItem.SubCollectionItem>()
            .map { it.collection.toEntity(now) }
        val books = detail.items
            .filterIsInstance<CollectionDetailItem.BookItem>()
            .map { it.book.toEntity(now) }
        val itemEntities = detail.items.map { item ->
            when (item) {
                is CollectionDetailItem.SubCollectionItem -> CollectionItemEntity(
                    collectionId = detail.summary.id,
                    id = item.id,
                    itemType = CollectionItemEntity.TYPE_COLLECTION,
                    position = item.position,
                    sequence = item.sequence,
                    sortOrder = item.sortOrder,
                    childCollectionId = item.collection.id,
                    bookId = null
                )

                is CollectionDetailItem.BookItem -> CollectionItemEntity(
                    collectionId = detail.summary.id,
                    id = item.id,
                    itemType = CollectionItemEntity.TYPE_BOOK,
                    position = item.position,
                    sequence = item.sequence,
                    sortOrder = item.sortOrder,
                    childCollectionId = null,
                    bookId = item.book.id
                )
            }
        }
        libraryDao.replaceCollectionDetail(
            collection = detail.summary.toEntity(
                updatedAtEpochMillis = now,
                nextBookId = detail.nextBookId,
                detailSyncedAtEpochMillis = now
            ),
            childCollections = childCollections,
            books = books,
            items = itemEntities
        )
    }

    suspend fun setCompletion(book: LibraryBook, isCompleted: Boolean) {
        val now = nowMillis()
        val resolvedDuration = book.totalDurationMillis?.takeIf { it > 0L }
            ?: libraryDao.playbackProgress(book.id)?.durationMillis?.takeIf { it > 0L }
            ?: libraryDao.downloadedChapters(book.id)
                .sumOf { (it.durationMs ?: 0L).coerceAtLeast(0L) }
                .takeIf { it > 0L }

        libraryDao.markBookCompletion(
            bookId = book.id,
            isCompleted = isCompleted,
            positionMillis = if (isCompleted) resolvedDuration ?: 0L else 0L,
            durationMillis = resolvedDuration,
            updatedAtEpochMillis = now,
            pendingSync = true
        )
        progressSyncer.notifyPendingProgressWritten()
        // Best-effort immediate sync; offline or transient failures remain queued with pendingSync = true.
        progressSyncer.syncBook(book.id)
        if (book.collections.isNotEmpty()) {
            try {
                refreshCollectionsIfSupported(nowMillis())
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                // Best-effort collection count refresh after book completion.
            }
        }
    }

    suspend fun prepareBookForPlayback(bookId: String) {
        val libraryItem = libraryDao.libraryItem(bookId)
        val localProgress = libraryDao.playbackProgress(bookId)
        if (localProgress?.pendingSync == true) return
        if (libraryItem?.isCompleted == true && libraryItem.updatedAtEpochMillis >= (localProgress?.updatedAtEpochMillis ?: 0L)) {
            libraryDao.deletePlaybackProgress(bookId)
            libraryDao.updateDownloadedBookCompletion(bookId, false)
        }
    }

    suspend fun downloadedBook(bookId: String): DownloadedBook? {
        val book = libraryDao.downloadedBook(bookId) ?: return null
        return book.toModel(libraryDao.downloadedChapters(bookId))
    }

    private fun BookSummary.toEntity(updatedAtEpochMillis: Long): LibraryItemEntity = LibraryItemEntity(
        id = id,
        title = title,
        author = author,
        coverImageUrl = coverUrl,
        isCompleted = isCompleted,
        updatedAtEpochMillis = updatedAtEpochMillis,
        subtitle = subtitle,
        narrator = narrator,
        genres = genres,
        progressPercent = progressPercent.coerceIn(0, 100),
        lastPlayedAtEpochMillis = lastPlayedAtEpochMillis,
        insertedAtEpochMillis = insertedAtEpochMillis,
        collections = collections
    )

    private fun CollectionSummary.toEntity(
        updatedAtEpochMillis: Long,
        nextBookId: String? = null,
        detailSyncedAtEpochMillis: Long? = null
    ): CollectionEntity = CollectionEntity(
        id = id,
        name = name,
        author = author,
        description = description,
        coverUrl = coverUrl,
        previewCoverUrls = previewCoverUrls,
        parentCollectionIds = parentCollectionIds,
        isTopLevel = isTopLevel,
        itemCount = itemCount,
        bookCount = bookCount,
        completedCount = completedCount,
        isCompleted = isCompleted,
        insertedAtEpochMillis = insertedAtEpochMillis,
        lastPlayedAtEpochMillis = lastPlayedAtEpochMillis,
        nextBookId = nextBookId,
        detailSyncedAtEpochMillis = detailSyncedAtEpochMillis,
        updatedAtEpochMillis = updatedAtEpochMillis
    )

    private fun DownloadedBookEntity.toModel(chapters: List<DownloadedChapterEntity>): DownloadedBook = DownloadedBook(
        id = id,
        title = title,
        author = author,
        coverFilePath = coverFilePath,
        chapters = chapters.map { it.toModel() }
    )

    private fun DownloadedChapterEntity.toModel(): DownloadedChapter = DownloadedChapter(
        id = id,
        title = title,
        position = position,
        audioFilePath = audioFilePath,
        durationMs = durationMs
    )
}

object LibraryProjector {
    fun project(
        items: List<LibraryItemEntity>,
        downloads: List<DownloadEntity>,
        downloadedBooks: List<DownloadedBookEntity>,
        progress: List<PlaybackProgressEntity>,
        downloadedDurations: Map<String, Long> = emptyMap()
    ): List<LibraryBook> {
        val downloadsByBook = downloads.associateBy { it.libraryItemId }
        val downloadedByBook = downloadedBooks.associateBy { it.id }
        val progressByBook = progress.associateBy { it.libraryItemId }

        val remoteBooks = items.map { item ->
            val download = downloadsByBook[item.id]
            val downloadedBook = downloadedByBook[item.id]
            val bookProgress = progressByBook[item.id]
            val downloadStatus = download?.state.toDownloadStatus()
            val totalDurationMillis = downloadedDurations[item.id]?.takeIf { it > 0L }
                ?: bookProgress?.durationMillis?.takeIf { it > 0L }

            LibraryBook(
                id = item.id,
                title = item.title,
                author = item.author,
                isCompleted = item.completionState(bookProgress),
                isDownloaded = downloadStatus == DownloadStatus.Downloaded && downloadedBook != null,
                downloadStatus = downloadStatus,
                downloadedChapters = download?.downloadedBytes ?: 0L,
                totalChapters = download?.totalBytes,
                localCoverUri = downloadedBook?.coverFilePath,
                remoteCoverUrl = item.coverImageUrl,
                progressPercent = item.resolvedProgressPercent(bookProgress),
                totalDurationMillis = totalDurationMillis,
                lastListenedAtEpochMillis = item.resolvedLastListenedAt(bookProgress),
                subtitle = item.subtitle,
                narrator = item.narrator ?: downloadedBook?.narrator,
                genres = item.genres,
                insertedAtEpochMillis = item.insertedAtEpochMillis,
                collections = item.collections
            )
        }
        val remoteIds = items.mapTo(mutableSetOf()) { it.id }
        val localOnlyBooks = downloadedBooks
            .filterNot { it.id in remoteIds }
            .map { book ->
                val download = downloadsByBook[book.id]
                val bookProgress = progressByBook[book.id]
                val totalDurationMillis = downloadedDurations[book.id]?.takeIf { it > 0L }
                    ?: bookProgress?.durationMillis?.takeIf { it > 0L }

                LibraryBook(
                    id = book.id,
                    title = book.title,
                    author = book.author,
                    isCompleted = bookProgress?.isCompleted ?: book.isCompleted,
                    isDownloaded = true,
                    downloadStatus = download?.state.toDownloadStatus().takeIf { it != DownloadStatus.NotDownloaded }
                        ?: DownloadStatus.Downloaded,
                    downloadedChapters = download?.downloadedBytes ?: 0L,
                    totalChapters = download?.totalBytes,
                    localCoverUri = book.coverFilePath,
                    remoteCoverUrl = null,
                    progressPercent = bookProgress?.percentComplete(),
                    totalDurationMillis = totalDurationMillis,
                    lastListenedAtEpochMillis = bookProgress?.updatedAtEpochMillis
                )
            }

        return (remoteBooks + localOnlyBooks).sortedWith(
            compareByDescending<LibraryBook> { it.lastListenedAtEpochMillis != null }
                .thenByDescending { it.lastListenedAtEpochMillis ?: 0L }
                .thenBy { it.title.lowercase() }
        )
    }
}

fun BookDetail.toLibraryItemEntity(updatedAtEpochMillis: Long = currentTimeMillis()): LibraryItemEntity = LibraryItemEntity(
    id = id,
    title = title,
    author = author,
    coverImageUrl = coverUrl,
    isCompleted = isCompleted,
    updatedAtEpochMillis = updatedAtEpochMillis,
    subtitle = subtitle,
    narrator = narrator,
    genres = genres,
    progressPercent = progressPercent.coerceIn(0, 100),
    lastPlayedAtEpochMillis = lastPlayedAtEpochMillis,
    insertedAtEpochMillis = insertedAtEpochMillis,
    collections = collections
)

fun BookDetail.toDownloadedBookEntity(
    coverPath: String?,
    downloadedAtEpochMillis: Long = currentTimeMillis()
): DownloadedBookEntity = DownloadedBookEntity(
    id = id,
    title = title,
    author = author,
    narrator = narrator,
    description = description,
    coverFilePath = coverPath,
    isCompleted = isCompleted,
    downloadedAtEpochMillis = downloadedAtEpochMillis
)

fun BookChapter.toDownloadedChapterEntity(
    bookId: String,
    audioPath: String,
    contentType: String?
): DownloadedChapterEntity = DownloadedChapterEntity(
    bookId = bookId,
    id = id,
    title = title,
    position = position,
    startMs = startMs,
    endMs = endMs,
    durationMs = durationMs,
    mediaAssetId = mediaAssetId,
    audioFilePath = audioPath,
    contentType = contentType
)

private fun String?.toDownloadStatus(): DownloadStatus = when (this?.lowercase()) {
    "complete", "completed", "downloaded" -> DownloadStatus.Downloaded
    "downloading", "running", "in_progress" -> DownloadStatus.Downloading
    "failed", "failure", "error" -> DownloadStatus.Failed
    "queued" -> DownloadStatus.Queued
    else -> DownloadStatus.NotDownloaded
}

private fun PlaybackProgressEntity.percentComplete(): Float? {
    val duration = durationMillis ?: return null
    if (duration <= 0L) return null
    return (positionMillis.toFloat() / duration).coerceIn(0f, 1f)
}

private fun LibraryItemEntity.completionState(progress: PlaybackProgressEntity?): Boolean {
    if (progress == null) return isCompleted
    if (progress.pendingSync) return progress.isCompleted
    return if (updatedAtEpochMillis >= progress.updatedAtEpochMillis) isCompleted else progress.isCompleted
}

private fun LibraryItemEntity.resolvedProgressPercent(progress: PlaybackProgressEntity?): Float? {
    val remotePercent = progressPercent.takeIf { it > 0 }?.let { (it / 100f).coerceIn(0f, 1f) }
    if (progress == null) return remotePercent
    // Local completion reset on an un-downloaded book stores position=0, chapterId=null, duration=null.
    if (!progress.isCompleted && progress.positionMillis == 0L && progress.chapterId == null) {
        return null
    }
    if (progress.pendingSync) return progress.percentComplete() ?: remotePercent
    if (updatedAtEpochMillis >= progress.updatedAtEpochMillis && progress.isCompleted != isCompleted) {
        return remotePercent
    }
    val remotePlayedAt = lastPlayedAtEpochMillis ?: 0L
    // When server activity is strictly newer, trust server progress even when reset to 0%.
    return if (remotePlayedAt > progress.updatedAtEpochMillis) {
        remotePercent
    } else {
        progress.percentComplete() ?: remotePercent
    }
}

private fun LibraryItemEntity.resolvedLastListenedAt(progress: PlaybackProgressEntity?): Long? {
    val localAt = progress?.updatedAtEpochMillis
    val remoteAt = lastPlayedAtEpochMillis
    return when {
        localAt != null && remoteAt != null -> maxOf(localAt, remoteAt)
        localAt != null -> localAt
        else -> remoteAt
    }
}

private fun currentTimeMillis(): Long = Clock.System.now().toEpochMilliseconds()
