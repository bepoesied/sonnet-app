@file:OptIn(kotlin.time.ExperimentalTime::class)

package pw.kmr.sonnet.shared.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlin.time.Instant
import pw.kmr.sonnet.shared.model.BookChapter
import pw.kmr.sonnet.shared.model.BookCollectionMembership
import pw.kmr.sonnet.shared.model.BookDetail
import pw.kmr.sonnet.shared.model.BookSummary
import pw.kmr.sonnet.shared.model.CollectionDetail
import pw.kmr.sonnet.shared.model.CollectionDetailItem
import pw.kmr.sonnet.shared.model.CollectionSummary
import pw.kmr.sonnet.shared.model.LoginResponse
import pw.kmr.sonnet.shared.model.RemoteProgress
import pw.kmr.sonnet.shared.model.SonnetUser
import pw.kmr.sonnet.shared.model.TokenRefreshResponse

@Serializable
internal data class MobileExchangeRequestDto(
    val code: String,
    @SerialName("code_verifier") val codeVerifier: String,
    @SerialName("redirect_uri") val redirectUri: String
)

@Serializable
internal data class TokenRefreshRequestDto(@SerialName("refresh_token") val refreshToken: String)

@Serializable
internal data class LogoutRequestDto(@SerialName("refresh_token") val refreshToken: String)

@Serializable
internal data class LoginResponseDto(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    val user: SonnetUserDto
)

@Serializable
internal data class TokenRefreshResponseDto(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String
)

@Serializable
internal data class SonnetUserDto(
    val id: Long,
    val name: String,
    @SerialName("avatar_url") val avatarUrl: String? = null
)

@Serializable
internal data class BookCollectionMembershipDto(
    @Serializable(with = StringIdSerializer::class)
    val id: String,
    val name: String,
    val sequence: String? = null,
    @SerialName("sort_order") val sortOrder: Double? = null
)

@Serializable
internal data class BookSummaryDto(
    @Serializable(with = StringIdSerializer::class)
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val author: String? = null,
    val narrator: String? = null,
    val description: String? = null,
    @SerialName("published_year") val publishedYear: Int? = null,
    val publisher: String? = null,
    val asin: String? = null,
    val isbn: String? = null,
    val language: String? = null,
    val genres: List<String> = emptyList(),
    @SerialName("cover_url") val coverUrl: String? = null,
    @SerialName("is_completed") val isCompleted: Boolean = false,
    @SerialName("progress_percent") val progressPercent: Int = 0,
    @SerialName("last_played_at") val lastPlayedAt: String? = null,
    @SerialName("inserted_at") val insertedAt: String? = null,
    val collections: List<BookCollectionMembershipDto> = emptyList()
)

@Serializable
internal data class BookDetailDto(
    @Serializable(with = StringIdSerializer::class)
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val author: String? = null,
    val narrator: String? = null,
    val description: String? = null,
    @SerialName("published_year") val publishedYear: Int? = null,
    val publisher: String? = null,
    val asin: String? = null,
    val isbn: String? = null,
    val language: String? = null,
    val genres: List<String> = emptyList(),
    @SerialName("cover_url") val coverUrl: String? = null,
    @SerialName("is_completed") val isCompleted: Boolean = false,
    @SerialName("progress_percent") val progressPercent: Int = 0,
    @SerialName("last_played_at") val lastPlayedAt: String? = null,
    @SerialName("inserted_at") val insertedAt: String? = null,
    val collections: List<BookCollectionMembershipDto> = emptyList(),
    val chapters: List<BookChapterDto>
)

@Serializable
internal data class CollectionSummaryDto(
    @Serializable(with = StringIdSerializer::class)
    val id: String,
    val name: String,
    val author: String? = null,
    val description: String? = null,
    @SerialName("cover_url") val coverUrl: String? = null,
    @SerialName("preview_cover_urls") val previewCoverUrls: List<String> = emptyList(),
    @SerialName("parent_collection_ids")
    val parentCollectionIds: List<@Serializable(with = StringIdSerializer::class) String> = emptyList(),
    @SerialName("is_top_level") val isTopLevel: Boolean? = null,
    @SerialName("item_count") val itemCount: Int = 0,
    @SerialName("book_count") val bookCount: Int = 0,
    @SerialName("completed_count") val completedCount: Int = 0,
    @SerialName("is_completed") val isCompleted: Boolean = false,
    @SerialName("inserted_at") val insertedAt: String? = null,
    @SerialName("last_played_at") val lastPlayedAt: String? = null
)

@Serializable
internal data class CollectionDetailDto(
    @Serializable(with = StringIdSerializer::class)
    val id: String,
    val name: String,
    val author: String? = null,
    val description: String? = null,
    @SerialName("cover_url") val coverUrl: String? = null,
    @SerialName("preview_cover_urls") val previewCoverUrls: List<String> = emptyList(),
    @SerialName("parent_collection_ids")
    val parentCollectionIds: List<@Serializable(with = StringIdSerializer::class) String> = emptyList(),
    @SerialName("is_top_level") val isTopLevel: Boolean? = null,
    @SerialName("item_count") val itemCount: Int = 0,
    @SerialName("book_count") val bookCount: Int = 0,
    @SerialName("completed_count") val completedCount: Int = 0,
    @SerialName("is_completed") val isCompleted: Boolean = false,
    @SerialName("inserted_at") val insertedAt: String? = null,
    @SerialName("last_played_at") val lastPlayedAt: String? = null,
    @Serializable(with = NullableStringIdSerializer::class)
    @SerialName("next_book_id") val nextBookId: String? = null,
    val items: List<CollectionItemDto> = emptyList()
)

@Serializable
internal data class CollectionItemDto(
    @Serializable(with = StringIdSerializer::class)
    val id: String,
    val type: String,
    val position: Int = 0,
    val sequence: String? = null,
    @SerialName("sort_order") val sortOrder: Double? = null,
    val collection: CollectionSummaryDto? = null,
    val book: BookSummaryDto? = null
)

@Serializable
internal data class BookChapterDto(
    @Serializable(with = StringIdSerializer::class)
    val id: String,
    val title: String,
    val position: Int,
    @SerialName("start_ms") val startMs: Long? = null,
    @SerialName("end_ms") val endMs: Long? = null,
    @SerialName("duration_ms") val durationMs: Long? = null,
    @Serializable(with = StringIdSerializer::class)
    @SerialName("media_asset_id") val mediaAssetId: String,
    @SerialName("audio_url") val audioUrl: String
)

@Serializable
internal data class RemoteProgressDto(
    @Serializable(with = NullableStringIdSerializer::class)
    @SerialName("chapter_id") val chapterId: String? = null,
    @SerialName("offset_ms") val offsetMillis: Long = 0L,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("is_completed") val isCompleted: Boolean = false
)

@Serializable
internal data class ProgressUpdateRequestDto(
    @Serializable(with = StringIdSerializer::class)
    @SerialName("chapter_id") val chapterId: String,
    @SerialName("offset_ms") val offsetMillis: Long,
    @SerialName("updated_at") val updatedAt: String
)

internal fun LoginResponseDto.toModel(serverUrl: String): LoginResponse = LoginResponse(
    serverUrl = serverUrl,
    accessToken = accessToken,
    refreshToken = refreshToken,
    user = user.toModel()
)

internal fun TokenRefreshResponseDto.toModel(): TokenRefreshResponse = TokenRefreshResponse(
    accessToken = accessToken,
    refreshToken = refreshToken
)

internal fun SonnetUserDto.toModel(): SonnetUser = SonnetUser(
    id = id,
    name = name,
    avatarUrl = avatarUrl.normalizedOptional()
)

internal fun BookCollectionMembershipDto.toModel(): BookCollectionMembership = BookCollectionMembership(
    id = id,
    name = name,
    sequence = sequence.normalizedOptional(),
    sortOrder = sortOrder
)

internal fun BookSummaryDto.toModel(): BookSummary = BookSummary(
    id = id,
    title = title,
    author = author.normalizedOptional(),
    coverUrl = coverUrl.normalizedOptional(),
    isCompleted = isCompleted,
    subtitle = subtitle.normalizedOptional(),
    narrator = narrator.normalizedOptional(),
    description = description.normalizedOptional(),
    publishedYear = publishedYear,
    publisher = publisher.normalizedOptional(),
    asin = asin.normalizedOptional(),
    isbn = isbn.normalizedOptional(),
    language = language.normalizedOptional(),
    genres = genres.mapNotNull { it.normalizedOptional() },
    progressPercent = progressPercent.coerceIn(0, 100),
    lastPlayedAtEpochMillis = lastPlayedAt.parseEpochMillisOrNull(),
    insertedAtEpochMillis = insertedAt.parseEpochMillisOrNull(),
    collections = collections.map(BookCollectionMembershipDto::toModel)
)

internal fun BookDetailDto.toModel(): BookDetail = BookDetail(
    id = id,
    title = title,
    author = author.normalizedOptional(),
    narrator = narrator.normalizedOptional(),
    description = description.normalizedOptional(),
    coverUrl = coverUrl.normalizedOptional(),
    isCompleted = isCompleted,
    chapters = chapters.map(BookChapterDto::toModel),
    subtitle = subtitle.normalizedOptional(),
    publishedYear = publishedYear,
    publisher = publisher.normalizedOptional(),
    asin = asin.normalizedOptional(),
    isbn = isbn.normalizedOptional(),
    language = language.normalizedOptional(),
    genres = genres.mapNotNull { it.normalizedOptional() },
    progressPercent = progressPercent.coerceIn(0, 100),
    lastPlayedAtEpochMillis = lastPlayedAt.parseEpochMillisOrNull(),
    insertedAtEpochMillis = insertedAt.parseEpochMillisOrNull(),
    collections = collections.map(BookCollectionMembershipDto::toModel)
)

internal fun CollectionSummaryDto.toModel(): CollectionSummary = CollectionSummary(
    id = id,
    name = name,
    author = author.normalizedOptional(),
    description = description.normalizedOptional(),
    coverUrl = coverUrl.normalizedOptional(),
    previewCoverUrls = previewCoverUrls.mapNotNull { it.normalizedOptional() },
    parentCollectionIds = parentCollectionIds,
    isTopLevel = isTopLevel ?: parentCollectionIds.isEmpty(),
    itemCount = itemCount.coerceAtLeast(0),
    bookCount = bookCount.coerceAtLeast(0),
    completedCount = completedCount.coerceAtLeast(0),
    isCompleted = isCompleted,
    insertedAtEpochMillis = insertedAt.parseEpochMillisOrNull(),
    lastPlayedAtEpochMillis = lastPlayedAt.parseEpochMillisOrNull()
)

internal fun CollectionDetailDto.toModel(): CollectionDetail {
    val summary = CollectionSummary(
        id = id,
        name = name,
        author = author.normalizedOptional(),
        description = description.normalizedOptional(),
        coverUrl = coverUrl.normalizedOptional(),
        previewCoverUrls = previewCoverUrls.mapNotNull { it.normalizedOptional() },
        parentCollectionIds = parentCollectionIds,
        isTopLevel = isTopLevel ?: parentCollectionIds.isEmpty(),
        itemCount = itemCount.coerceAtLeast(0),
        bookCount = bookCount.coerceAtLeast(0),
        completedCount = completedCount.coerceAtLeast(0),
        isCompleted = isCompleted,
        insertedAtEpochMillis = insertedAt.parseEpochMillisOrNull(),
        lastPlayedAtEpochMillis = lastPlayedAt.parseEpochMillisOrNull()
    )
    return CollectionDetail(
        summary = summary,
        nextBookId = nextBookId,
        items = items.mapNotNull(CollectionItemDto::toModelOrNull)
    )
}

internal fun CollectionItemDto.toModelOrNull(): CollectionDetailItem? = when (type) {
    "collection" -> collection?.let { child ->
        CollectionDetailItem.SubCollectionItem(
            id = id,
            position = position,
            sequence = sequence.normalizedOptional(),
            sortOrder = sortOrder,
            collection = child.toModel()
        )
    }

    "book" -> book?.let { childBook ->
        CollectionDetailItem.BookItem(
            id = id,
            position = position,
            sequence = sequence.normalizedOptional(),
            sortOrder = sortOrder,
            book = childBook.toModel()
        )
    }

    else -> null
}

internal fun BookChapterDto.toModel(): BookChapter = BookChapter(
    id = id,
    title = title,
    position = position,
    startMs = startMs,
    endMs = endMs,
    durationMs = durationMs,
    mediaAssetId = mediaAssetId,
    audioUrl = audioUrl
)

internal fun RemoteProgressDto.toModel(): RemoteProgress = RemoteProgress(
    chapterId = chapterId,
    offsetMillis = offsetMillis,
    updatedAtEpochMillis = updatedAt.parseEpochMillisOrNull() ?: 0L,
    isCompleted = isCompleted
)

private fun String?.parseEpochMillisOrNull(): Long? = this
    .normalizedOptional()
    ?.let { value -> runCatching { Instant.parse(value).toEpochMilliseconds() }.getOrNull() }

private fun String?.normalizedOptional(): String? = this?.takeUnless { it.isBlank() || it == "null" }

internal object StringIdSerializer : KSerializer<String> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("StringId", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): String {
        val jsonDecoder = decoder as? JsonDecoder ?: return decoder.decodeString()
        return jsonDecoder.decodeJsonElement().toIdString()
    }

    override fun serialize(encoder: Encoder, value: String) {
        val numericValue = value.toLongOrNull()
        if (numericValue != null) {
            encoder.encodeLong(numericValue)
        } else {
            encoder.encodeString(value)
        }
    }
}

internal object NullableStringIdSerializer : KSerializer<String?> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("NullableStringId", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): String? {
        val jsonDecoder = decoder as? JsonDecoder ?: return decoder.decodeString()
        return jsonDecoder.decodeJsonElement().let { element ->
            if (element is JsonPrimitive && element.content == "null") null else element.toIdStringOrNull()
        }
    }

    override fun serialize(encoder: Encoder, value: String?) {
        if (value == null) {
            val jsonEncoder = encoder as? JsonEncoder
            checkNotNull(jsonEncoder) { "NullableStringIdSerializer only supports JSON encoding." }
            jsonEncoder.encodeJsonElement(JsonNull)
            return
        }
        StringIdSerializer.serialize(encoder, value)
    }
}

private fun JsonElement.toIdString(): String = (this as JsonPrimitive).content

private fun JsonElement.toIdStringOrNull(): String? = (this as? JsonPrimitive)?.content?.takeUnless { it == "null" }