package nl.hnogames.domoticz.sensors.source

/** A watch which answers with the bytes which the test of the wear module expects it to send. */
class FakeWatch : WatchLink {
    var nodes: Set<String>? = setOf("a")
    var capable: Set<String>? = setOf("a")
    var reply: ByteArray? = """{"v":1,"battery":80,"charging":true,"onWrist":false}""".toByteArray()
    var looked = 0
    var asked = 0
    var node: String? = null

    override fun connected() = nodes.also { looked++ }
    override fun withApp() = capable
    override fun ask(node: String): ByteArray? {
        asked++
        this.node = node
        return reply
    }
}
