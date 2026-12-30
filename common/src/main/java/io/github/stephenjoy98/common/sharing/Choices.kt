package io.github.stephenjoy98.common.sharing

/** What was chosen for a setting, and when (ms). A setting nobody has touched has no choice: a default never counts as one. */
data class Choice(val value: String, val at: Long)

/** Who wins when several apps have a choice for the same setting. Pure, so it can be tested without Android. */
object Choices {
    /** Later than this from now is a mistake, or meant to win for good. */
    private const val TOO_FAR_AHEAD_MS = 365L * 24 * 60 * 60 * 1000

    /** The choices of [others] this app can use: values it [knows], chosen at a believable time. */
    fun usable(others: List<Choice>, now: Long, knows: (String) -> Boolean): List<Choice> =
        others.filter { it.at in 1..now + TOO_FAR_AHEAD_MS && knows(it.value) }

    /** The newest choice of all. Two made at the same moment are settled by their value, so that every app settles on the same one. */
    fun newest(mine: Choice?, others: List<Choice>): Choice? = (others + listOfNotNull(mine)).maxWithOrNull(ORDER)

    /** For an app that starts sharing again: what the others have goes first, also when its own choice is newer. */
    fun joining(mine: Choice?, others: List<Choice>): Choice? = others.maxWithOrNull(ORDER) ?: mine

    /** When a choice made now counts from: always after the one it replaces, also when a clock was wrong or was put back. */
    fun timeFor(now: Long, replaces: Choice?): Long = maxOf(now, (replaces?.at ?: 0) + 1)

    private val ORDER = compareBy<Choice>({ it.at }, { it.value })
}
