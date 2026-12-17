package com.netscope.watcher.data.db

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.netscope.watcher.data.db.entity.NetworkEntity
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Regression coverage for the production crash:
 * "Cannot perform this operation because there is no current transaction."
 * Room's suspending transaction can throw that when its caller is cancelled
 * mid-flight, so [withSafeTransaction] shields the transaction from
 * cancellation until it has committed and released its connection.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class SafeTransactionTest {

    private lateinit var db: NetScopeDatabase

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        db = Room.inMemoryDatabaseBuilder(context, NetScopeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun network(identity: String) = NetworkEntity(
        networkName = identity,
        rawSsid = identity,
        networkType = "WIFI",
        stableIdentity = identity,
        firstSeen = 1L,
        lastSeen = 1L
    )

    @Test
    fun `cancelling the caller does not abort an in-flight safe transaction`() = runTest {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()

        val job = launch(Dispatchers.Default) {
            db.withSafeTransaction {
                db.networkDao().insertNetwork(network("first"))
                entered.complete(Unit)
                release.await()
                db.networkDao().insertNetwork(network("second"))
            }
        }

        entered.await()
        job.cancel()
        release.complete(Unit)
        job.join()

        assertTrue(job.isCancelled)
        assertNotNull(db.networkDao().getByStableIdentity("first"))
        assertNotNull(db.networkDao().getByStableIdentity("second"))

        // The database must still accept transactions after that cancellation.
        db.withSafeTransaction {
            db.networkDao().insertNetwork(network("third"))
        }
        assertNotNull(db.networkDao().getByStableIdentity("third"))
    }
}
