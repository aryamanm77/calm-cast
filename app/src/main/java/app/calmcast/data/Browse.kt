package app.calmcast.data

import androidx.sqlite.db.SimpleSQLiteQuery

val categories =
    listOf(
        "Everyday English",
        "English Conversations",
        "Slow English",
        "British English",
        "American English",
        "Australian English",
        "Indian English",
        "Technology",
        "Science",
        "History",
        "Storytelling",
        "Culture",
        "Personal Development",
        "Nature",
        "Philosophy",
        "Interviews",
        "Documentaries",
        "General Knowledge",
        "Relaxing Conversations",
    )
val accents = listOf("British", "American", "Australian", "Indian")
val levels = listOf("Beginner", "Intermediate", "Advanced")
val speeds = listOf("0.65", "0.75", "0.85", "0.90", "1.0", "1.10", "1.25", "1.50", "2.0")
val sessions = listOf("5", "8", "10", "15", "20", "30", "Unlimited")

data class Filter(
    val text: String = "",
    val show: String = "",
    val sort: String = "Newest",
    val year: String = "",
    val topic: String = "",
    val level: String = "",
    val accent: String = "",
    val pace: String = "",
    val duration: String = "",
    val subtitles: Boolean = false,
    val shelf: String = "",
    val collection: String = "",
    val page: Int = 0,
    val size: Int = 40,
)

fun tokens(query: String) =
    Regex("[\\p{L}\\p{N}]+").findAll(query).take(12).map { it.value + "*" }.joinToString(" ")

fun Filter.sql(pref: Map<String, String> = emptyMap()): SimpleSQLiteQuery {
    val args = mutableListOf<Any>()
    val filters = mutableListOf("1")
    fun where(sql: String, vararg values: Any) {
        filters.add(sql)
        args.addAll(values)
    }
    val match = tokens(text)
    if (match.isNotEmpty())
        where(
            """(e.rowid IN (SELECT rowid FROM EpisodeIndex WHERE EpisodeIndex MATCH ?) OR e.id IN (SELECT id FROM TranscriptSegment WHERE rowid IN (SELECT rowid FROM LineIndex WHERE LineIndex MATCH ?)))""",
            match,
            match,
        )
    if (show != "") where("e.showId=?", show)
    if (year != "") where("strftime('%Y',e.published/1000,'unixepoch')=?", year)
    if (topic != "")
        where(
            "(instr(lower(topics),lower(?))>0 OR instr(lower(title||' '||description),lower(?))>0)",
            topic,
            topic,
        )
    if (level != "") where("level=?", level)
    if (accent != "")
        where("(accent=? OR instr(lower(topics||' '||description),lower(?))>0)", accent, accent)
    if (pace != "") where("pace=?", pace)
    when (duration) {
        "Under 10 min" -> where("duration BETWEEN 1 AND 599999")
        "10–30 min" -> where("duration BETWEEN 600000 AND 1800000")
        "Over 30 min" -> where("duration>1800000")
    }
    val captions = "(captions<>'' OR e.id IN (SELECT id FROM Transcript))"
    if (subtitles) where(captions)
    if (collection != "")
        where("e.id IN (SELECT id FROM CollectionEpisode WHERE name=?)", collection)
    var order =
        when (sort) {
            "Oldest" -> "(published=0),published"
            "Shortest" -> "(duration=0),duration"
            "Longest" -> "duration DESC"
            else -> "published DESC"
        }
    when (shelf) {
        "Continue listening",
        "Recently played",
        "Completed" -> {
            val status =
                when (shelf) {
                    "Completed" -> "WHERE completed"
                    "Continue listening" -> "WHERE completed=0 AND position>0"
                    else -> ""
                }
            where("e.id IN (SELECT id FROM PlaybackProgress $status)")
            order = "(SELECT touched FROM PlaybackProgress WHERE id=e.id) DESC"
        }
        "Favourite episodes" -> {
            where("e.id IN (SELECT id FROM Favourite)")
            order = "(SELECT saved FROM Favourite WHERE id=e.id) DESC"
        }
        "Queue" -> {
            where("e.id IN (SELECT id FROM PlaybackQueue)")
            order = "(SELECT rank FROM PlaybackQueue WHERE id=e.id)"
        }
        "Downloads" -> where("e.id IN (SELECT id FROM Download)")
        "Saved transcripts" -> where("e.id IN (SELECT id FROM Transcript)")
        "Something new" ->
            where(
                "e.id NOT IN (SELECT id FROM PlaybackProgress) AND e.showId NOT IN (SELECT showId FROM Subscription)"
            )
        "Relaxed listening" -> where("(duration BETWEEN 1 AND 720000 OR pace='Slow')")
        "For you" -> {
            where(
                "e.id NOT IN (SELECT id FROM Feedback WHERE `like`=0) AND e.id NOT IN (SELECT id FROM PlaybackProgress WHERE completed)"
            )
            if (pref["Personalization"] != "Off") {
                val weights =
                    mutableListOf(
                        "4*(showId IN (SELECT showId FROM Subscription))",
                        "5*(showId IN (SELECT showId FROM Feedback WHERE `like`))",
                        "2*(showId IN (SELECT showId FROM Episode WHERE id IN (SELECT id FROM Favourite)))",
                        "(showId IN (SELECT showId FROM Episode WHERE id IN (SELECT id FROM PlaybackProgress)))",
                    )
                fun weight(check: String, value: String?, points: Int) {
                    if (!value.isNullOrBlank() && value != "Any") {
                        weights += "$points*($check)"
                        args += value
                    }
                }
                pref["Topics"]?.split("|")?.forEach {
                    weight("instr(lower(topics),lower(?))>0", it, 3)
                }
                weight("accent=?", pref["Accent"], 2)
                weight("level=?", pref["Level"], 2)
                if (pref["Prefer shorter episodes"] == "On")
                    weights += "4*(duration BETWEEN 1 AND 900000)"
                if (pref["Prefer slower speech"] == "On") weights += "4*(pace='Slow')"
                if (pref["Prefer subtitles"] == "On") weights += "4*$captions"
                order = "(" + weights.joinToString("+") + ") DESC,published DESC"
            }
        }
    }
    return SimpleSQLiteQuery(
        "SELECT e.* FROM Episode e WHERE " +
            filters.joinToString(" AND ") +
            " ORDER BY $order,e.id LIMIT ? OFFSET ?",
        (args + listOf(size, page * size)).toTypedArray(),
    )
}

fun reason(e: Episode, settings: Map<String, String>, following: Boolean) =
    when {
        settings["Personalization"] == "Off" -> "Recently published"
        following -> "Because you follow " + e.show
        settings["Prefer subtitles"] == "On" && e.captions.isNotEmpty() ->
            "Timed text offered by the publisher"
        settings["Prefer shorter episodes"] == "On" && e.duration in 1..900000 -> "A shorter listen"
        settings["Topics"]?.split("|")?.any { it.isNotBlank() && e.topics.contains(it, true) } ==
            true -> "Matches your favourite topics"
        settings["Accent"] == e.accent -> "Matches your accent preference"
        settings["Level"] == e.level -> "Matches your level • estimate"
        else -> "From your listening catalogue"
    }
