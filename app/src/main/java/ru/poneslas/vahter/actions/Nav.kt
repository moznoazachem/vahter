package ru.poneslas.vahter.actions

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

    fun byId(id: String?) = apps.firstOrNull { it.id == id }

    fun installed(ctx: Context) = apps.filter { a -> runCatching { ctx.packageManager.getPackageInfo(a.pkg, 0) }.isSuccess }

    /** Координаты адреса или места (геокодер телефона; без сети может не ответить). */
    suspend fun geocode(ctx: Context, text: String): Pair<Double, Double>? = withTimeoutOrNull(6_000) {
        suspendCancellableCoroutine { c ->
            runCatching {
                Geocoder(ctx, Locale("ru")).getFromLocationName(text, 1, object : Geocoder.GeocodeListener {
                    override fun onGeocode(list: MutableList<android.location.Address>) { c.resume(list.firstOrNull()?.let { it.latitude to it.longitude }) }
                    override fun onError(errorMessage: String?) { c.resume(null) }
                })
            }.onFailure { c.resume(null) }
        }
    }

    private fun uri(app: App, text: String, ll: Pair<Double, Double>?): String {
        val q = Uri.encode(text)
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

    fun open(ctx: Context, app: App, text: String, ll: Pair<Double, Double>?): Result<Unit> =
        Launch.activity(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(uri(app, text, ll))).setPackage(app.pkg))

    /** Ни одного знакомого навигатора — любое приложение карт, какое есть. */
    fun openAny(ctx: Context, text: String, ll: Pair<Double, Double>?): Result<Unit> =
        Launch.activity(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("geo:${ll?.first ?: 0},${ll?.second ?: 0}?q=" + Uri.encode(text))))
}
