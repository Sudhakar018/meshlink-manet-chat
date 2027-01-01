package com.sudhakar.meshlink.routing

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM unit tests for [MeshRouter] covering UT-01 through UT-07 using an in-memory
 * multi-node fake transport queue (no Android Context or Robolectric required).
 */
class MeshRouterTest {

    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    private class SentFrame(
        val fromEndpointId: String,
        val toEndpointId: String,
        val bytes: ByteArray
    )

    private class FakeMeshNode(
        val alias: String,
        val endpointId: String,
        private val network: FakeMeshNetwork,
        fixedId: String? = null
    ) {
        val neighbors: MutableSet<String> = linkedSetOf()
        val delivered: MutableList<MeshPacket> = mutableListOf()
        val sentFrames: MutableList<SentFrame> = mutableListOf()
        val logs: MutableList<Pair<String, String>> = mutableListOf()

        val router: MeshRouter = MeshRouter(
            localAliasProvider = { alias },
            connectedPeerIdsProvider = { neighbors.toSet() },
            sendBytes = { targetEndpointId, bytes ->
                val frame = SentFrame(endpointId, targetEndpointId, bytes)
                sentFrames += frame
                network.enqueue(frame)
            },
            onMessageDelivered = { delivered += it },
            onRoutingLog = { tag, msg -> logs += tag to msg },
            clock = { TEST_TIMESTAMP },
            idGenerator = { fixedId ?: "msg-default" }
        )
    }

    private class FakeMeshNetwork {
        private val nodesByEndpoint: MutableMap<String, FakeMeshNode> = linkedMapOf()
        private val queue: ArrayDeque<SentFrame> = ArrayDeque()

        fun addNode(alias: String, endpointId: String, fixedId: String? = null): FakeMeshNode {
            val node = FakeMeshNode(alias, endpointId, this, fixedId)
            nodesByEndpoint[endpointId] = node
            return node
        }

        fun connect(a: FakeMeshNode, b: FakeMeshNode) {
            a.neighbors += b.endpointId
            b.neighbors += a.endpointId
        }

        fun enqueue(frame: SentFrame) {
            queue.addLast(frame)
        }

        fun inject(fromEndpointId: String, to: FakeMeshNode, bytes: ByteArray) {
            queue.addLast(SentFrame(fromEndpointId, to.endpointId, bytes))
        }

        /**
         * Delivers queued packets in FIFO wave order and guards against broadcast storms.
         * Returns the total number of frame deliveries processed.
         */
        fun drain(maxDeliveries: Int = 50): Int {
            var count = 0
            while (queue.isNotEmpty()) {
                count += 1
                assertTrue(
                    "Broadcast storm detected: exceeded $maxDeliveries deliveries",
                    count <= maxDeliveries
                )
                val frame = queue.removeFirst()
                val receiver = nodesByEndpoint[frame.toEndpointId]
                    ?: error("Unknown target endpointId: ${frame.toEndpointId}")
                receiver.router.onReceiveBytes(frame.fromEndpointId, frame.bytes)
            }
            return count
        }
    }

    private fun encodePacket(packet: MeshPacket): ByteArray =
        json.encodeToString(MeshPacket.serializer(), packet).encodeToByteArray()

    private fun decodePacket(bytes: ByteArray): MeshPacket =
        json.decodeFromString(MeshPacket.serializer(), bytes.decodeToString())

    @Test
    fun ut01_directOneHopDelivery() {
        val network = FakeMeshNetwork()
        val nodeA = network.addNode(alias = "PhoneA", endpointId = "epA", fixedId = "msg-ut01")
        val nodeB = network.addNode(alias = "PhoneB", endpointId = "epB")
        network.connect(nodeA, nodeB)

        val sent = nodeA.router.createAndSendMessage("  Hello PhoneB!  ")
        assertNotNull(sent)
        assertEquals("msg-ut01", sent!!.messageId)
        assertEquals("PhoneA", sent.senderName)
        assertEquals("Hello PhoneB!", sent.text)
        assertEquals(3, sent.ttl)
        assertEquals(listOf("PhoneA"), sent.hopPath)

        val deliveries = network.drain()
        assertEquals(1, deliveries)
        assertTrue(nodeA.delivered.isEmpty())
        assertEquals(1, nodeB.delivered.size)

        val received = nodeB.delivered.single()
        assertEquals("msg-ut01", received.messageId)
        assertEquals("PhoneA", received.senderName)
        assertEquals("Hello PhoneB!", received.text)
        assertEquals(3, received.ttl)
        assertEquals(listOf("PhoneA"), received.hopPath)
        assertEquals(listOf("epB"), nodeA.sentFrames.map { it.toEndpointId })
        assertTrue(nodeB.sentFrames.isEmpty())
    }

    @Test
    fun ut02_threeNodeMultiHopChain() {
        val network = FakeMeshNetwork()
        val nodeA = network.addNode(alias = "PhoneA", endpointId = "epA", fixedId = "msg-ut02")
        val nodeB = network.addNode(alias = "PhoneB", endpointId = "epB")
        val nodeC = network.addNode(alias = "PhoneC", endpointId = "epC")
        network.connect(nodeA, nodeB)
        network.connect(nodeB, nodeC)

        nodeA.router.createAndSendMessage("2-hop relay test")
        val deliveries = network.drain()

        assertEquals(2, deliveries)
        assertTrue(nodeA.delivered.isEmpty())

        // Node B receives the original packet and forwards only to C with decremented TTL.
        assertEquals(1, nodeB.delivered.size)
        assertEquals(3, nodeB.delivered.single().ttl)
        assertEquals(listOf("PhoneA"), nodeB.delivered.single().hopPath)
        assertEquals(listOf("epC"), nodeB.sentFrames.map { it.toEndpointId })
        assertTrue(nodeB.logs.any { it.second == "FORWARDED id=msg-ut02 ttl=2 to 1 peers" })

        val relayedBytes = nodeB.sentFrames.single().bytes
        val relayedPacket = decodePacket(relayedBytes)
        assertEquals(2, relayedPacket.ttl)
        assertEquals(listOf("PhoneA", "PhoneB"), relayedPacket.hopPath)

        // Node C receives the relayed packet with ttl=2 and hopPath=[PhoneA, PhoneB].
        assertEquals(1, nodeC.delivered.size)
        val receivedAtC = nodeC.delivered.single()
        assertEquals("msg-ut02", receivedAtC.messageId)
        assertEquals("PhoneA", receivedAtC.senderName)
        assertEquals("2-hop relay test", receivedAtC.text)
        assertEquals(2, receivedAtC.ttl)
        assertEquals(listOf("PhoneA", "PhoneB"), receivedAtC.hopPath)
        assertTrue(nodeC.sentFrames.isEmpty())
    }

    @Test
    fun ut03_fourNodeTtlExpiry() {
        val network = FakeMeshNetwork()
        val nodeA = network.addNode(alias = "PhoneA", endpointId = "epA", fixedId = "msg-ut03-default")
        val nodeB = network.addNode(alias = "PhoneB", endpointId = "epB")
        val nodeC = network.addNode(alias = "PhoneC", endpointId = "epC")
        val nodeD = network.addNode(alias = "PhoneD", endpointId = "epD")
        network.connect(nodeA, nodeB)
        network.connect(nodeB, nodeC)
        network.connect(nodeC, nodeD)

        // Part 1: Default TTL=3 travels A -> B (3) -> C (2) -> D (1), stopping at D.
        nodeA.router.createAndSendMessage("3-hop chain")
        assertEquals(3, network.drain())
        assertEquals(1, nodeD.delivered.size)
        assertEquals(1, nodeD.delivered.single().ttl)
        assertEquals(listOf("PhoneA", "PhoneB", "PhoneC"), nodeD.delivered.single().hopPath)
        assertTrue(nodeD.sentFrames.isEmpty())
        assertTrue(nodeD.logs.any { it.second == "STOPPED (TTL Expired) id=msg-ut03-default" })

        // Part 2: Inject TTL=2 into B so C hits ttl==1 even while directly connected to D.
        val shortTtlPacket = MeshPacket(
            messageId = "msg-ut03-short",
            senderName = "PhoneA",
            text = "Expires at C",
            timestamp = TEST_TIMESTAMP,
            ttl = 2,
            hopPath = listOf("PhoneA")
        )
        nodeC.sentFrames.clear()
        nodeD.delivered.clear()
        network.inject(fromEndpointId = nodeA.endpointId, to = nodeB, bytes = encodePacket(shortTtlPacket))
        assertEquals(2, network.drain())

        assertEquals(1, nodeC.delivered.count { it.messageId == "msg-ut03-short" })
        assertTrue(nodeC.sentFrames.isEmpty())
        assertTrue(nodeC.logs.any { it.second == "STOPPED (TTL Expired) id=msg-ut03-short" })
        assertTrue(nodeD.delivered.isEmpty())
    }

    @Test
    fun ut04_cyclicTriangleLoopPrevention() {
        val network = FakeMeshNetwork()
        val nodeA = network.addNode(alias = "PhoneA", endpointId = "epA", fixedId = "msg-ut04")
        val nodeB = network.addNode(alias = "PhoneB", endpointId = "epB")
        val nodeC = network.addNode(alias = "PhoneC", endpointId = "epC")
        network.connect(nodeA, nodeB)
        network.connect(nodeB, nodeC)
        network.connect(nodeC, nodeA)

        val originPacket = nodeA.router.createAndSendMessage("Triangle broadcast")
        assertNotNull(originPacket)

        val deliveries = network.drain(maxDeliveries = 50)
        // A -> B, A -> C, then B -> C (dup), C -> B (dup): terminates cleanly in 4 deliveries.
        assertEquals(4, deliveries)
        assertTrue(nodeA.delivered.isEmpty())
        assertEquals(1, nodeB.delivered.size)
        assertEquals(1, nodeC.delivered.size)
        assertTrue(nodeB.logs.any { it.second == "DROPPED (Duplicate) id=msg-ut04" })
        assertTrue(nodeC.logs.any { it.second == "DROPPED (Duplicate) id=msg-ut04" })

        // Even if an echo of A's own packet arrives back from B, A drops it without redelivery.
        network.inject(fromEndpointId = nodeB.endpointId, to = nodeA, bytes = encodePacket(originPacket!!))
        assertEquals(1, network.drain(maxDeliveries = 10))
        assertTrue(nodeA.delivered.isEmpty())
        assertTrue(nodeA.logs.any { it.second == "DROPPED (Duplicate) id=msg-ut04" })
    }

    @Test
    fun ut05_appRestartDeduplication() {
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
        router.preloadSeenIds(listOf("persisted-id", "   "))

        val incoming = MeshPacket(
            messageId = "persisted-id",
            senderName = "PhoneA",
            text = "Already stored in Room",
            timestamp = TEST_TIMESTAMP,
            ttl = 3,
            hopPath = listOf("PhoneA")
        )
        router.onReceiveBytes("epA", encodePacket(incoming))

        assertTrue(delivered.isEmpty())
        assertTrue(sent.isEmpty())
        assertTrue(logs.any { it.second == "DROPPED (Duplicate) id=persisted-id" })
    }

    @Test
    fun ut06_malformedPayloadResilience() {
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

        router.onReceiveBytes("epA", "{broken json".encodeToByteArray())
        router.onReceiveBytes("epA", byteArrayOf(0xFF.toByte(), 0xFE.toByte()))
        router.onReceiveBytes("epA", ByteArray(0))
        router.onReceiveBytes(
            "epA",
            """{"messageId":"","senderName":"A","text":"hi","timestamp":1,"ttl":3,"hopPath":["A"]}"""
                .encodeToByteArray()
        )

        assertTrue(delivered.isEmpty())
        assertTrue(sent.isEmpty())
        assertEquals(4, logs.count { it.first == MeshRouter.TAG_ERROR })
    }

    @Test
    fun ut07_sourceExclusionCheck() {
        val network = FakeMeshNetwork()
        val nodeA = network.addNode(alias = "PhoneA", endpointId = "epA")
        val nodeB = network.addNode(alias = "PhoneB", endpointId = "epB")
        val nodeC = network.addNode(alias = "PhoneC", endpointId = "epC")
        val nodeD = network.addNode(alias = "PhoneD", endpointId = "epD")
        network.connect(nodeB, nodeA)
        network.connect(nodeB, nodeC)
        network.connect(nodeB, nodeD)

        val incoming = MeshPacket(
            messageId = "msg-ut07",
            senderName = "PhoneA",
            text = "Source exclusion check",
            timestamp = TEST_TIMESTAMP,
            ttl = 3,
            hopPath = listOf("PhoneA")
        )
        network.inject(fromEndpointId = nodeA.endpointId, to = nodeB, bytes = encodePacket(incoming))
        network.drain()

        assertEquals(listOf(incoming), nodeB.delivered)
        assertEquals(setOf("epC", "epD"), nodeB.sentFrames.map { it.toEndpointId }.toSet())
        assertTrue(nodeB.sentFrames.none { it.toEndpointId == nodeA.endpointId })
        assertTrue(nodeA.delivered.isEmpty())
        assertTrue(nodeB.logs.any { it.second == "FORWARDED id=msg-ut07 ttl=2 to 2 peers" })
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

    companion object {
        private const val TEST_TIMESTAMP = 1766412600000L
    }
}
