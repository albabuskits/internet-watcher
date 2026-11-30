package com.netscope.watcher.data.repository

import com.netscope.watcher.domain.model.FeasibilityStatus
import com.netscope.watcher.domain.repository.DiagnosticRepository
import com.netscope.watcher.engine.collector.Phase1FeasibilityProbe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DiagnosticRepositoryImpl @Inject constructor(
    private val probe: Phase1FeasibilityProbe
) : DiagnosticRepository {
    override suspend fun runFeasibilityProbe(): FeasibilityStatus = withContext(Dispatchers.IO) {
        probe.runProbe()
    }
}
