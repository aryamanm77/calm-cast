package app.calmcast

import app.calmcast.data.AppleSource
import app.calmcast.data.DirectoryApi
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class DirectoryTest {
    @Test
    fun applePaginationDoesNotDependOnOffset() = runBlocking {
        var requests = 0
        val api = object : DirectoryApi {
            override suspend fun results(url: String, args: Map<String, String>): okhttp3.ResponseBody {
                requests++
                val rows = (1..67).joinToString(",") {
                    """{"collectionName":"Show $it","feedUrl":"https://example.org/$it"}"""
                }
                return """{"results":[$rows]}""".toResponseBody()
            }
        }
        val source = AppleSource(api)
        val first = source.discover("science", 0)
        val second = source.discover("science", 1)
        val last = source.discover("science", 2)
        assertEquals(30, first.size)
        assertEquals(30, second.size)
        assertEquals(7, last.size)
        assertEquals(67, (first + second + last).map { it.url }.distinct().size)
        assertEquals(1, requests)
    }
}
