package com.netscope.watcher.data.db

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Serializes Room write transactions with exclusive database maintenance.
 *
 * Accounting transactions are already serialized by the engine mutex, and
 * sharing this gate with backup/restore additionally guarantees that no
 * transaction can still be using Room when a restore closes the database
 * singleton. A backup briefly pauses accounting transactions while it takes a
 * consistent snapshot. Both paths are cancellable only while waiting for the
 * gate; once inside, safe transactions and restore complete before releasing it.
 */
object DatabaseTransactionGate {
    private val mutex = Mutex()

    suspend fun <T> withTransaction(block: suspend () -> T): T = mutex.withLock { block() }

    suspend fun <T> withExclusive(block: suspend () -> T): T = mutex.withLock { block() }
}
