package jp.example.uvland

import android.app.Activity
import android.app.AlertDialog
import android.app.PendingIntent
import android.content.Intent
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ArrayAdapter
import android.widget.AdapterView
import android.graphics.Color
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import com.hoho.android.usbserial.util.SerialInputOutputManager
import jp.example.uvland.databinding.ActivityMainBinding
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private lateinit var ui: ActivityMainBinding
    private lateinit var rxLog: RxLog
    private val main = Handler(Looper.getMainLooper())
    private val writer = Executors.newSingleThreadExecutor()
    private var port: UsbSerialPort? = null
    private var io: SerialInputOutputManager? = null

    private data class LcdPalette(val name: String, val pixel: Int, val background: Int)
    private val lcdPalettes = listOf(
        LcdPalette("アンバー（標準）", Color.rgb(16, 16, 16), Color.rgb(242, 162, 58)),
        LcdPalette("グリーン", Color.rgb(5, 28, 12), Color.rgb(145, 220, 130)),
        LcdPalette("ブルー", Color.rgb(5, 20, 38), Color.rgb(125, 195, 235)),
        LcdPalette("ホワイト", Color.rgb(20, 20, 20), Color.rgb(235, 238, 235)),
        LcdPalette("レッド", Color.rgb(38, 5, 5), Color.rgb(235, 125, 115))
    )

    // キープアライブ制御
    private var restart = true
    @Volatile private var sawFrame = false
    private var useFeatures = true
    private var connectedAt = 0L

    private val keepAlive = object : Runnable {
        override fun run() {
            if (useFeatures && !sawFrame && System.currentTimeMillis() - connectedAt > 4000) {
                useFeatures = false // RFログ非対応ファーム用に通常のキープアライブへ
            }
            if (useFeatures) {
                val f = Protocol.F_LOG or Protocol.F_HISTORY or (if (restart) Protocol.F_RESTART else 0)
                send(Protocol.keepAlive(f))
                restart = false
            } else {
                send(Protocol.KEEPALIVE)
            }
            main.postDelayed(this, 300)
        }
    }

    // ラベルとキーコード
    private val rows = listOf(
        listOf("SIDE1" to 18, "SIDE2" to 17),
        listOf("MENU" to 10, "▲" to 11, "▼" to 12, "EXIT" to 13),
        listOf("1" to 1, "2" to 2, "3" to 3),
        listOf("4" to 4, "5" to 5, "6" to 6),
        listOf("7" to 7, "8" to 8, "9" to 9),
        listOf("＊" to 14, "0" to 0, "F" to 15)
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = ActivityMainBinding.inflate(layoutInflater)
        setContentView(ui.root)
        setupLcdColor()
        RadioState.sendKey = { code, long -> send(Protocol.key(code, long)) }
        rxLog = RxLog(File(filesDir, "rxlog.dat"))
        ui.connect.setOnClickListener { if (port == null) connect() else disconnect("切断しました") }
        ui.logs.setOnClickListener { showLogs() }
        for (row in rows) {
            val line = LinearLayout(this)
            for ((label, code) in row) {
                val b = Button(this).apply {
                    text = label
                    minHeight = 0
                    minimumHeight = 0
                    minWidth = 0
                    minimumWidth = 0
                    setOnClickListener { send(Protocol.key(code, false)) }
                    setOnLongClickListener { send(Protocol.key(code, true)); true }
                }
                line.addView(b, LinearLayout.LayoutParams(0, -1, 1f))
            }
            ui.keypad.addView(line, LinearLayout.LayoutParams(-1, 0, 1f))
        }
    }

    private fun setupLcdColor() {
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item,
            lcdPalettes.map { it.name })
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        ui.lcdColor.adapter = adapter

        val prefs = getSharedPreferences("uv_remote_settings", MODE_PRIVATE)
        val saved = prefs.getInt("lcd_palette", 0).coerceIn(lcdPalettes.indices)
        ui.lcdColor.setSelection(saved, false)
        applyLcdPalette(saved)
        ui.lcdColor.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                applyLcdPalette(position)
                prefs.edit().putInt("lcd_palette", position).apply()
            }
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
    }

    private fun applyLcdPalette(index: Int) {
        val palette = lcdPalettes[index.coerceIn(lcdPalettes.indices)]
        ui.lcd.setPalette(palette.pixel, palette.background)
        RadioState.updatePalette(palette.pixel, palette.background)
    }

    private fun connect() {
        val usb = getSystemService(USB_SERVICE) as UsbManager
        val driver = UsbSerialProber.getDefaultProber().findAllDrivers(usb).firstOrNull()
        if (driver == null) { ui.status.text = "無線機が見つかりません"; return }
        if (!usb.hasPermission(driver.device)) {
            val flags = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            val pi = PendingIntent.getBroadcast(this, 0, Intent("USB_OK").setPackage(packageName), flags)
            usb.requestPermission(driver.device, pi)
            ui.status.text = "許可したら、もう一度「接続」を押してください"
            return
        }
        try {
            val connection = usb.openDevice(driver.device) ?: error("デバイスを開けません")
            val p = driver.ports[0]
            port = p
            p.open(connection)
            p.setParameters(38400, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
            p.dtr = true
            p.rts = true
            rxLog.reset()
            restart = true
            sawFrame = false
            useFeatures = true
            connectedAt = System.currentTimeMillis()
            val parser = Protocol.Parser(
                onFrame = { f -> sawFrame = true; main.post { ui.lcd.show(f); RadioState.updateFrame(f) } },
                onLog = { type, payload ->
                    sawFrame = true
                    if (type == 5) rxLog.onLive(payload) else rxLog.onHistory(payload)
                    main.post { refreshStatus() }
                }
            )
            io = SerialInputOutputManager(p, object : SerialInputOutputManager.Listener {
                override fun onNewData(data: ByteArray) = parser.feed(data)
                override fun onRunError(e: Exception) {
                    main.post { if (port === p) disconnect("接続が切れました") }
                }
            }).also { it.start() }
            ui.connect.text = "切断"
            refreshStatus()
            main.post(keepAlive)
        } catch (e: Exception) {
            disconnect("接続失敗: ${e.message}")
        }
    }

    private fun refreshStatus() {
        if (port == null) return
        val t = StringBuilder("接続中")
        if (rxLog.disabled) t.append(" | 本体のRF LOGが無効") else t.append(" | ログ ${rxLog.count()}件")
        rxLog.live?.let { t.append(" | ● %.5f MHz".format(it.mhz)) }
        ui.status.text = t
        RadioState.updateStatus(t.toString())
    }

    private fun showLogs() {
        val items = rxLog.newestFirst().map { it.label() }
        val b = AlertDialog.Builder(this).setTitle("RFログ (${items.size}件)")
        if (items.isEmpty()) b.setMessage("ログはありません") else b.setItems(items.toTypedArray(), null)
        b.setPositiveButton("CSV保存") { _, _ -> exportCsv() }
            .setNeutralButton("消去") { _, _ -> rxLog.clear(); refreshStatus() }
            .setNegativeButton("閉じる", null).show()
    }

    private fun exportCsv() {
        val name = "rxlog_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.JAPAN).format(Date()) + ".csv"
        val i = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("text/csv").putExtra(Intent.EXTRA_TITLE, name)
        startActivityForResult(i, 1)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data ?: return
        if (requestCode == 1 && resultCode == RESULT_OK) {
            val ok = runCatching {
                contentResolver.openOutputStream(uri)?.use { it.write(rxLog.toCsv().toByteArray()) }
            }.isSuccess
            ui.status.text = if (ok) "CSVを保存しました" else "CSV保存に失敗しました"
        }
    }

    private fun send(bytes: ByteArray) {
        val p = port ?: return
        writer.execute { runCatching { p.write(bytes, 500) } }
    }

    private fun disconnect(message: String) {
        main.removeCallbacks(keepAlive)
        io?.stop()
        io = null
        runCatching { port?.close() }
        port = null
        ui.status.text = message
        RadioState.updateStatus(message)
        ui.connect.text = "接続"
    }

    override fun onDestroy() {
        disconnect("")
        RadioState.sendKey = null
        writer.shutdown()
        super.onDestroy()
    }
}
