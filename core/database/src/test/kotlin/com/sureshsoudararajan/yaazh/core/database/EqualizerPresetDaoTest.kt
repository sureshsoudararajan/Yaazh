package com.sureshsoudararajan.yaazh.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.sureshsoudararajan.yaazh.core.database.entity.EqualizerPresetEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class EqualizerPresetDaoTest {

    private lateinit var db: YaazhDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, YaazhDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `saveCustomPresetSafely never overwrites built-in preset even with case difference`() = runTest {
        val dao = db.equalizerPresetDao()
        dao.insertAllIgnore(
            listOf(
                EqualizerPresetEntity(
                    name = "Rock",
                    bandLevelsJson = "[300,100,-100,200,300]",
                    isBuiltIn = true,
                ),
            ),
        )

        val blocked = dao.saveCustomPresetSafely(
            EqualizerPresetEntity(
                name = "rock",
                bandLevelsJson = "[0,0,0,0,0]",
                isBuiltIn = false,
            ),
        )
        assertEquals(-1L, blocked)

        val allAfterBlocked = dao.observePresets().first()
        assertEquals(1, allAfterBlocked.size)
        assertTrue(allAfterBlocked.single().isBuiltIn)
        assertEquals("[300,100,-100,200,300]", allAfterBlocked.single().bandLevelsJson)

        val customId = dao.saveCustomPresetSafely(
            EqualizerPresetEntity(
                name = "Late Night",
                bandLevelsJson = "[100,50,0,-50,-100]",
                isBuiltIn = false,
            ),
        )
        assertTrue(customId > 0L)

        // Updating custom preset with case-variant keeps ID and updates bands safely
        val updatedId = dao.saveCustomPresetSafely(
            EqualizerPresetEntity(
                name = "late night",
                bandLevelsJson = "[200,100,0,0,0]",
                isBuiltIn = false,
            ),
        )
        assertEquals(customId, updatedId)
        assertEquals("[200,100,0,0,0]", dao.getById(customId)?.bandLevelsJson)
        assertEquals(0, dao.renameCustomPreset(allAfterBlocked.single().id, "Renamed"))
        assertEquals(0, dao.deleteCustomPreset(allAfterBlocked.single().id))
    }
}
