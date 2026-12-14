package com.whisperflow.ai.core.operator

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandParserAndWhitelistTest {

    @Test
    fun parsesCommonLocalCommandsCleanly() {
        val alarm = CommandParser.parseLocal("Set alarm for 7:30 pm")
        assertNotNull(alarm)
        assertEquals(OperatorActionType.SET_ALARM, alarm?.action)
        assertEquals(19, alarm?.hour)
        assertEquals(30, alarm?.minute)

        val timer = CommandParser.parseLocal("Set timer for 5 minutes")
        assertEquals(OperatorActionType.SET_TIMER, timer?.action)
        assertEquals(300, timer?.seconds)

        val sms = CommandParser.parseLocal("Text Alex saying running 10 mins late")
        assertEquals(OperatorActionType.COMPOSE_MESSAGE, sms?.action)
        assertEquals("Alex", sms?.target)
        assertEquals("running 10 mins late", sms?.message)

        val settings = CommandParser.parseLocal("Open wifi settings")
        assertEquals(OperatorActionType.OPEN_SETTINGS, settings?.action)
        assertEquals("wifi", settings?.target)

        val maps = CommandParser.parseLocal("Search maps for Hyderabad airport")
        assertEquals(OperatorActionType.MAP_SEARCH, maps?.action)
        assertEquals("Hyderabad airport", maps?.target)

        val app = CommandParser.parseLocal("Open WhatsApp")
        assertEquals(OperatorActionType.OPEN_APP, app?.action)
        assertEquals("WhatsApp", app?.target)

        val politeApp = CommandParser.parseLocal("Hey Flowba please open the YouTube app.")
        assertEquals(OperatorActionType.OPEN_APP, politeApp?.action)
        assertEquals("YouTube", politeApp?.target)

        val wakeAlarm = CommandParser.parseLocal("Could you wake me up at 6:45 am")
        assertEquals(OperatorActionType.SET_ALARM, wakeAlarm?.action)
        assertEquals(6, wakeAlarm?.hour)
        assertEquals(45, wakeAlarm?.minute)

        val wifiToggle = CommandParser.parseLocal("Turn on wifi")
        assertEquals(OperatorActionType.OPEN_SETTINGS, wifiToggle?.action)
        assertEquals("wifi", wifiToggle?.target)
    }

    @Test
    fun whitelistRejectsUnsafeSchemesOutOfRangeValuesAndInvalidSettings() {
        val badScheme = ActionWhitelistValidator.validate(
            ParsedCommand(action = OperatorActionType.MAP_SEARCH, target = "javascript:alert(1)")
        )
        assertTrue(badScheme.isFailure)

        val badAlarm = ActionWhitelistValidator.validate(
            ParsedCommand(action = OperatorActionType.SET_ALARM, hour = 25, minute = 0)
        )
        assertTrue(badAlarm.isFailure)

        val badSettings = ActionWhitelistValidator.validate(
            ParsedCommand(action = OperatorActionType.OPEN_SETTINGS, target = "developer_root_backdoor")
        )
        assertTrue(badSettings.isFailure)

        val badDial = ActionWhitelistValidator.validate(
            ParsedCommand(action = OperatorActionType.DIAL_CALL, target = "ab")
        )
        assertTrue(badDial.isFailure)
    }

    @Test
    fun whitelistSanitizesDialAndConfirmsComposeOnly() {
        val dial = ActionWhitelistValidator.validate(
            ParsedCommand(action = OperatorActionType.DIAL_CALL, target = "+91 (987) 654-3210")
        ).getOrThrow()
        assertEquals("+91987654-3210", dial.command.target)
        assertTrue(dial.summary.contains("dialer"))

        val compose = ActionWhitelistValidator.validate(
            ParsedCommand(action = OperatorActionType.COMPOSE_MESSAGE, target = "Sam", message = "Hello")
        ).getOrThrow()
        assertTrue(compose.summary.contains("never auto-sent"))
    }

    @Test
    fun parsesAiJsonResponseSafely() {
        val json = Json { ignoreUnknownKeys = true }
        val parser = CommandParser(
            aiRepository = errorUnusedAiRepo(),
            json = json,
        )
        val parsed = parser.parseAiJson(
            """Sure, here is the command: {"action":"SET_TIMER","seconds":120,"label":"Tea"}"""
        ).getOrThrow()
        val validated = ActionWhitelistValidator.validate(parsed, usedAiParser = true).getOrThrow()
        assertEquals(OperatorActionType.SET_TIMER, validated.command.action)
        assertEquals(120, validated.command.seconds)
    }

    private fun errorUnusedAiRepo(): com.whisperflow.ai.core.ai.AiRepository {
        val cfg = com.whisperflow.ai.core.auth.AppConfig("", "", "", "")
        val store = com.whisperflow.ai.core.auth.InMemoryTokenStore()
        val fakeRemote = object : com.whisperflow.ai.core.auth.AuthRemoteClient {
            override suspend fun sendEmailOtp(email: String) = Result.success(Unit)
            override suspend fun verifyEmailOtp(email: String, token: String) = Result.failure<com.whisperflow.ai.core.auth.AuthSession>(Exception())
            override suspend fun signInWithGoogleIdToken(idToken: String) = Result.failure<com.whisperflow.ai.core.auth.AuthSession>(Exception())
            override suspend fun exchangePkceCode(authCode: String, codeVerifier: String) = Result.failure<com.whisperflow.ai.core.auth.AuthSession>(Exception())
            override suspend fun refreshSession(refreshToken: String) = Result.failure<com.whisperflow.ai.core.auth.AuthSession>(Exception())
            override suspend fun fetchUser(accessToken: String) = Result.failure<Pair<String, String?>>(Exception())
            override suspend fun signOut(accessToken: String) = Result.success(Unit)
            override suspend fun deleteMyData(accessToken: String) = Result.success(Unit)
        }
        val auth = com.whisperflow.ai.core.auth.AuthRepository(fakeRemote, store, cfg)
        val provider = object : com.whisperflow.ai.core.ai.AiProvider {
            override fun streamChat(messages: List<com.whisperflow.ai.core.ai.ChatMessage>, conversationId: String?) =
                kotlinx.coroutines.flow.emptyFlow<com.whisperflow.ai.core.ai.ChatStreamEvent>()
            override suspend fun rewrite(text: String, mode: com.whisperflow.ai.core.ai.RewriteMode, instruction: String?) =
                Result.failure<String>(Exception())
            override suspend fun summarize(text: String) = Result.failure<String>(Exception())
            override suspend fun translate(text: String, source: String?, target: String) = Result.failure<String>(Exception())
        }
        return com.whisperflow.ai.core.ai.AiRepository(
            cloudProvider = provider,
            localModel = com.whisperflow.ai.core.ai.UnavailableLocalModel(),
            authRepository = auth,
            config = cfg,
        )
    }
}
