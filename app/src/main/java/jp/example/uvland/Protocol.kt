package jp.example.uvland

/** K5Viewer 通信。定数はすべてここに集約。 */
object Protocol {
    val KEEPALIVE = byteArrayOf(0x55, 0xAA.toByte(), 0, 0)

    // 長押しの 0x80 は要確認
    fun key(code: Int, long: Boolean) = byteArrayOf(
        0xAA.toByte(), 0x55, 3, (if (long) code or 0x80 else code).toByte()
    )

    /** 受信: AA 55 type lenHi lenLo payload。type 1=全画面, 2=差分(番号+8byte) */
    class Parser(private val onFrame: (ByteArray) -> Unit) {
        private val frame = ByteArray(1024)
        private var buf = ByteArray(0)

        fun feed(data: ByteArray) {
            buf += data
            var p = 0
            while (buf.size - p >= 5) {
                if (buf[p] != 0xAA.toByte() || buf[p + 1] != 0x55.toByte()) { p++; continue }
                val type = buf[p + 2].toInt()
                val len = (buf[p + 3].toInt() and 0xFF shl 8) or (buf[p + 4].toInt() and 0xFF)
                val valid = (type == 1 && len == 1024) || (type == 2 && len <= 1152 && len % 9 == 0)
                if (!valid) { p += 2; continue }
                if (buf.size - p < 5 + len) break
                val s = p + 5
                if (type == 1) {
                    buf.copyInto(frame, 0, s, s + len)
                } else {
                    for (i in s until s + len step 9) {
                        val n = buf[i].toInt() and 0xFF
                        if (n < 128) buf.copyInto(frame, n * 8, i + 1, i + 9)
                    }
                }
                onFrame(frame.copyOf())
                p += 5 + len
            }
            buf = buf.copyOfRange(p, buf.size)
        }
    }
}
