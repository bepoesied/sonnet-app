package pw.kmr.sonnet.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Alignment.Companion.CenterVertically
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import pw.kmr.sonnet.R
import pw.kmr.sonnet.core.ui.component.CollectionCover
import pw.kmr.sonnet.shared.library.BookDownloadController
import pw.kmr.sonnet.shared.library.BookDownloadScheduler
import pw.kmr.sonnet.shared.library.CollectionDetailUiState
import pw.kmr.sonnet.shared.library.CollectionDetailViewModel
import pw.kmr.sonnet.shared.library.LibraryRepository
import pw.kmr.sonnet.shared.library.collectionDetailViewModelFactory
import pw.kmr.sonnet.shared.model.DownloadStatus
import pw.kmr.sonnet.shared.model.LibraryBook
import pw.kmr.sonnet.shared.model.LibraryCollection
import pw.kmr.sonnet.shared.model.ProjectedCollectionDetail
import pw.kmr.sonnet.shared.model.ProjectedCollectionItem

@Composable
fun CollectionDetailRoute(
    collectionId: String,
    repository: LibraryRepository,
    onBack: () -> Unit,
    onOpenPlayer: (LibraryBook) -> Unit,
    onOpenCollection: (LibraryCollection) -> Unit,
    onReauthenticate: () -> Unit = {},
    requiresReauth: Flow<Boolean> = flowOf(false),
    isOnline: Flow<Boolean> = flowOf(true),
    downloadScheduler: BookDownloadScheduler? = null,
    downloadController: BookDownloadController? = null,
    modifier: Modifier = Modifier
) {
    val factory = remember(collectionId, repository, requiresReauth, downloadScheduler, isOnline, downloadController) {
        collectionDetailViewModelFactory(
            collectionId = collectionId,
            repository = repository,
            requiresReauth = requiresReauth,
            downloadScheduler = downloadScheduler,
            isOnline = isOnline,
            downloadController = downloadController ?: BookDownloadController(repository, downloadScheduler)
        )
    }
    val viewModel: CollectionDetailViewModel = viewModel(
        key = "collection-$collectionId",
        factory = factory
    )
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    CollectionDetailScreen(
        uiState = uiState,
        onBack = onBack,
        onRefresh = viewModel::refresh,
        onClearError = viewModel::clearError,
        onToggleCollectionCompletion = viewModel::toggleCollectionCompletion,
        onOpenPlayer = onOpenPlayer,
        onOpenCollection = onOpenCollection,
        onBookCompletionAction = viewModel::swipeBookCompletionAction,
        onSubCollectionCompletionAction = viewModel::swipeSubCollectionCompletionAction,
        onBookDownloadAction = viewModel::swipeBookDownloadAction,
        onReauthenticate = onReauthenticate,
        modifier = modifier
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CollectionDetailScreen(
    uiState: CollectionDetailUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onClearError: () -> Unit,
    onToggleCollectionCompletion: () -> Unit,
    onOpenPlayer: (LibraryBook) -> Unit,
    onOpenCollection: (LibraryCollection) -> Unit,
    onBookCompletionAction: (LibraryBook) -> Unit,
    onSubCollectionCompletionAction: (LibraryCollection) -> Unit,
    onBookDownloadAction: (LibraryBook) -> Unit,
    onReauthenticate: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    var bookPendingDelete by remember { mutableStateOf<LibraryBook?>(null) }

    LaunchedEffect(uiState.errorMessage) {
        val message = uiState.errorMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        onClearError()
    }

    val pendingDelete = bookPendingDelete
    if (pendingDelete != null) {
        DeleteDownloadConfirmationDialog(
            bookTitle = pendingDelete.title,
            onConfirm = {
                bookPendingDelete = null
                onBookDownloadAction(pendingDelete)
            },
            onDismiss = { bookPendingDelete = null }
        )
    }

    val collection = uiState.detail?.collection
    val screenTitle = collection?.name.orEmpty()

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = screenTitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.collection_back_cd)
                        )
                    }
                },
                actions = {
                    if (collection != null && collection.bookCount > 0) {
                        TextButton(
                            onClick = onToggleCollectionCompletion,
                            enabled = uiState.isOnline && !uiState.isUpdatingCompletion
                        ) {
                            Text(
                                text = stringResource(
                                    if (collection.isCompleted) R.string.library_action_mark_unplayed
                                    else R.string.library_action_mark_played
                                )
                            )
                        }
                    }
                },
                scrollBehavior = scrollBehavior
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { contentPadding ->
        PullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (uiState.requiresReauth) {
                    ReauthBanner(
                        onSignInAgain = onReauthenticate,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 6.dp)
                    )
                }
                if (!uiState.isOnline) {
                    OfflineBanner(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 6.dp)
                    )
                }

                val detail = uiState.detail
                when {
                    detail == null && (!uiState.initialLoadComplete || uiState.isLoadingDetail || uiState.isRefreshing) -> {
                        CollectionDetailSkeleton(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        )
                    }

                    detail == null -> {
                        CollectionErrorState(
                            isOnline = uiState.isOnline,
                            onRetry = onRefresh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        )
                    }

                    else -> {
                        val hasNoLocalItems = detail.items.isEmpty() && !detail.isDetailSynced &&
                            (detail.collection.itemCount > 0 || detail.collection.bookCount > 0)
                        CollectionDetailContent(
                            detail = detail,
                            isLoadingItems = hasNoLocalItems && (uiState.isLoadingDetail || uiState.isRefreshing),
                            showNotSyncedPlaceholder = hasNoLocalItems && !uiState.isLoadingDetail && !uiState.isRefreshing,
                            isOnline = uiState.isOnline,
                            onRetry = onRefresh,
                            onOpenPlayer = onOpenPlayer,
                            onOpenCollection = onOpenCollection,
                            onBookCompletionAction = onBookCompletionAction,
                            onSubCollectionCompletionAction = onSubCollectionCompletionAction,
                            onBookDownloadAction = { book ->
                                if (book.downloadStatus == DownloadStatus.Downloaded) {
                                    bookPendingDelete = book
                                } else {
                                    onBookDownloadAction(book)
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CollectionDetailContent(
    detail: ProjectedCollectionDetail,
    isLoadingItems: Boolean,
    showNotSyncedPlaceholder: Boolean,
    isOnline: Boolean,
    onRetry: () -> Unit,
    onOpenPlayer: (LibraryBook) -> Unit,
    onOpenCollection: (LibraryCollection) -> Unit,
    onBookCompletionAction: (LibraryBook) -> Unit,
    onSubCollectionCompletionAction: (LibraryCollection) -> Unit,
    onBookDownloadAction: (LibraryBook) -> Unit,
    modifier: Modifier = Modifier
) {
    var revealedAction by remember { mutableStateOf<RevealedItemAction?>(null) }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(vertical = 12.dp)
    ) {
        item(key = "collection-hero") {
            CollectionHeroHeader(
                detail = detail,
                onNextBookAction = { nextBook ->
                    if (nextBook.isDownloaded) {
                        onOpenPlayer(nextBook)
                    } else if (nextBook.downloadStatus == DownloadStatus.NotDownloaded ||
                        nextBook.downloadStatus == DownloadStatus.Failed
                    ) {
                        onBookDownloadAction(nextBook)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
        }

        when {
            isLoadingItems -> {
                items(count = 4, key = { "item-skeleton-$it" }) { index ->
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = CenterVertically
                    ) {
                        SkeletonBlock(modifier = Modifier.size(72.dp))
                        Spacer(modifier = Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            SkeletonBlock(
                                modifier = Modifier
                                    .fillMaxWidth(0.7f)
                                    .height(20.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            SkeletonBlock(
                                modifier = Modifier
                                    .fillMaxWidth(0.45f)
                                    .height(16.dp)
                            )
                        }
                    }
                    if (index < 3) {
                        HorizontalDivider(modifier = Modifier.padding(start = 108.dp, end = 20.dp))
                    }
                }
            }

            showNotSyncedPlaceholder -> {
                item(key = "collection-not-synced") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 32.dp, vertical = 40.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = if (!isOnline) Icons.Filled.CloudOff else Icons.Filled.ErrorOutline,
                            contentDescription = null,
                            tint = if (isOnline) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = stringResource(
                                if (!isOnline) R.string.collection_not_cached_offline_title
                                else R.string.collection_load_failed_title
                            ),
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = stringResource(
                                if (!isOnline) R.string.collection_not_cached_offline_subtitle
                                else R.string.collection_load_failed_subtitle
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        FilledTonalButton(onClick = onRetry) {
                            Text(text = stringResource(R.string.action_retry))
                        }
                    }
                }
            }

            detail.items.isEmpty() -> {
                item(key = "collection-empty") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 32.dp, vertical = 40.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CollectionsBookmark,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.collection_empty_title),
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.collection_empty_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            else -> {
                itemsIndexed(detail.items, key = { _, item -> item.stableKey }) { index, item ->
                    Box(modifier = Modifier.padding(horizontal = 20.dp)) {
                        when (item) {
                            is ProjectedCollectionItem.SubCollection -> CollectionLibraryRow(
                                collection = item.collection,
                                sequenceLabel = item.sequence,
                                completionActionEnabled = isOnline,
                                onClick = { onOpenCollection(item.collection) },
                                revealedDirection = revealedAction
                                    ?.takeIf { it.key == item.stableKey }
                                    ?.direction,
                                onRevealedChange = { direction ->
                                    revealedAction = if (direction == null) null else RevealedItemAction(item.stableKey, direction)
                                },
                                onSwipeCompletionAction = {
                                    revealedAction = null
                                    onSubCollectionCompletionAction(item.collection)
                                }
                            )

                            is ProjectedCollectionItem.Book -> BookLibraryRow(
                                book = item.book,
                                sequenceLabel = item.sequence,
                                onClick = { onOpenPlayer(item.book) },
                                revealedDirection = revealedAction
                                    ?.takeIf { it.key == item.stableKey }
                                    ?.direction,
                                onRevealedChange = { direction ->
                                    revealedAction = if (direction == null) null else RevealedItemAction(item.stableKey, direction)
                                },
                                onSwipeCompletionAction = {
                                    revealedAction = null
                                    onBookCompletionAction(item.book)
                                },
                                onSwipeDownloadAction = {
                                    revealedAction = null
                                    onBookDownloadAction(item.book)
                                }
                            )
                        }
                    }
                    if (index < detail.items.lastIndex) {
                        HorizontalDivider(modifier = Modifier.padding(start = 108.dp, end = 20.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun CollectionHeroHeader(
    detail: ProjectedCollectionDetail,
    onNextBookAction: (LibraryBook) -> Unit,
    modifier: Modifier = Modifier
) {
    val collection = detail.collection
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = CenterVertically) {
                CollectionCover(
                    name = collection.name,
                    customCoverUrl = collection.coverUrl,
                    previewCoverUrls = collection.previewCoverUrls,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.size(88.dp)
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = collection.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!collection.author.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = collection.author.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (collection.bookCount > 0) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = stringResource(
                                R.string.collection_completed_progress,
                                collection.completedCount,
                                collection.bookCount
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (collection.isCompleted) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { collection.completionPercent },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                        )
                    }
                }
            }

            if (!collection.description.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = collection.description.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            val nextBook = detail.nextBook
            if (nextBook != null) {
                Spacer(modifier = Modifier.height(14.dp))
                val isInProgressDownload = nextBook.downloadStatus == DownloadStatus.Queued ||
                    nextBook.downloadStatus == DownloadStatus.Downloading
                FilledTonalButton(
                    onClick = { onNextBookAction(nextBook) },
                    enabled = nextBook.isDownloaded ||
                        nextBook.downloadStatus == DownloadStatus.NotDownloaded ||
                        nextBook.downloadStatus == DownloadStatus.Failed,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isInProgressDownload) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                    } else {
                        Icon(
                            imageVector = if (nextBook.isDownloaded) Icons.Filled.PlayArrow else Icons.Filled.Download,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(
                            when {
                                nextBook.isDownloaded -> R.string.collection_play_next
                                nextBook.downloadStatus == DownloadStatus.Queued -> R.string.collection_queued_next
                                nextBook.downloadStatus == DownloadStatus.Downloading -> R.string.collection_downloading_next
                                else -> R.string.collection_download_next
                            },
                            nextBook.title
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun CollectionDetailSkeleton(modifier: Modifier = Modifier) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)
    ) {
        item(key = "hero-skeleton") {
            SkeletonBlock(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(132.dp)
            )
            Spacer(modifier = Modifier.height(16.dp))
        }
        items(count = 5, key = { it }) { index ->
            Row(
                modifier = Modifier.padding(vertical = 14.dp),
                verticalAlignment = CenterVertically
            ) {
                SkeletonBlock(modifier = Modifier.size(72.dp))
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    SkeletonBlock(
                        modifier = Modifier
                            .fillMaxWidth(0.7f)
                            .height(20.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    SkeletonBlock(
                        modifier = Modifier
                            .fillMaxWidth(0.45f)
                            .height(16.dp)
                    )
                }
            }
            if (index < 4) {
                HorizontalDivider(modifier = Modifier.padding(start = 88.dp))
            }
        }
    }
}

@Composable
private fun CollectionErrorState(
    isOnline: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 32.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = if (!isOnline) Icons.Filled.CloudOff else Icons.Filled.ErrorOutline,
            contentDescription = null,
            tint = if (isOnline) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(48.dp)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(
                if (!isOnline) R.string.library_empty_offline_title else R.string.collection_load_failed_title
            ),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(
                if (!isOnline) R.string.library_empty_offline_subtitle else R.string.collection_load_failed_subtitle
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(20.dp))
        FilledTonalButton(onClick = onRetry) {
            Text(text = stringResource(R.string.action_retry))
        }
    }
}
