package com.euthopiar.data.vpn

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.background
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.platform.ViewRootForTest
import androidx.test.core.app.ApplicationProvider
import com.euthopiar.core.network.VpnGate
import com.euthopiar.ui.settings.pages.VpnQuickSwitch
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
import okhttp3.ResponseBody.Companion.toResponseBody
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

    @Test fun `an invite made by the Pi script works`() {
        val script = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "vpn-pi/2pct-vpn") }.first { it.exists() }.readText()
        val format = Regex("printf '(\\[Interface]\\\\nPrivateKey[^']*)'").find(script)!!.groupValues[1].replace("\\n", "\n")
        val public = KeyPair().publicKey.toBase64()
        val invite = String.format(format, key, "10.66.77", "2", public, key, "my-home.duckdns.org", "51820")
        for (text in listOf(invite, invite.replace(Regex("\\s*\n+"), " "))) {
            val config = VpnConfig.parse(text, "com.euthopiar")
            assertEquals("my-home.duckdns.org", VpnConfig.server(config))
            assertTrue(VpnConfig.coversEverything(config))
        }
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
        vpn.prepareForLaunch()
        assertEquals(VpnGate.State.WAITING, VpnGate.state)
        vpn.onAppOpened()
        assertTrue(VpnGate.awaitOpen0())
        assertEquals("the request must not go out before the tunnel", "192.0.2.10", driver.running?.let(VpnConfig::server))
        vpn.waitFor(VpnStatus.CONNECTED)
        // Switched off by hand: it stays off, also after the app is closed and opened.
        vpn.disconnect(); vpn.waitFor(VpnStatus.OFF)
        vpn.onAppOpened()
        val later = manager().apply { prepareForLaunch(); onAppOpened() }
        assertEquals(VpnStatus.OFF, later.state.value.status)
        assertNull(driver.running)
        // Switched on by hand: it starts by itself again.
        later.connect(); later.waitFor(VpnStatus.CONNECTED)
        driver.running = null
        manager().apply { prepareForLaunch(); onAppOpened(); waitFor(VpnStatus.CONNECTED) }
    }

    /** Requests are made off the main thread. */
    private fun VpnGate.awaitOpen0(): Boolean {
        var result = false
        Thread { result = awaitOpen() }.apply { start(); join(5_000) }
        return result
    }

    @Test fun `without a file or switched off nothing waits`() {
        val vpn = manager()
        vpn.prepareForLaunch(); vpn.onAppOpened()
        assertEquals(VpnGate.State.OPEN, VpnGate.state)
        runBlocking { vpn.import(file, null) }
        vpn.disconnect(); vpn.waitFor(VpnStatus.OFF); Thread.sleep(100)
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

    private fun show(content: @androidx.compose.runtime.Composable () -> Unit) = compose.setContent {
        EuthopiarTheme { CompositionLocalProvider(LocalReduceMotion provides true) { content() } }
    }

    @Test fun `pasted text sets it up and one switch turns it off and on`() {
        val vpn = manager()
        show { VpnSettingsPage(onBack = {}, manager = vpn, isTv = false, findPlace = { null }) }
        shot("vpn-phone")
        compose.onNodeWithText("Paste text").performScrollTo().performClick()
        compose.onNode(hasSetTextAction() and hasText("WireGuard file text")).performScrollTo().performTextInput(file)
        compose.onNodeWithText("Import").performScrollTo().performClick()
        compose.waitUntil(5_000) { vpn.state.value.status == VpnStatus.CONNECTED }
        compose.onNodeWithText("Connected", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Paste text").assertDoesNotExist()
        shot("vpn-on")
        compose.onNodeWithText("Connected", substring = true).performClick()
        compose.waitUntil(5_000) { vpn.state.value.status == VpnStatus.OFF }
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(350)) // Quick double presses are ignored.
        compose.onNodeWithText("Off").performClick()
        compose.waitUntil(5_000) { vpn.state.value.status == VpnStatus.CONNECTED }
        compose.onNodeWithText("Remove VPN").performScrollTo().performClick()
        compose.waitUntil(5_000) { !vpn.state.value.hasConfig }
        assertNull(driver.running)
    }

    @Test fun `the switch in Settings opens setup first and then only switches`() {
        val vpn = manager()
        var opened = 0
        show { VpnQuickSwitch(onOpenVpnPage = { opened++ }, manager = vpn, findPlace = { null }) }
        compose.onNodeWithText("Not set up yet", substring = true).performClick()
        assertEquals(1, opened)
        runBlocking { vpn.import(file, null) }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Off").fetchSemanticsNodes().isNotEmpty() }
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(350)) // Quick double presses are ignored.
        compose.onNodeWithText("Off").performClick()
        compose.waitUntil(5_000) { vpn.state.value.status == VpnStatus.CONNECTED }
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(350))
        compose.onNodeWithText("Connected", substring = true).performClick()
        compose.waitUntil(5_000) { vpn.state.value.status == VpnStatus.OFF }
        assertEquals(1, opened)
    }

    private fun opened(): Intent? = org.robolectric.Shadows.shadowOf(context as android.app.Application).nextStartedActivity

    private fun otherVpn(on: Boolean) {
        val manager = context.getSystemService(android.net.ConnectivityManager::class.java)
        val now = org.robolectric.shadows.ShadowNetworkCapabilities.newInstance()
        if (on) org.robolectric.Shadows.shadowOf(now).addTransportType(android.net.NetworkCapabilities.TRANSPORT_VPN)
        org.robolectric.Shadows.shadowOf(manager).setNetworkCapabilities(manager.activeNetwork, now)
    }

    private fun installLantern() {
        val screen = android.content.ComponentName(LanternVpn.PACKAGE, "MainActivity")
        org.robolectric.Shadows.shadowOf(context.packageManager).apply {
            addActivityIfNotPresent(screen)
            addIntentFilterForActivity(screen, android.content.IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER) })
        }
    }

    @Test fun `the switch opens Lantern and follows its state`() {
        installLantern()
        otherVpn(false)
        val vpn = manager()
        var page = 0
        show { VpnQuickSwitch(onOpenVpnPage = { page++ }, manager = vpn, findPlace = { error("nobody asked") }) }
        compose.onNodeWithText("Off · opens Lantern", substring = true).performClick()
        assertEquals(LanternVpn.PACKAGE, opened()?.component?.packageName)
        otherVpn(true)
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Connected with Lantern").fetchSemanticsNodes().isNotEmpty() }
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(350))
        compose.onNodeWithText("Connected with Lantern").performClick()
        assertEquals(LanternVpn.PACKAGE, opened()?.component?.packageName)
        assertEquals(0, page)
        assertNull(driver.running)
    }

    @Test fun `our own tunnel is not taken for another app`() {
        otherVpn(true)
        val vpn = manager()
        runBlocking { vpn.import(file, null) }
        vpn.connect(); vpn.waitFor(VpnStatus.CONNECTED)
        show { VpnQuickSwitch(onOpenVpnPage = {}, manager = vpn, findPlace = { null }) }
        compose.onNodeWithText("Connected ·", substring = true).assertIsDisplayed()
    }

    @Test fun `without Lantern the page leads to its store page`() {
        otherVpn(false)
        show { VpnSettingsPage(onBack = {}, manager = manager(), isTv = true, homeAddress = { home }) }
        compose.onNodeWithText("Get Lantern").performScrollTo().performClick()
        assertTrue(opened()?.data.toString().endsWith("details?id=org.getlantern.lantern"))
        shot("vpn-lantern")
    }

    /** What the Pi script answers to a device that joins, read from the script itself. */
    private fun joined(): String {
        val script = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "vpn-pi/2pct-vpn") }.first { it.exists() }.readText()
        val format = Regex("printf '200\\\\n(\\[Interface][^']*)'").find(script)!!.groupValues[1].replace("\\n", "\n")
        return String.format(format, "10.66.77", "2", KeyPair().publicKey.toBase64(), key, "my-home.duckdns.org", "51820")
    }

    private fun joiner(status: Int, text: String, sent: MutableList<Request> = mutableListOf()) = VpnJoin(
        OkHttpClient.Builder().addInterceptor { chain ->
            sent += chain.request()
            if (status == 0) throw java.io.IOException("no answer")
            okhttp3.Response.Builder().request(chain.request()).protocol(okhttp3.Protocol.HTTP_1_1).code(status).message("")
                .body(text.toResponseBody()).build()
        }.build()
    )

    @Test fun `a code sets up this device without sending its private key`() = runBlocking {
        val sent = mutableListOf<Request>()
        val config = VpnConfig.parse(joiner(200, joined(), sent).join("My-Home", "73 51", "Pixel 8 Pro (US)"), "com.euthopiar")
        assertEquals("my-home.duckdns.org", VpnConfig.server(config))
        assertTrue(VpnConfig.coversEverything(config))
        val request = sent.single()
        assertEquals("https://my-home.duckdns.org:51821/join", request.url.toString())
        val body = okio.Buffer().also { request.body!!.writeTo(it) }.readUtf8()
        assertEquals("7351 ${config.`interface`.keyPair.publicKey.toBase64()} pixel-8-pro-us", body)
        assertFalse(config.`interface`.keyPair.privateKey.toBase64() in body)
        assertEquals("device", VpnJoin.deviceName("テレビ"))
        assertEquals("vpn.example.org", VpnJoin.host(" https://vpn.example.org/ "))
    }

    @Test fun `problems with joining are explained`() {
        fun problem(status: Int, text: String = "", home: String = "my-home", code: String = "7351") =
            assertThrows(VpnException::class.java) { runBlocking { joiner(status, text).join(home, code, "tv") } }.message!!
        assertTrue(problem(403).contains("not right"))
        assertTrue(problem(429).contains("locked"))
        assertTrue(problem(409).contains("full"))
        assertTrue(problem(0).contains("did not answer"))
        assertTrue(problem(200, "<html>").contains("could not add"))
        assertTrue(problem(200, code = "12").contains("4 to 12 digits"))
        assertTrue(problem(200, home = "a/b@c").contains("home name"))
    }

    @Test fun `the page needs only the code and then shows where traffic goes`() {
        val vpn = manager()
        val asked = mutableListOf<Pair<String, String>>()
        show {
            VpnSettingsPage(
                onBack = {}, manager = vpn, isTv = false,
                join = { home, code -> asked += home to code; if (code != "7351") throw VpnException("That code is not right."); file },
                findPlace = { if (it) denver else miami }
            )
        }
        val code = compose.onNode(hasSetTextAction() and hasText("Code"))
        code.performScrollTo().performTextInput("73x50")
        compose.onNodeWithText("Join").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("That code is not right.").fetchSemanticsNodes().isNotEmpty() }
        shot("vpn-join")
        code.performTextClearance()
        code.performTextInput("7351")
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(350))
        compose.onNodeWithText("Join").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Websites see: Denver, Colorado", substring = true).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(listOf(VpnJoin.HOME to "7350", VpnJoin.HOME to "7351"), asked)
        compose.onNodeWithText("This phone  →  192.0.2.10  →  Internet", substring = true).assertExists()
        shot("vpn-route")
        vpn.disconnect()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Websites see: Miami, Florida", substring = true).fetchSemanticsNodes().isNotEmpty() }
        vpn.connect()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Without the VPN they saw: Miami, Florida", substring = true).fetchSemanticsNodes().isNotEmpty() }
    }

    private val denver = VpnPlace("203.0.113.2", List(2) { VpnSpot("Denver", "Colorado", "United States") }, "Home Cable")
    private val miami = VpnPlace("198.51.100.7", listOf(VpnSpot("Miami", "Florida", "United States")))

    @Test fun `the switch in Settings shows what websites see`() {
        val vpn = manager()
        runBlocking { vpn.import(file, null) }
        show {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.background(androidx.compose.ui.graphics.Color.Black)) {
                VpnQuickSwitch(onOpenVpnPage = {}, manager = vpn, findPlace = { if (it) denver else miami })
            }
        }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Off\nWebsites see: Miami, Florida").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Websites see", substring = true).performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Connected\nWebsites see: Denver, Colorado").fetchSemanticsNodes().isNotEmpty() }
        shot("vpn-switch")
    }

    @Test fun `towns are named together when the services differ`() {
        fun town(vararg spots: VpnSpot) = VpnPlace("203.0.113.2", spots.toList()).town
        val aurora = VpnSpot("Aurora", "Colorado", "United States")
        assertEquals("Denver, Colorado", denver.town)
        assertTrue(denver.confirmed && !denver.disagree && !miami.confirmed)
        assertEquals("Denver or Aurora, Colorado", town(denver.spots[0], aurora))
        assertEquals("Denver, Colorado or Miami, Florida", town(denver.spots[0], miami.spots[0]))
        assertEquals("Denver, United States or Toronto, Canada", town(denver.spots[0], VpnSpot("Toronto", "Ontario", "Canada")))
        assertEquals("Denver, Colorado", town(denver.spots[0], VpnSpot("", "", "United States")))
        assertEquals("Canada", town(VpnSpot("", "", "Canada")))
        assertEquals("", town())
    }

    @Test fun `the place is read from two services with a spare`() = runBlocking {
        fun serve(answer: String): String {
            val server = java.net.ServerSocket(0, 5, home)
            Thread {
                server.use {
                    it.accept().use { call ->
                        val lines = call.getInputStream().bufferedReader()
                        while (!lines.readLine().isNullOrEmpty()) Unit
                        call.getOutputStream().write("HTTP/1.1 200 OK\r\nConnection: close\r\n\r\n$answer".toByteArray())
                    }
                }
            }.apply { isDaemon = true }.start()
            return "http://127.0.0.1:${server.localPort}/"
        }
        val gone = "http://127.0.0.1:1/"
        val one = """{"ip":"203.0.113.2","city":"Denver","region":"Colorado","country":"US","org":"AS64500 Cable Inc"}"""
        val two = """{"ip":"203.0.113.2","success":true,"country":"United States","country_code":"US","region":"Colorado","city":"Denver","connection":{"isp":"Home Cable"}}"""
        assertEquals(denver, VpnPlace.find(serve(one), serve(two), gone))
        assertEquals("Cable Inc", VpnPlace.find(serve(one), serve("<html>"), gone)!!.provider)
        assertEquals("Denver, Colorado", VpnPlace.find(gone, serve(two), gone)!!.town)
        assertEquals("another address is not mixed in", 1, VpnPlace.find(serve(one), serve(two.replace("113.2", "113.9")), gone)!!.spots.size)
        assertEquals("Canada", VpnPlace.find(gone, serve("""{"success":false}"""), serve("ip=203.0.113.2\nloc=CA\n"))!!.town)
        assertNull(VpnPlace.find(gone, gone, gone))
        if (System.getenv("LIVE") != null) VpnPlace.find()!!.let { println("LIVE place: ${it.town} / ${it.provider} / ${it.disagree}") }
    }

    private val home = java.net.InetAddress.getByName("127.0.0.1")

    private fun call(url: String, body: String? = null): Pair<Int, String> {
        val c = URL(url).openConnection(java.net.Proxy.NO_PROXY) as HttpURLConnection
        if (body != null) { c.requestMethod = "POST"; c.doOutput = true; c.outputStream.use { it.write(body.toByteArray()) } }
        return c.responseCode to (if (c.responseCode < 400) c.inputStream else c.errorStream).bufferedReader().readText()
    }

    @Test fun `a phone can send the file only with the code from the screen`() {
        val got = mutableListOf<Pair<String, String?>>()
        val server = PhoneImport(home) { text, name -> got += text to name; if ("[Interface]" in text) null else "Not a VPN file" }
        server.start()
        server.use {
            assertTrue(call(server.url).second.contains("Choose VPN file"))
            val (code, _) = call(server.url.dropLast(1) + "0", file)
            assertEquals(404, code)
            assertTrue(got.isEmpty())
            assertEquals(400 to "Not a VPN file", call(server.url, "hello"))
            assertEquals(400, call(server.url, "x".repeat(70_000)).first)
            assertEquals(200, call(server.url + "?name=My%20home.conf", file).first)
            assertEquals(file to "My home.conf", got.last())
        }
        assertTrue(runCatching { call(server.url) }.isFailure)
    }

    @Test fun `guessing the code closes the door`() = repeat(20) {
        val server = PhoneImport(home) { _, _ -> null }.apply { start() }
        val base = server.url.substringBeforeLast('/')
        repeat(49) { assertEquals(404, call("$base/guess$it").first) }
        assertEquals(200, call(server.url).first)
        assertEquals(404, call("$base/last").first)
        assertTrue(runCatching { call(server.url) }.isFailure)
    }

    @Test fun `the TV shows a code that a phone can use`() {
        val vpn = manager()
        show { VpnSettingsPage(onBack = {}, manager = vpn, isTv = true, homeAddress = { home }, findPlace = { null }) }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Or type this", substring = true).fetchSemanticsNodes().isNotEmpty() }
        shot("vpn-tv")
        val shown = compose.onNodeWithText("Or type this", substring = true).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].first().text
        var answer: Pair<Int, String>? = null
        Thread { answer = runCatching { call("http://" + shown.substringAfter(": "), file) }.getOrElse { 0 to "$it" } }.start()
        compose.waitUntil(8_000) { answer != null && vpn.state.value.status == VpnStatus.CONNECTED }
        assertEquals(200, answer!!.first)
        compose.onNodeWithText("Set up once with your phone").assertDoesNotExist()
    }

    private fun shot(name: String) {
        val folder = System.getenv("SCREENSHOT_DIR") ?: return
        val view = (compose.onRoot().fetchSemanticsNode().root as ViewRootForTest).view
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(image)) }
        File(folder, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
