package com.jarvisai.assistant.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [
        ConversationEntity::class,
        MessageEntity::class,
        NoteEntity::class,
        ReminderEntity::class,
        MemoryFactEntity::class,
        VoiceProfileEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class JarvisDatabase : RoomDatabase() {
    abstract fun conversationDao(): ConversationDao
    abstract fun noteDao(): NoteDao
    abstract fun reminderDao(): ReminderDao
    abstract fun memoryDao(): MemoryDao
    abstract fun voiceProfileDao(): VoiceProfileDao

    companion object {
        fun build(context: Context): JarvisDatabase {
            lateinit var instance: JarvisDatabase
            instance = Room.databaseBuilder(
                context.applicationContext,
                JarvisDatabase::class.java,
                "jarvis_assistant.db"
            )
                .addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        super.onCreate(db)
                        CoroutineScope(Dispatchers.IO).launch {
                            instance.voiceProfileDao().insertAll(defaultVoiceProfiles())
                        }
                    }
                })
                .build()
            return instance
        }

        fun defaultVoiceProfiles(): List<VoiceProfileEntity> = listOf(
            VoiceProfileEntity(
                voiceId = "21m00Tcm4TlvDq8ikWAM",
                name = "Rachel (Warm Assistant)",
                description = "Balanced, clear conversational tone ideal for daily assistance.",
                stability = 0.55f,
                similarityBoost = 0.78f,
                style = 0.20f,
                isCustom = false
            ),
            VoiceProfileEntity(
                voiceId = "onwK4e9ZLuTAKqWW03F9",
                name = "Daniel (JARVIS Butler)",
                description = "Crisp British narrator timbre inspired by classic AI butlers.",
                stability = 0.62f,
                similarityBoost = 0.80f,
                style = 0.15f,
                isCustom = false
            ),
            VoiceProfileEntity(
                voiceId = "pNInz6obpgDQGcFmaJgB",
                name = "Adam (Deep Tactical)",
                description = "Authoritative, resonant voice suited for alerts and briefings.",
                stability = 0.58f,
                similarityBoost = 0.75f,
                style = 0.25f,
                isCustom = false
            ),
            VoiceProfileEntity(
                voiceId = "EXAVITQu4vr4xnSDxMaL",
                name = "Bella (Multilingual Soft)",
                description = "Expressive multilingual vocal profile using ElevenLabs Multilingual v2.",
                stability = 0.48f,
                similarityBoost = 0.76f,
                style = 0.35f,
                isCustom = false
            )
        )
    }
}
