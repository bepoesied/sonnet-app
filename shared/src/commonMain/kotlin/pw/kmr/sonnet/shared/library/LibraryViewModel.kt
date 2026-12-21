package pw.kmr.sonnet.shared.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pw.kmr.sonnet.shared.data.preferences.AppSettingsRepository
import pw.kmr.sonnet.shared.model.LibraryBook
import pw.kmr.sonnet.shared.model.LibraryCollection
import pw.kmr.sonnet.shared.model.LibraryShelfItem
import pw.kmr.sonnet.shared.model.LibrarySortOrder

class LibraryViewModel(
    private val repository: LibraryViewModelRepository,
    private val requiresReauth: Flow<Boolean> = flowOf(false),
    private val downloadScheduler: BookDownloadScheduler? = null,
    private val isOnline: Flow<Boolean> = flowOf(true),
    private val settingsRepository: AppSettingsRepository? = null,
    private val downloadController: BookDownloadController = BookDownloadController(repository, downloadScheduler)
) : ViewModel() {
    private val refreshState = MutableStateFlow(RefreshState())
    private val searchQuery = MutableStateFlow("")
    private val fallbackSortOrder = MutableStateFlow(LibrarySortOrder.RecentlyPlayed)
    private var refreshInProgress = false

    private val sortOrderFlow: Flow<LibrarySortOrder> =
        settingsRepository?.settings?.map { it.librarySortOrder } ?: fallbackSortOrder

    private val onlineState = isOnline.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = true
    )

    // Keep one eagerly collected database stream so startup refresh cannot delay cached content.
    private val localLibrary = combine(
        repository.libraryItems,
        repository.collections
    ) { books, collections ->
        LocalLibraryState(books = books, collections = collections, hasLoaded = true)
    }.distinctUntilChanged().stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = LocalLibraryState()
    )

    private val controlsState: Flow<LibraryControlsState> = combine(
        searchQuery,
        sortOrderFlow
    ) { query, sortOrder ->
        LibraryControlsState(
            searchQuery = query,
            sortOrder = sortOrder
        )
    }

    val uiState: StateFlow<LibraryUiState> = combine(
        localLibrary, refreshState, controlsState, requiresReauth, onlineState
    ) { local, refresh, controls, needsReauth, online ->
        val shelfItems = ShelfProjector.projectShelf(
            books = local.books,
            collections = local.collections,
            sortOrder = controls.sortOrder,
            searchQuery = controls.searchQuery
        )
        val continueListening = ShelfProjector.continueListening(local.books)

        LibraryUiState(
            shelfItems = shelfItems,
            continueListening = continueListening,
            hasCollections = local.collections.isNotEmpty(),
            sortOrder = controls.sortOrder,
            isRefreshing = refresh.isRefreshing,
            lastRefreshFailed = refresh.lastRefreshFailed,
            errorMessage = refresh.lastErrorMessage,
            initialLoadComplete = local.hasLoaded,
            searchQuery = controls.searchQuery,
            requiresReauth = needsReauth,
            isOnline = online
        )
    }.distinctUntilChanged().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = LibraryUiState()
    )

    init {
        downloadController.resumeInterruptedDownloads(viewModelScope, ::postError)
        refreshAfterLocalLibraryIsLoaded()
    }

    private fun refreshAfterLocalLibraryIsLoaded() {
        viewModelScope.launch {
            localLibrary.first { it.hasLoaded }
            refresh(showProgress = false)
        }
    }

    fun refresh(showProgress: Boolean = true) {
        if (refreshInProgress) return
        refreshInProgress = true

        viewModelScope.launch {
            if (showProgress) {
                refreshState.value = refreshState.value.copy(
                    isRefreshing = true,
                    lastErrorMessage = null
                )
            }

            try {
                repository.refresh()
                refreshState.value = RefreshState(
                    isRefreshing = false,
                    lastRefreshFailed = false,
                    lastErrorMessage = null
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (throwable: Throwable) {
                refreshState.value = RefreshState(
                    isRefreshing = false,
                    lastRefreshFailed = true,
                    lastErrorMessage = if (showProgress) {
                        throwable.message ?: "Library refresh failed."
                    } else {
                        null
                    }
                )
            } finally {
                refreshInProgress = false
            }
        }
    }

    fun clearError() {
        refreshState.value = refreshState.value.copy(lastErrorMessage = null)
    }

    fun updateSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun updateSortOrder(sortOrder: LibrarySortOrder) {
        val settingsRepo = settingsRepository
        if (settingsRepo != null) {
            viewModelScope.launch {
                settingsRepo.setLibrarySortOrder(sortOrder)
            }
        } else {
            fallbackSortOrder.value = sortOrder
        }
    }

    fun swipeDownloadAction(book: LibraryBook) {
        downloadController.handleDownloadAction(book, viewModelScope, ::postError)
    }

    fun swipeCompletionAction(book: LibraryBook) {
        viewModelScope.launch {
            try {
                repository.setCompletion(book, !book.isCompleted)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (throwable: Throwable) {
                postError(throwable.message ?: "Unable to update completion state.")
            }
        }
    }

    fun swipeCollectionCompletionAction(collection: LibraryCollection) {
        if (collection.bookCount <= 0) return
        if (!onlineState.value) {
            postError("Connect to the internet to update collection completion.")
            return
        }
        viewModelScope.launch {
            try {
                repository.setCollectionCompletion(
                    collectionId = collection.id,
                    isCompleted = !collection.isCompleted,
                    refreshDetailIds = emptySet()
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (throwable: Throwable) {
                postError(throwable.message ?: "Unable to update collection completion state.")
            }
        }
    }

    private fun postError(message: String) {
        refreshState.value = refreshState.value.copy(lastErrorMessage = message)
    }
}

fun libraryViewModelFactory(
    repository: LibraryViewModelRepository,
    requiresReauth: Flow<Boolean> = flowOf(false),
    downloadScheduler: BookDownloadScheduler? = null,
    isOnline: Flow<Boolean> = flowOf(true),
    settingsRepository: AppSettingsRepository? = null,
    downloadController: BookDownloadController = BookDownloadController(repository, downloadScheduler)
): ViewModelProvider.Factory = viewModelFactory {
    initializer {
        LibraryViewModel(
            repository = repository,
            requiresReauth = requiresReauth,
            downloadScheduler = downloadScheduler,
            isOnline = isOnline,
            settingsRepository = settingsRepository,
            downloadController = downloadController
        )
    }
}

data class LibraryUiState(
    val shelfItems: List<LibraryShelfItem> = emptyList(),
    val continueListening: List<LibraryBook> = emptyList(),
    val hasCollections: Boolean = false,
    val sortOrder: LibrarySortOrder = LibrarySortOrder.RecentlyPlayed,
    val isRefreshing: Boolean = false,
    val lastRefreshFailed: Boolean = false,
    val errorMessage: String? = null,
    val initialLoadComplete: Boolean = false,
    val searchQuery: String = "",
    val requiresReauth: Boolean = false,
    val isOnline: Boolean = true
)

private data class LibraryControlsState(
    val searchQuery: String = "",
    val sortOrder: LibrarySortOrder = LibrarySortOrder.RecentlyPlayed
)

private data class RefreshState(
    val isRefreshing: Boolean = false,
    val lastRefreshFailed: Boolean = false,
    val lastErrorMessage: String? = null
)

private data class LocalLibraryState(
    val books: List<LibraryBook> = emptyList(),
    val collections: List<LibraryCollection> = emptyList(),
    val hasLoaded: Boolean = false
)
