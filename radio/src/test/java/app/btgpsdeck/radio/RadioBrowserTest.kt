package app.btgpsdeck.radio

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class RadioBrowserTest {
    private val answer = """[
        {"stationuuid":"1","name":" BBC ","url":"http://bbc/pls","url_resolved":"http://bbc/live","bitrate":96,"hls":0,"countrycode":"GB"},
        {"stationuuid":"2","name":"TRT","url":"https://trt/a.m3u8","url_resolved":"","bitrate":0,"hls":1,"countrycode":"TR"},
        {"stationuuid":"3","name":"Broken","url":"","url_resolved":"","bitrate":0,"hls":0,"countrycode":"TR"}]"""

    private fun server(text: String = answer) = LocalServer { _, out ->
        out.write("HTTP/1.1 200 OK\r\nContent-Length: ${text.length}\r\n\r\n$text".toByteArray())
    }

    @Test
    fun `search gives what can be played, Turkish ones first, and says who asks`() = server().use { server ->
        val found = runBlocking { RadioBrowser { listOf(server.url) }.search("çok iyi") }
        assertEquals(
            listOf(Station("2", "TRT", "https://trt/a.m3u8", 0, hls = true), Station("1", "BBC", "http://bbc/live", 96)), found,
        )
        val request = server.requests.single()
        assertTrue(request.first(), "/json/stations/search?name=%C3%A7ok+iyi&" in request.first())
        assertTrue(request.any { it.equals("User-Agent: $USER_AGENT", ignoreCase = true) })
    }

    @Test
    fun `server that is gone is replaced by another one, also for the count`() = server().use { server ->
        val gone = server().use { it.url }
        runBlocking { RadioBrowser { listOf(gone, gone, server.url) }.countPlay(station("ab-1")) }
        assertTrue(server.requests.single().first().startsWith("GET /json/url/ab-1 "))
        assertThrows(IOException::class.java) { runBlocking { RadioBrowser { listOf(gone) }.search("") } }
        assertThrows(IOException::class.java) { runBlocking { RadioBrowser { emptyList() }.search("") } }
        Unit
    }

    @Test
    fun `answer that is no list is a failure, not a crash`() = server("<html>").use { server ->
        assertThrows(IOException::class.java) { runBlocking { RadioBrowser { listOf(server.url) }.search("a") } }
        Unit
    }
}
