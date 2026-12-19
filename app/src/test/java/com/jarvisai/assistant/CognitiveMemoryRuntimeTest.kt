package com.jarvisai.assistant

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.jarvisai.assistant.data.repository.ProductivityRepository
import com.jarvisai.assistant.database.JarvisDatabase
import com.jarvisai.assistant.database.MemoryFactEntity
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * S12.3 runtime: real Room memory rows pass through the shared eligibility
 * filter used for cloud, Termux and offline knowledge retrieval.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CognitiveMemoryRuntimeTest {

    private lateinit var context: Context
    private lateinit var database: JarvisDatabase
    private lateinit var databaseName: String

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        databaseName = "jarvis-cognitive-${System.nanoTime()}.db"
        database = Room.databaseBuilder(context, JarvisDatabase::class.java, databaseName)
            .addMigrations(JarvisDatabase.MIGRATION_1_2, JarvisDatabase.MIGRATION_2_3)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        runCatching { database.close() }
        runCatching { context.deleteDatabase(databaseName) }
    }

    @Test
    fun repositoryReturnsOnlyApprovedEnabledUnexpiredFacts() = runTest {
        val now = 10_000L
        val dao = database.memoryDao()
        dao.upsert(MemoryFactEntity(factKey = "Active", factValue = "Android release", updatedAt = 1L))
        dao.upsert(MemoryFactEntity(factKey = "Unapproved", factValue = "Android secret draft", approved = false, updatedAt = 2L))
        dao.upsert(MemoryFactEntity(factKey = "Disabled", factValue = "Android old note", enabled = false, updatedAt = 3L))
        dao.upsert(MemoryFactEntity(factKey = "Expired", factValue = "Android stale", expiresAt = now, updatedAt = 4L))
        dao.upsert(MemoryFactEntity(factKey = "Future", factValue = "Android future", expiresAt = now + 100L, updatedAt = 5L))

        val repository = ProductivityRepository(
            database.noteDao(),
            database.reminderDao(),
            dao,
            database.voiceProfileDao()
        )
        val eligible = repository.getEligibleMemoryFacts(now)
        assertEquals(
            setOf("Active", "Future"),
            eligible.map { it.text.substringBefore(": ") }.toSet()
        )
        assertTrue(eligible.all { it.approved && it.enabled && (it.expiresAt == null || it.expiresAt > now) })
    }

    @Test
    fun savingMemoryKeepsConflictReplacementInsteadOfDuplicatingRows() = runTest {
        val dao = database.memoryDao()
        val repository = ProductivityRepository(
            database.noteDao(),
            database.reminderDao(),
            dao,
            database.voiceProfileDao()
        )
        repository.saveMemoryFact(key = "Editor", value = "vim")
        repository.saveMemoryFact(key = "Editor", value = "vim")
        repository.saveMemoryFact(key = "Editor", value = "neovim")

        val all = dao.getAllFacts()
        assertEquals(1, all.size)
        assertEquals("neovim", all.single().factValue)
    }
}
