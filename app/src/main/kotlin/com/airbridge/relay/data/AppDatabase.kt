package com.airbridge.relay.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@androidx.room.Entity(tableName = "daily_totals")
data class DailyTotal(@androidx.room.PrimaryKey val day: String, val sent: Int)

@Database(
    entities = [MessageEntity::class, ReceivedEntity::class, DailyTotal::class],
    version = 4,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun messageDao(): MessageDao

    companion object {
        /** v2：接收端新增 received 表。老版本升级不丢发送记录。 */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `received` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`type` TEXT NOT NULL, " +
                        "`title` TEXT NOT NULL, " +
                        "`body` TEXT NOT NULL, " +
                        "`code` TEXT, " +
                        "`receivedAt` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_received_receivedAt` ON `received` (`receivedAt`)"
                )
            }
        }

        /** v3：发送与接收记录新增图片字段，老版本升级不丢数据。 */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                listOf("messages", "received").forEach { table ->
                    db.execSQL("ALTER TABLE `$table` ADD COLUMN `imagePath` TEXT")
                    db.execSQL("ALTER TABLE `$table` ADD COLUMN `imageMime` TEXT")
                    db.execSQL("ALTER TABLE `$table` ADD COLUMN `imageWidth` INTEGER NOT NULL DEFAULT 0")
                    db.execSQL("ALTER TABLE `$table` ADD COLUMN `imageHeight` INTEGER NOT NULL DEFAULT 0")
                    db.execSQL("ALTER TABLE `$table` ADD COLUMN `imageAnimated` INTEGER NOT NULL DEFAULT 0")
                    db.execSQL("ALTER TABLE `$table` ADD COLUMN `imageName` TEXT")
                }
            }
        }

        internal val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE daily_totals (day TEXT NOT NULL PRIMARY KEY, sent INTEGER NOT NULL)")
                db.execSQL(
                    "INSERT INTO daily_totals SELECT date('now','localtime'), COUNT(*) FROM messages " +
                        "WHERE status = 'SENT' AND type != 'test' AND date(sentAt/1000,'unixepoch','localtime') = date('now','localtime')"
                )
            }
        }

        @Volatile
        private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "airbridge.db"
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .build()
                .also { instance = it }
        }
    }
}
