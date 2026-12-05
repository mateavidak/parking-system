package rs.ac.uns.ftn.sep.bankmobile

import android.app.AlertDialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import java.util.concurrent.Executors
import javax.net.ssl.SSLException

class MainActivity : ComponentActivity() {
    private val executor = Executors.newSingleThreadExecutor()
    private val controls = mutableListOf<View>()
    private var bank: BankApi? = null
    private val bankAddress = "https://localhost:8445"
    private var pendingAction: PaymentAction? = null
    private data class PaymentAction(val payload: String, val cancelled: Boolean)
    private var busy = false

    private lateinit var content: LinearLayout
    private lateinit var card: LinearLayout
    private lateinit var status: TextView
    private lateinit var scanButton: Button
    private lateinit var retryButton: Button

    private val scanner = registerForActivityResult(ScanContract()) { result ->
        val payload = result.contents ?: return@registerForActivityResult
        val api = bank ?: return@registerForActivityResult
        perform({ api.preview(payload) }) { preview ->
            status.text = ""
            showConfirmation(api, payload, preview)
        }
    }

    private fun showConfirmation(api: BankApi, payload: String, preview: PaymentPreview) {
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Color.WHITE, 18)
            setPadding(dp(22), dp(22), dp(22), dp(22))
            addView(label("Potvrdi uplatu", 24f, headingColor, bold = true))
            addView(label(preview.recipient, 16f, inkColor).apply {
                setPadding(0, dp(12), 0, dp(4))
            })
            addView(label("${preview.amount} ${preview.currency}", 22f, headingColor, bold = true))
        }
        val scroll = ScrollView(this).apply { addView(body) }
        val dialog = AlertDialog.Builder(this)
            .setView(scroll)
            .setOnCancelListener { submit(api, PaymentAction(payload, cancelled = true)) }
            .create()
        body.addView(styledButton("Plati", primary = true) {
            dialog.dismiss()
            submit(api, PaymentAction(payload, cancelled = false))
        }, actionLayout())
        body.addView(styledButton("Otkaži", primary = false) { dialog.cancel() }, actionLayout())
        dialog.show()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(pageColor)
            isFillViewport = true
            addView(content)
        }
        ViewCompat.setOnApplyWindowInsetsListener(scroll) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            view.setPadding(bars.left + dp(24), bars.top, bars.right + dp(24), bars.bottom + dp(16))
            insets
        }
        setContentView(scroll)
        showLogin()
    }

    private fun showLogin() {
        screen("Prijava u banku", "Prijavite se da biste platili parking skeniranjem IPS QR koda.")
        val username = field("Korisničko ime", InputType.TYPE_TEXT_VARIATION_NORMAL)
        val password = field("Lozinka", InputType.TYPE_TEXT_VARIATION_PASSWORD)
        button("Prijavi se") {
            val api = try {
                BankApi(bankAddress, username.text.toString().trim(), password.text.toString())
            } catch (_: IllegalArgumentException) {
                status.text = "Unesite ispravno korisničko ime i lozinku."
                return@button
            }
            perform(api::customer) { name ->
                password.text.clear()
                bank = api
                showPayments(name)
            }
        }
        addStatus()
    }

    private fun showPayments(name: String) {
        screen("IPS QR plaćanje", "Prijavljeni ste kao $name.")
        scanButton = button("Skeniraj IPS QR") {
            scanner.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                .setPrompt("Usmerite kameru ka IPS QR kodu").setBeepEnabled(false))
        }
        retryButton = button("Ponovi potvrdu iste uplate") {
            val api = bank ?: return@button
            val action = pendingAction ?: return@button
            submit(api, action)
        }
        button("Odjavi se", primary = false) {
            bank = null
            pendingAction = null
            showLogin()
        }
        addStatus()
        updatePaymentButtons()
    }

    private fun submit(api: BankApi, action: PaymentAction) {
        pendingAction = action
        perform({ if (action.cancelled) api.cancel(action.payload) else api.pay(action.payload) }, onError = { error ->
            if (error is BankResponseException && error.status in 400..499) {
                pendingAction = null
            }
            updatePaymentButtons()
        }) { receipt ->
            pendingAction = null
            updatePaymentButtons()
            status.text = when (receipt.status) {
                "RESERVED" -> "Uplata je potvrđena.\nBroj transakcije ${receipt.transactionId}"
                "DECLINED" -> if (action.cancelled) "Uplata je otkazana." else "Uplata je odbijena."
                else -> "Banka nije potvrdila uplatu."
            }
        }
    }

    private fun updatePaymentButtons() {
        val awaitingResult = pendingAction != null
        retryButton.text = if (pendingAction?.cancelled == true) "Ponovi otkazivanje" else "Ponovi potvrdu iste uplate"
        retryButton.visibility = if (awaitingResult) View.VISIBLE else View.GONE
        scanButton.isEnabled = !awaitingResult
    }

    private fun <T> perform(call: () -> T, onError: (Throwable) -> Unit = {}, onSuccess: (T) -> Unit) {
        if (busy) return
        busy = true
        controls.forEach { it.isEnabled = false }
        status.text = "Povezivanje sa bankom…"
        executor.execute {
            val result = runCatching(call)
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                busy = false
                controls.forEach { it.isEnabled = true }
                result.fold(onSuccess) { error ->
                    status.text = when (error) {
                        is SSLException -> "Proverite HTTPS sertifikat i adresu banke."
                        is BankResponseException -> error.userMessage
                        else -> "Veza sa bankom nije dostupna. Pokušajte ponovo."
                    }
                    onError(error)
                }
            }
        }
    }

    private fun screen(title: String, description: String) {
        content.removeAllViews()
        controls.clear()
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(14), 0, dp(24))
            addView(ImageView(this@MainActivity).apply {
                setImageResource(R.drawable.ic_parking_bank)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(dp(38), dp(38)))
            addView(label("Parkiraj.", 23f, headingColor, bold = true).apply {
                setPadding(dp(10), 0, 0, 0)
            })
        }
        content.addView(header)
        card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Color.WHITE, 18, borderColor)
            elevation = dp(3).toFloat()
            setPadding(dp(22), dp(24), dp(22), dp(24))
            addView(label(title, 30f, headingColor, bold = true).apply {
                ViewCompat.setAccessibilityHeading(this, true)
            })
            addView(label(description, 15f, mutedColor).apply {
                setPadding(0, dp(8), 0, dp(16))
            })
        }
        content.addView(card, LinearLayout.LayoutParams(-1, -2))
    }

    private fun label(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun field(title: String, variation: Int): EditText = EditText(this).apply {
        id = View.generateViewId()
        card.addView(label(title, 14f, headingColor, bold = true).also {
            it.labelFor = id
            it.setPadding(0, dp(10), 0, dp(6))
        })
        setSingleLine(true)
        inputType = InputType.TYPE_CLASS_TEXT or variation
        isSaveEnabled = false
        textSize = 16f
        setTextColor(inkColor)
        minHeight = dp(48)
        setPadding(dp(12), dp(8), dp(12), dp(8))
        background = android.graphics.drawable.StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), rounded(Color.WHITE, 9, accentColor))
            addState(intArrayOf(), rounded(Color.WHITE, 9, borderColor))
        }
        card.addView(this, LinearLayout.LayoutParams(-1, -2))
        controls.add(this)
    }

    private fun button(label: String, primary: Boolean = true, action: () -> Unit): Button =
        styledButton(label, primary, action).also {
            card.addView(it, actionLayout())
            controls.add(it)
        }

    private fun actionLayout() = LinearLayout.LayoutParams(-1, -2).apply {
        topMargin = dp(12)
    }

    private fun styledButton(label: String, primary: Boolean, action: () -> Unit): Button = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 16f
        setTypeface(typeface, Typeface.BOLD)
        elevation = 0f
        stateListAnimator = null
        val fill = if (primary) accentColor else pageColor
        val foreground = if (primary) Color.WHITE else headingColor
        setTextColor(ColorStateList(
            arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
            intArrayOf(mutedColor, foreground)
        ))
        val surface = android.graphics.drawable.StateListDrawable().apply {
            addState(intArrayOf(-android.R.attr.state_enabled), rounded(borderColor, 12))
            addState(intArrayOf(), rounded(fill, 12))
        }
        background = RippleDrawable(ColorStateList.valueOf(0x227C1640), surface, null)
        minHeight = dp(50)
        setOnClickListener { action() }
    }

    private fun addStatus() {
        status = TextView(this).apply {
            textSize = 16f
            setTextColor(headingColor)
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            setPadding(0, dp(12), 0, 0)
        }
        card.addView(status)
    }

    private fun rounded(fill: Int, radius: Int, stroke: Int? = null) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radius).toFloat()
        stroke?.let { setStroke(dp(1), it) }
    }

    private val pageColor = Color.rgb(255, 240, 246)
    private val borderColor = Color.rgb(252, 194, 215)
    private val accentColor = Color.rgb(194, 37, 92)
    private val headingColor = Color.rgb(166, 30, 77)
    private val inkColor = Color.rgb(59, 31, 43)
    private val mutedColor = Color.rgb(120, 78, 96)

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }
}
