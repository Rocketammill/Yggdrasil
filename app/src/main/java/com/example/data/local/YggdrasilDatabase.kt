package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        NotebookEntity::class,
        SourceEntity::class,
        SourcePageEntity::class,
        ChatMessageEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class YggdrasilDatabase : RoomDatabase() {
    abstract fun notebookDao(): NotebookDao
    abstract fun sourceDao(): SourceDao
    abstract fun chatDao(): ChatDao

    companion object {
        @Volatile
        private var INSTANCE: YggdrasilDatabase? = null

        fun getInstance(context: Context): YggdrasilDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    YggdrasilDatabase::class.java,
                    "yggdrasil.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
    }
}
