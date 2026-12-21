package pw.kmr.sonnet.shared.library

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import pw.kmr.sonnet.shared.model.DownloadStatus
import pw.kmr.sonnet.shared.model.LibraryBook

/**
 * Shared coordinator for book download/cancel/delete actions across library and collection screens.
 * Keeping a single instance with its own [fallbackScope] ensures in-process fallback jobs (when
 * [downloadScheduler] is null) are deduplicated across screens and survive leaving a screen.
 */
class BookDownloadController(
    private val repository: LibraryViewModelRepository,
    private val downloadScheduler: BookDownloadScheduler? = null,
    private val fallbackScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) {
    private val downloadJobs = mutableMapOf<String, Job>()
    private val downloadJobsMutex = Mutex()

    fun handleDownloadAction(
        book: LibraryBook,
        scope: CoroutineScope,
        onError: (String) -> Unit
    ) {
        when (book.downloadStatus) {
            DownloadStatus.NotDownloaded,
            DownloadStatus.Failed -> download(book, scope, onError)

            DownloadStatus.Queued,
            DownloadStatus.Downloading,
            DownloadStatus.Downloaded -> cancelOrDeleteDownload(book, scope, onError)
        }
    }

    fun resumeInterruptedDownloads(
        scope: CoroutineScope,
        onError: (String) -> Unit
    ) {
        val scheduler = downloadScheduler
        if (scheduler != null) {
            scope.launch {
                try {
                    repository.interruptedDownloadBookIds().forEach { bookId ->
                        scheduler.enqueueDownload(bookId, restartInProgress = true)
                    }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    // Best-effort resume on startup.
                }
            }
            return
        }

        fallbackScope.launch {
            repository.interruptedDownloadBookIds().forEach { bookId ->
                launchFallbackDownload(
                    bookId = bookId,
                    restartInProgress = true,
                    defaultErrorMessage = "Unable to resume a download.",
                    onError = onError
                )
            }
        }
    }

    fun dispose() {
        fallbackScope.cancel()
    }

    private fun download(
        book: LibraryBook,
        scope: CoroutineScope,
        onError: (String) -> Unit
    ) {
        val scheduler = downloadScheduler
        if (scheduler != null) {
            scope.launch {
                try {
                    repository.markDownloadQueued(book.id)
                    scheduler.enqueueDownload(book.id, restartInProgress = false)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (throwable: Throwable) {
                    onError(throwable.message ?: "Unable to download ${book.title}.")
                }
            }
            return
        }

        fallbackScope.launch {
            launchFallbackDownload(
                bookId = book.id,
                restartInProgress = false,
                defaultErrorMessage = "Unable to download ${book.title}.",
                onError = onError
            )
        }
    }

    private suspend fun launchFallbackDownload(
        bookId: String,
        restartInProgress: Boolean,
        defaultErrorMessage: String,
        onError: (String) -> Unit
    ) {
        downloadJobsMutex.withLock {
            val existing = downloadJobs[bookId]
            if (existing != null && existing.isActive) return
            lateinit var launchedJob: Job
            launchedJob = fallbackScope.launch {
                try {
                    repository.downloadBook(bookId, restartInProgress = restartInProgress)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (throwable: Throwable) {
                    onError(throwable.message ?: defaultErrorMessage)
                } finally {
                    withContext(NonCancellable) {
                        downloadJobsMutex.withLock {
                            if (downloadJobs[bookId] === launchedJob) {
                                downloadJobs.remove(bookId)
                            }
                        }
                    }
                }
            }
            downloadJobs[bookId] = launchedJob
        }
    }

    private fun cancelOrDeleteDownload(
        book: LibraryBook,
        scope: CoroutineScope,
        onError: (String) -> Unit
    ) {
        val scheduler = downloadScheduler
        if (scheduler != null) {
            scope.launch {
                try {
                    scheduler.cancelDownload(book.id)
                    repository.deleteDownload(book.id)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (throwable: Throwable) {
                    onError(throwable.message ?: "Unable to remove ${book.title}.")
                }
            }
            return
        }

        fallbackScope.launch {
            val job = downloadJobsMutex.withLock { downloadJobs.remove(book.id) }
            if (job != null) {
                job.cancelAndJoin()
                return@launch
            }

            try {
                repository.deleteDownload(book.id)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (throwable: Throwable) {
                onError(throwable.message ?: "Unable to remove ${book.title}.")
            }
        }
    }
}
