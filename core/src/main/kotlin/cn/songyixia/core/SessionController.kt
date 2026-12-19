package cn.songyixia.core

/** Compare version, save snapshot and enqueue in one transaction. Throw on failure. */
fun interface SessionStore {
    fun commit(previousVersion: Int, next: SessionState, event: DomainEvent)
}

/** One writer per session. Client dispatches on its serialized worker, outside the UI thread. */
class SessionController(initial: SessionState, private val clock: Clock, private val store: SessionStore) {
    @Volatile var state: SessionState = initial
        private set

    @Synchronized
    fun dispatch(expectedVersion: Int, action: Action): Transition {
        val step = reduce(state, action, clock.nowMs(), expectedVersion)
        step.event?.let {
            store.commit(state.version, step.state, it)
            state = step.state
        }
        return step
    }
}
