package ru.poneslas.vahter.actions

import android.content.ContentUris
import android.content.Context
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Поиск по фото и видео в самом телефоне (Бэклог 4, «Поиск по фото»): дата, альбом, имя файла — из MediaStore;
 * место съёмки — из геометки самого файла (EXIF у фото, метаданные у видео). Только чтение, ничего не уходит наружу.
 *
 * Координаты MediaStore с Android 10 не отдаёт, поэтому каждый файл приходится открывать. Это дорого, так что:
 * прочитанное помнится в кэше (второй поиск по месту — мгновенный), за один раз разбирается не больше [GEO_LIMIT]
 * самых свежих файлов и не дольше [GEO_BUDGET_MS].
 */
object Photos {
    /** Строка галереи. Адрес файла строим по требованию: в большой галерее строк десятки тысяч, а нужны девять. */
    data class Item(val id: Long, val taken: Long, val album: String?, val name: String, val video: Boolean) {
        val uri: Uri get() = ContentUris.withAppendedId(if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
    }

    data class Query(
        val from: Long? = null,
        /** Не включая. */
        val to: Long? = null,
        val album: String? = null,
        val name: String? = null,
        val lat: Double? = null,
        val lon: Double? = null,
        val radiusKm: Double = 50.0,
        /** photo | video | any */
        val kind: String = "any",
    ) { val byPlace get() = lat != null && lon != null }

    data class Found(
        /** От старых к новым. */
        val items: List<Item>,
        /** Поиск по месту: у скольких подходящих по остальным условиям файлов нет геометки. */
        val noGeo: Int = 0,
        /** Поиск по месту: разобраны не все файлы (предел по числу или по времени). */
        val partial: Boolean = false,
    )

    private const val GEO_LIMIT = 4000
    private const val GEO_BUDGET_MS = 25_000L
    private val ru = Locale("ru")
    private fun norm(s: String) = s.lowercase(ru).replace('ё', 'е').trim()

    suspend fun search(ctx: Context, q: Query): Found = withContext(Dispatchers.IO) {
        val nameQ = q.name?.let(::norm)
        val albumQ = q.album?.let(::norm)
        val all = buildList {
            if (q.kind != "video") addAll(list(ctx, false, q.from, q.to))
            if (q.kind != "photo") addAll(list(ctx, true, q.from, q.to))
        }.filter { i ->
            (albumQ == null || i.album?.let(::norm)?.contains(albumQ) == true) && (nameQ == null || norm(i.name).contains(nameQ))
        }.sortedByDescending { it.taken }
        if (!q.byPlace) return@withContext Found(all.asReversed())

        val part = all.take(GEO_LIMIT)
        val geo = Geo.resolve(ctx, part, GEO_BUDGET_MS)
        var noGeo = 0
        val near = part.filter { i ->
            val g = geo[Geo.key(i)]
            if (g == null || g.isEmpty()) { if (g != null) noGeo++; false }
            else km(q.lat!!, q.lon!!, g[0], g[1]) <= q.radiusKm
        }
        Found(near.asReversed(), noGeo, partial = all.size > part.size || geo.size < part.size)
    }

    private fun list(ctx: Context, video: Boolean, from: Long?, to: Long?): List<Item> {
        val base = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val cols = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DATE_TAKEN, MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.BUCKET_DISPLAY_NAME, MediaStore.MediaColumns.DISPLAY_NAME)
        // Период отдаём базе, чтобы не перебирать всю галерею ради одного дня. Дата съёмки бывает пустой (скриншоты,
        // сохранённое из мессенджеров) — тогда в счёт идёт дата файла; точную границу ещё раз проверяем в коде.
        val lo = from ?: 0L; val hi = to ?: Long.MAX_VALUE / 2
        val sel = if (from == null && to == null) null else
            "(datetaken >= ? AND datetaken < ?) OR ((datetaken IS NULL OR datetaken <= 0) AND date_modified >= ? AND date_modified < ?)"
        val args = if (sel == null) null else arrayOf(lo.toString(), hi.toString(), (lo / 1000).toString(), (hi / 1000 + 1).toString())
        val out = ArrayList<Item>()
        ctx.contentResolver.query(base, cols, sel, args, null)?.use { c ->
            while (c.moveToNext()) {
                val taken = if (c.isNull(1) || c.getLong(1) <= 0) c.getLong(2) * 1000 else c.getLong(1)
                if (from != null && taken < from) continue
                if (to != null && taken >= to) continue
                out += Item(c.getLong(0), taken, c.getString(3), c.getString(4) ?: "", video)
            }
        }
        return out
    }

    private fun km(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val p = Math.PI / 180
        val a = sin((lat2 - lat1) * p / 2).pow(2) + cos(lat1 * p) * cos(lat2 * p) * sin((lon2 - lon1) * p / 2).pow(2)
        return 2 * 6371.0 * asin(sqrt(a))
    }

    /** Геометки файлов: ключ → [широта, долгота] или пустой массив «геометки нет». Лежит в кэше приложения, на телефоне. */
    private object Geo {
        private val map = ConcurrentHashMap<String, DoubleArray>()
        private var loaded = false
        private val none = DoubleArray(0)

        fun key(i: Item) = (if (i.video) "v" else "i") + i.id + ":" + i.taken

        private fun file(ctx: Context) = File(ctx.cacheDir, "photo_geo.txt")

        @Synchronized private fun load(ctx: Context) {
            if (loaded) return
            loaded = true
            runCatching {
                file(ctx).forEachLine { l ->
                    val p = l.split('|')
                    if (p.size == 3) map[p[0]] = DoubleArray(2).also { it[0] = p[1].toDouble(); it[1] = p[2].toDouble() }
                    else if (p.size == 1 && l.isNotEmpty()) map[l] = none
                }
            }
        }

        /** Дописываем только новое: переписывать весь файл после каждого поиска в большой галерее — мегабайты впустую. */
        @Synchronized private fun append(ctx: Context, keys: Collection<String>) {
            if (keys.isEmpty()) return
            runCatching {
                java.io.FileWriter(file(ctx), true).buffered().use { w ->
                    keys.forEach { k -> val v = map[k] ?: return@forEach; w.write(if (v.isEmpty()) k else "$k|${v[0]}|${v[1]}"); w.newLine() }
                }
            }
        }

        /** Вернёт то, что успел узнать: чего нет в ответе — не успел. */
        suspend fun resolve(ctx: Context, items: List<Item>, budgetMs: Long): Map<String, DoubleArray> = coroutineScope {
            load(ctx)
            val todo = items.filter { !map.containsKey(key(it)) }
            if (todo.isNotEmpty()) {
                val until = System.currentTimeMillis() + budgetMs
                val gate = Semaphore(4)
                val fresh = java.util.concurrent.ConcurrentLinkedQueue<String>()
                try {
                    todo.map { i -> async(Dispatchers.IO) { gate.withPermit {
                        // Файл не открылся (битый, в корзине) — считаем «без геометки», иначе он съедает время при каждом поиске.
                        if (System.currentTimeMillis() < until) { map[key(i)] = read(ctx, i) ?: none; fresh += key(i) }
                    } } }.awaitAll()
                } finally {
                    // Поиск отменили на полпути — уже прочитанное не теряем.
                    append(ctx, fresh)
                }
            }
            items.mapNotNull { i -> map[key(i)]?.let { key(i) to it } }.toMap()
        }

        /** null — файл не открылся (попробуем в другой раз); пустой массив — открылся, геометки нет. */
        private fun read(ctx: Context, i: Item): DoubleArray? = runCatching {
            val original = MediaStore.setRequireOriginal(i.uri)
            if (i.video) {
                val r = MediaMetadataRetriever()
                try {
                    r.setDataSource(ctx, original)
                    // ISO 6709: «+04.1755+073.5093/»
                    val m = Regex("([+-]\\d+(?:\\.\\d+)?)([+-]\\d+(?:\\.\\d+)?)").find(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_LOCATION) ?: "")
                    if (m == null) none else doubleArrayOf(m.groupValues[1].toDouble(), m.groupValues[2].toDouble())
                } finally { r.release() }
            } else ctx.contentResolver.openInputStream(original)?.use { s ->
                val ll = FloatArray(2)
                if (ExifInterface(s).getLatLong(ll) && (ll[0] != 0f || ll[1] != 0f)) doubleArrayOf(ll[0].toDouble(), ll[1].toDouble()) else none
            }
        }.getOrNull()
    }
}
