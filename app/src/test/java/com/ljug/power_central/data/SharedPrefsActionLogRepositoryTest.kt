package com.ljug.power_central.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class)
class SharedPrefsActionLogRepositoryTest {

    private lateinit var context: Context
    private lateinit var repository: SharedPrefsActionLogRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        repository = SharedPrefsActionLogRepository(context, maxEntries = 5)
        repository.clearLogs()
    }

    @Test
    fun logAction_addsEntriesMostRecentFirst() {
        repository.logAction("Action 1", "Reason 1")
        repository.logAction("Action 2", "Reason 2")

        val logs = repository.getLogs()
        assertEquals(2, logs.size)
        assertEquals("Action 2", logs[0].action)
        assertEquals("Reason 2", logs[0].reason)
        assertEquals("Action 1", logs[1].action)
        assertEquals("Reason 1", logs[1].reason)
    }

    @Test
    fun logAction_capsAtMaxEntries() {
        for (i in 1..10) {
            repository.logAction("Action $i", "Reason $i")
        }

        val logs = repository.getLogs()
        assertEquals(5, logs.size)
        assertEquals("Action 10", logs[0].action)
        assertEquals("Action 6", logs[4].action)
    }

    @Test
    fun clearLogs_emptiesRepository() {
        repository.logAction("Action", "Reason")
        assertEquals(1, repository.getLogs().size)

        repository.clearLogs()
        assertTrue(repository.getLogs().isEmpty())
    }
}
