package app.querr.lumix.data.local.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "subscriptions")
data class SubscriptionEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "url")
    val url: String,
    @ColumnInfo(name = "description")
    val description: String? = null,
    @ColumnInfo(name = "web_page_url")
    val webPageUrl: String? = null,
    @ColumnInfo(name = "support_url")
    val supportUrl: String? = null,
    @ColumnInfo(name = "upload_bytes")
    val uploadBytes: Long?,
    @ColumnInfo(name = "download_bytes")
    val downloadBytes: Long?,
    @ColumnInfo(name = "total_bytes")
    val totalBytes: Long?,
    @ColumnInfo(name = "expire_timestamp_sec")
    val expireTimestampSec: Long?,
    @ColumnInfo(name = "update_interval_hours")
    val updateIntervalHours: Int?,
    @ColumnInfo(name = "last_updated_at")
    val lastUpdatedAt: Long,
    @ColumnInfo(name = "auto_update")
    val autoUpdate: Boolean,
)
