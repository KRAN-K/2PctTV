package com.euthopiar.data.vpn

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.platform.ViewRootForTest
import androidx.test.core.app.ApplicationProvider
import com.euthopiar.core.network.VpnGate
import com.euthopiar.ui.settings.pages.VpnSettingsPage
import com.euthopiar.ui.theme.EuthopiarTheme
import com.euthopiar.ui.theme.LocalReduceMotion
import com.wireguard.config.Config
import com.wireguard.crypto.KeyPair
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.net.ProxySelector
import java.net.URL
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config as Robo
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Robo(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class VpnTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val key = KeyPair().privateKey.toBase64()
    private val file = """
        # My VPN
        [Interface]
        PrivateKey = $key
        Address = 10.2.0.2/32
        DNS = 10.2.0.1
        ExcludedApplications = com.euthopiar
        PostUp = iptables -A FORWARD

        [Peer]
        PublicKey = ${KeyPair().publicKey.toBase64()}
        AllowedIPs = 0.0.0.0/0
        Endpoint = 192.0.2.10:51820
    """.trimIndent()
    private val normal: ProxySelector? = ProxySelector.getDefault()
    private val driver = FakeDriver()
    private val messages = mutableListOf<String>()
    private var closed: Boolean? = null

    /** Not real encryption, only enough to show whether the file is stored as it is. */
    private object Flip : SecretBox {
        override fun seal(plain: ByteArray) = ByteArray(plain.size) { (plain[it].toInt() xor 0x5A).toByte() }
        override fun open(sealed: ByteArray) = seal(sealed)
    }

    private class FakeDriver : VpnDriver {
        var question: Intent? = null
        var answers = true
        var error: Exception? = null
        @Volatile var running: Config? = null
        var drop: () -> Unit = {}
        override fun permission() = question
        override fun up(config: Config, onDropped: () -> Unit) {
            error?.let { throw it }
            running = config
            drop = { running = null; onDropped() }
        }
        override fun down() { running = null }
        override fun traffic() = if (answers && running != null) VpnTraffic(System.currentTimeMillis(), 5_000_000, 1_000_000) else VpnTraffic()
        override fun poke() = Unit
    }

    private fun manager(timeout: Long = 600) =
        VpnManager(context, driver, VpnStore(context, Flip), answerTimeout = timeout, notify = { messages += it }, onGate = { closed = it })

    private fun VpnManager.waitFor(status: VpnStatus) {
        val ends = System.currentTimeMillis() + 5_000
        while (state.value.status != status) {
            check(System.currentTimeMillis() < ends) { "still ${state.value}" }
            Thread.sleep(10)
        }
        Thread.sleep(30)
    }

    @Before fun clean() { VpnStore(context, Flip).clear(); VpnGate.open() }
    @After fun restore() { VpnStore(context, Flip).clear(); VpnGate.open(); ProxySelector.setDefault(normal) }

    @Test fun `only this app uses the tunnel, whatever the file says`() {
        val config = VpnConfig.parse(file, "com.euthopiar")
        assertEquals(setOf("com.euthopiar"), config.`interface`.includedApplications)
        assertTrue(config.`interface`.excludedApplications.isEmpty())
        assertEquals("192.0.2.10", VpnConfig.server(config))
        assertTrue(VpnConfig.coversEverything(config))
        assertEquals("1.1.1.1", WireGuardDriver.pokeTarget(config)?.hostAddress)
        val some = VpnConfig.parse(file.replace("0.0.0.0/0", "10.0.0.0/8"), "com.euthopiar")
        assertFalse(VpnConfig.coversEverything(some))
        assertEquals("10.0.0.0", WireGuardDriver.pokeTarget(some)?.hostAddress)
    }

    @Test fun `a file pasted on one line still works`() {
        val flat = file.lines().filterNot { it.startsWith("#") || it.startsWith("PostUp") || it.startsWith("Excluded") }.joinToString(" ")
        assertEquals("192.0.2.10", VpnConfig.server(VpnConfig.parse(flat, "com.euthopiar")))
    }

    @Test fun `unusable files are explained without repeating the key`() {
        fun problem(text: String) = assertThrows(VpnException::class.java) { VpnConfig.parse(text, "com.euthopiar") }.message!!
        assertTrue(problem("<html>").contains("not a WireGuard file"))
        assertTrue(problem(file.replace(key, "short")).contains("PrivateKey"))
        assertTrue(problem(file.lines().filterNot { it.startsWith("Endpoint") }.joinToString("\n")).contains("Endpoint"))
        assertFalse(problem(file.replace(key, "${key}x")).contains(key))
    }

    @Test fun `the saved file is sealed and kept out of backups`() = runBlocking {
        manager().import(file, "home.conf")
        val saved = context.noBackupFilesDir.walk().filter(File::isFile).toList()
        assertEquals(listOf("vpn.bin"), saved.map { it.name })
        assertFalse(String(saved.single().readBytes()).contains(key))
        val settings = File(context.applicationInfo.dataDir).walk().filter(File::isFile).filter { it.readText().contains(key) }.toList()
        assertTrue("$settings", settings.isEmpty())
        assertThrows(VpnException::class.java) { runBlocking { manager().import("nonsense", null) } }
        assertEquals("home", manager().state.value.name)
    }

    @Test fun `it starts with the app and requests wait for it`() {
        runBlocking { manager().import(file, "home.conf") }
        val vpn = manager()
        assertTrue(vpn.state.value.autoStart)
        vpn.prepareForLaunch()
        assertEquals(VpnGate.State.WAITING, VpnGate.state)
        vpn.onAppOpened()
        assertTrue(VpnGate.awaitOpen0())
        assertEquals("the request must not go out before the tunnel", "192.0.2.10", driver.running?.let(VpnConfig::server))
        vpn.waitFor(VpnStatus.CONNECTED)
        // Switched off by hand: returning to the app must not switch it on again.
        vpn.disconnect(); vpn.waitFor(VpnStatus.OFF)
        vpn.onAppOpened()
        assertEquals(VpnStatus.OFF, vpn.state.value.status)
        assertNull(driver.running)
    }

    /** Requests are made off the main thread. */
    private fun VpnGate.awaitOpen0(): Boolean {
        var result = false
        Thread { result = awaitOpen() }.apply { start(); join(5_000) }
        return result
    }

    @Test fun `without a file or with auto start off nothing waits`() {
        val vpn = manager()
        vpn.prepareForLaunch(); vpn.onAppOpened()
        assertEquals(VpnGate.State.OPEN, VpnGate.state)
        runBlocking { vpn.import(file, null) }
        vpn.setAutoStart(false)
        manager().apply { prepareForLaunch(); onAppOpened() }
        assertEquals(VpnGate.State.OPEN, VpnGate.state)
        assertNull(driver.running)
    }

    @Test fun `a silent server falls back to the normal connection and says so`() {
        driver.answers = false
        val vpn = manager()
        runBlocking { vpn.import(file, null) }
        vpn.prepareForLaunch(); vpn.onAppOpened()
        vpn.waitFor(VpnStatus.FAILED)
        assertEquals(VpnGate.State.OPEN, VpnGate.state)
        assertNull(driver.running)
        assertTrue(messages.single().contains("normal connection"))
    }

    @Test fun `with blocking on, no failure lets anything out`() {
        val vpn = manager()
        runBlocking { vpn.import(file, null) }
        vpn.setBlockWithoutVpn(true)
        assertEquals(VpnGate.State.CLOSED, VpnGate.state)
        vpn.connect(); vpn.waitFor(VpnStatus.CONNECTED)
        assertEquals(VpnGate.State.OPEN, VpnGate.state)
        // Another VPN app takes over.
        driver.drop()
        assertEquals(VpnGate.State.CLOSED, VpnGate.state)
        assertEquals(true, closed)
        assertEquals(VpnStatus.FAILED, vpn.state.value.status)
        // The tunnel cannot be made.
        driver.error = IllegalStateException("secret detail")
        vpn.connect(); vpn.waitFor(VpnStatus.FAILED)
        assertEquals(VpnGate.State.CLOSED, VpnGate.state)
        assertFalse(vpn.state.value.message!!.contains("secret"))
        // The server is silent: the tunnel stays, so traffic has nowhere else to go.
        driver.error = null; driver.answers = false
        vpn.connect(); vpn.waitFor(VpnStatus.NO_ANSWER)
        assertTrue(driver.running != null)
        // Dropped while still waiting for an answer.
        vpn.connect(); while (driver.running == null || vpn.state.value.status != VpnStatus.CONNECTING) Thread.sleep(5)
        Thread.sleep(100); driver.drop(); Thread.sleep(900)
        assertEquals(VpnGate.State.CLOSED, VpnGate.state)
        // Permission withdrawn, then the app is opened again.
        driver.question = Intent()
        manager().apply { prepareForLaunch(); onAppOpened() }
        assertEquals(VpnGate.State.CLOSED, VpnGate.state)
        vpn.disconnect(); vpn.waitFor(VpnStatus.OFF)
        assertEquals(VpnGate.State.CLOSED, VpnGate.state)
        runBlocking { vpn.remove() }
        assertEquals(VpnGate.State.OPEN, VpnGate.state)
    }

    @Test fun `the gate refuses both kinds of web request but not the app's own server`() {
        val server = java.net.ServerSocket(0, 50, java.net.InetAddress.getByName("127.0.0.1"))
        Thread {
            while (!server.isClosed) runCatching {
                server.accept().use {
                    val lines = it.getInputStream().bufferedReader()
                    while (!lines.readLine().isNullOrEmpty()) Unit
                    it.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\nok".toByteArray())
                }
            }
        }.apply { isDaemon = true }.start()
        try {
            val port = server.localPort
            VpnGate.install() // OkHttp keeps the selector it finds when a client is made.
            // Stands for a server elsewhere: a name the gate does not treat as this device.
            val client = OkHttpClient.Builder().dns(object : okhttp3.Dns { override fun lookup(hostname: String) = listOf(java.net.InetAddress.getByName("127.0.0.1")) }).build()
            fun okhttp(host: String) = runCatching { client.newCall(Request.Builder().url("http://$host:$port/").build()).execute().use { it.body!!.string() } }.getOrNull()
            assertEquals("ok", okhttp("far.example"))
            client.connectionPool.evictAll()
            VpnGate.close()
            assertNull(okhttp("far.example"))
            assertEquals("ok", okhttp("127.0.0.1"))
            assertNull(runCatching { (URL("http://192.0.2.1:$port/").openConnection() as HttpURLConnection).inputStream.read() }.getOrNull())
            assertEquals(1, ProxySelector.getDefault().select(URI("http://far.example/")).size)
            VpnGate.hold(300, VpnGate.State.OPEN)
            var answer: String? = null
            Thread { answer = okhttp("far.example") }.apply { start(); join(5_000) }
            assertEquals("ok", answer)
        } finally {
            server.close()
        }
    }

    @Test fun `the page imports pasted text, connects and shows the settings`() {
        val vpn = manager()
        compose.setContent {
            CompositionLocalProvider(LocalReduceMotion provides true) { EuthopiarTheme { VpnSettingsPage(onBack = {}, manager = vpn) } }
        }
        compose.onNodeWithText("No VPN set up").assertIsDisplayed()
        shot("vpn-empty")
        compose.onNodeWithText("Paste text").performScrollTo().performClick()
        compose.onNode(hasSetTextAction()).performScrollTo().performTextInput(file)
        compose.onNodeWithText("Import").performScrollTo().performClick()
        compose.waitUntil(5_000) { vpn.state.value.status == VpnStatus.CONNECTED }
        compose.onNodeWithText("Connected", substring = true).assertExists()
        compose.onNodeWithText("Start with 2%TV").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Connected", substring = true).performScrollTo()
        shot("vpn-on")
        compose.onNodeWithText("Remove").performScrollTo().performClick()
        compose.waitUntil(5_000) { !vpn.state.value.hasConfig }
        assertNull(driver.running)
    }

    private fun shot(name: String) {
        val folder = System.getenv("SCREENSHOT_DIR") ?: return
        val view = (compose.onRoot().fetchSemanticsNode().root as ViewRootForTest).view
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(image)) }
        File(folder, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
