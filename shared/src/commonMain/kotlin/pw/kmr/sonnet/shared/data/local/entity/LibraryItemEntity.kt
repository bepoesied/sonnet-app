package pw.kmr.sonnet.shared.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import pw.kmr.sonnet.shared.model.BookCollectionMembership

@Entity(tableName = "library_items")
data class LibraryItemEntity(
    @PrimaryKey val id: String,
    val title: String,
    val author: String? = null,
    val coverImageUrl: String? = null,
    val isCompleted: Boolean = false,
    val updatedAtEpochMillis: Long = 0L,
    val subtitle: String? = null,
    val narrator: String? = null,
    @ColumnInfo(name = "genresJson")
    val genres: List<String> = emptyList(),
    val progressPercent: Int = 0,
    val lastPlayedAtEpochMillis: Long? = null,
    val insertedAtEpochMillis: Long? = null,
    @ColumnInfo(name = "collectionsJson")
    val collections: List<BookCollectionMembership> = emptyList()
)
