package cn.songyixia.core

/** Synthetic fixture. Production sessions must provide their own IDs, route and clock. */
object Demo {
    const val START_MS = 1797646800000L
    val start = SessionState("demo-01", Scene.CLASS_BREAK, START_MS,
        BudgetPolicy.before(START_MS + 600000, 120), RouteCosts(160, 190, 50, 250), reserveSec = 120)
    val script = listOf(
        0 to Action.Walk, 160 to Action.Arrive(Point.COURT), 220 to Action.WaitHere,
        220 to Action.Return, 410 to Action.Home, 410 to Action.StartRest(60), 470 to Action.End
    )
    val steps = buildList<Transition> {
        var state = start
        for ((sec, action) in script) {
            val step = reduce(state, action, START_MS + sec * 1000L)
            check(step.accepted) { "Rejected fixture action: $action" }
            add(step)
            state = step.state
        }
    }
    val states = listOf(start) + steps.map { it.state }
}
