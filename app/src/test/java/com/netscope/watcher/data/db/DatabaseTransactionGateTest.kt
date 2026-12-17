package com.netscope.watcher.data.db

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

class DatabaseTransactionGateTest {

    @Test
    fun `exclusive maintenance waits for an in-flight transaction`() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val order = mutableListOf<String>()

        val transaction = launch(Dispatchers.Default) {
            DatabaseTransactionGate.withTransaction {
                order += "transaction-start"
                entered.complete(Unit)
                release.await()
                order += "transaction-end"
            }
        }
        entered.await()

        val exclusiveEntered = CompletableDeferred<Unit>()
        val exclusive = launch(Dispatchers.Default) {
            DatabaseTransactionGate.withExclusive {
                order += "exclusive"
                exclusiveEntered.complete(Unit)
            }
        }

        // Exclusive work must not start while the transaction still holds the gate.
        assertNull(withTimeoutOrNull(200) { exclusiveEntered.await() })
        assertEquals(listOf("transaction-start"), order)

        release.complete(Unit)
        transaction.join()
        withTimeout(2_000) { exclusiveEntered.await() }
        exclusive.join()

        assertEquals(listOf("transaction-start", "transaction-end", "exclusive"), order)
    }

    @Test
    fun `transactions wait for exclusive maintenance to finish`() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val order = mutableListOf<String>()

        val exclusive = launch(Dispatchers.Default) {
            DatabaseTransactionGate.withExclusive {
                order += "exclusive-start"
                entered.complete(Unit)
                release.await()
                order += "exclusive-end"
            }
        }
        entered.await()

        val txEntered = CompletableDeferred<Unit>()
        val transaction = launch(Dispatchers.Default) {
            DatabaseTransactionGate.withTransaction {
                order += "transaction"
                txEntered.complete(Unit)
            }
        }

        assertNull(withTimeoutOrNull(200) { txEntered.await() })
        release.complete(Unit)
        withTimeout(2_000) { txEntered.await() }
        exclusive.join()
        transaction.join()

        assertEquals(listOf("exclusive-start", "exclusive-end", "transaction"), order)
    }

    @Test
    fun `gate is released when a transaction throws`() = runBlocking {
        try {
            DatabaseTransactionGate.withTransaction<Unit> {
                throw IllegalStateException("boom")
            }
            fail("Expected IllegalStateException")
        } catch (_: IllegalStateException) {
            // expected
        }

        val result = withTimeout(1_000) {
            DatabaseTransactionGate.withExclusive { "still usable" }
        }
        assertEquals("still usable", result)
    }

    @Test
    fun `waiting work can be cancelled without leaking the gate`() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val holder = launch(Dispatchers.Default) {
            DatabaseTransactionGate.withExclusive {
                entered.complete(Unit)
                release.await()
            }
        }
        entered.await()

        val waiterEntered = AtomicBoolean(false)
        val waiter = launch(Dispatchers.Default) {
            DatabaseTransactionGate.withTransaction {
                waiterEntered.set(true)
            }
        }
        delay(50)
        assertFalse(waiterEntered.get())
        waiter.cancelAndJoin()
        assertFalse(waiterEntered.get())

        release.complete(Unit)
        holder.join()

        val value = withTimeout(1_000) {
            DatabaseTransactionGate.withTransaction { 7 }
        }
        assertEquals(7, value)
    }
}
