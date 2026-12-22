package jp.example.uvland

import android.content.Intent
import android.graphics.Bitmap
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.Session
import androidx.car.app.SessionInfo
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.CarIcon
import androidx.car.app.model.Header
import androidx.car.app.model.Pane
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.validation.HostValidator
import androidx.core.graphics.drawable.IconCompat

class UvCarAppService : CarAppService() {
    override fun createHostValidator(): HostValidator = HostValidator.ALLOW_ALL_HOSTS_VALIDATOR

    override fun onCreateSession(): Session = createUvSession()

    override fun onCreateSession(sessionInfo: SessionInfo): Session = createUvSession()

    private fun createUvSession(): Session = object : Session() {
        override fun onCreateScreen(intent: Intent): Screen = UvCarScreen(carContext)
    }
}

private class UvCarScreen(carContext: CarContext) : Screen(carContext) {
    private val stateListener: () -> Unit = { invalidate() }

    init { RadioState.addListener(stateListener) }

    override fun onGetTemplate(): Template {
        val lcdBitmap = makeLcdBitmap()
        val lcdIcon = CarIcon.Builder(IconCompat.createWithBitmap(lcdBitmap)).build()
        val lcdRow = Row.Builder()
            .setTitle("無線機 LCD")
            .setImage(lcdIcon, Row.IMAGE_TYPE_LARGE)
            .build()
        val statusRow = Row.Builder()
            .setTitle(RadioState.status)
            .addText("USB接続したUV-K1 RxJaの表示")
            .build()

        val pane = Pane.Builder()
            .addRow(lcdRow)
            .addRow(statusRow)
            .addAction(keyAction("▲", 11))
            .addAction(keyAction("▼", 12))
            .build()

        val strip = androidx.car.app.model.ActionStrip.Builder()
            .addAction(keyAction("MENU", 10))
            .addAction(keyAction("EXIT", 13))
            .build()

        return PaneTemplate.Builder(pane)
            .setHeader(Header.Builder().setTitle("UV-Remote").setStartHeaderAction(Action.APP_ICON).build())
            .setActionStrip(strip)
            .build()
    }

    private fun keyAction(label: String, code: Int): Action = Action.Builder()
        .setTitle(label)
        .setOnClickListener { RadioState.sendKey?.invoke(code, false) }
        .build()

    private fun makeLcdBitmap(): Bitmap {
        val bitmap = Bitmap.createBitmap(128, 64, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(128 * 64)
        val frame = RadioState.frame
        val fg = RadioState.pixelColor
        val bg = RadioState.backgroundColor
        for (i in pixels.indices) {
            val on = ((frame[i / 8].toInt() ushr (i % 8)) and 1) == 1
            pixels[i] = if (on) fg else bg
        }
        bitmap.setPixels(pixels, 0, 128, 0, 0, 128, 64)
        return bitmap
    }
}
