package jp.example.uvland

import java.util.concurrent.CopyOnWriteArrayList

/** USBで受信したLCD状態をスマホ画面とAndroid Auto画面で共有する。 */
object RadioState {
    @Volatile var frame: ByteArray = ByteArray(1024)
        private set
    @Volatile var pixelColor: Int = android.graphics.Color.rgb(16, 16, 16)
        private set
    @Volatile var backgroundColor: Int = android.graphics.Color.rgb(242, 162, 58)
        private set
    @Volatile var status: String = "未接続"
        private set
    @Volatile var sendKey: ((Int, Boolean) -> Unit)? = null

    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    fun addListener(listener: () -> Unit) { listeners.addIfAbsent(listener) }
    fun removeListener(listener: () -> Unit) { listeners.remove(listener) }
    private fun notifyChanged() { listeners.forEach { it.invoke() } }

    fun updateFrame(value: ByteArray) {
        if (value.size >= 1024) frame = value.copyOfRange(0, 1024)
        notifyChanged()
    }
    fun updatePalette(pixel: Int, background: Int) {
        pixelColor = pixel
        backgroundColor = background
        notifyChanged()
    }
    fun updateStatus(value: String) {
        status = value
        notifyChanged()
    }
}
