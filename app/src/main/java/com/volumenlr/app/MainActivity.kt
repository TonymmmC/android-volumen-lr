package com.volumenlr.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView

/**
 * Pantalla principal: un interruptor para activar y dos controles (L y R).
 * La interfaz se arma en código para que el proyecto no necesite librerías extra.
 */
class MainActivity : Activity() {

    private lateinit var powerSwitch: Switch
    private lateinit var statusView: TextView
    private lateinit var leftRow: SideRow
    private lateinit var rightRow: SideRow
    private var updating = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(24))
        }

        powerSwitch = Switch(this).apply {
            text = "Activar ajuste L / R"
            textSize = 20f
            setOnCheckedChangeListener { _, on -> if (!updating) setPower(on) }
        }
        root.addView(powerSwitch, matchWrap())

        statusView = TextView(this).apply {
            textSize = 14f
            setPadding(0, dp(6), 0, dp(12))
        }
        root.addView(statusView, matchWrap())

        leftRow = SideRow("Izquierdo (L)", TestTone.Side.LEFT,
            get = { Prefs.leftDb(this) }, set = { Prefs.setLeftDb(this, it) })
        rightRow = SideRow("Derecho (R)", TestTone.Side.RIGHT,
            get = { Prefs.rightDb(this) }, set = { Prefs.setRightDb(this, it) })
        root.addView(leftRow.view, matchWrap())
        root.addView(rightRow.view, matchWrap())

        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        buttons.addView(Button(this).apply {
            text = "Poner los dos en 0"
            setOnClickListener {
                Prefs.setLeftDb(this@MainActivity, 0)
                Prefs.setRightDb(this@MainActivity, 0)
                onSettingsChanged()
            }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        buttons.addView(Button(this).apply {
            text = "Tono por los dos"
            setOnClickListener { TestTone.play(TestTone.Side.BOTH) }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(buttons, matchWrap())

        root.addView(sectionTitle("Opciones"), matchWrap())

        if (BalanceService.perAppModeSupported) {
            root.addView(CheckBox(this).apply {
                text = "Modo por app (pruébalo si el normal no cambia nada)"
                isChecked = Prefs.perAppMode(this@MainActivity)
                setOnCheckedChangeListener { _, on ->
                    Prefs.setPerAppMode(this@MainActivity, on)
                    onSettingsChanged()
                }
            }, matchWrap())
        }

        root.addView(CheckBox(this).apply {
            text = "Invertir lados (si al subir L se oye más fuerte el derecho)"
            isChecked = Prefs.swapSides(this@MainActivity)
            setOnCheckedChangeListener { _, on ->
                Prefs.setSwapSides(this@MainActivity, on)
                onSettingsChanged()
            }
        }, matchWrap())

        root.addView(TextView(this).apply {
            textSize = 13f
            alpha = 0.75f
            setPadding(0, dp(12), 0, 0)
            text = "Cómo usarlo:\n" +
                "1. Activa el interruptor de arriba.\n" +
                "2. Toca \"Probar\" en cada lado y sube el izquierdo hasta que suene igual que el derecho.\n" +
                "3. Puedes cerrar la app: el ajuste sigue activo. En la notificación tienes L − / L + y Apagar.\n\n" +
                "Notas: funciona con música, videos y la mayoría de apps. Las llamadas telefónicas " +
                "no pasan por este ajuste. Si el sonido se distorsiona al subir mucho, baja un poco " +
                "el volumen del teléfono y sube el lado débil."
        }, matchWrap())

        // En tablet (como la Alcatel 9027W) el contenido se centra con un ancho máximo
        // de 600 dp, para que las barras no queden demasiado largas.
        val screenDp = resources.configuration.screenWidthDp
        val contentWidth = if (screenDp > 640) dp(600) else ViewGroup.LayoutParams.MATCH_PARENT
        val frame = FrameLayout(this).apply {
            addView(root, FrameLayout.LayoutParams(contentWidth, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER_HORIZONTAL))
        }
        setContentView(ScrollView(this).apply { addView(frame) })

        askNotificationPermission()
    }

    override fun onResume() {
        super.onResume()
        BalanceService.onChange = { runOnUiThread { refresh() } }
        refresh()
    }

    override fun onPause() {
        BalanceService.onChange = null
        TestTone.stop()
        super.onPause()
    }

    private fun setPower(on: Boolean) {
        if (on) {
            val i = Intent(this, BalanceService::class.java).setAction(BalanceService.ACTION_START)
            startForegroundService(i)
            // El servicio avisa cuando está listo y entonces se refresca la pantalla.
            statusView.text = "Activando…"
        } else {
            Prefs.setEnabled(this, false)
            stopService(Intent(this, BalanceService::class.java))
            refresh()
        }
    }

    private fun onSettingsChanged() {
        BalanceService.instance?.applySettings()
        refresh()
    }

    private fun refresh() {
        updating = true
        val running = BalanceService.instance != null
        powerSwitch.isChecked = running
        statusView.text = if (running) BalanceService.statusText else "Apagado"
        leftRow.refresh()
        rightRow.refresh()
        updating = false
    }

    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    // ---------- Fila de un lado: etiqueta, barra, botones − / + y "Probar" ----------

    private inner class SideRow(
        private val name: String,
        private val side: TestTone.Side,
        private val get: () -> Int,
        private val set: (Int) -> Unit,
    ) {
        private val label = TextView(this@MainActivity).apply {
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(12), 0, dp(4))
        }
        private val seek = SeekBar(this@MainActivity).apply {
            max = Prefs.MAX_DB - Prefs.MIN_DB
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, progress: Int, fromUser: Boolean) {
                    if (fromUser && !updating) {
                        set(progress + Prefs.MIN_DB)
                        onSettingsChanged()
                    }
                }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
        }

        val view: View = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            addView(label)
            addView(seek, matchWrap())
            val row = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            row.addView(smallButton("−") { step(-1) }, weight())
            row.addView(smallButton("+") { step(+1) }, weight())
            row.addView(smallButton("Probar") { TestTone.play(side) }, weight())
            addView(row, matchWrap())
        }

        private fun step(delta: Int) {
            set(get() + delta)
            onSettingsChanged()
        }

        fun refresh() {
            val db = get()
            label.text = "$name:  ${Prefs.format(db)}"
            seek.progress = db - Prefs.MIN_DB
        }
    }

    // ---------- Pequeñas ayudas de diseño ----------

    private fun smallButton(text: String, onClick: () -> Unit) = Button(this).apply {
        this.text = text
        textSize = 18f
        setOnClickListener { onClick() }
    }

    private fun sectionTitle(text: String) = TextView(this).apply {
        this.text = text
        textSize = 16f
        setTypeface(typeface, Typeface.BOLD)
        setPadding(0, dp(20), 0, dp(4))
    }

    private fun weight() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

    private fun matchWrap() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    )

    private fun dp(v: Int) = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics
    ).toInt()
}
