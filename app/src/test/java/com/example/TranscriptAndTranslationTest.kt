package com.example

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.audio.AudioPcmDecoder
import com.example.data.local.NearTalkDatabase
import com.example.data.local.entities.TranscriptEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TranscriptAndTranslationTest {

    @Test
    fun audioPcmDecoder_resamplesStereoToMono16kAndRoundTripsBytes() {
        val stereo48k = ShortArray(600) { idx ->
            if (idx % 2 == 0) 1000 else 3000
        }
        val mono16k = AudioPcmDecoder.resampleToMono16k(
            interleaved = stereo48k,
            sourceSampleRate = 48_000,
            channelCount = 2,
        )
        // 300 frames at 48k -> ~100 frames at 16k; each sample should average (1000+3000)/2 = 2000
        assertEquals(100, mono16k.size)
        assertEquals(2000.toShort(), mono16k[10])

        val bytes = AudioPcmDecoder.shortArrayToBytesLE(mono16k)
        val roundTrip = AudioPcmDecoder.bytesToShortArrayLE(bytes)
        assertEquals(mono16k.size, roundTrip.size)
        assertEquals(mono16k[10], roundTrip[10])
    }

    @Test
    fun transcriptDao_upsertAndObserveWorkAndMigration7To8CreatesTable() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()

        // 1. Verify MIGRATION_7_8 SQL creates transcripts table on an existing v7 database
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name("test_mig_7_8.db")
                .callback(
                    object : SupportSQLiteOpenHelper.Callback(7) {
                        override fun onCreate(db: SupportSQLiteDatabase) = Unit
                        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                    },
                )
                .build(),
        )
        val rawDb = helper.writableDatabase
        NearTalkDatabase.MIGRATION_7_8.migrate(rawDb)
        val cursor = rawDb.query("SELECT name FROM sqlite_master WHERE type='table' AND name='transcripts'")
        assertTrue(cursor.moveToFirst())
        cursor.close()
        helper.close()

        // 2. Verify Room DAO upsert & observe
        val db = Room.inMemoryDatabaseBuilder(context, NearTalkDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val entity = TranscriptEntity(
                messageId = "msg-101",
                transcriptText = "Meet me outside",
                transcriptLanguage = "en-US",
                translatedText = "বাইরে দেখা করো",
                translatedFromLang = "en",
                translatedToLang = "bn",
                updatedAt = 123456L,
            )
            db.transcriptDao().upsert(entity)
            val fetched = db.transcriptDao().getByMessageId("msg-101")
            assertNotNull(fetched)
            assertEquals("Meet me outside", fetched?.transcriptText)
            assertEquals("বাইরে দেখা করো", fetched?.translatedText)
            assertEquals(1, db.transcriptDao().observeAll().first().size)
        } finally {
            db.close()
        }
    }
}
