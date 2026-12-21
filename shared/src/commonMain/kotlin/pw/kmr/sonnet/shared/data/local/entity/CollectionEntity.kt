package pw.kmr.sonnet.shared.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "collections")
data class CollectionEntity(
    @PrimaryKey val id: String,
    val name: String,
    val author: String? = null,
    val description: String? = null,
    val coverUrl: String? = null,
    @ColumnInfo(name = "previewCoverUrlsJson")
    val previewCoverUrls: List<String> = emptyList(),
    @ColumnInfo(name = "parentCollectionIdsJson")
    val parentCollectionIds: List<String> = emptyList(),
    val isTopLevel: Boolean = true,
    val itemCount: Int = 0,
    val bookCount: Int = 0,
    val completedCount: Int = 0,
    val isCompleted: Boolean = false,
    val insertedAtEpochMillis: Long? = null,
    val lastPlayedAtEpochMillis: Long? = null,
    val nextBookId: String? = null,
    val detailSyncedAtEpochMillis: Long? = null,
    val updatedAtEpochMillis: Long = 0L
)
