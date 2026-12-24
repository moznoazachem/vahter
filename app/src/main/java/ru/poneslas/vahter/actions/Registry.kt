package ru.poneslas.vahter.actions

import ru.poneslas.vahter.ui.Ic
import ru.poneslas.vahter.R
import ru.poneslas.vahter.tr
import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import ru.poneslas.vahter.core.Policy
import ru.poneslas.vahter.core.Settings

/**
 * Реестр действий на телефоне (Архитектура 7; прототип — model.js, TOOLS): группа, название в настройках,
 * политика по умолчанию, можно ли на заблокированном экране, какие доступы Android нужны.
 * [fns] — имена функций для мозга, которые относятся к действию.
 */
data class Tool(
    val id: String,
    val title: String,
    val group: String,
    val def: Policy,
    val fns: List<String>,
    /** Безопасно на заблокированном экране при «Только будильник, таймер, фонарик». */
    val safe: Boolean = false,
    /** Доступы Android (runtime), без которых действие не работает. */
    val perms: List<String> = emptyList(),
    /** Особый доступ из системных настроек: «dnd» — «Не беспокоить». */
    val special: String? = null,
    /** Всегда спрашивать: «Разрешено» не предлагается (сообщения). */
    val alwaysAsk: Boolean = false,
    /** Значок строки в «Действиях на телефоне» — как у строк настроек. */
    val icon: Int = Ic.shield,
    /** Что входит в действие — одной строкой («Поставить и выключить»). */
    val sub: String? = null,
    /** Не строка в общих списках: настраивается на странице другого действия (облако — на странице «Фото и видео»). */
    val hidden: Boolean = false,
)

object Registry {
    val groups = listOf(tr(R.string.reg_group_clock), tr(R.string.reg_group_calendar), tr(R.string.reg_group_phone), tr(R.string.reg_group_apps))

    /** Все действия; в списках настроек — [listed]. */
    /** Простые команды этих действий телефон выполняет сам, без мозга и без сети (Rules в PhoneActions.kt). */
    val local = setOf("alarm.set", "timer.set", "torch.set", "volume.set", "dnd.set")

    val all = listOf(
        Tool("alarm.set", tr(R.string.reg_alarm_set), tr(R.string.reg_group_clock), Policy.AUTO, listOf("alarm_set", "alarm_dismiss", "alarm_next"), safe = true, icon = Ic.alarm, sub = tr(R.string.reg_alarm_sub)),
        Tool("timer.set", tr(R.string.reg_timer_set), tr(R.string.reg_group_clock), Policy.AUTO, listOf("timer_set", "timer_stop"), safe = true, icon = Ic.timer, sub = tr(R.string.reg_timer_sub)),
        Tool("reminder.set", tr(R.string.reg_reminder), tr(R.string.reg_group_clock), Policy.AUTO, listOf("reminder_set", "reminder_list", "reminder_cancel"),
            perms = listOf(Manifest.permission.POST_NOTIFICATIONS), icon = Ic.bell, sub = tr(R.string.reg_reminder_sub)),
        Tool("calendar.query", tr(R.string.reg_cal_query), tr(R.string.reg_group_calendar), Policy.AUTO, listOf("calendar_query"), perms = listOf(Manifest.permission.READ_CALENDAR), icon = Ic.cal),
        Tool("calendar.add", tr(R.string.reg_cal_edit), tr(R.string.reg_group_calendar), Policy.ASK, listOf("calendar_add", "calendar_delete"),
            perms = listOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR), icon = Ic.cal),
        Tool("torch.set", tr(R.string.reg_torch), tr(R.string.reg_group_phone), Policy.AUTO, listOf("torch_set"), safe = true, icon = Ic.torch),
        Tool("volume.set", tr(R.string.reg_volume), tr(R.string.reg_group_phone), Policy.AUTO, listOf("ringer_set"), icon = Ic.vol, sub = tr(R.string.reg_volume_sub)),
        Tool("dnd.set", tr(R.string.phone_screen_dnd), tr(R.string.reg_group_phone), Policy.AUTO, listOf("dnd_set"), special = "dnd", icon = Ic.dnd, sub = tr(R.string.reg_dnd_sub)),
        Tool("media.control", tr(R.string.reg_media), tr(R.string.reg_group_phone), Policy.AUTO, listOf("music_play"), icon = Ic.music, sub = tr(R.string.reg_media_sub)),
        Tool("location.get", tr(R.string.phone_screen_location), tr(R.string.reg_group_phone), Policy.ASK, listOf("location_get"),
            perms = listOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION), icon = Ic.pin, hidden = true),   // своей строки нет: живёт в «Маршрут и местоположение» (nav.route)
        Tool("photos.search", tr(R.string.reg_photos), tr(R.string.reg_group_phone), Policy.AUTO, listOf("photos_search"),
            perms = listOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.ACCESS_MEDIA_LOCATION),
            icon = Ic.image, sub = tr(R.string.reg_photos_sub)),
        Tool("photos.cloud", tr(R.string.reg_photos_cloud), tr(R.string.reg_group_phone), Policy.AUTO, listOf("photos_cloud_search"), icon = Ic.image, hidden = true),
        Tool("app.open", tr(R.string.reg_app_open), tr(R.string.reg_group_apps), Policy.AUTO, listOf("app_open", "app_list", "settings_open"), icon = Ic.apps, sub = tr(R.string.reg_app_sub)),
        Tool("nav.route", tr(R.string.reg_route), tr(R.string.reg_group_apps), Policy.AUTO, listOf("route_open", "city_get"), icon = Ic.pin, sub = tr(R.string.reg_route_sub)),
        Tool("call.dial", tr(R.string.reg_call), tr(R.string.reg_group_apps), Policy.ASK, listOf("call_dial"), perms = listOf(Manifest.permission.READ_CONTACTS), icon = Ic.phone, sub = tr(R.string.reg_call_sub)),
        Tool("message.draft", tr(R.string.reg_message), tr(R.string.reg_group_apps), Policy.ASK, listOf("message_draft"),
            perms = listOf(Manifest.permission.READ_CONTACTS), alwaysAsk = true, icon = Ic.msg, sub = tr(R.string.reg_message_sub)),
    )

    val listed = all.filter { !it.hidden }

    fun byId(id: String) = all.first { it.id == id }
    fun byFn(fn: String) = all.firstOrNull { fn in it.fns }

    fun policy(s: Settings, id: String): Policy {
        val t = byId(id)
        // Местоположение выключается вместе с маршрутом; пока включено, перед отправкой координат нейросети спрашиваем.
        // Своей настройки у него больше нет, поэтому старое сохранённое значение не читаем.
        if (id == "location.get") return if (policy(s, "nav.route") == Policy.OFF) Policy.OFF else Policy.ASK
        val p = s.policy[id] ?: t.def
        return if (t.alwaysAsk && p == Policy.AUTO) Policy.ASK else p
    }

    /** Названия доступов — как в системном окне Android. */
    fun permTitle(p: String) = when (p) {
        Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR -> tr(R.string.reg_group_calendar)
        Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION -> tr(R.string.phone_screen_location)
        Manifest.permission.READ_CONTACTS -> tr(R.string.reg_contacts)
        Manifest.permission.POST_NOTIFICATIONS -> tr(R.string.reg_notifications)
        Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.ACCESS_MEDIA_LOCATION -> tr(R.string.reg_photos)
        else -> p.substringAfterLast('.')
    }

    fun specialTitle(s: String) = when (s) { "dnd" -> tr(R.string.reg_dnd); else -> s }

    /** Чего не хватает действию: пусто — всё выдано. */
    fun missing(ctx: Context, t: Tool): List<String> {
        val runtime = t.perms.filter { ctx.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
            .map { permTitle(it) }.distinct()
        val special = when (t.special) {
            "dnd" -> if (ctx.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted) emptyList() else listOf(specialTitle("dnd"))
            else -> emptyList()
        }
        return runtime + special
    }

    /** Невыданные системные разрешения действия (без особых доступов) — карточка «Нет доступа» с кнопкой «Разрешить». */
    fun runtimeMissing(ctx: Context, t: Tool) = t.perms.filter { ctx.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
}
