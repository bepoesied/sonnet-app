package pw.kmr.sonnet.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Alignment.Companion.CenterVertically
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import pw.kmr.sonnet.R
import pw.kmr.sonnet.core.ui.component.BookCover
import pw.kmr.sonnet.core.ui.component.CollectionCover
import pw.kmr.sonnet.core.ui.component.SwipeActionBox
import pw.kmr.sonnet.core.ui.component.SwipeDirection
import pw.kmr.sonnet.shared.model.DownloadStatus
import pw.kmr.sonnet.shared.model.LibraryBook
import pw.kmr.sonnet.shared.model.LibraryCollection

internal data class RevealedItemAction(
    val key: String,
    val direction: SwipeDirection
)

@Composable
internal fun DeleteDownloadConfirmationDialog(
    bookTitle: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.library_delete_download_dialog_title)) },
        text = {
            Text(
                text = stringResource(R.string.library_delete_download_dialog_message, bookTitle)
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(R.string.action_delete),
                    color = MaterialTheme.colorScheme.error
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
internal fun ReauthBanner(
    onSignInAgain: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 8.dp, end = 8.dp, bottom = 8.dp),
            verticalAlignment = CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.WarningAmber,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.library_reauth_banner_message),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onSignInAgain) {
                Text(text = stringResource(R.string.library_sign_in_again))
            }
        }
    }
}

@Composable
internal fun OfflineBanner(modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.CloudOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.library_offline_banner_message),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun BookLibraryRow(
    book: LibraryBook,
    onClick: () -> Unit,
    revealedDirection: SwipeDirection?,
    onRevealedChange: (SwipeDirection?) -> Unit,
    onSwipeCompletionAction: () -> Unit,
    onSwipeDownloadAction: () -> Unit,
    sequenceLabel: String? = null,
    collectionLabel: String? = null,
    modifier: Modifier = Modifier
) {
    val downloadActionLabel = book.downloadStatus.actionLabel()
    val completionActionLabel = stringResource(
        if (book.isCompleted) R.string.library_action_mark_unplayed else R.string.library_action_mark_played
    )

    SwipeActionBox(
        revealedDirection = revealedDirection,
        onRevealedChange = onRevealedChange,
        modifier = modifier.semantics {
            customActions = listOf(
                CustomAccessibilityAction(label = downloadActionLabel) {
                    onSwipeDownloadAction()
                    true
                },
                CustomAccessibilityAction(label = completionActionLabel) {
                    onSwipeCompletionAction()
                    true
                }
            )
        },
        startBackgroundContent = {
            CompletionActionBackground(
                isCompleted = book.isCompleted,
                onClick = onSwipeCompletionAction
            )
        },
        endBackgroundContent = {
            DownloadActionBackground(book = book, onClick = onSwipeDownloadAction)
        }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .clickable(enabled = book.isDownloaded, onClick = onClick)
                .padding(vertical = 14.dp),
            verticalAlignment = CenterVertically
        ) {
            BookCover(
                bookId = book.id,
                title = book.title,
                localCoverPath = book.localCoverUri,
                remoteCoverUrl = book.remoteCoverUrl,
                modifier = Modifier.size(72.dp)
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = CenterVertically) {
                    if (!sequenceLabel.isNullOrBlank()) {
                        SequencePill(sequence = sequenceLabel)
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
                if (!book.author.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = book.author.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!collectionLabel.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = collectionLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(verticalAlignment = CenterVertically) {
                    val progress = book.progressPercent
                    val statusText = when {
                        book.isCompleted -> stringResource(R.string.library_status_completed)
                        progress != null && progress > 0f -> stringResource(
                            R.string.library_progress_percent,
                            (progress * 100f).roundToInt().coerceIn(1, 99)
                        )
                        else -> stringResource(R.string.library_status_in_progress)
                    }
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (book.isCompleted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val inlineDownloadStatus = book.downloadStatus.inlineLabel()
                    if (inlineDownloadStatus != null) {
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = inlineDownloadStatus,
                            style = MaterialTheme.typography.labelMedium,
                            color = book.downloadStatus.color()
                        )
                    }
                }
                val activeProgress = book.progressPercent?.takeIf { !book.isCompleted && it > 0f }
                if (book.downloadStatus == DownloadStatus.Downloading) {
                    Spacer(modifier = Modifier.height(8.dp))
                    val progress = book.downloadProgress()
                    if (progress != null) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                } else if (activeProgress != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { activeProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            BookTrailingAction(
                book = book,
                onDownloadAction = onSwipeDownloadAction
            )
        }
    }
}

@Composable
internal fun CollectionLibraryRow(
    collection: LibraryCollection,
    onClick: () -> Unit,
    revealedDirection: SwipeDirection?,
    onRevealedChange: (SwipeDirection?) -> Unit,
    onSwipeCompletionAction: () -> Unit,
    completionActionEnabled: Boolean = true,
    sequenceLabel: String? = null,
    modifier: Modifier = Modifier
) {
    val canToggleCompletion = completionActionEnabled && collection.bookCount > 0
    val completionActionLabel = stringResource(
        if (collection.isCompleted) R.string.library_action_mark_unplayed else R.string.library_action_mark_played
    )

    SwipeActionBox(
        revealedDirection = if (canToggleCompletion) revealedDirection else null,
        onRevealedChange = { direction ->
            if (canToggleCompletion) onRevealedChange(direction) else onRevealedChange(null)
        },
        modifier = modifier.semantics {
            if (canToggleCompletion) {
                customActions = listOf(
                    CustomAccessibilityAction(label = completionActionLabel) {
                        onSwipeCompletionAction()
                        true
                    }
                )
            }
        },
        startBackgroundContent = if (canToggleCompletion) {
            {
                CompletionActionBackground(
                    isCompleted = collection.isCompleted,
                    onClick = onSwipeCompletionAction
                )
            }
        } else {
            null
        },
        endBackgroundContent = null
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .clickable(onClick = onClick)
                .padding(vertical = 14.dp),
            verticalAlignment = CenterVertically
        ) {
            CollectionCover(
                name = collection.name,
                customCoverUrl = collection.coverUrl,
                previewCoverUrls = collection.previewCoverUrls,
                modifier = Modifier.size(72.dp)
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = CenterVertically) {
                    if (!sequenceLabel.isNullOrBlank()) {
                        SequencePill(sequence = sequenceLabel)
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(
                        text = collection.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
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
                Spacer(modifier = Modifier.height(8.dp))
                Row(verticalAlignment = CenterVertically) {
                    val countLabel = when {
                        collection.bookCount > 0 -> stringResource(
                            R.string.collection_completed_progress,
                            collection.completedCount,
                            collection.bookCount
                        )
                        collection.itemCount > 0 -> pluralStringResource(
                            R.plurals.collection_item_count,
                            collection.itemCount,
                            collection.itemCount
                        )
                        else -> stringResource(R.string.collection_empty_items)
                    }
                    Text(
                        text = countLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (collection.isCompleted) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    if (collection.isCompleted) {
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.library_status_completed),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                if (collection.bookCount > 0 && collection.completedCount > 0 && !collection.isCompleted) {
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { collection.completionPercent },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier.size(48.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
internal fun SequencePill(
    sequence: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(6.dp),
        modifier = modifier
    ) {
        Text(
            text = stringResource(R.string.collection_sequence_badge, sequence),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun BookTrailingAction(
    book: LibraryBook,
    onDownloadAction: () -> Unit
) {
    when (book.downloadStatus) {
        DownloadStatus.NotDownloaded -> {
            IconButton(onClick = onDownloadAction) {
                Icon(
                    imageVector = Icons.Filled.Download,
                    contentDescription = stringResource(R.string.library_download_cd, book.title),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }

        DownloadStatus.Failed -> {
            IconButton(onClick = onDownloadAction) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = stringResource(R.string.library_retry_download_cd, book.title),
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }

        DownloadStatus.Queued,
        DownloadStatus.Downloading -> {
            IconButton(onClick = onDownloadAction) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(R.string.library_cancel_download_cd, book.title),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        DownloadStatus.Downloaded -> {
            Box(
                modifier = Modifier.size(48.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.DownloadDone,
                    contentDescription = stringResource(R.string.library_download_status_downloaded),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun CompletionActionBackground(isCompleted: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                if (isCompleted) MaterialTheme.colorScheme.secondaryContainer
                else MaterialTheme.colorScheme.primaryContainer
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(
            text = stringResource(
                if (isCompleted) R.string.library_action_unplayed else R.string.library_action_played
            ),
            style = MaterialTheme.typography.labelLarge,
            color = if (isCompleted) MaterialTheme.colorScheme.onSecondaryContainer
            else MaterialTheme.colorScheme.onPrimaryContainer
        )
    }
}

@Composable
private fun DownloadActionBackground(book: LibraryBook, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(book.downloadStatus.actionColor())
            .clickable(onClick = onClick)
            .padding(end = 24.dp),
        contentAlignment = Alignment.CenterEnd
    ) {
        Text(
            text = book.downloadStatus.actionLabel(),
            style = MaterialTheme.typography.labelLarge,
            color = book.downloadStatus.actionContentColor()
        )
    }
}

/** A Material-themed skeleton block; Compose has no official Material 3 placeholder component. */
@Composable
internal fun SkeletonBlock(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    )
}

@Composable
internal fun DownloadStatus.inlineLabel(): String? = when (this) {
    DownloadStatus.Queued -> stringResource(R.string.library_download_status_queued)
    DownloadStatus.Downloading -> stringResource(R.string.library_download_status_downloading)
    DownloadStatus.Failed -> stringResource(R.string.library_download_status_failed)
    DownloadStatus.NotDownloaded,
    DownloadStatus.Downloaded -> null
}

@Composable
internal fun DownloadStatus.color() = when (this) {
    DownloadStatus.Downloaded -> MaterialTheme.colorScheme.primary
    DownloadStatus.Failed -> MaterialTheme.colorScheme.error
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
internal fun DownloadStatus.actionLabel(): String = when (this) {
    DownloadStatus.NotDownloaded -> stringResource(R.string.library_download_action_download)
    DownloadStatus.Failed -> stringResource(R.string.action_retry)
    DownloadStatus.Queued,
    DownloadStatus.Downloading -> stringResource(R.string.action_cancel)
    DownloadStatus.Downloaded -> stringResource(R.string.action_delete)
}

@Composable
internal fun DownloadStatus.actionColor() = when (this) {
    DownloadStatus.Downloaded -> MaterialTheme.colorScheme.errorContainer
    DownloadStatus.Queued,
    DownloadStatus.Downloading -> MaterialTheme.colorScheme.secondaryContainer
    DownloadStatus.NotDownloaded,
    DownloadStatus.Failed -> MaterialTheme.colorScheme.primaryContainer
}

@Composable
internal fun DownloadStatus.actionContentColor() = when (this) {
    DownloadStatus.Downloaded -> MaterialTheme.colorScheme.onErrorContainer
    DownloadStatus.Queued,
    DownloadStatus.Downloading -> MaterialTheme.colorScheme.onSecondaryContainer
    DownloadStatus.NotDownloaded,
    DownloadStatus.Failed -> MaterialTheme.colorScheme.onPrimaryContainer
}

internal fun LibraryBook.downloadProgress(): Float? {
    val total = totalChapters ?: return null
    if (total <= 0L) return null
    return (downloadedChapters.toFloat() / total).coerceIn(0f, 1f)
}

internal fun LibraryBook.collectionSummaryLabel(): String? {
    val primary = collections.firstOrNull() ?: return null
    return if (!primary.sequence.isNullOrBlank()) {
        "${primary.name} #${primary.sequence}"
    } else {
        primary.name
    }
}
