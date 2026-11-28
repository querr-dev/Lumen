package app.querr.lumix.data.local.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import app.querr.lumix.domain.model.ProtocolType

@Entity(
    tableName = "profiles",
    foreignKeys = [
        ForeignKey(
            entity = SubscriptionEntity::class,
            parentColumns = ["id"],
            childColumns = ["subscription_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["subscription_id"]),
        Index(value = ["latency_ms"]),
    ],
)
data class ProfileEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "subscription_id")
    val subscriptionId: String?,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "protocol")
    val protocol: ProtocolType,
    @ColumnInfo(name = "server_address")
    val serverAddress: String,
    @ColumnInfo(name = "server_port")
    val serverPort: Int,
    @ColumnInfo(name = "country_code")
    val countryCode: String?,
    @ColumnInfo(name = "country_flag")
    val countryFlag: String?,
    @ColumnInfo(name = "credential")
    val credential: String,
    @ColumnInfo(name = "encryption")
    val encryption: String,
    @ColumnInfo(name = "flow")
    val flow: String?,
    @ColumnInfo(name = "alter_id")
    val alterId: Int,
    @ColumnInfo(name = "network")
    val network: String,
    @ColumnInfo(name = "header_type")
    val headerType: String?,
    @ColumnInfo(name = "host")
    val host: String?,
    @ColumnInfo(name = "path")
    val path: String?,
    @ColumnInfo(name = "grpc_service_name")
    val grpcServiceName: String?,
    @ColumnInfo(name = "grpc_mode")
    val grpcMode: String?,
    @ColumnInfo(name = "security")
    val security: String,
    @ColumnInfo(name = "sni")
    val sni: String?,
    @ColumnInfo(name = "fingerprint")
    val fingerprint: String?,
    @ColumnInfo(name = "alpn")
    val alpn: String, // comma-separated
    @ColumnInfo(name = "allow_insecure")
    val allowInsecure: Boolean,
    @ColumnInfo(name = "reality_public_key")
    val realityPublicKey: String?,
    @ColumnInfo(name = "reality_short_id")
    val realityShortId: String?,
    @ColumnInfo(name = "reality_spider_x")
    val realitySpiderX: String?,
    @ColumnInfo(name = "extra_params", defaultValue = "{}")
    val extraParamsJson: String = "{}",
    @ColumnInfo(name = "raw_uri")
    val rawUri: String,
    @ColumnInfo(name = "latency_ms")
    val latencyMs: Int?,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
)
