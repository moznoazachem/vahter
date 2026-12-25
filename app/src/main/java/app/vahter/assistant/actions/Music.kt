package app.vahter.assistant.actions

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore

/**
 * Музыка по просьбе: «включи Кино, Группа крови». Приложение выбирает человек (один раз, дальше помнится в настройках).
 * Сначала — общая для Android просьба «сыграй по запросу» (её понимают Spotify, YouTube Music и другие: находят и сразу
 * играют). Приложение её не принимает — открываем в нём поиск с готовым запросом; запустить трек там остаётся пальцем.
 */
object Music {
    /** [search] — ссылка поиска приложения, «%s» — запрос. */
    data class App(val id: String, val title: String, val pkg: String, val search: String)

    val apps = listOf(
        App("yandex", "Яндекс Музыка", "ru.yandex.music", "yandexmusic://search?text=%s"),
        App("spotify", "Spotify", "com.spotify.music", "spotify:search:%s"),
        App("youtube", "YouTube Music", "com.google.android.apps.youtube.music", "https://music.youtube.com/search?q=%s"),
        App("vk", "VK Музыка", "com.uma.musicvk", "https://vk.com/audio?q=%s"),
        App("zvuk", "Звук", "com.zvooq.openplay", "https://zvuk.com/search?query=%s"),
        App("apple", "Apple Music", "com.apple.android.music", "https://music.apple.com/search?term=%s"),
    )

    fun byId(id: String?) = apps.firstOrNull { it.id == id }
    fun installed(ctx: Context) = apps.filter { a -> runCatching { ctx.packageManager.getPackageInfo(a.pkg, 0) }.isSuccess }

    /** true — приложение приняло «сыграй по запросу» (играет само); false — открыт только поиск. */
    fun play(ctx: Context, app: App, query: String): Result<Boolean> {
        val direct = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).setPackage(app.pkg)
            .putExtra(SearchManager.QUERY, query).putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
        if (direct.resolveActivity(ctx.packageManager) != null && Launch.activity(ctx, direct).isSuccess) return Result.success(true)
        return Launch.activity(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(app.search.format(Uri.encode(query)))).setPackage(app.pkg)).map { false }
    }

    /** Знакомых приложений нет — любому, кто умеет «сыграй по запросу». */
    fun playAny(ctx: Context, query: String): Result<Unit> = Launch.activity(ctx, Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
        .putExtra(SearchManager.QUERY, query).putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*"))
}
