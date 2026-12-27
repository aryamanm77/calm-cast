package app.calmcast

import app.calmcast.codes.*
import app.calmcast.data.*
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class CodeTest {
    private val rows=decodeWords(File("src/main/assets/collocation/v1.json").readText())
    private val index=WordIndex(rows)
    private fun verify(code:Code) {
        val packet=code.packet()
        assertEquals(code,Code.parse(Wave.decode(Wave.bars(packet))))
        assertEquals(code,Code.fromLink(code.link()))
        assertEquals(code.link(),Code.fromLink(code.link())!!.link())
    }
    @Test fun practiceLibrary() {
        rows.forEach {
            val code=wordCard(it).code
            verify(code)
            assertEquals(listOf(it),code.words(index))
        }
        for((k,groups) in listOf(Kind.Verb to index.verbs, Kind.Category to index.categories)) {
            groups.values.forEach { members ->
                val code=practiceCard(members,k).code
                verify(code)
                assertEquals(members,code.words(index))
            }
        }
        for(items in listOf(rows,rows.take(19).reversed(),rows.takeLast(20),listOf(rows.first()))) {
            val code=practiceCard(items).code
            verify(code)
            assertEquals(items,code.words(index))
        }
        assertThrows(Capacity::class.java) { practiceCard(rows.take(20).reversed()).code.packet() }
    }
    @Test fun mediaAndUntrustedLinks() {
        val ids=List(5) { hash(it.toString()).take(16) }
        verify(Code(Kind.Show,ids.take(1)))
        verify(Code(Kind.Episode,ids.take(2),hint="a1234567890"))
        verify(Code(Kind.Moment,ids.take(2),123456789L,"iarchive-test"))
        verify(Code(Kind.Playlist,ids.take(4)))
        assertThrows(Capacity::class.java) { Code(Kind.Playlist,ids).packet() }
        val link=Code(Kind.Word,listOf("go-045")).link()
        for(bad in listOf(link+"=",link+"?x=1",link+"#a","https://evil.invalid",link.replace("v1","v2"),
            link.replace("code","other"),"calmcast://code/v1/","x".repeat(10000))) assertNull(Code.fromLink(bad))
        for(n in 0..128) assertNull(Code.parse(ByteArray(n)))
        assertNull(Code.parse(Wave.packet(1,byteArrayOf(0,0))))
        assertNull(Code.parse(Wave.packet(4,byteArrayOf(0,1,0,1))))
        assertNull(Code.parse(Wave.packet(4,byteArrayOf(0,0,0,1,127,127))))
        assertNull(Code.parse(Wave.packet(5,ByteArray(8)+"https://evil.test".toByteArray())))
        assertNull(Code.parse(Wave.packet(7,ByteArray(19))))
        assertNull(Code.parse(Wave.packet(8,ByteArray(17))))
        assertThrows(IllegalArgumentException::class.java) { Code(Kind.Moment,ids.take(2),-1).packet() }
    }
}
