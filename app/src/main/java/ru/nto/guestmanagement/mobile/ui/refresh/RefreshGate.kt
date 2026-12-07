package ru.nto.guestmanagement.mobile.ui.refresh

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class RefreshGate {
    private var running: Job? = null

    @Synchronized
    fun launch(scope: CoroutineScope, block: suspend () -> Unit): Job? {
        if (running?.isCompleted == false) return null
        val job = scope.launch(start = CoroutineStart.LAZY) { block() }
        running = job
        job.start()
        return job
    }

    @Synchronized
    fun cancel() {
        val job = running
        running = null
        job?.cancel()
    }
}
