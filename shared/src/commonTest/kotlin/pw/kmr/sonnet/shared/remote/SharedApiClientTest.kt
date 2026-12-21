package pw.kmr.sonnet.shared.remote

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import pw.kmr.sonnet.shared.model.CollectionDetailItem

class SharedApiClientTest {
    @Test
    fun `mobile exchange posts code verifier and parses session response`() = runTest {
        var request: HttpRequestData? = null
        val authApiClient = AuthApiClient(
            SonnetApiClient(
                MockEngine {
                    request = it
                    respond(
                        content = """
                            {
                              "access_token": "session-token",
                              "refresh_token": "refresh-token",
                              "user": {
                                "id": 123,
                                "name": "Ada Lovelace",
                                "avatar_url": "https://example.test/avatar.png"
                              },
                              "ignored": true
                            }
                        """.trimIndent(),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                    )
                }
            )
        )

        val response = authApiClient.exchangeMobileCode(
            serverUrl = "https://example.test",
            code = "handoff-code-1",
            codeVerifier = "verifier-123",
            redirectUri = "sonnet://auth/callback"
        )

        val sentRequest = requireNotNull(request)
        assertEquals(HttpMethod.Post, sentRequest.method)
        assertEquals("https://example.test/api/auth/mobile/exchange", sentRequest.url.toString())
        val body = sentRequest.body as TextContent
        assertEquals(
            "{\"code\":\"handoff-code-1\",\"code_verifier\":\"verifier-123\",\"redirect_uri\":\"sonnet://auth/callback\"}",
            body.text
        )
        assertEquals("https://example.test", response.serverUrl)
        assertEquals("session-token", response.accessToken)
        assertEquals("refresh-token", response.refreshToken)
        assertEquals(123L, response.user.id)
        assertEquals("Ada Lovelace", response.user.name)
        assertEquals("https://example.test/avatar.png", response.user.avatarUrl)
    }

    @Test
    fun `books update progress sends bearer auth and iso timestamp`() = runTest {
        var request: HttpRequestData? = null
        val booksApiClient = BooksApiClient(
            SonnetApiClient(
                MockEngine {
                    request = it
                    respond(status = HttpStatusCode.NoContent, content = "")
                }
            )
        )

        booksApiClient.updateProgress(
            serverUrl = "https://example.test",
            accessToken = "token-123",
            bookId = "42",
            chapterId = "10",
            offsetMs = 42000L,
            updatedAtEpochMillis = 1_747_312_000_000L
        )

        val sentRequest = requireNotNull(request)
        assertEquals(HttpMethod.Put, sentRequest.method)
        assertEquals("https://example.test/api/books/42/progress", sentRequest.url.toString())
        assertEquals("Bearer token-123", sentRequest.headers[HttpHeaders.Authorization])
        val body = sentRequest.body as TextContent
        assertEquals(
            "{\"chapter_id\":10,\"offset_ms\":42000,\"updated_at\":\"2025-05-15T12:26:40Z\"}",
            body.text
        )
    }

    @Test
    fun `non-2xx responses become api exceptions with status and body`() = runTest {
        val cases = listOf(
            HttpStatusCode.BadRequest to "{\"error\":\"invalid_request\"}",
            HttpStatusCode.Unauthorized to "{\"error\":\"invalid_grant\"}",
            HttpStatusCode.UnprocessableEntity to "{\"error\":\"Invalid or expired refresh token\"}",
            HttpStatusCode.InternalServerError to "{\"error\":\"boom\"}"
        )

        for ((httpStatus, body) in cases) {
            val apiClient = SonnetApiClient(
                MockEngine {
                    respond(
                        content = body,
                        status = httpStatus,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                    )
                }
            )
            val authApiClient = AuthApiClient(apiClient)
            val booksApiClient = BooksApiClient(apiClient)

            val bodyException = assertFailsWith<ApiException> {
                authApiClient.exchangeMobileCode(
                    serverUrl = "https://example.test",
                    code = "code",
                    codeVerifier = "verifier",
                    redirectUri = "sonnet://auth/callback"
                )
            }
            assertEquals(httpStatus.value, bodyException.statusCode)
            assertEquals(body, bodyException.message)

            val noContentException = assertFailsWith<ApiException> {
                booksApiClient.markComplete("https://example.test", "access-token", "1")
            }
            assertEquals(httpStatus.value, noContentException.statusCode)
            assertEquals(body, noContentException.message)
        }
    }

    @Test
    fun `logout tolerates 401 but throws api exception for server errors`() = runTest {
        val unauthorizedAuthClient = AuthApiClient(
            SonnetApiClient(
                MockEngine {
                    respond(
                        content = "{\"error\":\"token expired\"}",
                        status = HttpStatusCode.Unauthorized,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                    )
                }
            )
        )

        // Should succeed without throwing when backend returns 401.
        unauthorizedAuthClient.logout("https://example.test", "expired-access", "expired-refresh")

        val serverErrorAuthClient = AuthApiClient(
            SonnetApiClient(
                MockEngine {
                    respond(
                        content = "{\"error\":\"boom\"}",
                        status = HttpStatusCode.InternalServerError,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                    )
                }
            )
        )

        val exception = assertFailsWith<ApiException> {
            serverErrorAuthClient.logout("https://example.test", "access", "refresh")
        }
        assertEquals(500, exception.statusCode)
    }

    @Test
    fun `auth error classifiers distinguish unauthorized, auth failure, and transient errors`() {
        val authApiClient = AuthApiClient(
            SonnetApiClient(MockEngine { respond(status = HttpStatusCode.OK, content = "") })
        )

        assertTrue(authApiClient.isUnauthorizedError(ApiException(401, "unauthorized")))
        assertFalse(authApiClient.isUnauthorizedError(ApiException(403, "forbidden")))
        assertFalse(authApiClient.isUnauthorizedError(ApiException(422, "unprocessable")))
        assertFalse(authApiClient.isUnauthorizedError(ApiException(500, "server error")))
        assertFalse(authApiClient.isUnauthorizedError(IllegalStateException("network")))

        assertTrue(authApiClient.isAuthFailureError(ApiException(400, "bad request")))
        assertTrue(authApiClient.isAuthFailureError(ApiException(401, "unauthorized")))
        assertTrue(authApiClient.isAuthFailureError(ApiException(403, "forbidden")))
        assertTrue(authApiClient.isAuthFailureError(ApiException(422, "unprocessable")))
        assertFalse(authApiClient.isAuthFailureError(ApiException(404, "not found")))
        assertFalse(authApiClient.isAuthFailureError(ApiException(500, "server error")))
        assertFalse(authApiClient.isAuthFailureError(IllegalStateException("offline")))
    }

    @Test
    fun `books endpoint parses extended metadata, progress, timestamps, and collection memberships`() = runTest {
        val booksApiClient = BooksApiClient(
            SonnetApiClient(
                MockEngine {
                    respond(
                        content = """
                            [
                              {
                                "id": 1,
                                "title": "The Way of Kings",
                                "subtitle": "Book One of the Stormlight Archive",
                                "author": "Brandon Sanderson",
                                "narrator": "Michael Kramer",
                                "description": "Roshar",
                                "published_year": 2010,
                                "publisher": "Tor",
                                "asin": "B003ZWFO7E",
                                "isbn": "9780765326355",
                                "language": "English",
                                "genres": ["Fantasy", "Epic"],
                                "cover_url": "https://storage.test/wok.jpg",
                                "is_completed": false,
                                "progress_percent": 42,
                                "last_played_at": "2026-05-15T12:00:00Z",
                                "inserted_at": "2026-05-01T08:30:00Z",
                                "collections": [
                                  {
                                    "id": 4,
                                    "name": "The Stormlight Archive",
                                    "sequence": "1",
                                    "sort_order": 1.0
                                  }
                                ]
                              },
                              {
                                "id": 2,
                                "title": "Legacy Book",
                                "author": "Legacy Author",
                                "cover_url": null,
                                "is_completed": true
                              }
                            ]
                        """.trimIndent(),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                    )
                }
            )
        )

        val books = booksApiClient.books("https://example.test", "token-123")
        assertEquals(2, books.size)

        val wok = books[0]
        assertEquals("1", wok.id)
        assertEquals("Book One of the Stormlight Archive", wok.subtitle)
        assertEquals("Michael Kramer", wok.narrator)
        assertEquals(2010, wok.publishedYear)
        assertEquals(listOf("Fantasy", "Epic"), wok.genres)
        assertEquals(42, wok.progressPercent)
        assertEquals(1_778_846_400_000L, wok.lastPlayedAtEpochMillis)
        assertEquals(1_777_624_200_000L, wok.insertedAtEpochMillis)
        assertEquals(1, wok.collections.size)
        assertEquals("4", wok.collections.single().id)
        assertEquals("The Stormlight Archive", wok.collections.single().name)
        assertEquals("1", wok.collections.single().sequence)
        assertEquals(1.0, wok.collections.single().sortOrder)

        val legacy = books[1]
        assertEquals("2", legacy.id)
        assertTrue(legacy.isCompleted)
        assertNull(legacy.subtitle)
        assertEquals(0, legacy.progressPercent)
        assertTrue(legacy.collections.isEmpty())
    }

    @Test
    fun `collections list and detail parse nested hierarchy, next_book_id, and custom vs mosaic covers`() = runTest {
        val booksApiClient = BooksApiClient(
            SonnetApiClient(
                MockEngine { request ->
                    when (request.url.encodedPath) {
                        "/api/collections" -> respond(
                            content = """
                                [
                                  {
                                    "id": 7,
                                    "name": "The Cosmere",
                                    "author": "Brandon Sanderson",
                                    "description": "Shared universe",
                                    "cover_url": null,
                                    "preview_cover_urls": ["https://storage.test/c1", "https://storage.test/c2"],
                                    "parent_collection_ids": [],
                                    "is_top_level": true,
                                    "item_count": 2,
                                    "book_count": 2,
                                    "completed_count": 1,
                                    "is_completed": false,
                                    "inserted_at": "2026-05-01T08:00:00Z",
                                    "last_played_at": "2026-05-15T12:00:00Z"
                                  }
                                ]
                            """.trimIndent(),
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                        )

                        "/api/collections/7" -> respond(
                            content = """
                                {
                                  "id": 7,
                                  "name": "The Cosmere",
                                  "author": "Brandon Sanderson",
                                  "description": "Shared universe",
                                  "cover_url": null,
                                  "preview_cover_urls": ["https://storage.test/c1", "https://storage.test/c2"],
                                  "parent_collection_ids": [],
                                  "is_top_level": true,
                                  "item_count": 2,
                                  "book_count": 2,
                                  "completed_count": 1,
                                  "is_completed": false,
                                  "inserted_at": "2026-05-01T08:00:00Z",
                                  "last_played_at": "2026-05-15T12:00:00Z",
                                  "next_book_id": 2,
                                  "items": [
                                    {
                                      "id": 100,
                                      "type": "collection",
                                      "position": 0,
                                      "sequence": "1",
                                      "sort_order": 1.0,
                                      "collection": {
                                        "id": 8,
                                        "name": "Mistborn",
                                        "author": "Brandon Sanderson",
                                        "description": null,
                                        "cover_url": "https://storage.test/mistborn-custom.jpg",
                                        "preview_cover_urls": ["https://storage.test/c1"],
                                        "parent_collection_ids": [7],
                                        "is_top_level": false,
                                        "item_count": 1,
                                        "book_count": 1,
                                        "completed_count": 0,
                                        "is_completed": false,
                                        "inserted_at": "2026-05-01T08:05:00Z",
                                        "last_played_at": null
                                      }
                                    },
                                    {
                                      "id": 101,
                                      "type": "book",
                                      "position": 1,
                                      "sequence": "2",
                                      "sort_order": 2.0,
                                      "book": {
                                        "id": 1,
                                        "title": "Elantris",
                                        "author": "Brandon Sanderson",
                                        "cover_url": "https://storage.test/c2",
                                        "is_completed": true,
                                        "progress_percent": 100,
                                        "last_played_at": "2026-05-15T12:00:00Z",
                                        "inserted_at": "2026-05-01T08:10:00Z",
                                        "collections": [
                                          { "id": 7, "name": "The Cosmere", "sequence": "2", "sort_order": 2.0 }
                                        ]
                                      }
                                    }
                                  ]
                                }
                            """.trimIndent(),
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                        )

                        else -> respond(status = HttpStatusCode.NotFound, content = "{\"error\":\"Not Found\"}")
                    }
                }
            )
        )

        val summaries = booksApiClient.collections("https://example.test", "token-123")
        assertEquals(1, summaries.size)
        val cosmere = summaries.single()
        assertEquals("7", cosmere.id)
        assertEquals("Brandon Sanderson", cosmere.author)
        assertNull(cosmere.coverUrl)
        assertEquals(listOf("https://storage.test/c1", "https://storage.test/c2"), cosmere.previewCoverUrls)
        assertTrue(cosmere.isTopLevel)
        assertEquals(1, cosmere.completedCount)
        assertEquals(2, cosmere.bookCount)

        val detail = booksApiClient.collection("https://example.test", "token-123", "7")
        assertEquals("2", detail.nextBookId)
        assertEquals(2, detail.items.size)

        val first = detail.items[0] as CollectionDetailItem.SubCollectionItem
        assertEquals("100", first.id)
        assertEquals("1", first.sequence)
        assertEquals("8", first.collection.id)
        assertEquals("https://storage.test/mistborn-custom.jpg", first.collection.coverUrl)
        assertEquals(listOf("7"), first.collection.parentCollectionIds)
        assertFalse(first.collection.isTopLevel)

        val second = detail.items[1] as CollectionDetailItem.BookItem
        assertEquals("101", second.id)
        assertEquals("2", second.sequence)
        assertEquals("Elantris", second.book.title)
        assertTrue(second.book.isCompleted)
        assertEquals(100, second.book.progressPercent)
    }

    @Test
    fun `collection complete and incomplete send bearer PUT requests`() = runTest {
        val requests = mutableListOf<HttpRequestData>()
        val booksApiClient = BooksApiClient(
            SonnetApiClient(
                MockEngine {
                    requests += it
                    respond(status = HttpStatusCode.NoContent, content = "")
                }
            )
        )

        booksApiClient.markCollectionComplete("https://example.test", "token-123", "7")
        booksApiClient.markCollectionIncomplete("https://example.test", "token-123", "7")

        assertEquals(2, requests.size)
        assertEquals(HttpMethod.Put, requests[0].method)
        assertEquals("https://example.test/api/collections/7/complete", requests[0].url.toString())
        assertEquals("Bearer token-123", requests[0].headers[HttpHeaders.Authorization])

        assertEquals(HttpMethod.Put, requests[1].method)
        assertEquals("https://example.test/api/collections/7/incomplete", requests[1].url.toString())
        assertEquals("Bearer token-123", requests[1].headers[HttpHeaders.Authorization])
    }
}