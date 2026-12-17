package com.netscope.watcher.data.db

import androidx.room.withTransaction
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Runs a Room suspending transaction to completion even if the caller is
 * cancelled while the transaction is in flight.
 *
 * Room 2.7.x can fail with "Cannot perform this operation because there is no
 * current transaction" when a suspending transaction coroutine is cancelled
 * mid-flight. Accounting transactions here are short, so shielding them from
 * cancellation is cheap and keeps Room's transaction queue healthy when a
 * service, worker, or ViewModel scope is torn down.
 */
suspend fun <R> NetScopeDatabase.withSafeTransaction(block: suspend () -> R): R =
    DatabaseTransactionGate.withTransaction {
        withContext(NonCancellable) {
            this@withSafeTransaction.withTransaction(block)
        }
    }
