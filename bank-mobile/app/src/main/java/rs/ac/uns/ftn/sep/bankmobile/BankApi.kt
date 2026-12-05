package rs.ac.uns.ftn.sep.bankmobile

import android.util.Base64
import java.net.URI
import javax.net.ssl.HttpsURLConnection
import org.json.JSONObject

internal class BankApi(address: String, username: String, password: String) {
    private val base = URI(address.trim().trimEnd('/')).also {
        require(it.scheme == "https" && it.host != null && it.userInfo == null &&
            it.path.isEmpty() && it.query == null && it.fragment == null) {
            "Unesite HTTPS adresu banke i port."
        }
        require(username.isNotBlank() && ':' !in username && password.isNotEmpty()) {
            "Unesite korisničko ime i lozinku."
        }
    }
    private val authorization = "Basic " + Base64.encodeToString(
        "$username:$password".toByteArray(Charsets.UTF_8), Base64.NO_WRAP
    )

    fun customer(): String = request("/me").getString("name")

    fun preview(payload: String): PaymentPreview {
        val response = request("/qr/preview", payload)
        return PaymentPreview(response.getString("recipient"), response.getString("amount"),
            response.getString("currency"))
    }

    fun pay(payload: String): PaymentReceipt {
        val response = request("/qr/pay", payload)
        return PaymentReceipt(response.getString("status"), response.getString("transactionId"))
    }

    fun cancel(payload: String): PaymentReceipt {
        val response = request("/qr/cancel", payload)
        return PaymentReceipt(response.getString("status"), response.getString("transactionId"))
    }

    private fun request(path: String, payload: String? = null): JSONObject {
        val connection = base.resolve("/mobile/v1$path").toURL().openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 8_000
            connection.readTimeout = 10_000
            connection.setRequestProperty("Authorization", authorization)
            connection.setRequestProperty("Accept", "application/json")
            if (payload != null) {
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use {
                    it.write(JSONObject().put("payload", payload).toString().toByteArray(Charsets.UTF_8))
                }
            }
            val status = connection.responseCode
            if (status !in 200..299) throw BankResponseException(status)
            return connection.inputStream.bufferedReader(Charsets.UTF_8).use { JSONObject(it.readText()) }
        } finally {
            connection.disconnect()
        }
    }
}

internal data class PaymentPreview(val recipient: String, val amount: String, val currency: String)
internal data class PaymentReceipt(val status: String, val transactionId: String)

internal class BankResponseException(val status: Int) : RuntimeException() {
    val userMessage: String
        get() = when (status) {
            401 -> "Proverite korisničko ime i lozinku."
            400, 404 -> "QR kod nije važeći nalog ove banke."
            410 -> "QR nalog je iskorišćen ili je istekao."
            else -> "Banka trenutno ne može da obradi zahtev."
        }
}
