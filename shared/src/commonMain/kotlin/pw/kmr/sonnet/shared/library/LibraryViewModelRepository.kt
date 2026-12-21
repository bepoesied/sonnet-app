package pw.kmr.sonnet.shared.library

import kotlinx.coroutines.flow.Flow
import pw.kmr.sonnet.shared.model.LibraryBook
import pw.kmr.sonnet.shared.model.LibraryCollection
import pw.kmr.sonnet.shared.model.ProjectedCollectionDetail

interface LibraryViewModelRepository {
    val libraryItems: Flow<List<LibraryBook>>

    val collections: Flow<List<LibraryCollection>>

    fun observeCollectionDetail(collectionId: String): Flow<ProjectedCollectionDetail?>

    suspend fun refresh()

    suspend fun refreshCollection(collectionId: String)

    suspend fun interruptedDownloadBookIds(): List<String>

    suspend fun markDownloadQueued(bookId: String) = Unit

    suspend fun downloadBook(bookId: String, restartInProgress: Boolean = false)

    suspend fun deleteDownload(bookId: String)

    suspend fun setCompletion(book: LibraryBook, isCompleted: Boolean)

    suspend fun setCollectionCompletion(
        collectionId: String,
        isCompleted: Boolean,
        refreshDetailIds: Set<String> = setOf(collectionId)
    )
}
