package pw.kmr.sonnet.shared.model

data class BookCollectionMembership(
    val id: String,
    val name: String,
    val sequence: String? = null,
    val sortOrder: Double? = null
)

data class BookSummary(
    val id: String,
    val title: String,
    val author: String?,
    val coverUrl: String?,
    val isCompleted: Boolean,
    val subtitle: String? = null,
    val narrator: String? = null,
    val description: String? = null,
    val publishedYear: Int? = null,
    val publisher: String? = null,
    val asin: String? = null,
    val isbn: String? = null,
    val language: String? = null,
    val genres: List<String> = emptyList(),
    val progressPercent: Int = 0,
    val lastPlayedAtEpochMillis: Long? = null,
    val insertedAtEpochMillis: Long? = null,
    val collections: List<BookCollectionMembership> = emptyList()
)

data class BookDetail(
    val id: String,
    val title: String,
    val author: String?,
    val narrator: String?,
    val description: String?,
    val coverUrl: String?,
    val isCompleted: Boolean,
    val chapters: List<BookChapter>,
    val subtitle: String? = null,
    val publishedYear: Int? = null,
    val publisher: String? = null,
    val asin: String? = null,
    val isbn: String? = null,
    val language: String? = null,
    val genres: List<String> = emptyList(),
    val progressPercent: Int = 0,
    val lastPlayedAtEpochMillis: Long? = null,
    val insertedAtEpochMillis: Long? = null,
    val collections: List<BookCollectionMembership> = emptyList()
)

data class CollectionSummary(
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
)

data class CollectionDetail(
    val summary: CollectionSummary,
    val nextBookId: String? = null,
    val items: List<CollectionDetailItem> = emptyList()
)

sealed interface CollectionDetailItem {
    val id: String
    val position: Int
    val sequence: String?
    val sortOrder: Double?

    data class SubCollectionItem(
        override val id: String,
        override val position: Int,
        override val sequence: String? = null,
        override val sortOrder: Double? = null,
        val collection: CollectionSummary
    ) : CollectionDetailItem

    data class BookItem(
        override val id: String,
        override val position: Int,
        override val sequence: String? = null,
        override val sortOrder: Double? = null,
        val book: BookSummary
    ) : CollectionDetailItem
}

data class BookChapter(
    val id: String,
    val title: String,
    val position: Int,
    val startMs: Long?,
    val endMs: Long?,
    val durationMs: Long?,
    val mediaAssetId: String,
    val audioUrl: String
)

data class RemoteProgress(
    val chapterId: String?,
    val offsetMillis: Long,
    val updatedAtEpochMillis: Long = 0L,
    val isCompleted: Boolean
)

data class LoginResponse(
    val serverUrl: String,
    val accessToken: String,
    val refreshToken: String,
    val user: SonnetUser
)

data class TokenRefreshResponse(
    val accessToken: String,
    val refreshToken: String
)