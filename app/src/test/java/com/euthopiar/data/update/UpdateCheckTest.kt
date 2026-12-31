package com.euthopiar.data.update

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpdateCheckTest {
    /** A page that closes at once must not leave "Checking…" behind with its button switched off. */
    @Test fun `a check ends even when the page that asked closes at once`() = runBlocking {
        val manager = AppUpdateManager.getInstance(ApplicationProvider.getApplicationContext<Context>())
        repeat(5) {
            // Keeps the background threads busy, so that the page is gone before the check gets a turn.
            val busy = List(64) { CoroutineScope(Dispatchers.IO).launch { Thread.sleep(300) } }
            CoroutineScope(Dispatchers.Unconfined).launch { manager.checkForUpdates() }.cancel()
            busy.forEach { it.join() }
            assertNotNull("still checking", withTimeoutOrNull(25_000) { manager.updateState.first { it !is UpdateCheckState.Checking } })
        }
    }
}
