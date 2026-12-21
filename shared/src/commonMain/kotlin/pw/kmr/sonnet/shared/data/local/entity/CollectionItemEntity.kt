package pw.kmr.sonnet.shared.data.local.entity

import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "collection_items",
    primaryKeys = ["collectionId", "id"],
    indices = [
        Index(value = ["bookId"]),
        Index(value = ["childCollectionId"])
    ]
)
data class CollectionItemEntity(
    val collectionId: String,
    val id: String,
    val itemType: String,
    val position: Int,
    val sequence: String? = null,
    val sortOrder: Double? = null,
    val childCollectionId: String? = null,
    val bookId: String? = null
) {
    companion object {
        const val TYPE_COLLECTION = "collection"
        const val TYPE_BOOK = "book"
    }
}
