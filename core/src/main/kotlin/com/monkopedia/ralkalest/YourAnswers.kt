package com.monkopedia.ralkalest

/**
 * One line of "You and your AI" in settings: a question from the onboarding, and the person's answer. The names of the
 * questions and answers are the ones the onboarding saves, and [chosen] is null for someone who hasn't answered.
 */
data class Question(
    val name: String, val line: String, val asks: String, val under: String?, val answers: List<Answer>, val chosen: String?,
    /** What Android won't let us do about it. */
    val blocked: Boolean = false
) {
    /** What the line says below its name. */
    val now: String get() = when {
        blocked && chosen == NOTIFY -> "Notifications are off"
        else -> answers.firstOrNull { it.name == chosen }?.title ?: "Not chosen yet"
    }

    companion object {
        const val USE = "use"
        const val TELL = "tell"
        const val NOTIFY = "NOTIFY"
    }
}

data class Answer(val name: String, val title: String, val says: String)

/**
 * The questions whose every answer does something. The ones on the AI's tabs and logins come once those can be chosen.
 * [blocked] is when the person wants a notification, and Android won't let us send one.
 */
fun yourAnswers(use: String?, tell: String?, blocked: Boolean): List<Question> = listOf(
    Question(Question.USE, "Used for", "What will you use Ralkalest for?", null, listOf(
        Answer("AI", "Just AI control", "Your AI works here. You step in when it needs you."),
        Answer("ALL", "All my browsing", "It's your everyday browser, with your AI in it too.")
    ), use),
    Question(Question.TELL, "When a tab is waiting", "Tell you when a tab is waiting?", "Sometimes your AI needs you, for a sign-in or a choice.", listOf(
        Answer(Question.NOTIFY, "Send a notification", "It says what's needed. Tap it to go to the tab."),
        Answer("SHOW", "Just show it in Ralkalest", "You'll see it the next time you open the app.")
    ), tell, blocked)
)
