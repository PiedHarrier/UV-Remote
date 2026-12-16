package jp.example.uvland

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View

class LcdView(context: Context, attrs: AttributeSet?) : View(context, attrs) {
    private val bitmap = Bitmap.createBitmap(128, 64, Bitmap.Config.ARGB_8888)
    private val pixels = IntArray(128 * 64)
    private val paint = Paint().apply { isFilterBitmap = false }
    private val dst = RectF()
    private var pixelColor = Color.rgb(16, 16, 16)
    private var backgroundColor = Color.rgb(242, 162, 58)

    init { show(ByteArray(1024)) }

    /** LCDのドット色と背景色を変更する */
    fun setPalette(pixel: Int, background: Int) {
        pixelColor = pixel
        backgroundColor = background
        invalidate()
    }

    fun show(frame: ByteArray) {
        for (i in pixels.indices) {
            val on = (frame[i / 8].toInt() shr (i % 8)) and 1 == 1
            pixels[i] = if (on) pixelColor else backgroundColor
        }
        bitmap.setPixels(pixels, 0, 128, 0, 0, 128, 64)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val scale = minOf(width / 128f, height / 64f)
        val w = 128 * scale
        val h = 64 * scale
        dst.set((width - w) / 2, (height - h) / 2, (width + w) / 2, (height + h) / 2)
        canvas.drawBitmap(bitmap, null, dst, paint)
    }
}
