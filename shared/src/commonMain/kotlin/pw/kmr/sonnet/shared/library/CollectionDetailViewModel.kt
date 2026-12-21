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
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pw.kmr.sonnet.shared.model.LibraryBook
import pw.kmr.sonnet.shared.model.LibraryCollection
import pw.kmr.sonnet.shared.model.ProjectedCollectionDetail

class CollectionDetailViewModel(
    private val collectionId: String,
    private val repository: LibraryViewModelRepository,
    private val requiresReauth: Flow<Boolean> = flowOf(false),
    private val downloadScheduler: BookDownloadScheduler? = null,
    private val isOnline: Flow<Boolean> = flowOf(true),
    private val downloadController: BookDownloadController = BookDownloadController(repository, downloadScheduler)
) : ViewModel() {
    private val refreshState = MutableStateFlow(CollectionRefreshState(isInitialLoading = true))
    private var refreshInProgress = false

    private val onlineState = isOnline.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = true
    )

    private val localDetail = repository.observeCollectionDetail(collectionId)
        .map { detail -> LocalCollectionDetailState(detail = detail, hasLoaded = true) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = LocalCollectionDetailState()
        )

    val uiState: StateFlow<CollectionDetailUiState> = combine(
        localDetail, refreshState, requiresReauth, onlineState
    ) { local, refresh, needsReauth, online ->
        CollectionDetailUiState(
            detail = local.detail,
            initialLoadComplete = local.hasLoaded,
            isLoadingDetail = refresh.isInitialLoading,
            isRefreshing = refresh.isRefreshing,
            isUpdatingCompletion = refresh.isUpdatingCompletion,
            lastRefreshFailed = refresh.lastRefreshFailed,
            errorMessage = refresh.lastErrorMessage,
            requiresReauth = needsReauth,
            isOnline = online
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = CollectionDetailUiState(isLoadingDetail = true)
    )

    init {
        refresh(showPullToRefresh = false, markInitialLoading = true)
    }

    fun refresh(showProgress: Boolean = true) {
        refresh(showPullToRefresh = showProgress, markInitialLoading = false)
    }

    private fun refresh(showPullToRefresh: Boolean, markInitialLoading: Boolean) {
        if (refreshInProgress) return
        refreshInProgress = true

        viewModelScope.launch {
            refreshState.value = refreshState.value.copy(
                isInitialLoading = markInitialLoading || refreshState.value.isInitialLoading,
                isRefreshing = showPullToRefresh,
                lastErrorMessage = if (showPullToRefresh) null else refreshState.value.lastErrorMessage
            )

            try {
                repository.refreshCollection(collectionId)
                refreshState.value = refreshState.value.copy(
                    isInitialLoading = false,
                    isRefreshing = false,
                    lastRefreshFailed = false,
                    lastErrorMessage = null
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (throwable: Throwable) {
                refreshState.value = refreshState.value.copy(
                    isInitialLoading = false,
                    isRefreshing = false,
                    lastRefreshFailed = true,
                    lastErrorMessage = if (showPullToRefresh) {
                        throwable.message ?: "Collection refresh failed."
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

    fun toggleCollectionCompletion() {
        val current = localDetail.value.detail?.collection ?: return
        if (current.bookCount <= 0 || refreshState.value.isUpdatingCompletion) return
        if (!onlineState.value) {
            postError("Connect to the internet to update collection completion.")
            return
        }

        viewModelScope.launch {
            refreshState.value = refreshState.value.copy(isUpdatingCompletion = true, lastErrorMessage = null)
            try {
                repository.setCollectionCompletion(
                    collectionId = current.id,
                    isCompleted = !current.isCompleted,
                    refreshDetailIds = setOf(collectionId)
                )
                refreshState.value = refreshState.value.copy(isUpdatingCompletion = false)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (throwable: Throwable) {
                refreshState.value = refreshState.value.copy(
                    isUpdatingCompletion = false,
                    lastErrorMessage = throwable.message ?: "Unable to update collection completion state."
                )
            }
        }
    }

    fun swipeSubCollectionCompletionAction(collection: LibraryCollection) {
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
                    refreshDetailIds = setOf(collectionId)
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (throwable: Throwable) {
                postError(throwable.message ?: "Unable to update collection completion state.")
            }
        }
    }

    fun swipeBookCompletionAction(book: LibraryBook) {
        viewModelScope.launch {
            try {
                repository.setCompletion(book, !book.isCompleted)
                try {
                    repository.refreshCollection(collectionId)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    // Best-effort refresh for updated collection completion counts.
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (throwable: Throwable) {
                postError(throwable.message ?: "Unable to update completion state.")
            }
        }
    }

    fun swipeBookDownloadAction(book: LibraryBook) {
        downloadController.handleDownloadAction(book, viewModelScope, ::postError)
    }

    private fun postError(message: String) {
        refreshState.value = refreshState.value.copy(lastErrorMessage = message)
    }
}

fun collectionDetailViewModelFactory(
    collectionId: String,
    repository: LibraryViewModelRepository,
    requiresReauth: Flow<Boolean> = flowOf(false),
    downloadScheduler: BookDownloadScheduler? = null,
    isOnline: Flow<Boolean> = flowOf(true),
    downloadController: BookDownloadController = BookDownloadController(repository, downloadScheduler)
): ViewModelProvider.Factory = viewModelFactory {
    initializer {
        CollectionDetailViewModel(
            collectionId = collectionId,
            repository = repository,
            requiresReauth = requiresReauth,
            downloadScheduler = downloadScheduler,
            isOnline = isOnline,
            downloadController = downloadController
        )
    }
}

data class CollectionDetailUiState(
    val detail: ProjectedCollectionDetail? = null,
    val initialLoadComplete: Boolean = false,
    val isLoadingDetail: Boolean = false,
    val isRefreshing: Boolean = false,
    val isUpdatingCompletion: Boolean = false,
    val lastRefreshFailed: Boolean = false,
    val errorMessage: String? = null,
    val requiresReauth: Boolean = false,
    val isOnline: Boolean = true
)

private data class CollectionRefreshState(
    val isInitialLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val isUpdatingCompletion: Boolean = false,
    val lastRefreshFailed: Boolean = false,
    val lastErrorMessage: String? = null
)

private data class LocalCollectionDetailState(
    val detail: ProjectedCollectionDetail? = null,
    val hasLoaded: Boolean = false
)
