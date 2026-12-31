package com.euthopiar.core.util

import com.euthopiar.core.model.MediaType
import com.euthopiar.core.network.SavedCopyInterceptor
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.Cache
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class HomeBackupTest {
    private fun answer(request: Request, code: Int, text: String) = Response.Builder()
        .request(request).protocol(Protocol.HTTP_1_1).code(code).message("x")
        .body(text.toResponseBody("application/json".toMediaType())).build()

    @Test fun `rows come from the backup, without the ones that fail`() = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val path = chain.request().url.encodedPath
            when {
                "genre" in path -> answer(chain.request(), 429, "error code: 1027")
                "imdbRating" in path -> throw IOException("down")
                else -> {
                    val type = path.split('/')[2]
                    answer(chain.request(), 200, """{"metas":[{"id":"tt1","type":"$type","name":"A $type","poster":"https://p/1.jpg"}]}""")
                }
            }
        }).build()
        val rows = CinemetaCatalog.homeRows(client)
        assertEquals(listOf("Popular Movies", "Popular TV Shows"), rows.map { it.title })
        assertEquals(listOf(MediaType.MOVIE, MediaType.TV_SERIES), rows.map { it.items.single().type })
    }

    @Test fun `a saved answer is used while the server is over its limit`() {
        var code = 200
        // A real socket, so that OkHttp's own cache is used.
        val socket = java.net.ServerSocket(0, 5, java.net.InetAddress.getLoopbackAddress())
        Thread {
            while (true) {
                val call = try { socket.accept() } catch (_: IOException) { return@Thread }
                call.use {
                    val input = it.getInputStream().bufferedReader()
                    while (!input.readLine().isNullOrEmpty()) Unit
                    val text = if (code == 200) "good" else "error code: 1027"
                    it.getOutputStream().write("HTTP/1.1 $code x\r\nContent-Length: ${text.length}\r\nCache-Control: public, max-age=0\r\nConnection: close\r\n\r\n$text".toByteArray())
                }
            }
        }.start()
        val client = OkHttpClient.Builder()
            .cache(Cache(Files.createTempDirectory("saved").toFile(), 1_000_000))
            .proxy(java.net.Proxy.NO_PROXY)
            .dns(object : okhttp3.Dns { override fun lookup(hostname: String) = listOf(java.net.InetAddress.getLoopbackAddress()) })
            .addInterceptor(SavedCopyInterceptor).build()
        fun get(path: String) = client.newCall(Request.Builder().url("http://v3-cinemeta.strem.io:${socket.localPort}/$path").build()).execute().use { it.code to it.body!!.string() }
        try {
            assertEquals(200 to "good", get("a"))
            code = 429
            assertEquals(200 to "good", get("a"))
            assertEquals(429 to "error code: 1027", get("never-seen"))
        } finally {
            socket.close()
        }
        assertEquals(200 to "good", get("a")) // Even with no connection at all.
        assertTrue(runCatching { get("never-seen") }.exceptionOrNull() is IOException)
    }

    /** Asks the real service. Run with LIVE=1. */
    @Test fun `the real backup answers`() {
        assumeTrue(System.getenv("LIVE") != null)
        val rows = runBlocking { CinemetaCatalog.homeRows(OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS).build()) }
        rows.forEach { println("LIVE ${it.title}: ${it.items.size}, ${it.items.take(3).map { i -> i.title }}, art ${it.items.count { i -> i.backdropUrl != null }}") }
        assertEquals(8, rows.size)
        val home = runBlocking { com.euthopiar.core.repository.ProviderRepository().getHomeCatalog() }
        println("LIVE home: ${home.map { it.title }}")
        assertTrue(home.isNotEmpty())
    }
}
