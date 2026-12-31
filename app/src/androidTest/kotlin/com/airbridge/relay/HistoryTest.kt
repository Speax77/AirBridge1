package com.airbridge.relay

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.airbridge.relay.data.AppDatabase
import com.airbridge.relay.data.MessageEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class HistoryTest {
    @Test fun trimKeepsNewestFinishedAndEveryPendingMessage() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val dao = db.messageDao()
            val today = LocalDate.now().toString()
            val sample = MessageEntity(type = "sms", source = "test", title = "test", body = "",
                code = null, simSlot = -1, createdAt = 1L)
            dao.insert(sample)
            repeat(202) { dao.insert(sample.copy(status = MessageEntity.STATUS_SENT)) }
            dao.increment(today)
            dao.increment(today)
            dao.trimHistory(200)
            assertEquals(200, dao.recent(300).first().size)
            assertEquals(4L, dao.recent(300).first().last().id)
            dao.trimHistory(0)
            assertEquals(0, dao.recent(300).first().size)
            dao.clearFinished()
            assertEquals(1, dao.pendingCountNow())
            assertEquals(2, dao.sentToday(today).first())
        } finally {
            db.close()
        }
    }

    @Test fun upgradeSeedsCountBeforeDeletingRecords() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val dao = db.messageDao()
            val sample = MessageEntity(type = "sms", source = "test", title = "test", body = "",
                code = null, simSlot = -1, createdAt = 1L, status = "SENT", sentAt = System.currentTimeMillis())
            dao.insert(sample)
            dao.insert(sample.copy(type = "test"))
            val sql = db.openHelper.writableDatabase
            sql.execSQL("DROP TABLE daily_totals")
            AppDatabase.MIGRATION_3_4.migrate(sql)
            dao.trimHistory(0)
            assertEquals(1, dao.sentToday(LocalDate.now().toString()).first())
        } finally {
            db.close()
        }
    }
}
