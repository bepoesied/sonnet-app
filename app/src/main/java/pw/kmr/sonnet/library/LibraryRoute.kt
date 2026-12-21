package pw.kmr.sonnet.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlin.math.roundToInt
import pw.kmr.sonnet.R
import pw.kmr.sonnet.core.ui.component.BookCover
import pw.kmr.sonnet.shared.data.preferences.AppSettingsRepository
import pw.kmr.sonnet.shared.library.BookDownloadController
import pw.kmr.sonnet.shared.library.BookDownloadScheduler
import pw.kmr.sonnet.shared.library.LibraryRepository
import pw.kmr.sonnet.shared.library.LibraryUiState
import pw.kmr.sonnet.shared.library.LibraryViewModel
import pw.kmr.sonnet.shared.library.libraryViewModelFactory
import pw.kmr.sonnet.shared.model.DownloadStatus
import pw.kmr.sonnet.shared.model.LibraryBook
import pw.kmr.sonnet.shared.model.LibraryCollection
import pw.kmr.sonnet.shared.model.LibraryShelfItem
import pw.kmr.sonnet.shared.model.LibrarySortOrder

@Composable
fun LibraryRoute(
    repository: LibraryRepository,
    onOpenPlayer: (LibraryBook) -> Unit,
    onOpenCollection: (LibraryCollection) -> Unit = {},
    onLogout: () -> Unit,
    onReauthenticate: () -> Unit = {},
    requiresReauth: Flow<Boolean> = flowOf(false),
    isOnline: Flow<Boolean> = flowOf(true),
    downloadScheduler: BookDownloadScheduler? = null,
    settingsRepository: AppSettingsRepository? = null,
    downloadController: BookDownloadController? = null,
    modifier: Modifier = Modifier
) {
    val factory = remember(repository, requiresReauth, downloadScheduler, isOnline, settingsRepository, downloadController) {
        libraryViewModelFactory(
            repository = repository,
            requiresReauth = requiresReauth,
            downloadScheduler = downloadScheduler,
            isOnline = isOnline,
            settingsRepository = settingsRepository,
            downloadController = downloadController ?: BookDownloadController(repository, downloadScheduler)
        )
    }
    val viewModel: LibraryViewModel = viewModel(factory = factory)
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LibraryScreen(
        uiState = uiState,
        onRefresh = viewModel::refresh,
        onClearError = viewModel::clearError,
        onSearchQueryChange = viewModel::updateSearchQuery,
        onSortOrderChange = viewModel::updateSortOrder,
        onOpenPlayer = onOpenPlayer,
        onOpenCollection = onOpenCollection,
        onCompletionAction = viewModel::swipeCompletionAction,
        onCollectionCompletionAction = viewModel::swipeCollectionCompletionAction,
        onDownloadAction = viewModel::swipeDownloadAction,
        onLogout = onLogout,
        onReauthenticate = onReauthenticate,
        modifier = modifier
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryScreen(
    uiState: LibraryUiState,
    onRefresh: () -> Unit,
    onClearError: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onOpenPlayer: (LibraryBook) -> Unit,
    onCompletionAction: (LibraryBook) -> Unit,
    onDownloadAction: (LibraryBook) -> Unit,
    onLogout: () -> Unit,
    onReauthenticate: () -> Unit = {},
    onOpenCollection: (LibraryCollection) -> Unit = {},
    onCollectionCompletionAction: (LibraryCollection) -> Unit = {},
    onSortOrderChange: (LibrarySortOrder) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val focusManager = LocalFocusManager.current
    var showLogoutConfirmation by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var bookPendingDelete by remember { mutableStateOf<LibraryBook?>(null) }

    BackHandler(enabled = uiState.searchQuery.isNotEmpty()) {
        focusManager.clearFocus()
        onSearchQueryChange("")
    }

    LaunchedEffect(uiState.errorMessage) {
        val message = uiState.errorMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        onClearError()
    }

    if (showLogoutConfirmation) {
        AlertDialog(
            onDismissRequest = { showLogoutConfirmation = false },
            title = { Text(text = stringResource(R.string.library_logout_dialog_title)) },
            text = {
                Text(
                    text = stringResource(R.string.library_logout_dialog_message)
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLogoutConfirmation = false
                        onLogout()
                    }
                ) {
                    Text(
                        text = stringResource(R.string.library_log_out),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutConfirmation = false }) {
                    Text(text = stringResource(R.string.action_cancel))
                }
            }
        )
    }

    val pendingDelete = bookPendingDelete
    if (pendingDelete != null) {
        DeleteDownloadConfirmationDialog(
            bookTitle = pendingDelete.title,
            onConfirm = {
                bookPendingDelete = null
                onDownloadAction(pendingDelete)
            },
            onDismiss = { bookPendingDelete = null }
        )
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.library_title)) },
                actions = {
                    Box {
                        IconButton(onClick = { showSortMenu = true }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Sort,
                                contentDescription = stringResource(R.string.library_sort_cd)
                            )
                        }
                        DropdownMenu(
                            expanded = showSortMenu,
                            onDismissRequest = { showSortMenu = false }
                        ) {
                            LibrarySortOrder.entries.forEach { order ->
                                DropdownMenuItem(
                                    text = { Text(text = order.label()) },
                                    trailingIcon = if (order == uiState.sortOrder) {
                                        {
                                            Icon(
                                                imageVector = Icons.Filled.Check,
                                                contentDescription = null
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                    onClick = {
                                        showSortMenu = false
                                        onSortOrderChange(order)
                                    }
                                )
                            }
                        }
                    }
                    TextButton(onClick = { showLogoutConfirmation = true }) {
                        Text(text = stringResource(R.string.library_log_out))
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
            LibraryContent(
                uiState = uiState,
                onSearchQueryChange = onSearchQueryChange,
                onBookClick = onOpenPlayer,
                onCollectionClick = onOpenCollection,
                onCompletionAction = onCompletionAction,
                onCollectionCompletionAction = onCollectionCompletionAction,
                onDownloadAction = { book ->
                    if (book.downloadStatus == DownloadStatus.Downloaded) {
                        bookPendingDelete = book
                    } else {
                        onDownloadAction(book)
                    }
                },
                onRetry = onRefresh,
                onReauthenticate = onReauthenticate,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun LibraryContent(
    uiState: LibraryUiState,
    onSearchQueryChange: (String) -> Unit,
    onBookClick: (LibraryBook) -> Unit,
    onCollectionClick: (LibraryCollection) -> Unit,
    onCompletionAction: (LibraryBook) -> Unit,
    onCollectionCompletionAction: (LibraryCollection) -> Unit,
    onDownloadAction: (LibraryBook) -> Unit,
    onRetry: () -> Unit,
    onReauthenticate: () -> Unit,
    modifier: Modifier = Modifier
) {
    val items = uiState.shelfItems

    Column(modifier = modifier) {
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
        // Keep the search bar hoisted in one stable position so focus and IME survive state transitions.
        LibrarySearchBar(
            query = uiState.searchQuery,
            hasCollections = uiState.hasCollections,
            onQueryChange = onSearchQueryChange,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp)
        )

        when {
            !uiState.initialLoadComplete -> LibrarySkeleton(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )

            items.isEmpty() && uiState.isRefreshing && uiState.searchQuery.isBlank() -> LibrarySkeleton(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )

            items.isEmpty() && uiState.searchQuery.isBlank() -> EmptyLibrary(
                lastRefreshFailed = uiState.lastRefreshFailed,
                isOnline = uiState.isOnline,
                onRetry = onRetry,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )

            items.isEmpty() -> Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(
                        if (uiState.hasCollections) R.string.library_no_matching_items
                        else R.string.library_no_matching_books
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            else -> LibraryShelfList(
                items = items,
                continueListening = if (uiState.searchQuery.isBlank()) uiState.continueListening else emptyList(),
                showCollectionLabels = uiState.searchQuery.isNotBlank(),
                isOnline = uiState.isOnline,
                onBookClick = onBookClick,
                onCollectionClick = onCollectionClick,
                onSwipeCompletionAction = onCompletionAction,
                onSwipeCollectionCompletionAction = onCollectionCompletionAction,
                onSwipeDownloadAction = onDownloadAction,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
}

@Composable
private fun LibrarySearchBar(
    query: String,
    hasCollections: Boolean,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier,
        placeholder = {
            Text(
                stringResource(
                    if (hasCollections) R.string.library_search_all_placeholder
                    else R.string.library_search_placeholder
                )
            )
        },
        leadingIcon = {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = stringResource(R.string.library_search_cd)
            )
        },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(
                        imageVector = Icons.Default.Clear,
                        contentDescription = stringResource(R.string.library_clear_search_cd)
                    )
                }
            }
        },
        singleLine = true,
        shape = RoundedCornerShape(12.dp)
    )
}

@Composable
private fun LibraryShelfList(
    items: List<LibraryShelfItem>,
    continueListening: List<LibraryBook>,
    showCollectionLabels: Boolean,
    isOnline: Boolean,
    onBookClick: (LibraryBook) -> Unit,
    onCollectionClick: (LibraryCollection) -> Unit,
    onSwipeCompletionAction: (LibraryBook) -> Unit,
    onSwipeCollectionCompletionAction: (LibraryCollection) -> Unit,
    onSwipeDownloadAction: (LibraryBook) -> Unit,
    modifier: Modifier = Modifier
) {
    var revealedAction by remember { mutableStateOf<RevealedItemAction?>(null) }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(vertical = 8.dp)
    ) {
        if (continueListening.isNotEmpty()) {
            item(key = "continue-listening-strip") {
                ContinueListeningStrip(
                    books = continueListening,
                    onBookClick = onBookClick,
                    onDownloadClick = onSwipeDownloadAction,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        itemsIndexed(items, key = { _, item -> item.stableKey }) { index, item ->
            Box(modifier = Modifier.padding(horizontal = 20.dp)) {
                when (item) {
                    is LibraryShelfItem.CollectionEntry -> CollectionLibraryRow(
                        collection = item.collection,
                        onClick = { onCollectionClick(item.collection) },
                        revealedDirection = revealedAction
                            ?.takeIf { it.key == item.stableKey }
                            ?.direction,
                        onRevealedChange = { direction ->
                            revealedAction = if (direction == null) null else RevealedItemAction(item.stableKey, direction)
                        },
                        onSwipeCompletionAction = {
                            revealedAction = null
                            onSwipeCollectionCompletionAction(item.collection)
                        },
                        completionActionEnabled = isOnline
                    )

                    is LibraryShelfItem.BookEntry -> BookLibraryRow(
                        book = item.book,
                        onClick = { onBookClick(item.book) },
                        revealedDirection = revealedAction
                            ?.takeIf { it.key == item.stableKey }
                            ?.direction,
                        onRevealedChange = { direction ->
                            revealedAction = if (direction == null) null else RevealedItemAction(item.stableKey, direction)
                        },
                        onSwipeCompletionAction = {
                            revealedAction = null
                            onSwipeCompletionAction(item.book)
                        },
                        onSwipeDownloadAction = {
                            revealedAction = null
                            onSwipeDownloadAction(item.book)
                        },
                        collectionLabel = if (showCollectionLabels) item.book.collectionSummaryLabel() else null
                    )
                }
            }
            if (index < items.lastIndex) {
                HorizontalDivider(modifier = Modifier.padding(start = 108.dp, end = 20.dp))
            }
        }
    }
}

@Composable
private fun ContinueListeningStrip(
    books: List<LibraryBook>,
    onBookClick: (LibraryBook) -> Unit,
    onDownloadClick: (LibraryBook) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.padding(bottom = 14.dp)) {
        Text(
            text = stringResource(R.string.library_continue_listening),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
        )
        if (books.size == 1) {
            val book = books.first()
            ContinueListeningFeaturedCard(
                book = book,
                onClick = { handleContinueListeningTap(book, onBookClick, onDownloadClick) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
            )
        } else {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(books, key = { it.id }) { book ->
                    ContinueListeningTile(
                        book = book,
                        onClick = { handleContinueListeningTap(book, onBookClick, onDownloadClick) }
                    )
                }
            }
        }
    }
}

private fun handleContinueListeningTap(
    book: LibraryBook,
    onBookClick: (LibraryBook) -> Unit,
    onDownloadClick: (LibraryBook) -> Unit
) {
    if (book.isDownloaded) {
        onBookClick(book)
    } else {
        onDownloadClick(book)
    }
}

@Composable
private fun ContinueListeningFeaturedCard(
    book: LibraryBook,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val listenPercent = ((book.progressPercent ?: 0f) * 100f).roundToInt().coerceIn(1, 99)
    val isDownloading = book.downloadStatus == DownloadStatus.Downloading
    val isQueued = book.downloadStatus == DownloadStatus.Queued
    val isFailed = book.downloadStatus == DownloadStatus.Failed

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = CenterVertically
        ) {
            BookCover(
                bookId = book.id,
                title = book.title,
                localCoverPath = book.localCoverUri,
                remoteCoverUrl = book.remoteCoverUrl,
                modifier = Modifier.size(64.dp)
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!book.author.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = book.author.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = continueListeningStatusText(book, listenPercent),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isFailed) {
                        MaterialTheme.colorScheme.error
                    } else if (isDownloading || isQueued) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(6.dp))
                ContinueListeningProgressBar(book = book, modifier = Modifier.fillMaxWidth())
            }
            Spacer(modifier = Modifier.width(10.dp))
            ContinueListeningActionBadge(book = book, size = 36.dp)
        }
    }
}

@Composable
private fun ContinueListeningTile(
    book: LibraryBook,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val listenPercent = ((book.progressPercent ?: 0f) * 100f).roundToInt().coerceIn(1, 99)
    val isDownloading = book.downloadStatus == DownloadStatus.Downloading
    val isQueued = book.downloadStatus == DownloadStatus.Queued
    val isFailed = book.downloadStatus == DownloadStatus.Failed

    Column(
        modifier = modifier
            .width(124.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(bottom = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(124.dp)
                .clip(RoundedCornerShape(12.dp))
        ) {
            BookCover(
                bookId = book.id,
                title = book.title,
                localCoverPath = book.localCoverUri,
                remoteCoverUrl = book.remoteCoverUrl,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxSize()
            )
            ContinueListeningActionBadge(
                book = book,
                size = 32.dp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 6.dp, bottom = 10.dp)
            )
            ContinueListeningProgressBar(
                book = book,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = book.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = continueListeningStatusText(book, listenPercent),
            style = MaterialTheme.typography.labelSmall,
            color = if (isFailed) {
                MaterialTheme.colorScheme.error
            } else if (isDownloading || isQueued) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ContinueListeningProgressBar(
    book: LibraryBook,
    modifier: Modifier = Modifier
) {
    when (book.downloadStatus) {
        DownloadStatus.Queued -> {
            LinearProgressIndicator(
                modifier = modifier
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
            )
        }

        DownloadStatus.Downloading -> {
            val dlProgress = book.downloadProgress()
            if (dlProgress != null) {
                LinearProgressIndicator(
                    progress = { dlProgress },
                    modifier = modifier
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                )
            } else {
                LinearProgressIndicator(
                    modifier = modifier
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                )
            }
        }

        else -> {
            LinearProgressIndicator(
                progress = { (book.progressPercent ?: 0f).coerceIn(0f, 1f) },
                modifier = modifier
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
            )
        }
    }
}

@Composable
private fun ContinueListeningActionBadge(
    book: LibraryBook,
    size: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier
) {
    when (book.downloadStatus) {
        DownloadStatus.Downloaded -> {
            Surface(
                color = MaterialTheme.colorScheme.primary,
                shape = CircleShape,
                tonalElevation = 2.dp,
                modifier = modifier.size(size)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = stringResource(R.string.player_play_cd),
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(size * 0.56f)
                    )
                }
            }
        }

        DownloadStatus.NotDownloaded -> {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.94f),
                shape = CircleShape,
                tonalElevation = 2.dp,
                modifier = modifier.size(size)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.Download,
                        contentDescription = stringResource(R.string.library_download_cd, book.title),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(size * 0.56f)
                    )
                }
            }
        }

        DownloadStatus.Queued,
        DownloadStatus.Downloading -> {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.94f),
                shape = CircleShape,
                tonalElevation = 2.dp,
                modifier = modifier.size(size)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    val dlProgress = book.downloadProgress()
                    if (book.downloadStatus == DownloadStatus.Downloading && dlProgress != null) {
                        CircularProgressIndicator(
                            progress = { dlProgress },
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(size - 4.dp)
                        )
                    } else {
                        CircularProgressIndicator(
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(size - 4.dp)
                        )
                    }
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.library_cancel_download_cd, book.title),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(size * 0.44f)
                    )
                }
            }
        }

        DownloadStatus.Failed -> {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = CircleShape,
                tonalElevation = 2.dp,
                modifier = modifier.size(size)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = stringResource(R.string.library_retry_download_cd, book.title),
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(size * 0.56f)
                    )
                }
            }
        }
    }
}

@Composable
private fun continueListeningStatusText(book: LibraryBook, listenPercent: Int): String =
    when (book.downloadStatus) {
        DownloadStatus.Queued -> stringResource(R.string.library_download_status_queued)
        DownloadStatus.Downloading -> {
            val dlProgress = book.downloadProgress()
            if (dlProgress != null) {
                stringResource(
                    R.string.library_downloading_percent,
                    (dlProgress * 100f).roundToInt().coerceIn(0, 100)
                )
            } else {
                stringResource(R.string.library_download_status_downloading)
            }
        }

        DownloadStatus.Failed -> stringResource(R.string.library_download_status_failed)
        DownloadStatus.NotDownloaded,
        DownloadStatus.Downloaded -> stringResource(R.string.library_progress_percent, listenPercent)
    }

@Composable
private fun LibrarySkeleton(modifier: Modifier = Modifier) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)
    ) {
        items(count = 7, key = { it }) { index ->
            Row(
                modifier = Modifier.padding(vertical = 14.dp),
                verticalAlignment = CenterVertically
            ) {
                SkeletonBlock(modifier = Modifier.size(72.dp))
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    SkeletonBlock(
                        modifier = Modifier
                            .fillMaxWidth(0.72f)
                            .height(20.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    SkeletonBlock(
                        modifier = Modifier
                            .fillMaxWidth(0.5f)
                            .height(16.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    SkeletonBlock(
                        modifier = Modifier
                            .fillMaxWidth(0.6f)
                            .height(14.dp)
                    )
                }
            }
            if (index < 6) {
                HorizontalDivider(modifier = Modifier.padding(start = 88.dp))
            }
        }
    }
}

@Composable
private fun EmptyLibrary(
    lastRefreshFailed: Boolean,
    isOnline: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val icon = when {
        !isOnline -> Icons.Filled.CloudOff
        lastRefreshFailed -> Icons.Filled.ErrorOutline
        else -> Icons.AutoMirrored.Filled.MenuBook
    }
    val title = stringResource(
        when {
            !isOnline -> R.string.library_empty_offline_title
            lastRefreshFailed -> R.string.library_empty_failed_title
            else -> R.string.library_empty_no_books_title
        }
    )
    val subtitle = stringResource(
        when {
            !isOnline -> R.string.library_empty_offline_subtitle
            lastRefreshFailed -> R.string.library_empty_failed_subtitle
            else -> R.string.library_empty_no_books_subtitle
        }
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 32.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (lastRefreshFailed && isOnline) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.size(48.dp)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (lastRefreshFailed || !isOnline) {
            Spacer(modifier = Modifier.height(20.dp))
            FilledTonalButton(onClick = onRetry) {
                Text(text = stringResource(R.string.action_retry))
            }
        }
    }
}

@Composable
private fun LibrarySortOrder.label(): String = when (this) {
    LibrarySortOrder.RecentlyPlayed -> stringResource(R.string.library_sort_recently_played)
    LibrarySortOrder.TitleAsc -> stringResource(R.string.library_sort_title_asc)
    LibrarySortOrder.TitleDesc -> stringResource(R.string.library_sort_title_desc)
    LibrarySortOrder.Author -> stringResource(R.string.library_sort_author)
    LibrarySortOrder.RecentlyAdded -> stringResource(R.string.library_sort_recently_added)
}
