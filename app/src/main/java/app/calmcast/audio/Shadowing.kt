package app.calmcast.audio

enum class PracticeMode(val title: String) {
    Listening("Listening"),
    Guided("Guided Shadowing"),
    Echo("Listen and Repeat"),
    Together("Simultaneous Shadowing"),
    Slow("Slow Pronunciation"),
    Natural("Natural Conversation"),
    Fluent("Fluent Speaking"),
    Phrase("Phrase Only"),
    Sentence("Example Sentence Only"),
    Continuous("Continuous Hands-Free Practice"),
}

enum class Stage {
    Intro,
    Phrase,
    Gap,
    Sentence,
    Cue,
    Response,
}

data class Coaching(
    val mode: PracticeMode = PracticeMode.Listening,
    val selected: List<Int> = listOf(0, 1, 2),
    val cues: Boolean = true,
    val response: String = "Automatic",
    val custom: Int = 6,
    val pace: Float? = null,
) {
    val enabled
        get() = mode != PracticeMode.Listening

    val rounds
        get() =
            when (mode) {
                PracticeMode.Guided,
                PracticeMode.Continuous -> selected.ifEmpty { listOf(1) }
                PracticeMode.Slow -> listOf(0)
                PracticeMode.Fluent -> listOf(2)
                else -> listOf(1)
            }

    val respondAfterPair: Boolean
        get() = mode == PracticeMode.Guided || mode == PracticeMode.Continuous

    val allowsResponse: Boolean
        get() = enabled && mode != PracticeMode.Together

    fun speed(round: Int) = pace ?: listOf(.75f, 1f, 1.1f)[round]

    fun first(round: Int): Stage =
        when {
            cues && enabled -> Stage.Intro
            else -> content(round)
        }

    fun content(round: Int) =
        if (
            mode == PracticeMode.Sentence ||
                (round != rounds.first() &&
                    mode in listOf(PracticeMode.Guided, PracticeMode.Continuous))
        )
            Stage.Sentence
        else Stage.Phrase

    fun introduction(round: Int) =
        when {
            mode == PracticeMode.Together -> "Speak along with me."
            round != rounds.first() && round == 1 -> "Once again, naturally."
            round != rounds.first() -> "One more time, with confidence."
            mode == PracticeMode.Sentence -> "Listen to the sentence."
            else -> "Let’s try this phrase."
        }

    fun interval(duration: Long): Long =
        when (response) {
            "Manual continue" -> -1
            "Custom" -> custom.coerceIn(1, 120) * 1000L
            "Automatic" -> (duration * 5 / 4 + 1200).coerceIn(3000L, 115000L)
            else -> (response.toLongOrNull() ?: 5).coerceIn(1L, 120L) * 1000
        }

    companion object {
        fun from(p: Map<String, String>): Coaching {
            val rounds = (0..2).filter { p["Round $it"] != "Off" }
            return Coaching(
                PracticeMode.entries.find { it.title == p["Practice mode"] }
                    ?: if ((p[READ_FORMAT] ?: PHRASE_STATEMENT) == PHRASE_STATEMENT) PracticeMode.Guided
                    else PracticeMode.Listening,
                rounds,
                p["Spoken guidance"] != "Off",
                p["Response time"] ?: "Automatic",
                p["Custom seconds"]?.toIntOrNull() ?: 6,
                p["Practice speed"]?.toFloatOrNull(),
            )
        }
    }
}

val roundNames = listOf("Slow and clear", "Natural conversation", "Fluent and confident")
