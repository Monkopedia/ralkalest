package com.monkopedia.ralkalest

/** What the browser is for. */
enum class Use { AI, ALL }

/** How the person hears of a tab that waits for them. */
enum class Tell { NOTIFY, SHOW }

/**
 * Where someone is in the onboarding. Only questions whose every answer does something are in it, so the ones
 * on the AI's tabs and logins come once those can be chosen.
 *
 * [editing] is going back from the end to change one answer, and [later] is connecting the AI another time.
 */
data class Onboarding(
    val step: Step = Step.WELCOME, val use: Use? = null, val tell: Tell? = null,
    val editing: Boolean = false, val later: Boolean = false
) {
    enum class Step { WELCOME, USE, TELL, DENIED, CONNECT, FINISH }

    /** Nothing is chosen in advance, and a question wants an answer. */
    val ready: Boolean get() = when (step) { Step.USE -> use != null; Step.TELL -> tell != null; else -> true }

    fun next(): Onboarding = when {
        !ready -> this
        editing -> copy(step = Step.FINISH, editing = false)
        else -> copy(step = when (step) {
            Step.WELCOME -> Step.USE
            Step.USE -> Step.TELL
            Step.TELL, Step.DENIED -> Step.CONNECT
            Step.CONNECT, Step.FINISH -> Step.FINISH
        })
    }

    /** Android won't let us notify them, so the answer is the other one. */
    fun denied() = copy(step = Step.DENIED, tell = Tell.SHOW)

    fun edit(step: Step) = copy(step = step, editing = true)

    /** Null at the start, where going back leaves the browser. */
    fun back(): Onboarding? = when (step) {
        Step.WELCOME -> null
        Step.DENIED -> copy(step = Step.TELL)
        else -> if (editing) copy(step = Step.FINISH, editing = false) else copy(step = when (step) {
            Step.USE -> Step.WELCOME
            Step.TELL -> Step.USE
            Step.CONNECT -> Step.TELL
            else -> Step.CONNECT
        })
    }

    /** To keep it while the app is away, or killed. */
    fun place() = listOf(step.name, editing, later).joinToString(" ")

    companion object {
        /** [place] is null for someone new. */
        fun at(place: String?, use: Use?, tell: Tell?): Onboarding {
            val parts = place?.split(' ').orEmpty()
            val step = Step.entries.firstOrNull { it.name == parts.getOrNull(0) } ?: Step.WELCOME
            return Onboarding(step, use, tell, parts.getOrNull(1) == "true", parts.getOrNull(2) == "true")
        }
    }
}

/**
 * Starts of the onboarding in a row that never showed anything, [missed], and when the last one was, [at]. The browser
 * opens without it after such a start. One can be bad luck, such as Android stopping the app, so it's tried again a day
 * later. After three, only an update of the app is a reason to.
 */
data class Tries(val missed: Int, val at: Long) {
    fun due(now: Long, updated: Long) = missed == 0 || updated > at || (missed < 3 && now - at !in 0 until DAY)

    /** It counts as missed until it shows. */
    fun next(now: Long, updated: Long) = Tries(if (updated > at) 1 else missed + 1, now)

    private companion object { const val DAY = 24 * 60 * 60 * 1000L }
}
