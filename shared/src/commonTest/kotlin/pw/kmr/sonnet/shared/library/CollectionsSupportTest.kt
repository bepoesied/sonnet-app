package pw.kmr.sonnet.shared.library

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okio.FileSystem
import okio.Path
import pw.kmr.sonnet.shared.data.local.entity.DownloadEntity
import pw.kmr.sonnet.shared.data.local.entity.DownloadedBookEntity
import pw.kmr.sonnet.shared.data.local.entity.LibraryItemEntity
import pw.kmr.sonnet.shared.data.local.entity.PlaybackProgressEntity
import pw.kmr.sonnet.shared.model.BookCollectionMembership
import pw.kmr.sonnet.shared.model.BookDetail
import pw.kmr.sonnet.shared.model.BookSummary
import pw.kmr.sonnet.shared.model.CollectionDetail
import pw.kmr.sonnet.shared.model.CollectionDetailItem
import pw.kmr.sonnet.shared.model.CollectionSummary
import pw.kmr.sonnet.shared.model.DownloadStatus
import pw.kmr.sonnet.shared.model.LibraryBook
import pw.kmr.sonnet.shared.model.LibraryCollection
import pw.kmr.sonnet.shared.model.LibraryShelfItem
import pw.kmr.sonnet.shared.model.LibrarySortOrder
import pw.kmr.sonnet.shared.model.ProjectedCollectionItem
import pw.kmr.sonnet.shared.model.RemoteProgress
import pw.kmr.sonnet.shared.remote.ApiException
import pw.kmr.sonnet.shared.remote.BooksRemoteDataSource
import pw.kmr.sonnet.shared.sync.ProgressSyncer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CollectionsSupportTest {

    @Test
    fun `refresh gracefully handles 404 from pre-collections server`() = runTest {
        val dao = FakeLibraryDao()
        val remote = StubCollectionsRemoteDataSource(
            onBooks = {
                listOf(
                    BookSummary(id = "1", title = "Dune", author = "Frank Herbert", coverUrl = null, isCompleted = false)
                )
            },
            onCollections = { throw ApiException(404, "Not Found") }
        )
        val repository = SharedLibraryRepository(remote, dao, ProgressSyncer(remote, dao), nowMillis = { 1_000L })

        repository.refresh()

        assertEquals(listOf("1"), repository.libraryItems.first().map { it.id })
        assertTrue(repository.collections.first().isEmpty())
    }

    @Test
    fun `refresh preserves cached collections and succeeds when collections endpoint returns 500`() = runTest {
        val dao = FakeLibraryDao()
        var failCollections = false
        val remote = StubCollectionsRemoteDataSource(
            onBooks = {
                listOf(
                    BookSummary(id = "1", title = "Dune", author = "Frank Herbert", coverUrl = null, isCompleted = false)
                )
            },
            onCollections = {
                if (failCollections) throw ApiException(500, "Server error")
                listOf(CollectionSummary(id = "7", name = "Dune Chronicles", bookCount = 1))
            }
        )
        val repository = SharedLibraryRepository(remote, dao, ProgressSyncer(remote, dao), nowMillis = { 1_000L })

        repository.refresh()
        assertEquals(listOf("7"), repository.collections.first().map { it.id })

        failCollections = true
        repository.refresh()
        assertEquals(listOf("1"), repository.libraryItems.first().map { it.id })
        assertEquals(listOf("7"), repository.collections.first().map { it.id })
    }

    @Test
    fun `projectCollectionDetail skips stale completed nextBookId when an incomplete book exists`() {
        val collectionEntity = pw.kmr.sonnet.shared.data.local.entity.CollectionEntity(
            id = "7",
            name = "Series",
            nextBookId = "b-1",
            detailSyncedAtEpochMillis = 1_000L
        )
        val itemEntities = listOf(
            pw.kmr.sonnet.shared.data.local.entity.CollectionItemEntity(
                collectionId = "7",
                id = "i-1",
                itemType = pw.kmr.sonnet.shared.data.local.entity.CollectionItemEntity.TYPE_BOOK,
                position = 0,
                bookId = "b-1"
            ),
            pw.kmr.sonnet.shared.data.local.entity.CollectionItemEntity(
                collectionId = "7",
                id = "i-2",
                itemType = pw.kmr.sonnet.shared.data.local.entity.CollectionItemEntity.TYPE_BOOK,
                position = 1,
                bookId = "b-2"
            )
        )
        val projected = ShelfProjector.projectCollectionDetail(
            collectionEntity = collectionEntity,
            itemEntities = itemEntities,
            allCollections = emptyList(),
            allBooks = listOf(
                sampleBook(id = "b-1", title = "Book 1", author = "Author", isCompleted = true),
                sampleBook(id = "b-2", title = "Book 2", author = "Author", isCompleted = false)
            )
        )
        assertNotNull(projected)
        assertEquals("b-2", projected.nextBookId)
        assertEquals("Book 2", projected.nextBook?.title)
    }

    @Test
    fun `refreshCollection caches detail, preserves nextBookId across list refresh, and overlays local download state`() = runTest {
        val dao = FakeLibraryDao()
        dao.upsertDownload(
            DownloadEntity(
                libraryItemId = "2",
                downloadedBytes = 10L,
                totalBytes = 10L,
                state = "complete"
            )
        )
        dao.upsertDownloadedBook(
            DownloadedBookEntity(
                id = "2",
                title = "Elantris",
                author = "Brandon Sanderson",
                coverFilePath = "/local/elantris.jpg"
            )
        )

        val cosmereSummary = CollectionSummary(
            id = "7",
            name = "The Cosmere",
            author = "Brandon Sanderson",
            description = "Shared universe",
            coverUrl = null,
            previewCoverUrls = listOf("https://storage.test/c1", "https://storage.test/c2"),
            parentCollectionIds = emptyList(),
            isTopLevel = true,
            itemCount = 2,
            bookCount = 2,
            completedCount = 0,
            isCompleted = false,
            lastPlayedAtEpochMillis = 500L
        )
        val mistbornSummary = CollectionSummary(
            id = "8",
            name = "Mistborn",
            author = "Brandon Sanderson",
            parentCollectionIds = listOf("7"),
            isTopLevel = false,
            itemCount = 1,
            bookCount = 1,
            completedCount = 0,
            isCompleted = false
        )
        val elantrisBook = BookSummary(
            id = "2",
            title = "Elantris",
            author = "Brandon Sanderson",
            coverUrl = "https://storage.test/c2",
            isCompleted = false,
            progressPercent = 35,
            lastPlayedAtEpochMillis = 500L,
            collections = listOf(BookCollectionMembership(id = "7", name = "The Cosmere", sequence = "2", sortOrder = 2.0))
        )

        val remote = StubCollectionsRemoteDataSource(
            onBooks = { listOf(elantrisBook) },
            onCollections = { listOf(cosmereSummary, mistbornSummary) },
            onCollection = { id ->
                assertEquals("7", id)
                CollectionDetail(
                    summary = cosmereSummary,
                    nextBookId = "2",
                    items = listOf(
                        CollectionDetailItem.SubCollectionItem(
                            id = "100",
                            position = 0,
                            sequence = "1",
                            sortOrder = 1.0,
                            collection = mistbornSummary
                        ),
                        CollectionDetailItem.BookItem(
                            id = "101",
                            position = 1,
                            sequence = "2",
                            sortOrder = 2.0,
                            book = elantrisBook
                        )
                    )
                )
            }
        )

        val repository = SharedLibraryRepository(remote, dao, ProgressSyncer(remote, dao), nowMillis = { 1_000L })

        repository.refresh()
        val beforeDetail = repository.observeCollectionDetail("7").first()
        assertNotNull(beforeDetail)
        assertFalse(beforeDetail.isDetailSynced)
        // Best-effort offline/pre-sync fallback already resolves child collections & books from cached graph!
        assertEquals(2, beforeDetail.items.size)
        val fallbackSubCol = beforeDetail.items[0] as ProjectedCollectionItem.SubCollection
        assertEquals("Mistborn", fallbackSubCol.collection.name)
        val fallbackBook = beforeDetail.items[1] as ProjectedCollectionItem.Book
        assertEquals("Elantris", fallbackBook.book.title)
        assertEquals("2", fallbackBook.sequence)
        assertTrue(fallbackBook.book.isDownloaded)

        repository.refreshCollection("7")
        // Subsequent library refresh should preserve cached nextBookId and detailSyncedAtEpochMillis.
        repository.refresh()

        val projected = repository.observeCollectionDetail("7").first()
        assertNotNull(projected)
        assertTrue(projected.isDetailSynced)
        assertEquals("2", projected.nextBookId)
        assertEquals("Elantris", projected.nextBook?.title)
        assertEquals(2, projected.items.size)

        val subColItem = projected.items[0] as ProjectedCollectionItem.SubCollection
        assertEquals("Mistborn", subColItem.collection.name)
        assertEquals("1", subColItem.sequence)

        val bookItem = projected.items[1] as ProjectedCollectionItem.Book
        assertEquals("Elantris", bookItem.book.title)
        assertEquals("2", bookItem.sequence)
        assertTrue(bookItem.book.isDownloaded)
        assertEquals("/local/elantris.jpg", bookItem.book.localCoverUri)
        assertEquals(0.35f, bookItem.book.progressPercent)
    }

    @Test
    fun `setCollectionCompletion calls remote endpoint and refreshes local state`() = runTest {
        val dao = FakeLibraryDao()
        var completed = false
        val remote = StubCollectionsRemoteDataSource(
            onBooks = {
                listOf(
                    BookSummary(
                        id = "2",
                        title = "Elantris",
                        author = "Brandon Sanderson",
                        coverUrl = null,
                        isCompleted = completed,
                        progressPercent = if (completed) 100 else 0
                    )
                )
            },
            onCollections = {
                listOf(
                    CollectionSummary(
                        id = "7",
                        name = "The Cosmere",
                        bookCount = 1,
                        completedCount = if (completed) 1 else 0,
                        isCompleted = completed
                    )
                )
            },
            onCollection = {
                CollectionDetail(
                    summary = CollectionSummary(
                        id = "7",
                        name = "The Cosmere",
                        bookCount = 1,
                        completedCount = if (completed) 1 else 0,
                        isCompleted = completed
                    ),
                    nextBookId = "2",
                    items = emptyList()
                )
            },
            onMarkCollectionComplete = { completed = true },
            onMarkCollectionIncomplete = { completed = false }
        )
        val repository = SharedLibraryRepository(remote, dao, ProgressSyncer(remote, dao), nowMillis = { 2_000L })

        repository.setCollectionCompletion("7", isCompleted = true)
        assertTrue(repository.collections.first().single().isCompleted)
        assertTrue(repository.libraryItems.first().single().isCompleted)

        repository.setCollectionCompletion("7", isCompleted = false)
        assertFalse(repository.collections.first().single().isCompleted)
        assertFalse(repository.libraryItems.first().single().isCompleted)
    }

    @Test
    fun `setCollectionCompletion flushes pending progress first, clears stale local progress, and only refreshes requested details`() = runTest {
        val dao = FakeLibraryDao()
        dao.upsertPlaybackProgress(
            PlaybackProgressEntity(
                libraryItemId = "2",
                chapterId = "ch-1",
                chapterOffsetMillis = 30_000L,
                positionMillis = 30_000L,
                durationMillis = 100_000L,
                updatedAtEpochMillis = 1_000L,
                isCompleted = false,
                pendingSync = true
            )
        )

        val events = mutableListOf<String>()
        var serverCompleted = false
        var serverProgressPercent = 30
        var serverPlayedAt = 1_000L

        val remote = StubCollectionsRemoteDataSource(
            onUpdateProgress = { bookId -> events += "sync:$bookId" },
            onMarkCollectionComplete = { id ->
                events += "complete:$id"
                serverCompleted = true
                serverProgressPercent = 100
                serverPlayedAt = 2_000L
            },
            onMarkCollectionIncomplete = { id ->
                events += "incomplete:$id"
                serverCompleted = false
                serverProgressPercent = 0
                serverPlayedAt = 3_000L
            },
            onBooks = {
                listOf(
                    BookSummary(
                        id = "2",
                        title = "Elantris",
                        author = "Brandon Sanderson",
                        coverUrl = null,
                        isCompleted = serverCompleted,
                        progressPercent = serverProgressPercent,
                        lastPlayedAtEpochMillis = serverPlayedAt
                    )
                )
            },
            onCollections = {
                listOf(
                    CollectionSummary(
                        id = "8",
                        name = "Mistborn",
                        parentCollectionIds = listOf("7"),
                        isTopLevel = false,
                        bookCount = 1,
                        completedCount = if (serverCompleted) 1 else 0,
                        isCompleted = serverCompleted
                    )
                )
            },
            onCollection = { id ->
                events += "detail:$id"
                CollectionDetail(
                    summary = CollectionSummary(id = id, name = "Parent", bookCount = 1),
                    items = emptyList()
                )
            }
        )
        val repository = SharedLibraryRepository(remote, dao, ProgressSyncer(remote, dao), nowMillis = { 2_500L })

        repository.setCollectionCompletion(
            collectionId = "8",
            isCompleted = true,
            refreshDetailIds = setOf("7")
        )

        // Pending progress flushed BEFORE marking collection complete; only parent detail "7" refreshed.
        assertEquals(listOf("sync:2", "complete:8", "detail:7"), events)
        assertNull(dao.playbackProgress("2"))
        assertTrue(repository.libraryItems.first().single().isCompleted)

        // Seed a synced local progress row then mark collection incomplete; local stale progress must be cleared.
        dao.upsertPlaybackProgress(
            PlaybackProgressEntity(
                libraryItemId = "2",
                chapterId = "ch-1",
                chapterOffsetMillis = 40_000L,
                positionMillis = 40_000L,
                durationMillis = 100_000L,
                updatedAtEpochMillis = 2_600L,
                isCompleted = true,
                pendingSync = false
            )
        )
        repository.setCollectionCompletion(
            collectionId = "8",
            isCompleted = false,
            refreshDetailIds = emptySet()
        )
        assertNull(dao.playbackProgress("2"))
        val bookAfterReset = repository.libraryItems.first().single()
        assertFalse(bookAfterReset.isCompleted)
        assertNull(bookAfterReset.progressPercent)
    }

    @Test
    fun `newer server lastPlayedAt with zero progress overrides stale local progress percent`() {
        val projected = LibraryProjector.project(
            items = listOf(
                LibraryItemEntity(
                    id = "book-1",
                    title = "Elantris",
                    isCompleted = false,
                    progressPercent = 0,
                    lastPlayedAtEpochMillis = 5_000L,
                    updatedAtEpochMillis = 5_000L
                )
            ),
            downloads = emptyList(),
            downloadedBooks = emptyList(),
            progress = listOf(
                PlaybackProgressEntity(
                    libraryItemId = "book-1",
                    positionMillis = 50_000L,
                    durationMillis = 100_000L,
                    updatedAtEpochMillis = 2_000L,
                    isCompleted = false,
                    pendingSync = false
                )
            )
        ).single()

        assertNull(projected.progressPercent)
    }

    @Test
    fun `marking un-downloaded completed book incomplete resets progress and excludes it from continue listening`() = runTest {
        val dao = FakeLibraryDao()
        dao.upsertLibraryItem(
            LibraryItemEntity(
                id = "book-1",
                title = "Elantris",
                author = "Brandon Sanderson",
                isCompleted = true,
                progressPercent = 100,
                lastPlayedAtEpochMillis = 1_000L,
                updatedAtEpochMillis = 1_000L
            )
        )
        val remote = StubCollectionsRemoteDataSource()
        val repository = SharedLibraryRepository(remote, dao, ProgressSyncer(remote, dao), nowMillis = { 2_000L })

        val completedBook = repository.libraryItems.first().single()
        assertTrue(completedBook.isCompleted)

        repository.setCompletion(completedBook, isCompleted = false)

        val updatedBook = repository.libraryItems.first().single()
        assertFalse(updatedBook.isCompleted)
        assertNull(updatedBook.progressPercent)
        assertTrue(ShelfProjector.continueListening(listOf(updatedBook)).isEmpty())
    }

    @Test
    fun `refresh reconciles stale synced local progress when server resets book with null lastPlayedAt`() = runTest {
        val dao = FakeLibraryDao()
        dao.upsertPlaybackProgress(
            PlaybackProgressEntity(
                libraryItemId = "book-1",
                chapterId = "ch-1",
                chapterOffsetMillis = 50_000L,
                positionMillis = 50_000L,
                durationMillis = 100_000L,
                updatedAtEpochMillis = 9_999L,
                isCompleted = false,
                pendingSync = false
            )
        )
        val remote = StubCollectionsRemoteDataSource(
            onBooks = {
                listOf(
                    BookSummary(
                        id = "book-1",
                        title = "Elantris",
                        author = "Brandon Sanderson",
                        coverUrl = null,
                        isCompleted = false,
                        progressPercent = 0,
                        lastPlayedAtEpochMillis = null
                    )
                )
            }
        )
        val repository = SharedLibraryRepository(remote, dao, ProgressSyncer(remote, dao), nowMillis = { 5_000L })

        repository.refresh()

        assertNull(dao.playbackProgress("book-1"))
        val projected = repository.libraryItems.first().single()
        assertFalse(projected.isCompleted)
        assertNull(projected.progressPercent)
        assertTrue(ShelfProjector.continueListening(listOf(projected)).isEmpty())
    }

    @Test
    fun `shelf projector builds unified shelf, continue listening, search, and sorting`() {
        val topCollection = LibraryCollection(
            id = "col-1",
            name = "The Cosmere",
            author = "Brandon Sanderson",
            isTopLevel = true,
            bookCount = 3,
            completedCount = 1,
            insertedAtEpochMillis = 200L,
            lastPlayedAtEpochMillis = 900L
        )
        val nestedCollection = LibraryCollection(
            id = "col-2",
            name = "Mistborn",
            author = "Brandon Sanderson",
            parentCollectionIds = listOf("col-1"),
            isTopLevel = false,
            bookCount = 1,
            completedCount = 0
        )
        val groupedBook = sampleBook(
            id = "b-1",
            title = "The Final Empire",
            author = "Brandon Sanderson",
            progressPercent = 0.45f,
            lastListenedAtEpochMillis = 900L,
            collections = listOf(BookCollectionMembership(id = "col-2", name = "Mistborn", sequence = "1"))
        )
        val standaloneBook = sampleBook(
            id = "b-2",
            title = "A Wizard of Earthsea",
            author = "Ursula K. Le Guin",
            progressPercent = 0.2f,
            lastListenedAtEpochMillis = 500L,
            insertedAtEpochMillis = 400L
        )
        val completedBook = sampleBook(
            id = "b-3",
            title = "Dune",
            author = "Frank Herbert",
            isCompleted = true,
            progressPercent = 1.0f,
            lastListenedAtEpochMillis = 1_000L,
            insertedAtEpochMillis = 100L
        )

        val allBooks = listOf(groupedBook, standaloneBook, completedBook)
        val allCollections = listOf(topCollection, nestedCollection)

        // Continue listening includes only uncompleted in-progress books ordered by most recent.
        val continueListening = ShelfProjector.continueListening(allBooks)
        assertEquals(listOf("b-1", "b-2"), continueListening.map { it.id })

        // Shelf shows only top-level collections + standalone books.
        val shelfAlpha = ShelfProjector.projectShelf(
            books = allBooks,
            collections = allCollections,
            sortOrder = LibrarySortOrder.TitleAsc,
            searchQuery = ""
        )
        // "The Cosmere" -> "cosmere", "Dune" -> "dune", "A Wizard of Earthsea" -> "wizard of earthsea"
        assertEquals(
            listOf("collection:col-1", "book:b-3", "book:b-2"),
            shelfAlpha.map { it.stableKey }
        )

        // Search matches nested collections and books belonging to them.
        val searchResults = ShelfProjector.projectShelf(
            books = allBooks,
            collections = allCollections,
            sortOrder = LibrarySortOrder.TitleAsc,
            searchQuery = "mistborn"
        )
        assertEquals(listOf("collection:col-2", "book:b-1"), searchResults.map { it.stableKey })
    }

    private fun sampleBook(
        id: String,
        title: String,
        author: String?,
        isCompleted: Boolean = false,
        progressPercent: Float? = null,
        lastListenedAtEpochMillis: Long? = null,
        insertedAtEpochMillis: Long? = null,
        collections: List<BookCollectionMembership> = emptyList()
    ) = LibraryBook(
        id = id,
        title = title,
        author = author,
        isCompleted = isCompleted,
        isDownloaded = false,
        downloadStatus = DownloadStatus.NotDownloaded,
        downloadedChapters = 0L,
        totalChapters = null,
        localCoverUri = null,
        remoteCoverUrl = null,
        progressPercent = progressPercent,
        lastListenedAtEpochMillis = lastListenedAtEpochMillis,
        insertedAtEpochMillis = insertedAtEpochMillis,
        collections = collections
    )
}

private class StubCollectionsRemoteDataSource(
    private val onBooks: suspend () -> List<BookSummary> = { emptyList() },
    private val onCollections: suspend () -> List<CollectionSummary> = { emptyList() },
    private val onCollection: suspend (String) -> CollectionDetail = { throw ApiException(404, "Not Found") },
    private val onMarkCollectionComplete: suspend (String) -> Unit = {},
    private val onMarkCollectionIncomplete: suspend (String) -> Unit = {},
    private val onUpdateProgress: suspend (String) -> Unit = {}
) : BooksRemoteDataSource {
    override suspend fun books(): List<BookSummary> = onBooks()
    override suspend fun book(bookId: String): BookDetail = error("Not used")
    override suspend fun collections(): List<CollectionSummary> = onCollections()
    override suspend fun collection(collectionId: String): CollectionDetail = onCollection(collectionId)
    override suspend fun markCollectionComplete(collectionId: String) = onMarkCollectionComplete(collectionId)
    override suspend fun markCollectionIncomplete(collectionId: String) = onMarkCollectionIncomplete(collectionId)
    override suspend fun download(url: String, targetPath: Path, fileSystem: FileSystem): FileDownloadResult =
        error("Not used")
    override suspend fun progress(bookId: String): RemoteProgress =
        RemoteProgress(chapterId = null, offsetMillis = 0L, updatedAtEpochMillis = 0L, isCompleted = false)
    override suspend fun updateProgress(bookId: String, chapterId: String, offsetMs: Long, updatedAtEpochMillis: Long) =
        onUpdateProgress(bookId)
    override suspend fun markComplete(bookId: String) = Unit
    override suspend fun markIncomplete(bookId: String) = Unit
}
