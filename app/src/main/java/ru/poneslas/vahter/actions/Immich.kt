package ru.poneslas.vahter.actions

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import ru.poneslas.vahter.R
import ru.poneslas.vahter.brain.CheckResult
import ru.poneslas.vahter.tr
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import javax.net.ssl.SSLException

/** Подключение к своему фотосерверу Immich: адрес (`https://…`, с портом, если он не обычный) и ключ API только на чтение. */
data class ImmichLink(val url: String, val key: String)

/**
 * Поиск в облачном фотоархиве Immich (Бэклог 4, «Поиск по фото», часть 2): по смыслу («закат на пляже»), людям, дате и месту.
 * Ходим к серверу напрямую, ключом из защищённого хранилища; ключу хватает прав на чтение
 * (asset.read, asset.view, person.read). Мозгу снимки не уходят — только число, даты и места.
 */
object Immich {
    data class Asset(val id: String, val taken: String, val name: String, val video: Boolean, val place: String?)
    /** [more] — на сервере подходящих снимков больше, чем мы забрали. */
    data class Found(val items: List<Asset>, val more: Boolean = false, val personMissing: String? = null)
    class Refused(val code: Int) : Exception("http $code")

    /** Отладочная сборка может ходить по http (проверка на заглушке); выпускная — только https. */
    var debuggable = false

    private val json = Json { ignoreUnknownKeys = true }

    private fun open(l: ImmichLink, path: String, method: String = "GET", body: String? = null, timeout: Int = 20_000): HttpURLConnection {
        val c = URL(l.url.trimEnd('/') + "/api" + path).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 10_000; c.readTimeout = timeout; c.useCaches = false
        // Ключ уходит только на тот адрес, который ввёл человек: по чужим переадресациям не ходим.
        c.instanceFollowRedirects = false
        c.setRequestProperty("x-api-key", l.key)
        c.setRequestProperty("Accept", "application/json")
        if (body != null) { c.doOutput = true; c.setRequestProperty("Content-Type", "application/json"); c.outputStream.use { it.write(body.toByteArray()) } }
        return c
    }

    private fun call(l: ImmichLink, path: String, method: String = "GET", body: String? = null): String {
        val c = open(l, path, method, body)
        try {
            val code = c.responseCode
            if (code !in 200..299) throw Refused(code)
            return c.inputStream.bufferedReader().readText()
        } finally { c.disconnect() }
    }

    /** Проверка адреса и ключа: сервер отвечает, ключ его, поиск по снимкам ключу разрешён. */
    fun check(l: ImmichLink): CheckResult {
        if (!l.url.startsWith("https://") && !(debuggable && l.url.startsWith("http://"))) return CheckResult(false, tr(R.string.immich_check_https))
        return runCatching {
            val me = json.parseToJsonElement(call(l, "/api-keys/me")).jsonObject
            call(l, "/search/metadata", "POST", """{"size":1}""")
            CheckResult(true, me["name"]?.jsonPrimitive?.contentOrNull?.let { tr(R.string.immich_check_ok, it) } ?: tr(R.string.immich_check_ok_plain))
        }.getOrElse { e ->
            CheckResult(false, when {
                e is Refused && e.code == 401 -> tr(R.string.immich_check_auth)
                e is Refused && e.code == 403 -> tr(R.string.immich_check_perm)
                e is Refused && e.code == 404 -> tr(R.string.immich_check_404)
                e is Refused -> tr(R.string.hermes_check_http, e.code)
                e is SSLException -> tr(R.string.hermes_check_tls)
                else -> tr(R.string.hermes_check_net)
            })
        }
    }

    /**
     * [query] — что на снимке, лучше по-английски (поиск по смыслу); пусто — обычный поиск по дате, человеку и месту.
     * [from] и [to] — дни ГГГГ-ММ-ДД включительно.
     */
    suspend fun search(l: ImmichLink, query: String?, from: String?, to: String?, person: String?, city: String?, country: String?, kind: String, size: Int = 60): Found = withContext(Dispatchers.IO) {
        val personIds = person?.let { p ->
            val found = json.parseToJsonElement(call(l, "/search/person?name=" + URLEncoder.encode(p, "UTF-8"))).jsonArray
            if (found.isEmpty()) return@withContext Found(emptyList(), personMissing = p)
            // Один человек: несколько id сервер понимает как «все они на одном снимке». Точное совпадение имени, иначе первый найденный.
            val best = found.map { it.jsonObject }.let { l -> l.firstOrNull { it["name"]?.jsonPrimitive?.contentOrNull.equals(p, ignoreCase = true) } ?: l.first() }
            listOfNotNull(best["id"]?.jsonPrimitive?.contentOrNull)
        }
        val body = buildJsonObject {
            if (!query.isNullOrBlank()) put("query", query)
            put("size", size); put("withExif", true)
            // Дни — по часам телефона, а не по Гринвичу: иначе ночные снимки уезжают в соседний день.
            val zone = java.time.ZoneId.systemDefault()
            from?.let { put("takenAfter", java.time.LocalDate.parse(it).atStartOfDay(zone).toInstant().toString()) }
            to?.let { put("takenBefore", java.time.LocalDate.parse(it).plusDays(1).atStartOfDay(zone).toInstant().minusMillis(1).toString()) }
            personIds?.let { ids -> putJsonArray("personIds") { ids.forEach { add(it) } } }
            city?.let { put("city", it) }; country?.let { put("country", it) }
            when (kind) { "photo" -> put("type", "IMAGE"); "video" -> put("type", "VIDEO") }
        }.toString()
        val r = json.parseToJsonElement(call(l, if (query.isNullOrBlank()) "/search/metadata" else "/search/smart", "POST", body)).jsonObject["assets"]!!.jsonObject
        val items = r["items"]!!.jsonArray.map { it.jsonObject }.map { a ->
            fun JsonObject.s(k: String) = this[k]?.jsonPrimitive?.contentOrNull
            val exif = a["exifInfo"] as? JsonObject
            Asset(a.s("id")!!, a.s("localDateTime") ?: a.s("fileCreatedAt") ?: "", a.s("originalFileName") ?: "", a.s("type") == "VIDEO",
                listOfNotNull(exif?.s("city"), exif?.s("country")).joinToString(", ").ifEmpty { null })
        }
        // У поиска по смыслу «всего» нет — сервер отдаёт ближайшие по смыслу, сколько попросили. У обычного есть следующая страница.
        Found(items, more = query.isNullOrBlank() && r["nextPage"]?.jsonPrimitive?.contentOrNull != null)
    }

    /** Миниатюры для ленты — в кэш файлов от мозга (его чистит общая уборка). Не скачалась — пропускаем. */
    suspend fun previews(l: ImmichLink, items: List<Asset>, dir: File): List<String> = coroutineScope {
        dir.mkdirs()
        items.map { a -> async(Dispatchers.IO) { runCatching {
            val f = File(dir, "immich_${a.id}.jpg")
            if (f.length() == 0L) {
                val c = open(l, "/assets/${a.id}/thumbnail?size=preview", timeout = 30_000)
                try {
                    if (c.responseCode !in 200..299) throw Refused(c.responseCode)
                    val tmp = File(dir, f.name + ".part")
                    c.inputStream.use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
                    tmp.renameTo(f)
                } finally { c.disconnect() }
            }
            f.absolutePath
        }.getOrNull() } }.awaitAll().filterNotNull()
    }

    /** Страница снимка на сервере — её открывает браузер или приложение Immich. */
    fun pageUrl(l: ImmichLink, id: String) = l.url.trimEnd('/') + "/photos/" + id
}
