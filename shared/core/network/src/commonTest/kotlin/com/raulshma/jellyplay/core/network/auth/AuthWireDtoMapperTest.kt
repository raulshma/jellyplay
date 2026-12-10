package com.raulshma.jellyplay.core.network.auth

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pins the wire DTOs' PascalCase field contract. Decoding runs through
 * the same lenient Json configuration the wire client uses. (The
 * DTO→core.model mapping is pinned against the live jvmShared mapper in
 * `UserDtoMappingTest` — the former commonMain mapper copies here had no
 * production callers and were deleted.)
 */
class AuthWireDtoMapperTest {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private fun serverAdminUserJson() = """
        {
          "User": {
            "Id": "a1b2c3",
            "Name": "alice",
            "PrimaryImageTag": "img-tag",
            "Policy": {
              "IsAdministrator": true,
              "EnableContentDeletion": true,
              "MaxParentalRating": 12,
              "EnableAllFolders": false,
              "EnabledFolders": ["f1", "f2"]
            },
            "UnknownFutureField": {"ignored": true}
          },
          "AccessToken": "tok-1",
          "ServerId": "server-9",
          "SessionInfo": {"ignored": true}
        }
    """.trimIndent()

    @Test
    fun `authentication result decodes PascalCase wire and ignores unknown keys`() {
        val result = json.decodeFromString<AuthenticationResultDto>(serverAdminUserJson())

        assertEquals("tok-1", result.accessToken)
        assertEquals("a1b2c3", result.user?.id)
        assertEquals("alice", result.user?.name)
        assertEquals("img-tag", result.user?.primaryImageTag)
        assertEquals(true, result.user?.policy?.isAdministrator)
    }

    @Test
    fun `public system info decodes PascalCase wire and ignores unknown keys`() {
        val info = json.decodeFromString<PublicSystemInfoDto>(
            """{"Id":"srv-1","ServerName":"Media","Version":"10.9","ProductName":"Jellyfin"}""",
        )
        assertEquals("srv-1", info.id)
        assertEquals("Media", info.serverName)
    }

    @Test
    fun `authenticate-by-name request serializes to PascalCase wire`() {
        assertEquals(
            """{"Username":"alice","Pw":"secret"}""",
            json.encodeToString(AuthenticateByNameRequestDto(username = "alice", pw = "secret")),
        )
    }

    @Test
    fun `quick connect result decodes initiate and state payloads`() {
        val initiate = json.decodeFromString<QuickConnectResultDto>(
            """{"Secret":"s1","Code":"123456","Authenticated":false}""",
        )
        assertEquals("s1", initiate.secret)
        assertEquals("123456", initiate.code)

        val state = json.decodeFromString<QuickConnectResultDto>(
            """{"Authenticated":true,"Secret":"s1"}""",
        )
        assertTrue(state.authenticated)
        assertEquals("s1", state.secret)
    }

    @Test
    fun `capabilities payload mirrors the engine's command list and flags`() {
        val caps = defaultClientCapabilities()
        assertEquals(listOf("Video", "Audio"), caps.playableMediaTypes)
        assertEquals(SUPPORTED_REMOTE_COMMANDS, caps.supportedCommands)
        assertEquals(27, caps.supportedCommands.size)
        assertEquals(true, caps.supportsMediaControl)
        assertEquals(true, caps.supportsPersistentIdentifier)
        assertNull(caps.deviceProfile, "sends no DeviceProfile (documented cut)")
        // Spot-pin order against JellyfinApiEngine.SUPPORTED_REMOTE_COMMANDS.
        assertEquals(
            listOf("SetVolume", "VolumeUp", "VolumeDown", "Mute", "Unmute", "ToggleMute"),
            caps.supportedCommands.take(6),
        )
    }
}
