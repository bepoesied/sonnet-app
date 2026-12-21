package pw.kmr.sonnet.shared.model

data class LibraryBook(
    val id: String,
    val title: String,
    val author: String?,
    val isCompleted: Boolean,
    val isDownloaded: Boolean,
    val downloadStatus: DownloadStatus,
    val downloadedChapters: Long,
    val totalChapters: Long?,
    val localCoverUri: String?,
    val remoteCoverUrl: String?,
    val progressPercent: Float?,
    val totalDurationMillis: Long? = null,
    val lastListenedAtEpochMillis: Long? = null,
    val subtitle: String? = null,
    val narrator: String? = null,
    val genres: List<String> = emptyList(),
    val insertedAtEpochMillis: Long? = null,
    val collections: List<BookCollectionMembership> = emptyList()
)

data class LibraryCollection(
    val id: String,
    val name: String,
    val author: String? = null,
    val description: String? = null,
    val coverUrl: String? = null,
    val previewCoverUrls: List<String> = emptyList(),
    val parentCollectionIds: List<String> = emptyList(),
    val isTopLevel: Boolean = parentCollectionIds.isEmpty(),
    val itemCount: Int = 0,
    val bookCount: Int = 0,
    val completedCount: Int = 0,
    val isCompleted: Boolean = false,
    val insertedAtEpochMillis: Long? = null,
    val lastPlayedAtEpochMillis: Long? = null
) {
    val completionPercent: Float
        get() = if (bookCount <= 0) 0f else (completedCount.toFloat() / bookCount).coerceIn(0f, 1f)
}

sealed interface LibraryShelfItem {
    val stableKey: String

    data class CollectionEntry(val collection: LibraryCollection) : LibraryShelfItem {
        override val stableKey: String = "collection:${collection.id}"
    }

    data class BookEntry(val book: LibraryBook) : LibraryShelfItem {
        override val stableKey: String = "book:${book.id}"
    }
}

enum class LibrarySortOrder {
    RecentlyPlayed,
    TitleAsc,
    TitleDesc,
    Author,
    RecentlyAdded
}

data class ProjectedCollectionDetail(
    val collection: LibraryCollection,
    val nextBook: LibraryBook? = null,
    val nextBookId: String? = null,
    val items: List<ProjectedCollectionItem> = emptyList(),
    val isDetailSynced: Boolean = true
)

sealed interface ProjectedCollectionItem {
    val itemId: String
    val position: Int
    val sequence: String?
    val sortOrder: Double?
    val stableKey: String

    data class SubCollection(
        override val itemId: String,
        override val position: Int,
        override val sequence: String? = null,
        override val sortOrder: Double? = null,
        val collection: LibraryCollection
    ) : ProjectedCollectionItem {
        override val stableKey: String = "subcollection:${collection.id}:$itemId"
    }

    data class Book(
        override val itemId: String,
        override val position: Int,
        override val sequence: String? = null,
        override val sortOrder: Double? = null,
        val book: LibraryBook
    ) : ProjectedCollectionItem {
        override val stableKey: String = "book:${book.id}:$itemId"
    }
}

data class DownloadedBook(
    val id: String,
    val title: String,
    val author: String?,
    val coverFilePath: String?,
    val chapters: List<DownloadedChapter>
)

data class DownloadedChapter(
    val id: String,
    val title: String,
    val position: Int,
    val audioFilePath: String,
    val durationMs: Long?
)

enum class DownloadStatus {
    NotDownloaded,
    Queued,
    Downloading,
    Downloaded,
    Failed
}