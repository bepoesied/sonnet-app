package pw.kmr.sonnet.shared.remote

import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer
import pw.kmr.sonnet.shared.auth.AuthSessionManager
import pw.kmr.sonnet.shared.library.FileDownloadResult
import pw.kmr.sonnet.shared.model.BookDetail
import pw.kmr.sonnet.shared.model.BookSummary
import pw.kmr.sonnet.shared.model.CollectionDetail
import pw.kmr.sonnet.shared.model.CollectionSummary
import pw.kmr.sonnet.shared.model.RemoteProgress
import kotlin.time.Instant

interface BooksRemoteDataSource : ProgressSyncRemoteDataSource {
    suspend fun books(): List<BookSummary>

    suspend fun book(bookId: String): BookDetail

    suspend fun collections(): List<CollectionSummary>

    suspend fun collection(collectionId: String): CollectionDetail

    suspend fun markCollectionComplete(collectionId: String)

    suspend fun markCollectionIncomplete(collectionId: String)

    suspend fun download(url: String, targetPath: Path, fileSystem: FileSystem): FileDownloadResult
}

class BooksApiClient(
    private val apiClient: SonnetApiClient
) {
    suspend fun books(serverUrl: String, accessToken: String): List<BookSummary> = apiClient.httpClient
        .get(serverUrl.apiUrl("books")) {
            bearerAuth(accessToken)
        }
        .requireBody<List<BookSummaryDto>>()
        .map(BookSummaryDto::toModel)

    suspend fun book(serverUrl: String, accessToken: String, bookId: String): BookDetail = apiClient.httpClient
        .get(serverUrl.apiUrl("books/$bookId")) {
            bearerAuth(accessToken)
        }
        .requireBody<BookDetailDto>()
        .toModel()

    suspend fun collections(serverUrl: String, accessToken: String): List<CollectionSummary> = apiClient.httpClient
        .get(serverUrl.apiUrl("collections")) {
            bearerAuth(accessToken)
        }
        .requireBody<List<CollectionSummaryDto>>()
        .map(CollectionSummaryDto::toModel)

    suspend fun collection(serverUrl: String, accessToken: String, collectionId: String): CollectionDetail =
        apiClient.httpClient
            .get(serverUrl.apiUrl("collections/$collectionId")) {
                bearerAuth(accessToken)
            }
            .requireBody<CollectionDetailDto>()
            .toModel()

    suspend fun markCollectionComplete(serverUrl: String, accessToken: String, collectionId: String) {
        updateCollectionCompletion(
            serverUrl = serverUrl,
            accessToken = accessToken,
            collectionId = collectionId,
            complete = true
        )
    }

    suspend fun markCollectionIncomplete(serverUrl: String, accessToken: String, collectionId: String) {
        updateCollectionCompletion(
            serverUrl = serverUrl,
            accessToken = accessToken,
            collectionId = collectionId,
            complete = false
        )
    }

    suspend fun progress(serverUrl: String, accessToken: String, bookId: String): RemoteProgress = apiClient.httpClient
        .get(serverUrl.apiUrl("books/$bookId/progress")) {
            bearerAuth(accessToken)
        }
        .requireBody<RemoteProgressDto>()
        .toModel()

    suspend fun updateProgress(
        serverUrl: String,
        accessToken: String,
        bookId: String,
        chapterId: String,
        offsetMs: Long,
        updatedAtEpochMillis: Long
    ) {
        apiClient.httpClient.put(serverUrl.apiUrl("books/$bookId/progress")) {
            bearerAuth(accessToken)
            header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
            setBody(
                ProgressUpdateRequestDto(
                    chapterId = chapterId,
                    offsetMillis = offsetMs.coerceAtLeast(0L),
                    updatedAt = Instant.fromEpochMilliseconds(updatedAtEpochMillis).toString()
                )
            )
        }.requireSuccess()
    }

    suspend fun markComplete(serverUrl: String, accessToken: String, bookId: String) {
        updateCompletion(serverUrl = serverUrl, accessToken = accessToken, bookId = bookId, complete = true)
    }

    suspend fun markIncomplete(serverUrl: String, accessToken: String, bookId: String) {
        updateCompletion(serverUrl = serverUrl, accessToken = accessToken, bookId = bookId, complete = false)
    }

    suspend fun download(url: String, targetPath: Path, fileSystem: FileSystem): FileDownloadResult {
        targetPath.parent?.let(fileSystem::createDirectories)

        return apiClient.httpClient.prepareGet(url).execute { response ->
            if (!response.status.isSuccess()) {
                throw ApiException(response.status.value, response.bodyAsText())
            }

            val tempPath = "${targetPath}.part".toPath()
            fileSystem.delete(tempPath, mustExist = false)
            try {
                val channel = response.bodyAsChannel()
                val sink = fileSystem.sink(tempPath).buffer()
                try {
                    val buffer = ByteArray(8_192)
                    while (true) {
                        val read = channel.readAvailable(buffer)
                        if (read < 0) break
                        if (read > 0) {
                            sink.write(buffer, 0, read)
                        }
                    }
                    channel.closedCause?.let { throw it }
                    sink.flush()
                } finally {
                    sink.close()
                }

                fileSystem.atomicMove(tempPath, targetPath)
                FileDownloadResult(response.headers[HttpHeaders.ContentType])
            } catch (throwable: Throwable) {
                runCatching { fileSystem.delete(tempPath, mustExist = false) }
                throw throwable
            }
        }
    }

    private suspend fun updateCompletion(
        serverUrl: String,
        accessToken: String,
        bookId: String,
        complete: Boolean
    ) {
        val path = if (complete) "books/$bookId/complete" else "books/$bookId/incomplete"
        apiClient.httpClient.put(serverUrl.apiUrl(path)) {
            bearerAuth(accessToken)
        }.requireSuccess()
    }

    private suspend fun updateCollectionCompletion(
        serverUrl: String,
        accessToken: String,
        collectionId: String,
        complete: Boolean
    ) {
        val path = if (complete) "collections/$collectionId/complete" else "collections/$collectionId/incomplete"
        apiClient.httpClient.put(serverUrl.apiUrl(path)) {
            bearerAuth(accessToken)
        }.requireSuccess()
    }
}

class AuthenticatedBooksApiClient(
    private val booksApiClient: BooksApiClient,
    private val authSessionManager: AuthSessionManager
) : BooksRemoteDataSource {
    override suspend fun books(): List<BookSummary> = withAuth { session ->
        booksApiClient.books(session.serverUrl, session.accessToken)
    }

    override suspend fun book(bookId: String): BookDetail = withAuth { session ->
        booksApiClient.book(session.serverUrl, session.accessToken, bookId)
    }

    override suspend fun collections(): List<CollectionSummary> = withAuth { session ->
        booksApiClient.collections(session.serverUrl, session.accessToken)
    }

    override suspend fun collection(collectionId: String): CollectionDetail = withAuth { session ->
        booksApiClient.collection(session.serverUrl, session.accessToken, collectionId)
    }

    override suspend fun markCollectionComplete(collectionId: String) = withAuth { session ->
        booksApiClient.markCollectionComplete(session.serverUrl, session.accessToken, collectionId)
    }

    override suspend fun markCollectionIncomplete(collectionId: String) = withAuth { session ->
        booksApiClient.markCollectionIncomplete(session.serverUrl, session.accessToken, collectionId)
    }

    override suspend fun progress(bookId: String): RemoteProgress = withAuth { session ->
        booksApiClient.progress(session.serverUrl, session.accessToken, bookId)
    }

    override suspend fun updateProgress(
        bookId: String,
        chapterId: String,
        offsetMs: Long,
        updatedAtEpochMillis: Long
    ) = withAuth { session ->
        booksApiClient.updateProgress(
            serverUrl = session.serverUrl,
            accessToken = session.accessToken,
            bookId = bookId,
            chapterId = chapterId,
            offsetMs = offsetMs,
            updatedAtEpochMillis = updatedAtEpochMillis
        )
    }

    override suspend fun markComplete(bookId: String) = withAuth { session ->
        booksApiClient.markComplete(session.serverUrl, session.accessToken, bookId)
    }

    override suspend fun markIncomplete(bookId: String) = withAuth { session ->
        booksApiClient.markIncomplete(session.serverUrl, session.accessToken, bookId)
    }

    override suspend fun download(url: String, targetPath: Path, fileSystem: FileSystem): FileDownloadResult =
        booksApiClient.download(url, targetPath, fileSystem)

    private suspend fun <T> withAuth(request: suspend (AuthenticatedSession) -> T): T =
        authSessionManager.withAuthRetry(AUTH_ACTION_MESSAGE) { session ->
            request(AuthenticatedSession(session.serverUrl, session.accessToken))
        }

    private data class AuthenticatedSession(
        val serverUrl: String,
        val accessToken: String
    )

    private companion object {
        const val AUTH_ACTION_MESSAGE = "syncing or downloading books"
    }
}

private suspend inline fun HttpResponse.requireSuccess() {
    if (!status.isSuccess()) {
        throw ApiException(status.value, bodyAsText())
    }
}
