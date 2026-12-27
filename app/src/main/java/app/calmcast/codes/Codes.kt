package app.calmcast.codes

import app.calmcast.data.*
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.util.Base64

// These verb positions and wire type numbers are part of protocol v1.
internal enum class Kind(val wire: Int) {
    Word(1), Category(2), Verb(3), Practice(4), Show(5), Episode(6), Moment(7), Playlist(8)
}

private val verbs = "make do take have give get put set go come".split(' ')
private val hex = Regex("[0-9a-f]{16}")
private val source = Regex("a[1-9][0-9]{0,14}|i[A-Za-z0-9_][A-Za-z0-9_.-]{0,35}")
private const val PREFIX = "calmcast://code/v1/"

private fun number(id: String): Int {
    val v = verbs.indexOf(id.substringBefore('-'))
    val n = id.substringAfter('-').toInt()
    require(v >= 0 && n in 1..100 && id == wordId(100*v+n))
    return 100*v+n
}

private fun wordId(key: Int): String {
    require(key in 1..1000)
    return verbs[(key-1)/100] + "-" + ((key-1)%100+1).toString().padStart(3,'0')
}

internal class Capacity(message: String) : IllegalArgumentException(message)

internal data class Code(
    val kind: Kind,
    val ids: List<String>,
    val ms: Long = 0,
    val hint: String = "",
) {
    fun packet(): ByteArray {
        val bytes = ByteArrayOutputStream()
        val out = DataOutputStream(bytes)
        require(ids.isNotEmpty() && ids.size <= 1000 && ids.distinct().size == ids.size)
        require(kind == Kind.Moment || ms == 0L)
        require(hint.isEmpty() || (kind in listOf(Kind.Show,Kind.Episode,Kind.Moment) && source.matches(hint)))
        fun digest(id: String) {
            require(hex.matches(id))
            out.writeLong(id.toULong(16).toLong())
        }
        when (kind) {
            Kind.Word,Kind.Category,Kind.Verb -> out.writeShort(number(ids.single()))
            Kind.Practice -> {
                val values = ids.map(::number)
                if (values.size > 3 && values.zipWithNext().all { (a,b) -> b == a+1 }) {
                    out.writeShort(0)
                    out.writeShort(values.first())
                    out.writeShort(values.last())
                } else {
                    if (ids.size > 19) throw Capacity("Choose up to 19 phrases, or share a full verb or category.")
                    values.forEach(out::writeShort)
                }
            }
            Kind.Playlist -> {
                if (ids.size > 4) throw Capacity("A waveform holds up to four episodes. Share a smaller collection or the series.")
                ids.forEach(::digest)
            }
            else -> {
                require(ids.size == if (kind == Kind.Show) 1 else 2)
                ids.forEach(::digest)
                if (kind == Kind.Moment) {
                    require(ms in 0L..0xffffffffL)
                    out.writeInt(ms.toInt())
                }
                out.write(hint.toByteArray(Charsets.US_ASCII))
            }
        }
        return Wave.packet(kind.wire,bytes.toByteArray())
    }

    fun link() = PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(packet())

    companion object {
        fun fromLink(value: String): Code? {
            if (value.length !in 20..80 || !value.startsWith(PREFIX)) return null
            val raw = runCatching { Base64.getUrlDecoder().decode(value.substring(PREFIX.length)) }.getOrNull() ?: return null
            return parse(raw)?.takeIf { it.link() == value }
        }

        fun parse(p: ByteArray): Code? {
            if (!Wave.valid(p)) return null
            return runCatching {
                val kind = Kind.entries.single { it.wire == p[0].toInt()-16 }
                val body = ByteBuffer.wrap(p,2,p.size-6)
                fun digest() = body.long.toULong().toString(16).padStart(16,'0')
                fun key() = body.short.toInt()
                val code = when (kind) {
                    Kind.Word,Kind.Category,Kind.Verb -> Code(kind,listOf(wordId(key())))
                    Kind.Practice -> {
                        val first = key()
                        val keys = if (first == 0) {
                            val a = key()
                            val b = key()
                            require(a in 1..1000 && b in a..1000)
                            (a..b).toList()
                        } else listOf(first) + List(body.remaining()/2) { key() }
                        Code(kind,keys.map(::wordId))
                    }
                    Kind.Playlist -> Code(kind,List(body.remaining()/8) { digest() })
                    else -> {
                        val ids = List(if (kind == Kind.Show) 1 else 2) { digest() }
                        val ms = if (kind == Kind.Moment) body.int.toLong() and 0xffffffffL else 0L
                        val hint = ByteArray(body.remaining()).also { body.get(it) }.toString(Charsets.US_ASCII)
                        Code(kind,ids,ms,hint)
                    }
                }
                require(!body.hasRemaining() && code.packet().contentEquals(p))
                code
            }.getOrNull()
        }
    }
}

internal data class Card(val code: Code, val title: String, val subtitle: String, val art: String = "")

internal fun Code.words(index: WordIndex): List<Collocation> {
    val items = ids.map { index.byId.getValue(it) }
    val start = items.first()
    return when (kind) {
        Kind.Word,Kind.Practice -> items
        Kind.Category -> index.categories.getValue(start.category).also { require(it.first().id == start.id) }
        Kind.Verb -> index.verbs.getValue(start.verb).also { require(it.first().id == start.id) }
        else -> error("Not a practice code")
    }
}
