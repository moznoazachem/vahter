package app.vahter.assistant.brain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import app.vahter.assistant.App
import app.vahter.assistant.R
import app.vahter.assistant.tr
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.security.cert.CertificateFactory
import java.util.UUID
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory

/**
 * GigaChat (Сбер) подключается не как остальные:
 *  - ключ авторизации меняют на пропуск, который живёт 30 минут ([token]);
 *  - серверы подписаны сертификатом Минцифры, которого нет в Android: он лежит в приложении (res/raw) и действует
 *    только для соединений, открытых здесь ([open]). Остальным соединениям приложения он не доверен.
 * Сертификат «Russian Trusted Root CA», SHA-256 D2:6D:2D:02:…:CA:8E:CF:31, действует до 27.02.2032 (сверен 24.12.2026
 * с тем, что отдают серверы Сбера).
 */
object GigaChat {
    private const val OAUTH = "https://ngw.devices.sberbank.ru:9443/api/v2/oauth"
    /** Вид доступа: для частных лиц, для компаний по пакетам, для компаний по факту. Какой у ключа, узнаём перебором. */
    private val scopes = listOf("GIGACHAT_API_PERS", "GIGACHAT_API_B2B", "GIGACHAT_API_CORP")

    private val factory: SSLSocketFactory by lazy {
        val ca = App.instance.resources.openRawResource(R.raw.russian_trusted_root_ca).use { CertificateFactory.getInstance("X.509").generateCertificate(it) }
        val ks = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null, null); setCertificateEntry("ru-root", ca) }
        val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(ks) }
        SSLContext.getInstance("TLS").apply { init(null, tmf.trustManagers, null) }.socketFactory
    }

    fun open(url: String): HttpURLConnection = (URL(url).openConnection() as HttpsURLConnection).also { it.sslSocketFactory = factory; it.instanceFollowRedirects = false }

    private class Tok(val key: String, val token: String, val until: Long)
    @Volatile private var tok: Tok? = null
    @Volatile private var scope = 0

    /** Сервер пропуск не принял: забыть его, следующий запрос получит новый. */
    fun forget() { tok = null }

    /** Пропуск для запросов. Берём новый за минуту до конца старого. Ключ не подошёл ни к одному виду доступа: ошибка «ключ не принят». */
    @Synchronized fun token(rawKey: String): String {
        val key = rawKey.trim().removePrefix("Basic ").removePrefix("Bearer ").trim()
        val now = System.currentTimeMillis()
        tok?.let { if (it.key == key && now < it.until) return it.token }
        for (i in scopes.indices) {
            val s = (scope + i) % scopes.size
            val c = open(OAUTH)
            try {
                c.requestMethod = "POST"; c.connectTimeout = 10_000; c.readTimeout = 20_000; c.doOutput = true
                c.setRequestProperty("Authorization", "Basic $key")
                c.setRequestProperty("RqUID", UUID.randomUUID().toString())
                c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                c.setRequestProperty("Accept", "application/json")
                c.outputStream.use { it.write("scope=${scopes[s]}".toByteArray()) }
                val code = c.responseCode
                if (code == 429) throw ApiBrain.ApiError(tr(R.string.brain_rate_limited, "GigaChat"), ErrorKind.RATE)
                if (code >= 500) throw ApiBrain.ApiError(tr(R.string.brain_server_error, "GigaChat", code), ErrorKind.OTHER)
                if (code != 200) continue   // не тот вид доступа или не тот ключ: пробуем следующий
                val o = Json.parseToJsonElement(c.inputStream.bufferedReader().readText()).jsonObject
                val token = o["access_token"]?.jsonPrimitive?.contentOrNull ?: continue
                // В описании не сказано, секунды это или миллисекунды: различаем по величине. Дольше 25 минут не держим в любом случае.
                val exp = o["expires_at"]?.jsonPrimitive?.longOrNull?.let { if (it < 100_000_000_000L) it * 1000 else it } ?: 0L
                val until = minOf(if (exp > now) exp else Long.MAX_VALUE, now + 25 * 60_000L) - 60_000L
                scope = s
                tok = Tok(key, token, until)
                return token
            } finally { c.disconnect() }
        }
        throw ApiBrain.ApiError(tr(R.string.brain_key_rejected), ErrorKind.AUTH)
    }
}
