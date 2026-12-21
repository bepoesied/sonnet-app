package pw.kmr.sonnet

import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pw.kmr.sonnet.core.ui.CollectionDetailKey
import pw.kmr.sonnet.core.ui.LibraryRootKey
import pw.kmr.sonnet.core.ui.component.stableImageCacheKey
import pw.kmr.sonnet.library.CollectionDetailScreen
import pw.kmr.sonnet.library.LibraryScreen
import pw.kmr.sonnet.shared.library.CollectionDetailUiState
import pw.kmr.sonnet.shared.library.LibraryUiState
import pw.kmr.sonnet.shared.model.DownloadStatus
import pw.kmr.sonnet.shared.model.LibraryBook
import pw.kmr.sonnet.shared.model.LibraryCollection
import pw.kmr.sonnet.shared.model.LibraryShelfItem
import pw.kmr.sonnet.shared.model.ProjectedCollectionDetail
import pw.kmr.sonnet.shared.model.ProjectedCollectionItem

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CollectionDetailRouteTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun collectionDetailDisplaysHeroSubCollectionsBooksAndNextBookCta() {
        var openedCollectionId: String? = null
        var openedBookId: String? = null
        var completionToggles = 0

        val cosmere = LibraryCollection(
            id = "7",
            name = "The Cosmere",
            author = "Brandon Sanderson",
            description = "Shared fantasy universe",
            bookCount = 2,
            completedCount = 1,
            isCompleted = false
        )
        val mistborn = LibraryCollection(
            id = "8",
            name = "Mistborn",
            author = "Brandon Sanderson",
            parentCollectionIds = listOf("7"),
            isTopLevel = false,
            bookCount = 1,
            completedCount = 0,
            isCompleted = false
        )
        val elantris = sampleBook(
            id = "2",
            title = "Elantris",
            downloadStatus = DownloadStatus.Downloaded
        )

        composeRule.setContent {
            MaterialTheme {
                CollectionDetailScreen(
                    uiState = CollectionDetailUiState(
                        initialLoadComplete = true,
                        detail = ProjectedCollectionDetail(
                            collection = cosmere,
                            nextBook = elantris,
                            nextBookId = elantris.id,
                            isDetailSynced = true,
                            items = listOf(
                                ProjectedCollectionItem.SubCollection(
                                    itemId = "100",
                                    position = 0,
                                    sequence = "1",
                                    collection = mistborn
                                ),
                                ProjectedCollectionItem.Book(
                                    itemId = "101",
                                    position = 1,
                                    sequence = "2",
                                    book = elantris
                                )
                            )
                        )
                    ),
                    onBack = {},
                    onRefresh = {},
                    onClearError = {},
                    onToggleCollectionCompletion = { completionToggles++ },
                    onOpenPlayer = { openedBookId = it.id },
                    onOpenCollection = { openedCollectionId = it.id },
                    onBookCompletionAction = {},
                    onSubCollectionCompletionAction = {},
                    onBookDownloadAction = {}
                )
            }
        }

        composeRule.onNodeWithText("Shared fantasy universe").assertIsDisplayed()
        composeRule.onNodeWithText("1 of 2 completed").assertIsDisplayed()
        composeRule.onNodeWithText("Play: Elantris").assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertEquals("2", openedBookId) }

        composeRule.onNodeWithText("Mark played").assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertEquals(1, completionToggles) }

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("#1"))
        composeRule.onNodeWithText("#1").assertIsDisplayed()
        composeRule.onNodeWithText("Mistborn").assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertEquals("8", openedCollectionId) }

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("#2"))
        composeRule.onNodeWithText("#2").assertIsDisplayed()
        composeRule.onNodeWithText("Elantris").assertIsDisplayed()
    }

    @Test
    fun unsyncedCollectionDoesNotFlashEmptyStateAndDisablesCompletionOffline() {
        var uiState by mutableStateOf(
            CollectionDetailUiState(
                initialLoadComplete = true,
                isLoadingDetail = true,
                isOnline = true,
                detail = ProjectedCollectionDetail(
                    collection = LibraryCollection(
                        id = "7",
                        name = "The Cosmere",
                        bookCount = 4,
                        completedCount = 1
                    ),
                    items = emptyList(),
                    isDetailSynced = false
                )
            )
        )

        composeRule.setContent {
            MaterialTheme {
                CollectionDetailScreen(
                    uiState = uiState,
                    onBack = {},
                    onRefresh = {},
                    onClearError = {},
                    onToggleCollectionCompletion = {},
                    onOpenPlayer = {},
                    onOpenCollection = {},
                    onBookCompletionAction = {},
                    onSubCollectionCompletionAction = {},
                    onBookDownloadAction = {}
                )
            }
        }

        composeRule.onNodeWithText("This collection is empty").assertDoesNotExist()

        composeRule.runOnIdle {
            uiState = uiState.copy(isLoadingDetail = false, isOnline = false)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("This collection is empty").assertDoesNotExist()
        composeRule.onNodeWithText("Items unavailable offline").assertIsDisplayed()
        composeRule.onNodeWithText("Mark played").assertIsNotEnabled()
    }

    @Test
    fun libraryScreenWithCollectionsShowsContinueListeningSortAndCollectionRow() {
        var openedCollectionId: String? = null

        val cosmere = LibraryCollection(
            id = "7",
            name = "The Cosmere",
            author = "Brandon Sanderson",
            bookCount = 4,
            completedCount = 2
        )
        val activeBook = sampleBook(
            id = "1",
            title = "The Way of Kings",
            downloadStatus = DownloadStatus.Downloaded,
            progressPercent = 0.42f
        )

        composeRule.setContent {
            MaterialTheme {
                LibraryScreen(
                    uiState = LibraryUiState(
                        initialLoadComplete = true,
                        hasCollections = true,
                        continueListening = listOf(activeBook),
                        shelfItems = listOf(LibraryShelfItem.CollectionEntry(cosmere))
                    ),
                    onRefresh = {},
                    onClearError = {},
                    onSearchQueryChange = {},
                    onOpenPlayer = {},
                    onOpenCollection = { openedCollectionId = it.id },
                    onCompletionAction = {},
                    onDownloadAction = {},
                    onLogout = {}
                )
            }
        }

        composeRule.onNodeWithText("Continue listening").assertIsDisplayed()
        composeRule.onNodeWithText("The Way of Kings").assertIsDisplayed()
        composeRule.onNodeWithText("The Cosmere").assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertEquals("7", openedCollectionId) }
        composeRule.onNodeWithContentDescription("Sort library").assertIsDisplayed()
    }

    @Test
    fun continueListeningShowsDownloadFeedbackAndAllowsCancelInMultiBookRow() {
        var downloadActionBookId: String? = null

        val downloadingBook = sampleBook(
            id = "b-dl",
            title = "Mistborn",
            downloadStatus = DownloadStatus.Downloading,
            progressPercent = 0.25f
        ).copy(downloadedChapters = 4L, totalChapters = 10L)

        val queuedBook = sampleBook(
            id = "b-q",
            title = "Elantris",
            downloadStatus = DownloadStatus.Queued,
            progressPercent = 0.50f
        )

        composeRule.setContent {
            MaterialTheme {
                LibraryScreen(
                    uiState = LibraryUiState(
                        initialLoadComplete = true,
                        continueListening = listOf(downloadingBook, queuedBook),
                        shelfItems = listOf(LibraryShelfItem.BookEntry(downloadingBook))
                    ),
                    onRefresh = {},
                    onClearError = {},
                    onSearchQueryChange = {},
                    onOpenPlayer = {},
                    onCompletionAction = {},
                    onDownloadAction = { downloadActionBookId = it.id },
                    onLogout = {}
                )
            }
        }

        composeRule.onNodeWithText("Downloading 40%").assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertEquals("b-dl", downloadActionBookId) }
        composeRule.onNodeWithText("Queued").assertIsDisplayed()
    }

    @Test
    fun playerPredictiveBackHandlerRegisteredAfterNavDisplayClosesPlayerBeforePoppingCollection() {
        var playerOpen by mutableStateOf(true)
        var backDispatcher: androidx.activity.OnBackPressedDispatcher? = null
        var collectionPopCount = 0

        composeRule.setContent {
            backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            val backStack = rememberNavBackStack(LibraryRootKey, CollectionDetailKey("7"))
            Box {
                NavDisplay(
                    backStack = backStack,
                    onBack = {
                        collectionPopCount++
                        if (backStack.size > 1) backStack.removeLastOrNull()
                    },
                    entryProvider = entryProvider {
                        entry<LibraryRootKey> { Text("Library Root") }
                        entry<CollectionDetailKey> { Text("Collection 7") }
                    }
                )
                if (playerOpen) {
                    PredictiveBackHandler(enabled = true) { progress ->
                        progress.collect {}
                        playerOpen = false
                    }
                    Text("Player Overlay")
                }
            }
        }

        composeRule.onNodeWithText("Player Overlay").assertIsDisplayed()

        // First back press must close the player overlay while keeping Collection 7 mounted.
        composeRule.runOnIdle { backDispatcher?.onBackPressed() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Player Overlay").assertDoesNotExist()
        composeRule.onNodeWithText("Collection 7").assertIsDisplayed()
        assertEquals(0, collectionPopCount)

        // Second back press pops Collection 7 back to Library Root.
        composeRule.runOnIdle { backDispatcher?.onBackPressed() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Library Root").assertIsDisplayed()
        assertEquals(1, collectionPopCount)
    }

    @Test
    fun stableImageCacheKeyIgnoresPresignedQueryParamsButPreservesVersionAndObjectPath() {
        val coverAFirst = "https://storage.test/covers/a.jpg?X-Amz-Signature=111&X-Amz-Expires=3600&v=1"
        val coverARefreshed = "https://storage.test/covers/a.jpg?v=1&X-Amz-Signature=222&X-Amz-Expires=3600"
        val coverANewVersion = "https://storage.test/covers/a.jpg?v=2&X-Amz-Signature=222&X-Amz-Expires=3600"
        val coverB = "https://storage.test/covers/b.jpg?X-Amz-Signature=111&X-Amz-Expires=3600"

        assertEquals(stableImageCacheKey(coverAFirst), stableImageCacheKey(coverARefreshed))
        assertNotEquals(stableImageCacheKey(coverAFirst), stableImageCacheKey(coverANewVersion))
        assertNotEquals(stableImageCacheKey(coverAFirst), stableImageCacheKey(coverB))
    }

    private fun sampleBook(
        id: String,
        title: String,
        downloadStatus: DownloadStatus = DownloadStatus.NotDownloaded,
        progressPercent: Float? = null
    ) = LibraryBook(
        id = id,
        title = title,
        author = "Brandon Sanderson",
        isCompleted = false,
        isDownloaded = downloadStatus == DownloadStatus.Downloaded,
        downloadStatus = downloadStatus,
        downloadedChapters = if (downloadStatus == DownloadStatus.Downloaded) 10L else 0L,
        totalChapters = 10L,
        localCoverUri = null,
        remoteCoverUrl = null,
        progressPercent = progressPercent
    )
}
