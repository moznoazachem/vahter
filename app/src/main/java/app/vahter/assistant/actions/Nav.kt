package app.vahter.assistant.actions

import android.content.Context
import android.content.Intent
import android.location.Geocoder
import android.net.Uri
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Маршрут: «поехали в аэропорт» — открыть навигатор с готовым маршрутом. Приложение выбирает человек (один раз, дальше
 * помнится в настройках); мы только передаём, куда ехать. Адрес превращаем в координаты геокодером телефона — их понимают
 * все навигаторы; не вышло — отдаём текст в поиск навигатора.
 */
object Nav {
    data class App(val id: String, val title: String, val pkg: String)

    val apps = listOf(
        App("yandexnavi", "Яндекс Навигатор", "ru.yandex.yandexnavi"),
        App("yandexmaps", "Яндекс Карты", "ru.yandex.yandexmaps"),
        App("google", "Google Карты", "com.google.android.apps.maps"),
        App("waze", "Waze", "com.waze"),
        App("2gis", "2ГИС", "ru.dublgis.dgismobile"),
    )

    /** Приложение само находит место по названию — координаты ему не нужны. */
    fun takesText(app: App) = app.id == "google" || app.id == "waze"

    fun byId(id: String?) = apps.firstOrNull { it.id == id }

    fun installed(ctx: Context) = apps.filter { a -> runCatching { ctx.packageManager.getPackageInfo(a.pkg, 0) }.isSuccess }

    /** Координаты адреса или места (геокодер телефона; без сети может не ответить). */
    suspend fun geocode(ctx: Context, text: String, around: Pair<Double, Double>? = null): Pair<Double, Double>? {
        // Сначала ищем рядом (примерно 150 км вокруг): «аэропорт» в Кейптауне — кейптаунский. Не нашлось — по всему миру.
        // Рядом с чем: с названной точкой отправления ([around]), иначе — с самим человеком.
        val near = around ?: Phone.point(ctx)?.let { it.latitude to it.longitude }
        return near?.let { find(ctx, text, it.first, it.second) } ?: find(ctx, text, null, null)
    }

    private suspend fun find(ctx: Context, text: String, lat: Double?, lon: Double?): Pair<Double, Double>? = withTimeoutOrNull(6_000) {
        suspendCancellableCoroutine { c ->
            runCatching {
                val g = Geocoder(ctx, Locale("ru"))
                val l = object : Geocoder.GeocodeListener {
                    override fun onGeocode(list: MutableList<android.location.Address>) { c.resume(list.firstOrNull()?.let { it.latitude to it.longitude }) }
                    override fun onError(errorMessage: String?) { c.resume(null) }
                }
                if (lat != null && lon != null) g.getFromLocationName(text, 1, (lat - 1.4).coerceAtLeast(-90.0), (lon - 2.0).coerceAtLeast(-180.0), (lat + 1.4).coerceAtMost(90.0), (lon + 2.0).coerceAtMost(180.0), l)
                else g.getFromLocationName(text, 1, l)
            }.onFailure { c.resume(null) }
        }
    }

    /**
     * [look] — «сколько ехать»: не вести, а показать маршрут целиком, со временем в пути (у навигаторов оно с пробками).
     * Отличается только там, где обычная ссылка сразу начинает ведение, — в Google Картах и Waze.
     */
    private fun uri(app: App, text: String, coords: Pair<Double, Double>?, look: Boolean, from: String? = null, fromLl: Pair<Double, Double>? = null): String {
        val q = Uri.encode(text)
        // Названа точка отправления («от Сити до ЦУМа», «я сейчас там-то», GPS врёт) — маршрут не от телефона, а от неё.
        // Вести «не отсюда» навигаторы не умеют, так что это всегда показ маршрута. Waze такой ссылки не имеет — см. [fromSupported].
        if (from != null) {
            val f = Uri.encode(from)
            when (app.id) {
                "google" -> return "https://www.google.com/maps/dir/?api=1&travelmode=driving&origin=$f&destination=$q"
                "yandexmaps" -> if (fromLl != null && coords != null) return "yandexmaps://maps.yandex.ru/?rtext=${fromLl.first},${fromLl.second}~${coords.first},${coords.second}&rtt=auto"
                "yandexnavi" -> if (fromLl != null && coords != null) return "yandexnavi://build_route_on_map?lat_from=${fromLl.first}&lon_from=${fromLl.second}&lat_to=${coords.first}&lon_to=${coords.second}"
                "2gis" -> if (fromLl != null && coords != null) return "dgis://2gis.ru/routeSearch/rsType/car/from/${fromLl.second},${fromLl.first}/to/${coords.second},${coords.first}"
            }
        }
        // Google Карты и Waze находят место по названию сами и точнее геокодера телефона («аэропорт», «Икея») — им отдаём текст.
        val ll = coords.takeIf { app.id != "google" && app.id != "waze" }
        if (look && app.id == "google") return "https://www.google.com/maps/dir/?api=1&travelmode=driving&destination=" + (ll?.let { "${it.first},${it.second}" } ?: q)
        if (look && app.id == "waze") return ll?.let { "waze://?ll=${it.first},${it.second}" } ?: "waze://?q=$q"
        return if (ll != null) {
            val (lat, lon) = ll
            when (app.id) {
                "yandexnavi" -> "yandexnavi://build_route_on_map?lat_to=$lat&lon_to=$lon"
                "yandexmaps" -> "yandexmaps://maps.yandex.ru/?rtext=~$lat,$lon&rtt=auto"
                "waze" -> "waze://?ll=$lat,$lon&navigate=yes"
                "2gis" -> "dgis://2gis.ru/routeSearch/rsType/car/to/$lon,$lat"
                else -> "google.navigation:q=$lat,$lon"
            }
        } else when (app.id) {
            "yandexnavi" -> "yandexnavi://map_search?text=$q"
            "yandexmaps" -> "yandexmaps://maps.yandex.ru/?text=$q"
            "waze" -> "waze://?q=$q&navigate=yes"
            "2gis" -> "dgis://2gis.ru/search/$q"
            else -> "google.navigation:q=$q"
        }
    }

    fun open(ctx: Context, app: App, text: String, ll: Pair<Double, Double>?, look: Boolean = false, from: String? = null, fromLl: Pair<Double, Double>? = null): Result<Unit> =
        Launch.activity(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(uri(app, text, ll, look, from, fromLl))).setPackage(app.pkg))

    /** Приложение построит маршрут от названной точки: Google — всегда (ищет по тексту), Яндекс и 2ГИС — когда оба адреса нашлись, Waze — нет. */
    fun fromSupported(app: App, ll: Pair<Double, Double>?, fromLl: Pair<Double, Double>?) =
        app.id == "google" || (app.id != "waze" && ll != null && fromLl != null)

    /** Ни одного знакомого навигатора — любое приложение карт, какое есть. */
    fun openAny(ctx: Context, text: String, ll: Pair<Double, Double>?): Result<Unit> =
        Launch.activity(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("geo:${ll?.first ?: 0},${ll?.second ?: 0}?q=" + Uri.encode(text))))
}
