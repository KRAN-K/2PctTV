package com.euthopiar.core.sports

import org.junit.Assert.*
import org.junit.Test

class SportsRepositoryManifestParserTest {
    private val repositoryUrl = "https://sports.example.org/manifest.json"

    @Test
    fun parsesIndependentSportsProviderManifest() {
        val result = SportsRepositoryManifestParser.parse(
            """
            {
              "schemaVersion": 1,
              "id": "community-sports",
              "name": "Community Sports",
              "plugins": [{
                "id": "fixture-api",
                "name": "Fixture API",
                "version": "1.0.0",
                "apiBaseUrl": "https://api.example.org/v1",
                "sports": ["soccer", "basketball"],
                "leagues": ["MLS"],
                "capabilities": ["LIVE_SCORES", "SCHEDULES"]
              }]
            }
            """.trimIndent(),
            repositoryUrl
        )

        assertTrue(result.isSuccess)
        val plugin = result.getOrThrow().plugins.single()
        assertEquals("fixture-api", plugin.id)
        assertTrue(plugin.capabilities.contains(SportsCapability.LIVE_SCORES))
        assertEquals(listOf("soccer", "basketball"), plugin.sports)
        assertEquals("/health", plugin.healthCheckPath)
    }


    @Test
    fun acceptsCustomSafeHealthCheckPath() {
        val result = SportsRepositoryManifestParser.parse(
            """{"id":"repo","name":"Repo","plugins":[{"id":"api","name":"API","version":"1","apiBaseUrl":"https://api.example.org/v1","healthCheckPath":"/status/ready"}]}""",
            repositoryUrl
        )
        assertTrue(result.isSuccess)
        assertEquals("/status/ready", result.getOrThrow().plugins.single().healthCheckPath)
    }

    @Test
    fun rejectsUnsafeHealthCheckPaths() {
        listOf("//evil.example/health", "/../admin", "/health?token=secret", "https://evil.example/health").forEach { path ->
            val result = SportsRepositoryManifestParser.parse(
                """{"id":"repo","name":"Repo","plugins":[{"id":"api","name":"API","version":"1","apiBaseUrl":"https://api.example.org/v1","healthCheckPath":"$path"}]}""",
                repositoryUrl
            )
            assertTrue("Expected unsafe path to be rejected: $path", result.isFailure)
        }
    }

    @Test
    fun rejectsInsecureRepositoryManifestUrl() {
        val result = SportsRepositoryManifestParser.parse(
            """{"id":"repo","name":"Repo","plugins":[]}""",
            "http://untrusted.example.org/manifest.json"
        )
        assertTrue(result.isFailure)
    }

    @Test
    fun allowsPrivateLanSportsServiceForRaspberryPi() {
        val result = SportsRepositoryManifestParser.parse(
            """
            {"id":"home-sports","name":"Home Sports","plugins":[{
              "id":"pi-sports","name":"Pi Sports","version":"1",
              "apiBaseUrl":"http://192.168.4.112:7000"
            }]}
            """.trimIndent(),
            repositoryUrl
        )
        assertTrue(result.isSuccess)
    }

    @Test
    fun rejectsPublicPlainHttpApiEndpoint() {
        val result = SportsRepositoryManifestParser.parse(
            """
            {"id":"unsafe","name":"Unsafe","plugins":[{
              "id":"unsafe-api","name":"Unsafe API","version":"1",
              "apiBaseUrl":"http://public.example.org"
            }]}
            """.trimIndent(),
            repositoryUrl
        )
        assertTrue(result.isFailure)
    }

    @Test
    fun rejectsDuplicatePluginIds() {
        val result = SportsRepositoryManifestParser.parse(
            """
            {"id":"repo","name":"Repo","plugins":[
              {"id":"same","name":"One","version":"1","apiBaseUrl":"https://one.example"},
              {"id":"SAME","name":"Two","version":"1","apiBaseUrl":"https://two.example"}
            ]}
            """.trimIndent(),
            repositoryUrl
        )
        assertTrue(result.isFailure)
    }

    @Test
    fun rejectsUnsupportedSchemaVersion() {
        val result = SportsRepositoryManifestParser.parse(
            """{"schemaVersion":99,"id":"repo","name":"Repo","plugins":[]}""",
            repositoryUrl
        )
        assertTrue(result.isFailure)
    }
}
