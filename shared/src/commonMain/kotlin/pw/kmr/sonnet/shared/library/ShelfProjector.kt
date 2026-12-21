package pw.kmr.sonnet.shared.library

import pw.kmr.sonnet.shared.data.local.entity.CollectionEntity
import pw.kmr.sonnet.shared.data.local.entity.CollectionItemEntity
import pw.kmr.sonnet.shared.model.LibraryBook
import pw.kmr.sonnet.shared.model.LibraryCollection
import pw.kmr.sonnet.shared.model.LibraryShelfItem
import pw.kmr.sonnet.shared.model.LibrarySortOrder
import pw.kmr.sonnet.shared.model.ProjectedCollectionDetail
import pw.kmr.sonnet.shared.model.ProjectedCollectionItem

object ShelfProjector {

    fun projectCollections(entities: List<CollectionEntity>): List<LibraryCollection> =
        entities.map { it.toLibraryCollection() }

    fun continueListening(books: List<LibraryBook>): List<LibraryBook> =
        books
            .filter { book ->
                !book.isCompleted && (book.progressPercent ?: 0f) > 0f
            }
            .sortedWith(
                compareByDescending<LibraryBook> { it.lastListenedAtEpochMillis ?: 0L }
                    .thenBy { alphaSortKey(it.title) }
            )

    fun projectShelf(
        books: List<LibraryBook>,
        collections: List<LibraryCollection>,
        sortOrder: LibrarySortOrder,
        searchQuery: String
    ): List<LibraryShelfItem> {
        val trimmedQuery = searchQuery.trim()
        if (trimmedQuery.isNotEmpty()) {
            val lower = trimmedQuery.lowercase()
            val matchingCollections = collections
                .filter { collection ->
                    collection.name.lowercase().contains(lower) ||
                        collection.author?.lowercase()?.contains(lower) == true ||
                        collection.description?.lowercase()?.contains(lower) == true
                }
                .sortedBy { alphaSortKey(it.name) }
                .map { LibraryShelfItem.CollectionEntry(it) }

            val matchingBooks = books
                .filter { book -> book.matchesQuery(lower) }
                .sortedWith(bookComparator(sortOrder))
                .map { LibraryShelfItem.BookEntry(it) }

            return matchingCollections + matchingBooks
        }

        if (collections.isEmpty()) {
            return books
                .sortedWith(bookComparator(sortOrder))
                .map { LibraryShelfItem.BookEntry(it) }
        }

        val topLevelCollections = collections
            .filter { it.isTopLevel }
            .map { LibraryShelfItem.CollectionEntry(it) }

        val standaloneBooks = books
            .filter { it.collections.isEmpty() }
            .map { LibraryShelfItem.BookEntry(it) }

        return (topLevelCollections + standaloneBooks).sortedWith(shelfComparator(sortOrder))
    }

    /**
     * Best-effort offline/pre-sync projection derived from cached `parentCollectionIds` and
     * `book.collections` memberships when `GET /api/collections/:id` has not been fetched yet.
     */
    fun projectFallbackCollectionDetail(
        collectionEntity: CollectionEntity?,
        allCollections: List<LibraryCollection>,
        allBooks: List<LibraryBook>
    ): ProjectedCollectionDetail? {
        if (collectionEntity == null) return null
        val collection = collectionEntity.toLibraryCollection()

        val childCollections = allCollections
            .filter { collection.id in it.parentCollectionIds }
            .sortedBy { alphaSortKey(it.name) }
            .mapIndexed { index, child ->
                ProjectedCollectionItem.SubCollection(
                    itemId = "fallback-collection-${child.id}",
                    position = index,
                    sequence = null,
                    sortOrder = null,
                    collection = child
                )
            }

        val childBooks = allBooks
            .mapNotNull { book ->
                val membership = book.collections.firstOrNull { it.id == collection.id } ?: return@mapNotNull null
                book to membership
            }
            .sortedWith(
                compareBy<Pair<LibraryBook, pw.kmr.sonnet.shared.model.BookCollectionMembership>>(
                    { it.second.sortOrder ?: Double.MAX_VALUE },
                    { alphaSortKey(it.first.title) }
                )
            )
            .mapIndexed { index, (book, membership) ->
                ProjectedCollectionItem.Book(
                    itemId = "fallback-book-${book.id}",
                    position = childCollections.size + index,
                    sequence = membership.sequence,
                    sortOrder = membership.sortOrder,
                    book = book
                )
            }

        val items = childCollections + childBooks
        val firstIncompleteBook = childBooks.firstOrNull { !it.book.isCompleted }?.book
        val resolvedNextBook = firstIncompleteBook ?: childBooks.firstOrNull()?.book

        return ProjectedCollectionDetail(
            collection = collection,
            nextBook = resolvedNextBook,
            nextBookId = resolvedNextBook?.id,
            items = items,
            isDetailSynced = false
        )
    }

    fun projectCollectionDetail(
        collectionEntity: CollectionEntity?,
        itemEntities: List<CollectionItemEntity>,
        allCollections: List<LibraryCollection>,
        allBooks: List<LibraryBook>
    ): ProjectedCollectionDetail? {
        if (collectionEntity == null) return null
        val collection = collectionEntity.toLibraryCollection()
        val collectionsById = allCollections.associateBy { it.id }
        val booksById = allBooks.associateBy { it.id }

        val projectedItems = itemEntities.mapNotNull { item ->
            when (item.itemType) {
                CollectionItemEntity.TYPE_COLLECTION -> {
                    val child = item.childCollectionId?.let { collectionsById[it] } ?: return@mapNotNull null
                    ProjectedCollectionItem.SubCollection(
                        itemId = item.id,
                        position = item.position,
                        sequence = item.sequence,
                        sortOrder = item.sortOrder,
                        collection = child
                    )
                }

                CollectionItemEntity.TYPE_BOOK -> {
                    val book = item.bookId?.let { booksById[it] } ?: return@mapNotNull null
                    ProjectedCollectionItem.Book(
                        itemId = item.id,
                        position = item.position,
                        sequence = item.sequence,
                        sortOrder = item.sortOrder,
                        book = book
                    )
                }

                else -> null
            }
        }

        val bookItems = projectedItems.filterIsInstance<ProjectedCollectionItem.Book>()
        val firstIncompleteBook = bookItems.firstOrNull { !it.book.isCompleted }?.book
        val serverNextBook = collectionEntity.nextBookId?.let { booksById[it] }
        // Ignore a stale completed server nextBookId when an uncompleted book exists locally.
        val resolvedNextBook = when {
            serverNextBook != null && !serverNextBook.isCompleted -> serverNextBook
            firstIncompleteBook != null -> firstIncompleteBook
            else -> serverNextBook ?: bookItems.firstOrNull()?.book
        }

        return ProjectedCollectionDetail(
            collection = collection,
            nextBook = resolvedNextBook,
            nextBookId = resolvedNextBook?.id ?: collectionEntity.nextBookId,
            items = projectedItems,
            isDetailSynced = collectionEntity.detailSyncedAtEpochMillis != null
        )
    }

    private fun LibraryBook.matchesQuery(lower: String): Boolean =
        title.lowercase().contains(lower) ||
            subtitle?.lowercase()?.contains(lower) == true ||
            author?.lowercase()?.contains(lower) == true ||
            narrator?.lowercase()?.contains(lower) == true ||
            genres.any { it.lowercase().contains(lower) } ||
            collections.any { it.name.lowercase().contains(lower) }

    private fun bookComparator(sortOrder: LibrarySortOrder): Comparator<LibraryBook> = when (sortOrder) {
        LibrarySortOrder.RecentlyPlayed ->
            compareByDescending<LibraryBook> { it.lastListenedAtEpochMillis != null }
                .thenByDescending { it.lastListenedAtEpochMillis ?: 0L }
                .thenBy { alphaSortKey(it.title) }

        LibrarySortOrder.TitleAsc ->
            compareBy<LibraryBook> { alphaSortKey(it.title) }

        LibrarySortOrder.TitleDesc ->
            compareByDescending<LibraryBook> { alphaSortKey(it.title) }

        LibrarySortOrder.Author ->
            compareBy<LibraryBook> { it.author.isNullOrBlank() }
                .thenBy { it.author?.lowercase().orEmpty() }
                .thenBy { alphaSortKey(it.title) }

        LibrarySortOrder.RecentlyAdded ->
            compareByDescending<LibraryBook> { it.insertedAtEpochMillis != null }
                .thenByDescending { it.insertedAtEpochMillis ?: 0L }
                .thenBy { alphaSortKey(it.title) }
    }

    private fun shelfComparator(sortOrder: LibrarySortOrder): Comparator<LibraryShelfItem> = when (sortOrder) {
        LibrarySortOrder.RecentlyPlayed ->
            compareByDescending<LibraryShelfItem> { it.lastPlayedAt() != null }
                .thenByDescending { it.lastPlayedAt() ?: 0L }
                .thenBy { alphaSortKey(it.displayName()) }

        LibrarySortOrder.TitleAsc ->
            compareBy<LibraryShelfItem> { alphaSortKey(it.displayName()) }

        LibrarySortOrder.TitleDesc ->
            compareByDescending<LibraryShelfItem> { alphaSortKey(it.displayName()) }

        LibrarySortOrder.Author ->
            compareBy<LibraryShelfItem> { it.displayAuthor().isNullOrBlank() }
                .thenBy { it.displayAuthor()?.lowercase().orEmpty() }
                .thenBy { alphaSortKey(it.displayName()) }

        LibrarySortOrder.RecentlyAdded ->
            compareByDescending<LibraryShelfItem> { it.insertedAt() != null }
                .thenByDescending { it.insertedAt() ?: 0L }
                .thenBy { alphaSortKey(it.displayName()) }
    }

    private fun LibraryShelfItem.displayName(): String = when (this) {
        is LibraryShelfItem.CollectionEntry -> collection.name
        is LibraryShelfItem.BookEntry -> book.title
    }

    private fun LibraryShelfItem.displayAuthor(): String? = when (this) {
        is LibraryShelfItem.CollectionEntry -> collection.author
        is LibraryShelfItem.BookEntry -> book.author
    }

    private fun LibraryShelfItem.lastPlayedAt(): Long? = when (this) {
        is LibraryShelfItem.CollectionEntry -> collection.lastPlayedAtEpochMillis
        is LibraryShelfItem.BookEntry -> book.lastListenedAtEpochMillis
    }

    private fun LibraryShelfItem.insertedAt(): Long? = when (this) {
        is LibraryShelfItem.CollectionEntry -> collection.insertedAtEpochMillis
        is LibraryShelfItem.BookEntry -> book.insertedAtEpochMillis
    }

    internal fun alphaSortKey(name: String): String {
        val trimmed = name.trim().lowercase()
        return when {
            trimmed.startsWith("the ") -> trimmed.removePrefix("the ")
            trimmed.startsWith("a ") -> trimmed.removePrefix("a ")
            trimmed.startsWith("an ") -> trimmed.removePrefix("an ")
            else -> trimmed
        }
    }
}

internal fun CollectionEntity.toLibraryCollection(): LibraryCollection = LibraryCollection(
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
    lastPlayedAtEpochMillis = lastPlayedAtEpochMillis
)
