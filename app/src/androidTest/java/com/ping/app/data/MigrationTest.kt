package com.ping.app.data

import androidx.room3.testing.MigrationTestHelper
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ping.app.data.local.AppDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Needs the exported 1.json, 2.json and 3.json schemas packaged as androidTest assets. */
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @get:Rule
    val helper =
        MigrationTestHelper(
            instrumentation = instrumentation,
            // The driver opens the file directly, so a fresh install's missing databases/ dir must exist first.
            file = instrumentation.targetContext.getDatabasePath("migration-test.db").apply { parentFile?.mkdirs() },
            driver = AndroidSQLiteDriver(),
            databaseClass = AppDatabase::class,
        )

    /** The rule reuses one file path, so an earlier test's migrated database would otherwise be opened again. */
    @Before
    fun deleteLeftoverDatabase() {
        instrumentation.targetContext.deleteDatabase("migration-test.db")
    }

    @Test
    fun contactFromVersionOneSurvivesToLatestWithEmptyMemo() =
        runBlocking {
            helper.createDatabase(1).use { db ->
                db.execSQL(
                    "INSERT INTO contacts (id, displayName, phone, email, social, note, receivedAt, isFavorite) " +
                        "VALUES ('c1', 'Ada', '555', 'ada@x.io', '', 'hi', 10, 1)",
                )
            }
            val db = helper.runMigrationsAndValidate(3, listOf(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3))
            db.use {
                it.prepare("SELECT displayName, isFavorite, memo FROM contacts WHERE id = 'c1'").use { row ->
                    assertTrue(row.step())
                    assertEquals("Ada", row.getText(0))
                    assertEquals(1L, row.getLong(1))
                    assertEquals("", row.getText(2))
                }
            }
        }

    /** Step by step, with rows at each hop: a row must not be lost or reset by either migration. */
    @Test
    fun rowsSurviveOneToTwoAndTwoToThree() =
        runBlocking {
            helper.createDatabase(1).use { db ->
                db.execSQL(
                    "INSERT INTO contacts (id, displayName, phone, email, social, note, receivedAt, isFavorite) " +
                        "VALUES ('c1', 'Ada', '555', 'ada@x.io', '', 'hi', 10, 1)",
                )
                db.execSQL(
                    "INSERT INTO contacts (id, displayName, phone, email, social, note, receivedAt, isFavorite) " +
                        "VALUES ('c2', 'Grace', '556', 'grace@x.io', '', 'yo', 20, 0)",
                )
            }

            helper.runMigrationsAndValidate(2, listOf(AppDatabase.MIGRATION_1_2)).use { db ->
                db.prepare("SELECT id, displayName, note, memo FROM contacts ORDER BY id").use { row ->
                    assertTrue(row.step())
                    assertEquals("c1", row.getText(0))
                    assertEquals("Ada", row.getText(1))
                    assertEquals("hi", row.getText(2))
                    assertEquals("", row.getText(3))
                    assertTrue(row.step())
                    assertEquals("c2", row.getText(0))
                    assertEquals("Grace", row.getText(1))
                    assertEquals("", row.getText(3))
                    assertFalse("no third row", row.step())
                }
            }

            helper.runMigrationsAndValidate(3, listOf(AppDatabase.MIGRATION_2_3)).use { db ->
                db.prepare("SELECT id, displayName, note, memo FROM contacts ORDER BY id").use { row ->
                    assertTrue(row.step())
                    assertEquals("c1", row.getText(0))
                    assertEquals("hi", row.getText(2))
                    assertEquals("", row.getText(3))
                    assertTrue(row.step())
                    assertEquals("c2", row.getText(0))
                    assertFalse("both contacts still there, no extras", row.step())
                }
                // 2→3 only adds the roll-call tables; they must arrive empty, not populated by guesswork.
                for (table in listOf("students", "roll_sessions", "attendance")) {
                    db.prepare("SELECT COUNT(*) FROM $table").use { row ->
                        assertTrue(row.step())
                        assertEquals("rows in $table", 0L, row.getLong(0))
                    }
                }
            }
        }
}
