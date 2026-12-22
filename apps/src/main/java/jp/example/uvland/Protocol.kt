package jp.example.uvland

/** K5Viewer 通信。定数はすべてここに集約。 */
object Protocol {
    val KEEPALIVE = byteArrayOf(0x55, 0xAA.toByte(), 0, 0)

    const val F_LOG = 0x01
    const val F_HISTORY = 0x02
    const val F_RESTART = 0x80

    /** 機能付きキープアライブ: 55 AA 05 <flags> */
    fun keepAlive(flags: Int) = byteArrayOf(0x55, 0xAA.toByte(), 5, flags.toByte())

    /** 短押し: AA 55 03 key / 長押し: AA 55 04 key */
    fun key(code: Int, long: Boolean) =
        byteArrayOf(0xAA.toByte(), 0x55, if (long) 4 else 3, code.toByte())

    /**
     * 受信: AA 55 type lenHi lenLo payload 0A
     * 1=全画面, 2=差分(番号+8byte), 5=RFログ(ライブ), 6=RFログ(履歴)
     */
    class Parser(
        private val onFrame: (ByteArray) -> Unit,
        private val onLog: (type: Int, payload: ByteArray) -> Unit
    ) {
        private val frame = ByteArray(1024)
        private var buf = ByteArray(0)

        fun feed(data: ByteArray) {
            buf += data
            var p = 0
            while (buf.size - p >= 5) {
                if (buf[p] != 0xAA.toByte() || buf[p + 1] != 0x55.toByte()) { p++; continue }
                val type = buf[p + 2].toInt()
                val len = (buf[p + 3].toInt() and 0xFF shl 8) or (buf[p + 4].toInt() and 0xFF)
                val valid = (type == 1 && len == 1024) ||
                    (type == 2 && len <= 1152 && len % 9 == 0) ||
                    (type == 5 && (len == 4 || len == 4 + 65 * RxLog.ROW)) ||
                    (type == 6 && len == 64 * RxLog.ROW)
                if (!valid) { p += 2; continue }
                if (buf.size - p < 5 + len) break
                val s = p + 5
                when (type) {
                    1 -> { buf.copyInto(frame, 0, s, s + len); onFrame(frame.copyOf()) }
                    2 -> {
                        for (i in s until s + len step 9) {
                            val n = buf[i].toInt() and 0xFF
                            if (n < 128) buf.copyInto(frame, n * 8, i + 1, i + 9)
                        }
                        onFrame(frame.copyOf())
                    }
                    else -> onLog(type, buf.copyOfRange(s, s + len))
                }
                p += 5 + len
            }
            buf = buf.copyOfRange(p, buf.size)
        }
    }
}
