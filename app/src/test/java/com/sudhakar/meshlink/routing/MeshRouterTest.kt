package com.sudhakar.meshlink.routing

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MeshRouterTest {

    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    @Test
    fun createAndSendMessage_broadcastsDefaultTtlAndDeduplicatesEcho() {
        val sent = mutableListOf<Pair<String, ByteArray>>()
        val delivered = mutableListOf<MeshPacket>()
        val logs = mutableListOf<Pair<String, String>>()

        val router = MeshRouter(
            localAliasProvider = { "PhoneA" },
            connectedPeerIdsProvider = { setOf("epB", "epC") },
            sendBytes = { id, bytes -> sent += id to bytes },
            onMessageDelivered = { delivered += it },
            onRoutingLog = { tag, msg -> logs += tag to msg },
            clock = { 1766412600000L },
            idGenerator = { "msg-1" }
        )

        val packet = router.createAndSendMessage("  Hello mesh!  ")
        assertNotNull(packet)
        assertEquals("msg-1", packet!!.messageId)
        assertEquals("PhoneA", packet.senderName)
        assertEquals("Hello mesh!", packet.text)
        assertEquals(3, packet.ttl)
        assertEquals(listOf("PhoneA"), packet.hopPath)
        assertEquals(setOf("epB", "epC"), sent.map { it.first }.toSet())

        val wireJson = sent.first().second.decodeToString()
        assertTrue(wireJson.contains("\"ttl\":3"))

        // Echo of own message back from epB must be dropped as duplicate.
        router.onReceiveBytes("epB", sent.first().second)
        assertTrue(delivered.isEmpty())
        assertTrue(logs.any { it.second == "DROPPED (Duplicate) id=msg-1" })
    }

    @Test
    fun createAndSendMessage_blankReturnsNull() {
        val sent = mutableListOf<Pair<String, ByteArray>>()
        val router = MeshRouter(
            localAliasProvider = { "PhoneA" },
            connectedPeerIdsProvider = { setOf("epB") },
            sendBytes = { id, bytes -> sent += id to bytes },
            onMessageDelivered = {},
            onRoutingLog = { _, _ -> }
        )

        assertNull(router.createAndSendMessage("   "))
        assertTrue(sent.isEmpty())
    }

    @Test
    fun onReceiveBytes_deliversDecrementsTtlAppendsAliasAndExcludesSource() {
        val sent = mutableListOf<Pair<String, ByteArray>>()
        val delivered = mutableListOf<MeshPacket>()
        val logs = mutableListOf<Pair<String, String>>()

        val router = MeshRouter(
            localAliasProvider = { "PhoneB" },
            connectedPeerIdsProvider = { setOf("epA", "epC", "epD") },
            sendBytes = { id, bytes -> sent += id to bytes },
            onMessageDelivered = { delivered += it },
            onRoutingLog = { tag, msg -> logs += tag to msg }
        )

        val incoming = MeshPacket(
            messageId = "u1",
            senderName = "PhoneA",
            text = "Relay test",
            timestamp = 1766412600000L,
            ttl = 3,
            hopPath = listOf("PhoneA")
        )
        val raw = json.encodeToString(MeshPacket.serializer(), incoming).encodeToByteArray()

        router.onReceiveBytes("epA", raw)

        assertEquals(listOf(incoming), delivered)
        assertEquals(setOf("epC", "epD"), sent.map { it.first }.toSet())
        val forwarded = json.decodeFromString(MeshPacket.serializer(), sent.first().second.decodeToString())
        assertEquals(2, forwarded.ttl)
        assertEquals(listOf("PhoneA", "PhoneB"), forwarded.hopPath)
        assertTrue(logs.any { it.second == "FORWARDED id=u1 ttl=2 to 2 peers" })
    }

    @Test
    fun onReceiveBytes_ttlOneDeliversAndStopsWithoutForwarding() {
        val sent = mutableListOf<Pair<String, ByteArray>>()
        val delivered = mutableListOf<MeshPacket>()
        val logs = mutableListOf<Pair<String, String>>()

        val router = MeshRouter(
            localAliasProvider = { "PhoneC" },
            connectedPeerIdsProvider = { setOf("epB", "epD") },
            sendBytes = { id, bytes -> sent += id to bytes },
            onMessageDelivered = { delivered += it },
            onRoutingLog = { tag, msg -> logs += tag to msg }
        )

        val incoming = MeshPacket(
            messageId = "u2",
            senderName = "PhoneA",
            text = "Last hop",
            timestamp = 1766412600000L,
            ttl = 1,
            hopPath = listOf("PhoneA", "PhoneB")
        )
        router.onReceiveBytes("epB", json.encodeToString(MeshPacket.serializer(), incoming).encodeToByteArray())

        assertEquals(listOf(incoming), delivered)
        assertTrue(sent.isEmpty())
        assertTrue(logs.any { it.second == "STOPPED (TTL Expired) id=u2" })
    }

    @Test
    fun preloadSeenIds_preventsRedeliveryAfterRestart() {
        val sent = mutableListOf<Pair<String, ByteArray>>()
        val delivered = mutableListOf<MeshPacket>()
        val logs = mutableListOf<Pair<String, String>>()

        val router = MeshRouter(
            localAliasProvider = { "PhoneB" },
            connectedPeerIdsProvider = { setOf("epA", "epC") },
            sendBytes = { id, bytes -> sent += id to bytes },
            onMessageDelivered = { delivered += it },
            onRoutingLog = { tag, msg -> logs += tag to msg }
        )
        router.preloadSeenIds(listOf("persisted-id"))

        val incoming = MeshPacket(
            messageId = "persisted-id",
            senderName = "PhoneA",
            text = "Old message",
            timestamp = 1766412600000L,
            ttl = 3,
            hopPath = listOf("PhoneA")
        )
        router.onReceiveBytes("epA", json.encodeToString(MeshPacket.serializer(), incoming).encodeToByteArray())

        assertTrue(delivered.isEmpty())
        assertTrue(sent.isEmpty())
        assertTrue(logs.any { it.second == "DROPPED (Duplicate) id=persisted-id" })
    }

    @Test
    fun onReceiveBytes_ignoresMalformedJsonAndInvalidUtf8Safely() {
        val delivered = mutableListOf<MeshPacket>()
        val logs = mutableListOf<Pair<String, String>>()

        val router = MeshRouter(
            localAliasProvider = { "PhoneB" },
            connectedPeerIdsProvider = { setOf("epA") },
            sendBytes = { _, _ -> },
            onMessageDelivered = { delivered += it },
            onRoutingLog = { tag, msg -> logs += tag to msg }
        )

        router.onReceiveBytes("epA", "{broken json".encodeToByteArray())
        router.onReceiveBytes("epA", byteArrayOf(0xFF.toByte(), 0xFE.toByte()))
        router.onReceiveBytes("epA", """{"messageId":"","senderName":"A","text":"hi","timestamp":1,"ttl":3,"hopPath":["A"]}""".encodeToByteArray())

        assertTrue(delivered.isEmpty())
        assertEquals(3, logs.count { it.first == MeshRouter.TAG_ERROR })
    }
}
