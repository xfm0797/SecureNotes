package com.example.securenotes.data.local

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * P0-6：Room 迁移测试骨架。
 *
 * 当前数据库为 version 1，尚无历史迁移。此测试验证两件事：
 * 1. v1 schema 能被正确创建（基线快照已导出到 app/schemas/）；
 * 2. 为后续 v1→v2 预留测试位置——新增 Migration 后须在此追加断言，
 *    否则 Room 会在编译期提示「未测试的迁移」。
 *
 * 说明：MigrationTestHelper 使用框架 SQLite（明文）打开库以单独验证 schema，
 * 与运行时 SQLCipher 加密无关；加密行为由备份/解锁用例另行覆盖。
 */
@RunWith(AndroidJUnit4::class)
class DatabaseMigrationTest {

    private val testDb = "migration-test"

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        NotesDatabase::class.java,
        listOf(), // 后续加入 Migration 对象，例如 listOf(MIGRATION_1_2)
        FrameworkSQLiteOpenHelperFactory()
    )

    @Test
    fun createVersion1Schema() {
        val db = helper.createDatabase(testDb, 1)
        // 基线：确认 notes 表与全部字段存在
        val cursor = db.query("SELECT id, titleCipher, contentCipher, tag, isEncrypted, createdAt, updatedAt FROM notes")
        assertTrue(cursor != null)
        assertTrue(cursor.getColumnIndex("titleCipher") >= 0)
        cursor.close()
        db.close()
    }

    // 后续版本迁移模板（新增字段/表时取消注释并补充断言）：
    // @Test
    // fun migrate1To2() {
    //     helper.createDatabase(testDb, 1).apply {
    //         execSQL("INSERT INTO notes (...) VALUES (...)")
    //         close()
    //     }
    //     val db = helper.runMigrationsAndValidate(testDb, 2, true, MIGRATION_1_2)
    //     db.query("SELECT newColumn FROM notes").use { assertTrue(it.moveToFirst()) }
    //     db.close()
    // }
}
