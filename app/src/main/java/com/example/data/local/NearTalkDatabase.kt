package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.local.entities.CallHistoryEntity
import com.example.data.local.entities.CallHistoryStatus
import com.example.data.local.entities.CallType
import com.example.data.local.entities.DeviceEntity
import com.example.data.local.entities.GroupRoomEntity
import com.example.data.local.entities.MessageContentType
import com.example.data.local.entities.MessageEntity
import com.example.data.local.entities.MessageStatus
import com.example.data.local.entities.TranscriptEntity
import com.example.data.local.entities.TransferHistoryEntity

class NearTalkConverters {
    @TypeConverter
    fun fromMessageStatus(value: MessageStatus): String = value.name

    @TypeConverter
    fun toMessageStatus(value: String): MessageStatus =
        runCatching { MessageStatus.valueOf(value) }.getOrDefault(MessageStatus.PENDING)

    @TypeConverter
    fun fromMessageContentType(value: MessageContentType): String = value.name

    @TypeConverter
    fun toMessageContentType(value: String): MessageContentType =
        runCatching { MessageContentType.valueOf(value) }.getOrDefault(MessageContentType.TEXT)

    @TypeConverter
    fun fromCallType(value: CallType): String = value.name

    @TypeConverter
    fun toCallType(value: String): CallType =
        runCatching { CallType.valueOf(value) }.getOrDefault(CallType.OUTGOING)

    @TypeConverter
    fun fromCallHistoryStatus(value: CallHistoryStatus): String = value.name

    @TypeConverter
    fun toCallHistoryStatus(value: String): CallHistoryStatus =
        runCatching { CallHistoryStatus.valueOf(value) }.getOrDefault(CallHistoryStatus.COMPLETED)
}

@Database(
    entities = [
        DeviceEntity::class,
        MessageEntity::class,
        CallHistoryEntity::class,
        GroupRoomEntity::class,
        TranscriptEntity::class,
        TransferHistoryEntity::class,
    ],
    version = 9,
    exportSchema = false,
)
@TypeConverters(NearTalkConverters::class)
abstract class NearTalkDatabase : RoomDatabase() {
    abstract fun deviceDao(): DeviceDao
    abstract fun messageDao(): MessageDao
    abstract fun callHistoryDao(): CallHistoryDao
    abstract fun groupRoomDao(): GroupRoomDao
    abstract fun transcriptDao(): TranscriptDao
    abstract fun transferHistoryDao(): TransferHistoryDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN messageType TEXT NOT NULL DEFAULT 'TEXT'")
                db.execSQL("ALTER TABLE messages ADD COLUMN mediaPath TEXT")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN attachmentName TEXT")
                db.execSQL("ALTER TABLE messages ADD COLUMN attachmentSizeBytes INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE messages ADD COLUMN attachmentMimeType TEXT")
                db.execSQL("ALTER TABLE messages ADD COLUMN mediaDurationMs INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE messages ADD COLUMN replyToMessageId TEXT")
                db.execSQL("ALTER TABLE messages ADD COLUMN replyPreview TEXT")
                db.execSQL("ALTER TABLE messages ADD COLUMN reaction TEXT")
                db.execSQL("ALTER TABLE messages ADD COLUMN senderDisplayName TEXT")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS group_rooms (
                        roomId TEXT NOT NULL PRIMARY KEY,
                        roomName TEXT NOT NULL,
                        createdBy TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        isMeshPublic INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN expiresAt INTEGER")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE devices ADD COLUMN onlineUid TEXT")
                db.execSQL("ALTER TABLE devices ADD COLUMN onlineCode TEXT")
                db.execSQL("ALTER TABLE devices ADD COLUMN onlinePublicKeyB64 TEXT")
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN isPinned INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE messages ADD COLUMN isEdited INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN isViewOnce INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE messages ADD COLUMN isViewOnceOpened INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE messages ADD COLUMN relayHops INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS transcripts (
                        messageId TEXT NOT NULL PRIMARY KEY,
                        transcriptText TEXT,
                        transcriptLanguage TEXT,
                        translatedText TEXT,
                        translatedFromLang TEXT,
                        translatedToLang TEXT,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS transfer_history (
                        id TEXT NOT NULL PRIMARY KEY,
                        batchId TEXT NOT NULL,
                        peerDeviceId TEXT NOT NULL,
                        peerName TEXT NOT NULL,
                        fileName TEXT NOT NULL,
                        mimeType TEXT NOT NULL,
                        category TEXT NOT NULL,
                        sizeBytes INTEGER NOT NULL,
                        sha256Hex TEXT NOT NULL,
                        sha256Verified INTEGER NOT NULL,
                        localPath TEXT NOT NULL,
                        isOutgoing INTEGER NOT NULL,
                        transportMedium TEXT NOT NULL,
                        status TEXT NOT NULL,
                        avgSpeedBytesPerSec INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL,
                        completedAt INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_transfer_history_completedAt ON transfer_history (completedAt)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_transfer_history_isOutgoing ON transfer_history (isOutgoing)")
            }
        }

        fun build(context: Context, dbName: String = "neartalk_local.db"): NearTalkDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                NearTalkDatabase::class.java,
                dbName,
            )
                .addMigrations(
                    MIGRATION_1_2,
                    MIGRATION_2_3,
                    MIGRATION_3_4,
                    MIGRATION_4_5,
                    MIGRATION_5_6,
                    MIGRATION_6_7,
                    MIGRATION_7_8,
                    MIGRATION_8_9,
                )
                .fallbackToDestructiveMigration(dropAllTables = false)
                .build()
        }
    }
}
