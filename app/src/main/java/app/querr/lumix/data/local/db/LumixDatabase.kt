package app.querr.lumix.data.local.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import app.querr.lumix.data.local.db.dao.ProfileDao
import app.querr.lumix.data.local.db.dao.SubscriptionDao
import app.querr.lumix.data.local.db.entity.ProfileEntity
import app.querr.lumix.data.local.db.entity.SubscriptionEntity
import app.querr.lumix.domain.model.ProtocolType

class LumixTypeConverters {
    @TypeConverter
    fun fromProtocolType(protocol: ProtocolType): String = protocol.name

    @TypeConverter
    fun toProtocolType(value: String): ProtocolType =
        ProtocolType.entries.firstOrNull { it.name == value } ?: ProtocolType.VLESS
}

@Database(
    entities = [
        SubscriptionEntity::class,
        ProfileEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
@TypeConverters(LumixTypeConverters::class)
abstract class LumixDatabase : RoomDatabase() {
    abstract fun subscriptionDao(): SubscriptionDao
    abstract fun profileDao(): ProfileDao

    companion object {
        const val DATABASE_NAME = "lumix.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE profiles ADD COLUMN extra_params TEXT NOT NULL DEFAULT '{}'",
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN description TEXT")
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN web_page_url TEXT")
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN support_url TEXT")
            }
        }
    }
}
