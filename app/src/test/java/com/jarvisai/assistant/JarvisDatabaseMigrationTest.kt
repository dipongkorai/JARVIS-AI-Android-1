package com.jarvisai.assistant

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.jarvisai.assistant.database.JarvisDatabase
import com.jarvisai.assistant.database.SkillEntity
import com.jarvisai.assistant.database.SkillExecutionEntity
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Runtime migration verification against the recovered S10.2 schema exports.
 *
 * The real Room [MigrationTestHelper] creates version 1/2 databases from the
 * committed schema JSON, applies the production [JarvisDatabase] migrations,
 * and validates the resulting tables, columns, keys and indexes. Legacy rows
 * are inserted before each migration and checked afterwards so a destructive
 * reset cannot pass silently.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class JarvisDatabaseMigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        JarvisDatabase::class.java
    )

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun migrate1To2PreservesLegacyRowsAndAddsTypedMemoryColumns() {
        val name = newName("v1-v2")
        createV1Database(name)

        helper.runMigrationsAndValidate(
            name,
            2,
            true,
            JarvisDatabase.MIGRATION_1_2
        ).use { db ->
            assertEquals(2L, userVersion(db))
            assertLegacyRows(db)
            assertTypedMemoryDefaults(db)
            assertFalse("skills must not exist before v3", tableNames(db).contains("skills"))
        }
    }

    @Test
    fun migrate2To3PreservesLegacyRowsAndCreatesSkillsSchema() {
        val name = newName("v2-v3")
        createV2Database(name)

        helper.runMigrationsAndValidate(
            name,
            3,
            true,
            JarvisDatabase.MIGRATION_2_3
        ).use { db ->
            assertEquals(3L, userVersion(db))
            assertLegacyRows(db)
            assertTypedMemoryValues(db)
            assertV3SkillSchema(db)
            insertSkillAndAudit(db)
        }
    }

    @Test
    fun migrate1Through2To3PreservesAllLegacyRowsAndCreatesSkillsSchema() {
        val name = newName("v1-v2-v3")
        createV1Database(name)

        helper.runMigrationsAndValidate(
            name,
            3,
            true,
            JarvisDatabase.MIGRATION_1_2,
            JarvisDatabase.MIGRATION_2_3
        ).use { db ->
            assertEquals(3L, userVersion(db))
            assertLegacyRows(db)
            assertTypedMemoryDefaults(db)
            assertV3SkillSchema(db)
            insertSkillAndAudit(db)
        }
    }

    @Test
    fun migratedV3DatabaseOpensWithProductionRoomBuilderAndSkillDaoWorks() = runTest {
        val name = newName("room-open")
        createV2Database(name)
        helper.runMigrationsAndValidate(
            name,
            3,
            true,
            JarvisDatabase.MIGRATION_2_3
        ).close()

        val database = Room.databaseBuilder(context, JarvisDatabase::class.java, name)
            .addMigrations(JarvisDatabase.MIGRATION_1_2, JarvisDatabase.MIGRATION_2_3)
            .allowMainThreadQueries()
            .build()
        try {
            assertEquals("Legacy chat", database.conversationDao().getConversation(1)?.title)
            assertEquals("imported", database.memoryDao().findByKey("preferred_name")?.source)

            database.skillDao().upsert(
                SkillEntity(
                    id = "skill-a",
                    name = "Alpha",
                    description = "Migrated schema Skill",
                    version = "1.0.0",
                    author = "Tester",
                    license = "Apache-2.0",
                    sourceUrl = "https://example.test/skill-a",
                    sourceCommit = "abc123",
                    permissions = "[]",
                    tools = "[]",
                    dependencies = "[]",
                    installPath = "/tmp/skill-a",
                    manifestSha256 = "hash-a"
                )
            )
            database.skillDao().insertExecution(
                SkillExecutionEntity(
                    skillId = "skill-a",
                    outcome = "success",
                    detail = "inserted after migration"
                )
            )

            assertEquals("Alpha", database.skillDao().getById("skill-a")?.name)
            assertTrue(
                "audit row must be readable after migration",
                database.skillDao().recentExecutions(10).any {
                    it.skillId == "skill-a" && it.outcome == "success"
                }
            )
        } finally {
            database.close()
        }
    }

    private fun newName(label: String) = "jarvis-migration-$label-${System.nanoTime()}.db"

    private fun createV1Database(name: String) {
        helper.createDatabase(name, 1).use { db ->
            db.execSQL(
                "INSERT INTO conversations (id, title, providerId, modelName, createdAt, updatedAt) " +
                    "VALUES (1, 'Legacy chat', 'gemini', 'gemini-2.0', 1000, 2000)"
            )
            db.execSQL(
                "INSERT INTO messages (id, conversationId, role, content, providerName, timestamp) " +
                    "VALUES (10, 1, 'user', 'Hello legacy', NULL, 1500)"
            )
            db.execSQL(
                "INSERT INTO messages (id, conversationId, role, content, providerName, timestamp) " +
                    "VALUES (11, 1, 'assistant', 'Hi legacy', 'Gemini', 1600)"
            )
            db.execSQL(
                "INSERT INTO notes (id, title, content, updatedAt) " +
                    "VALUES (100, 'Legacy note', 'Note body', 3000)"
            )
            db.execSQL(
                "INSERT INTO reminders (id, title, triggerAtMillis, isCompleted, createdAt) " +
                    "VALUES (200, 'Legacy reminder', 4000, 1, 3500)"
            )
            db.execSQL(
                "INSERT INTO memory_facts (id, factKey, factValue, enabled, updatedAt) " +
                    "VALUES (300, 'preferred_name', 'Tony', 1, 5000)"
            )
            db.execSQL(
                "INSERT INTO voice_profiles (voiceId, name, description, stability, similarityBoost, style, isCustom) " +
                    "VALUES ('legacy-voice', 'Legacy Voice', 'A voice from v1', 0.5, 0.75, 0.25, 1)"
            )
        }
    }

    private fun createV2Database(name: String) {
        helper.createDatabase(name, 2).use { db ->
            db.execSQL(
                "INSERT INTO conversations (id, title, providerId, modelName, createdAt, updatedAt) " +
                    "VALUES (1, 'Legacy chat', 'gemini', 'gemini-2.0', 1000, 2000)"
            )
            db.execSQL(
                "INSERT INTO messages (id, conversationId, role, content, providerName, timestamp) " +
                    "VALUES (10, 1, 'user', 'Hello legacy', NULL, 1500)"
            )
            db.execSQL(
                "INSERT INTO messages (id, conversationId, role, content, providerName, timestamp) " +
                    "VALUES (11, 1, 'assistant', 'Hi legacy', 'Gemini', 1600)"
            )
            db.execSQL(
                "INSERT INTO notes (id, title, content, updatedAt) " +
                    "VALUES (100, 'Legacy note', 'Note body', 3000)"
            )
            db.execSQL(
                "INSERT INTO reminders (id, title, triggerAtMillis, isCompleted, createdAt) " +
                    "VALUES (200, 'Legacy reminder', 4000, 1, 3500)"
            )
            db.execSQL(
                "INSERT INTO memory_facts " +
                    "(id, factKey, factValue, enabled, updatedAt, source, confidence, expiresAt, project, approved) " +
                    "VALUES (300, 'preferred_name', 'Tony', 1, 5000, 'imported', 0.75, 999999, 'apollo', 0)"
            )
            db.execSQL(
                "INSERT INTO voice_profiles (voiceId, name, description, stability, similarityBoost, style, isCustom) " +
                    "VALUES ('legacy-voice', 'Legacy Voice', 'A voice from v1', 0.5, 0.75, 0.25, 1)"
            )
        }
    }

    private fun assertLegacyRows(db: SupportSQLiteDatabase) {
        assertEquals(1L, count(db, "conversations"))
        assertEquals(2L, count(db, "messages"))
        assertEquals(1L, count(db, "notes"))
        assertEquals(1L, count(db, "reminders"))
        assertEquals(1L, count(db, "memory_facts"))
        assertEquals(1L, count(db, "voice_profiles"))

        assertEquals("Legacy chat", string(db, "SELECT title FROM conversations WHERE id = 1"))
        assertEquals("Hello legacy", string(db, "SELECT content FROM messages WHERE id = 10"))
        assertNull(string(db, "SELECT providerName FROM messages WHERE id = 10"))
        assertEquals("Gemini", string(db, "SELECT providerName FROM messages WHERE id = 11"))
        assertEquals("Legacy note", string(db, "SELECT title FROM notes WHERE id = 100"))
        assertEquals("Note body", string(db, "SELECT content FROM notes WHERE id = 100"))
        assertEquals(1, int(db, "SELECT isCompleted FROM reminders WHERE id = 200"))
        assertEquals("Tony", string(db, "SELECT factValue FROM memory_facts WHERE id = 300"))
        assertEquals("Legacy Voice", string(db, "SELECT name FROM voice_profiles WHERE voiceId = 'legacy-voice'"))
        assertEquals(1, int(db, "SELECT isCustom FROM voice_profiles WHERE voiceId = 'legacy-voice'"))
    }

    private fun assertTypedMemoryDefaults(db: SupportSQLiteDatabase) {
        db.query(
            "SELECT source, confidence, expiresAt, project, approved " +
                "FROM memory_facts WHERE id = 300"
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("manual", cursor.getString(0))
            assertEquals(1.0, cursor.getDouble(1), 0.0001)
            assertTrue(cursor.isNull(2))
            assertEquals("", cursor.getString(3))
            assertEquals(1, cursor.getInt(4))
            assertFalse(cursor.moveToNext())
        }
    }

    private fun assertTypedMemoryValues(db: SupportSQLiteDatabase) {
        db.query(
            "SELECT source, confidence, expiresAt, project, approved " +
                "FROM memory_facts WHERE id = 300"
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("imported", cursor.getString(0))
            assertEquals(0.75, cursor.getDouble(1), 0.0001)
            assertEquals(999999L, cursor.getLong(2))
            assertEquals("apollo", cursor.getString(3))
            assertEquals(0, cursor.getInt(4))
            assertFalse(cursor.moveToNext())
        }
    }

    private fun assertV3SkillSchema(db: SupportSQLiteDatabase) {
        val tables = tableNames(db)
        assertTrue("skills table missing", tables.contains("skills"))
        assertTrue("skill_executions table missing", tables.contains("skill_executions"))
        assertEquals(0L, count(db, "skills"))
        assertEquals(0L, count(db, "skill_executions"))

        assertEquals(
            listOf(
                "id", "name", "description", "version", "author", "license", "sourceUrl",
                "sourceCommit", "permissions", "tools", "dependencies", "minAppVersion",
                "installPath", "manifestSha256", "enabled", "installedAt", "updatedAt"
            ),
            columns(db, "skills")
        )
        assertEquals(
            listOf("id", "skillId", "outcome", "detail", "createdAt"),
            columns(db, "skill_executions")
        )

        db.query("PRAGMA index_list(`skill_executions`)").use { cursor ->
            var found = false
            while (cursor.moveToNext()) {
                if (cursor.getString(cursor.getColumnIndexOrThrow("name")) ==
                    "index_skill_executions_skillId"
                ) {
                    found = true
                    assertEquals(0, cursor.getInt(cursor.getColumnIndexOrThrow("unique")))
                }
            }
            assertTrue("skillId index missing", found)
        }
        db.query("PRAGMA index_info(`index_skill_executions_skillId`)").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("skillId", cursor.getString(cursor.getColumnIndexOrThrow("name")))
            assertFalse(cursor.moveToNext())
        }
        db.query("PRAGMA foreign_key_list(`skill_executions`)").use { cursor ->
            assertFalse("skill_executions must have no foreign keys", cursor.moveToFirst())
        }
    }

    private fun insertSkillAndAudit(db: SupportSQLiteDatabase) {
        db.execSQL(
            "INSERT INTO skills " +
                "(id, name, description, version, author, license, sourceUrl, sourceCommit, " +
                "permissions, tools, dependencies, minAppVersion, installPath, manifestSha256, " +
                "enabled, installedAt, updatedAt) VALUES " +
                "('skill-a', 'Alpha', 'Migrated schema Skill', '1.0.0', 'Tester', 'Apache-2.0', " +
                "'https://example.test/skill-a', 'abc123', '[]', '[]', '[]', NULL, " +
                "'/tmp/skill-a', 'hash-a', 1, 6000, 6000)"
        )
        db.execSQL(
            "INSERT INTO skill_executions (skillId, outcome, detail, createdAt) " +
                "VALUES ('skill-a', 'success', 'inserted after migration', 6100)"
        )
        assertEquals("Alpha", string(db, "SELECT name FROM skills WHERE id = 'skill-a'"))
        assertEquals(1L, count(db, "skill_executions"))
    }

    private fun userVersion(db: SupportSQLiteDatabase): Long =
        db.query("PRAGMA user_version").use { cursor ->
            assertTrue(cursor.moveToFirst())
            cursor.getLong(0)
        }

    private fun tableNames(db: SupportSQLiteDatabase): Set<String> =
        db.query("SELECT name FROM sqlite_master WHERE type = 'table'").use { cursor ->
            buildSet {
                while (cursor.moveToNext()) add(cursor.getString(0))
            }
        }

    private fun columns(db: SupportSQLiteDatabase, table: String): List<String> =
        db.query("PRAGMA table_info(`$table`)").use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(cursor.getString(cursor.getColumnIndexOrThrow("name")))
                }
            }
        }

    private fun count(db: SupportSQLiteDatabase, table: String): Long =
        db.query("SELECT COUNT(*) FROM `$table`").use { cursor ->
            assertTrue(cursor.moveToFirst())
            cursor.getLong(0)
        }

    private fun string(db: SupportSQLiteDatabase, sql: String): String? =
        db.query(sql).use { cursor ->
            assertTrue("query returned no rows: $sql", cursor.moveToFirst())
            if (cursor.isNull(0)) null else cursor.getString(0)
        }

    private fun int(db: SupportSQLiteDatabase, sql: String): Int =
        db.query(sql).use { cursor ->
            assertTrue("query returned no rows: $sql", cursor.moveToFirst())
            cursor.getInt(0)
        }
}
