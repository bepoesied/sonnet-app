package pw.kmr.sonnet.shared.data.local

import androidx.room.TypeConverter
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import pw.kmr.sonnet.shared.model.BookCollectionMembership

class SonnetTypeConverters {
    @TypeConverter
    fun fromStringList(values: List<String>?): String =
        if (values.isNullOrEmpty()) "[]" else json.encodeToString(values)

    @TypeConverter
    fun toStringList(raw: String?): List<String> {
        if (raw.isNullOrBlank() || raw == "[]") return emptyList()
        return runCatching { json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
    }

    @TypeConverter
    fun fromCollectionMemberships(values: List<BookCollectionMembership>?): String =
        if (values.isNullOrEmpty()) {
            "[]"
        } else {
            json.encodeToString(
                values.map {
                    StoredCollectionMembership(
                        id = it.id,
                        name = it.name,
                        sequence = it.sequence,
                        sortOrder = it.sortOrder
                    )
                }
            )
        }

    @TypeConverter
    fun toCollectionMemberships(raw: String?): List<BookCollectionMembership> {
        if (raw.isNullOrBlank() || raw == "[]") return emptyList()
        return runCatching {
            json.decodeFromString<List<StoredCollectionMembership>>(raw).map {
                BookCollectionMembership(
                    id = it.id,
                    name = it.name,
                    sequence = it.sequence,
                    sortOrder = it.sortOrder
                )
            }
        }.getOrDefault(emptyList())
    }

    @Serializable
    private data class StoredCollectionMembership(
        val id: String,
        val name: String,
        val sequence: String? = null,
        val sortOrder: Double? = null
    )

    private companion object {
        val json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }
    }
}
