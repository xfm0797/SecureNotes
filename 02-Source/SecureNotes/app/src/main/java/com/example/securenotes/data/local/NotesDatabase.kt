package com.example.securenotes.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import net.sqlcipher.database.SQLiteDatabase
import net.sqlcipher.database.SupportFactory

@Database(
    entities = [NoteEntity::class],
    version = 1,
    // P0-6：导出 schema 到版本控制目录，Room 会在结构变更未写 Migration 时给出编译期告警。
    exportSchema = true
)
abstract class NotesDatabase : RoomDatabase() {

    abstract fun noteDao(): NoteDao

    companion object {
        fun build(context: Context, passphrase: ByteArray): NotesDatabase {
            // SQLCipher native 库必须先加载
            SQLiteDatabase.loadLibs(context)
            return Room.databaseBuilder(context, NotesDatabase::class.java, "secure_notes.db")
                .openHelperFactory(SupportFactory(passphrase))
                .build()
        }
    }
}
