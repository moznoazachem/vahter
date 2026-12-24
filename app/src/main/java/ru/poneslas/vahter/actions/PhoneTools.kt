package ru.poneslas.vahter.actions

import ru.poneslas.vahter.App
import ru.poneslas.vahter.R
import ru.poneslas.vahter.tr
import android.app.KeyguardManager
import android.content.Context
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import ru.poneslas.vahter.brain.ToolHost
import ru.poneslas.vahter.brain.ToolSpec
import ru.poneslas.vahter.core.FeedItem
import ru.poneslas.vahter.core.LockScope
import ru.poneslas.vahter.core.Mode
import ru.poneslas.vahter.core.Policy
import ru.poneslas.vahter.core.Settings
import ru.poneslas.vahter.trp

/**
 * Действия телефона для мозга (Архитектура 7, Б.1–Б.3): описание функции → «Разрешено / Спрашивать /
 * Не разрешено» → экран блокировки → доступы Android → исполнение → строка итога в ленте.
 * Мозгу всегда возвращается понятный результат, а не тишина.
 */
class PhoneTools(
    private val context: Context,
    private val settings: () -> Settings,
    /** Карточка «Да / Отмена» в разговоре; true — пользователь согласился. */
    private val confirm: suspend (title: String, detail: String) -> Boolean,
    /** Строка итога в ленте (id назначает разговор). */
    private val report: (FeedItem) -> Unit,
    /** Когда должны прозвенеть таймеры, которые ставили мы (по строкам разговора). */
    private val timers: () -> List<Long>,
) : ToolHost {

    private fun spec(name: String, desc: String, props: String, required: String = "") = ToolSpec(name, desc,
        """{"type":"object","properties":{$props}${if (required.isNotEmpty()) ""","required":[$required]""" else ""}}""")

    override fun specs(mode: Mode): List<ToolSpec> = if (!mode.tools) emptyList() else base + listOfNotNull(
        // Облако показываем мозгу, только когда оно подключено: иначе он будет звать то, чего нет.
        spec("photos_cloud_search", tr(R.string.act_cloud_desc),
            """"query":{"type":"string","description":"Что на снимке, по-английски: sunset on the beach, dog in the snow. Не нужен, если ищем только по человеку, дате или месту"},"person":{"type":"string","description":"Имя человека, как он подписан в архиве"},"from":{"type":"string","description":"Первый день ГГГГ-ММ-ДД"},"to":{"type":"string","description":"Последний день ГГГГ-ММ-ДД, включительно"},"city":{"type":"string","description":"Город по-английски, только если человек назвал город"},"country":{"type":"string","description":"Страна по-английски"},"kind":{"type":"string","enum":["photo","video","any"]}""")
            .takeIf { App.instance.immichLink() != null && Registry.policy(settings(), "photos.cloud") != Policy.OFF },
    )

    private val base get() = listOf(
        spec("alarm_set", tr(R.string.act_alarm_set_desc),
            """"time":{"type":"string","description":"ЧЧ:ММ, 24 часа"},"label":{"type":"string","description":"Подпись, до 40 символов"},"days":{"type":"array","items":{"type":"string","enum":["mon","tue","wed","thu","fri","sat","sun"]},"description":"Дни повтора: по будням — mon…fri, каждый день — все семь. Не указывай для разового будильника"}""", "\"time\""),
        spec("reminder_set", tr(R.string.act_rem_set_desc),
            """"text":{"type":"string","description":"О чём напомнить, коротко"},"at":{"type":"string","description":"Когда: ГГГГ-ММ-ДДTЧЧ:ММ"},"minutes":{"type":"integer","description":"Или через сколько минут"}""", "\"text\""),
        spec("reminder_list", tr(R.string.act_rem_list_desc), ""),
        spec("reminder_cancel", tr(R.string.act_rem_cancel_desc), """"text":{"type":"string","description":"Слова из напоминания"}""", "\"text\""),
        spec("city_get", tr(R.string.act_city_desc), ""),
        spec("route_open", tr(R.string.act_route_desc),
            """"to":{"type":"string","description":"Куда: адрес или место. Город добавляй только тот, что назвал человек или вернул city_get; не придумывай город и название места сам"},"app":{"type":"string","enum":[${Nav.apps.joinToString(",") { "\"${it.id}\"" }}],"description":"Только если человек сам назвал приложение или ответил на вопрос, каким ехать"},"from":{"type":"string","description":"Откуда, если человек назвал точку отправления («от Сити до ЦУМа») или сказал, где он сейчас. Не указывай — маршрут от текущего положения телефона"},"look":{"type":"boolean","description":"true — человек спрашивает, сколько ехать или далеко ли, а ехать не собирается: навигатор покажет маршрут и время в пути, ведение не начнётся"}""", "\"to\""),
        spec("alarm_dismiss", tr(R.string.act_alarm_off_desc),
            """"time":{"type":"string","description":"ЧЧ:ММ — только если человек сам назвал время будильника"},"label":{"type":"string"}"""),
        spec("alarm_next", tr(R.string.act_alarm_next_desc), ""),
        spec("timer_set", tr(R.string.act_timer_set_desc),
            """"seconds":{"type":"integer","description":"1–86400"},"label":{"type":"string"}""", "\"seconds\""),
        spec("timer_stop", tr(R.string.act_timer_off_desc), ""),
        spec("calendar_query", tr(R.string.act_cal_query_desc),
            """"from":{"type":"string","description":"Дата начала ГГГГ-ММ-ДД"},"days":{"type":"integer","description":"Сколько дней, по умолчанию 1"}""", "\"from\""),
        spec("calendar_add", tr(R.string.act_cal_add_desc),
            """"title":{"type":"string"},"start":{"type":"string","description":"ГГГГ-ММ-ДДTЧЧ:ММ или ГГГГ-ММ-ДД для события на весь день"},"minutes":{"type":"integer","description":"Длительность, по умолчанию 60"},"location":{"type":"string"}""",
            "\"title\",\"start\""),
        spec("calendar_delete", tr(R.string.act_cal_del_desc),
            """"title":{"type":"string","description":"Слова из названия"},"date":{"type":"string","description":"ГГГГ-ММ-ДД, если известно"}""", "\"title\""),
        spec("torch_set", tr(R.string.act_torch_desc), """"on":{"type":"boolean"}""", "\"on\""),
        spec("volume_set", tr(R.string.act_volume_desc),
            """"stream":{"type":"string","enum":["media","ring","alarm","notification"],"description":"media — музыка и видео"},"percent":{"type":"integer","description":"0–100"},"step":{"type":"integer","description":"+1 громче, −1 тише"}""",
            "\"stream\""),
        spec("ringer_set", tr(R.string.act_ringer_desc), """"mode":{"type":"string","enum":["sound","vibrate","silent"]}""", "\"mode\""),
        spec("music_play", tr(R.string.act_music_desc),
            """"query":{"type":"string","description":"Что включить: исполнитель, песня, альбом или настроение — как сказал человек"},"app":{"type":"string","enum":[${Music.apps.joinToString(",") { "\"${it.id}\"" }}],"description":"Только если человек сам назвал приложение или ответил на вопрос, где включить"}""", "\"query\""),
        spec("dnd_set", tr(R.string.act_dnd_desc),
            """"on":{"type":"boolean"},"until":{"type":"string","description":"ГГГГ-ММ-ДДTЧЧ:ММ — когда выключить самому («до 9 утра»)"},"minutes":{"type":"integer","description":"На сколько минут включить («на два часа» — 120)"}""", "\"on\""),
        spec("media_control", tr(R.string.act_media_desc),
            """"action":{"type":"string","enum":["play","pause","toggle","next","previous"]}""", "\"action\""),
        spec("location_get", tr(R.string.act_location_desc), ""),
        spec("photos_search", tr(R.string.act_photos_desc),
            """"from":{"type":"string","description":"Первый день ГГГГ-ММ-ДД"},"to":{"type":"string","description":"Последний день ГГГГ-ММ-ДД, включительно"},"lat":{"type":"number","description":"Широта центра места"},"lon":{"type":"number","description":"Долгота центра места"},"radius_km":{"type":"number","description":"Радиус, который накрывает всё место: город — 30, остров или область — 100–300, страна — больше"},"album":{"type":"string","description":"Слова из названия альбома, только если человек назвал альбом"},"kind":{"type":"string","enum":["photo","video","any"]}"""),
        spec("app_open", tr(R.string.act_app_open_desc), """"name":{"type":"string"}""", "\"name\""),
        spec("settings_open", tr(R.string.act_settings_open_desc),
            """"screen":{"type":"string","enum":[${Phone.settingsScreens.keys.joinToString(",") { "\"$it\"" }}]}""", "\"screen\""),
        spec("call_dial", tr(R.string.act_call_desc),
            """"who":{"type":"string","description":"Имя контакта или номер"}""", "\"who\""),
        spec("message_draft", tr(R.string.act_message_desc),
            """"app":{"type":"string","enum":["sms","whatsapp","telegram"]},"to":{"type":"string","description":"Имя контакта или номер; для Telegram не нужен"},"text":{"type":"string"}""",
            "\"app\",\"text\""),
    )

    private fun res(ok: Boolean, b: JsonObjectBuilder.() -> Unit = {}) = buildJsonObject { put("ok", ok); b() }.toString()
    private fun err(code: String, message: String) = res(false) { put("error", code); put("message", message) }

    private fun act(icon: String, title: String, sub: String, button: String? = null, action: String? = null, state: String = "done",
                    at: Long? = null, countdown: Boolean = false, undo: String? = null, undoAction: String? = null) =
        report(FeedItem.Act(0, icon, title, sub, button, action, state, at, countdown, undo, undoAction))

    override suspend fun call(name: String, argumentsJson: String): String {
        val a = runCatching { Json.parseToJsonElement(argumentsJson.ifBlank { "{}" }).jsonObject }.getOrNull() ?: return err("bad_arguments", tr(R.string.act_bad_args))
        val t = Registry.byFn(name) ?: return err("unknown_tool", tr(R.string.act_no_such_tool))
        val s = settings()
        val policy = Registry.policy(s, t.id)
        if (policy == Policy.OFF) {
            return err("disabled_by_user", tr(R.string.act_policy_off_long, t.title))
        }
        val locked = context.getSystemService(KeyguardManager::class.java).isKeyguardLocked
        val lockOk = !locked || when (s.lockScope) { LockScope.OFF -> false; LockScope.SAFE -> t.safe; LockScope.ON -> t.perms.isEmpty() && t.id != "note.remember" && t.id != "photos.cloud" }
        if (!lockOk) {
            return err("locked", tr(R.string.act_locked_long))
        }
        val missingRuntime = Registry.runtimeMissing(context, t)
        if (missingRuntime.isNotEmpty()) {
            val titles = missingRuntime.map { Registry.permTitle(it) }.distinct().joinToString(", ")
            act("🔒", tr(R.string.act_no_access, titles), tr(R.string.act_needed_for, t.title), tr(R.string.act_allow), "perm:" + missingRuntime.joinToString(","), state = "fail")
            return err("no_permission", tr(R.string.act_no_access_long, titles))
        }
        return runCatching { run(name, a, policy) }.getOrElse { e -> err("failed", tr(R.string.act_failed, e.message ?: e.javaClass.simpleName)) }
    }

    private suspend fun ask(policy: Policy, title: String, detail: String) = policy != Policy.ASK || confirm(title, detail)
    private fun JsonObject.str(k: String) = this[k]?.jsonPrimitive?.contentOrNull?.trim()?.ifEmpty { null }
    private fun JsonObject.int(k: String) = this[k]?.jsonPrimitive?.intOrNull
    private fun JsonObject.dbl(k: String) = this[k]?.jsonPrimitive?.doubleOrNull
    private fun JsonObject.bool(k: String) = this[k]?.jsonPrimitive?.booleanOrNull
    private fun clock(sec: Int) = if (sec >= 3600) "%d:%02d:%02d".format(sec / 3600, sec / 60 % 60, sec % 60) else "%d:%02d".format(sec / 60, sec % 60)
    private val declined get() = err("declined_by_user", tr(R.string.act_user_declined))

    private val s get() = settings

    /** Нет доступа «Будильники и напоминания» — срок сработает с опозданием: строка с кнопкой, которая открывает этот доступ. */
    private fun exactHint() {
        if (!DndTimer.exact(context)) act("⏰", tr(R.string.act_exact_title), tr(R.string.act_exact_sub), tr(R.string.act_allow), "exactalarm", state = "fail")
    }

    private suspend fun run(fn: String, a: JsonObject, policy: Policy): String = when (fn) {
        "alarm_set" -> {
            val (h, m) = Rules.hhmm(a.str("time")) ?: return err("bad_time", tr(R.string.act_alarm_time_format))
            val label = a.str("label")?.take(40)
            val title = "%d:%02d".format(h, m)
            val order = listOf("mon", "tue", "wed", "thu", "fri", "sat", "sun")
            val dayIds = (a["days"] as? kotlinx.serialization.json.JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }?.filter { it in order }?.distinct()?.sortedBy { order.indexOf(it) }.orEmpty()
            val cal = listOf(java.util.Calendar.MONDAY, java.util.Calendar.TUESDAY, java.util.Calendar.WEDNESDAY, java.util.Calendar.THURSDAY, java.util.Calendar.FRIDAY, java.util.Calendar.SATURDAY, java.util.Calendar.SUNDAY)
            val repeat = when {
                dayIds.isEmpty() -> null
                dayIds.size == 7 -> tr(R.string.act_alarm_daily)
                dayIds == order.take(5) -> tr(R.string.act_alarm_weekdays)
                dayIds == order.drop(5) -> tr(R.string.act_alarm_weekend)
                else -> dayIds.joinToString(", ") { tr(R.string.act_alarm_day_names).split(",")[order.indexOf(it)] }
            }
            if (!ask(policy, tr(R.string.act_alarm_set_title, title), listOfNotNull(repeat, label).joinToString(" · "))) declined
            else PhoneActions.setAlarm(context, h, m, label, dayIds.map { cal[order.indexOf(it)] }).fold(
                { val at = Phone.nextOccurrence(h, m)
                  act("⏰", tr(R.string.conv_alarm_set, title), listOfNotNull(repeat, label, tr(R.string.conv_on_phone)).joinToString(" · "), tr(R.string.conv_open_alarms), "alarms", at = at.takeIf { repeat == null })
                  res(true) { if (repeat == null) put("rings_in", Phone.inText(at - System.currentTimeMillis())) else put("repeats", repeat) } },
                { act("⏰", tr(R.string.conv_alarm_failed, title), tr(R.string.conv_clock_silent), state = "fail"); err("clock_unavailable", tr(R.string.conv_clock_silent)) })
        }
        "alarm_dismiss" -> {
            val hm = Rules.hhmm(a.str("time")); val label = a.str("label")
            val what = hm?.let { "%d:%02d".format(it.first, it.second) } ?: label ?: tr(R.string.act_alarm_nearest)
            if (!ask(policy, tr(R.string.act_alarm_off_title, what), tr(R.string.act_alarm_off_sub))) declined
            else Phone.dismissAlarm(context, hm?.first, hm?.second, label).fold(
                { act("⏰", tr(R.string.act_alarm_off_done, what), tr(R.string.act_alarm_off_done_sub), tr(R.string.conv_open_alarms), "alarms",
                      state = "info", undo = hm?.let { tr(R.string.act_undo) }, undoAction = hm?.let { "alarm:set:${it.first}:${it.second}" })
                  res(true) { put("uncertain", true); put("note", tr(R.string.act_alarm_off_result)) } },
                { act("⏰", tr(R.string.act_alarm_off_failed, what), tr(R.string.act_alarm_off_unsupported), tr(R.string.conv_open_alarms), "alarms", state = "fail")
                  err("unsupported", tr(R.string.act_alarm_off_unsupported_long)) })
        }
        "timer_stop" -> {
            // Звенит — то, что ставили мы и чьё время вышло последние 15 минут. Идущий таймер Android остановить не даёт.
            val now = System.currentTimeMillis()
            val ringing = timers().any { it in (now - 15 * 60_000)..now }
            if (ringing) Phone.dismissTimer(context).fold(
                { act("⏱", tr(R.string.act_timer_off_done), tr(R.string.act_timer_off_done_sub)); res(true) },
                { Phone.showTimers(context); act("⏱", tr(R.string.act_timer_off_failed), tr(R.string.act_timer_off_failed_sub), tr(R.string.conv_open_timers), "timers", state = "fail")
                  err("clock_unavailable", tr(R.string.act_timer_off_failed_long)) })
            else {
                Phone.showTimers(context)
                act("⏱", tr(R.string.act_timer_running), tr(R.string.act_timer_running_sub), tr(R.string.conv_open_timers), "timers", state = "info")
                err("cannot_stop_running", tr(R.string.act_timer_running_long))
            }
        }
        "alarm_next" -> {
            val at = Phone.nextAlarm(context)
            if (at == null) { act("⏰", tr(R.string.act_alarm_none), tr(R.string.act_alarm_none_sub), tr(R.string.conv_open_alarms), "alarms", state = "info"); res(true) { put("next", tr(R.string.set_none)) } }
            else { act("⏰", tr(R.string.act_alarm_next_title, Phone.hm(at)), java.text.SimpleDateFormat("EEE, d MMM", java.util.Locale("ru")).format(java.util.Date(at)), tr(R.string.conv_open_alarms), "alarms", state = "info", at = at)
                   res(true) { put("next", Phone.iso(at)); put("in", Phone.inText(at - System.currentTimeMillis())) } }
        }
        "timer_set" -> {
            val sec = a.int("seconds")?.takeIf { it in 1..86400 } ?: return err("bad_seconds", tr(R.string.act_timer_duration_format))
            val label = a.str("label")?.take(40)
            if (!ask(policy, tr(R.string.act_timer_set_title, clock(sec)), label ?: "")) declined
            else PhoneActions.setTimer(context, sec, label).fold(
                { act("⏱", tr(R.string.conv_timer_set, clock(sec)), listOfNotNull(label, tr(R.string.conv_on_phone)).joinToString(" · "), tr(R.string.conv_open_timers), "timers",
                      at = System.currentTimeMillis() + sec * 1000L, countdown = true); res(true) },
                { act("⏱", tr(R.string.conv_timer_failed, clock(sec)), tr(R.string.conv_clock_silent), state = "fail"); err("clock_unavailable", tr(R.string.conv_clock_silent)) })
        }
        "calendar_query" -> {
            val (from, _) = Phone.parseIso(a.str("from") ?: "") ?: return err("bad_date", tr(R.string.act_cal_date_format))
            val days = (a.int("days") ?: 1).coerceIn(1, 31)
            val list = Phone.io { Phone.events(context, from, from + days * 86_400_000L) }
            val n = list.size
            act("📅", tr(R.string.act_cal_title, if (n == 0) tr(R.string.act_cal_none) else trp(R.plurals.act_cal_events, n)),
                if (days == 1) java.text.SimpleDateFormat("EEEE, d MMMM", java.util.Locale("ru")).format(java.util.Date(from)) else tr(R.string.act_cal_days_from, days, Phone.dayHm(from).substringBeforeLast(',')), state = "info")
            buildJsonObject {
                put("ok", true)
                put("events", buildJsonArray {
                    list.forEach { e -> add(buildJsonObject {
                        put("title", e.title); put("start", if (e.allDay) tr(R.string.act_cal_all_day) else Phone.iso(e.begin)); put("end", Phone.iso(e.end))
                        e.location?.let { put("location", it) }; e.calendar?.let { put("calendar", it) }
                    }) }
                })
            }.toString()
        }
        "calendar_add" -> {
            val title = a.str("title") ?: return err("no_title", tr(R.string.act_cal_need_title))
            val (start, allDay) = Phone.parseIso(a.str("start") ?: "") ?: return err("bad_date", tr(R.string.act_cal_start_format))
            val end = if (allDay) start + 86_400_000L else start + (a.int("minutes") ?: 60).coerceIn(5, 1440) * 60_000L
            val when_ = if (allDay) Phone.dayHm(start).substringBeforeLast(',') + tr(R.string.act_cal_all_day_tail) else Phone.dayHm(start)
            if (!ask(policy, tr(R.string.act_cal_add_title, title), when_)) declined
            else Phone.io { Phone.addEvent(context, title, start, end, allDay, a.str("location")) }.fold(
                { id -> act("📅", tr(R.string.act_cal_add_done, title), when_, tr(R.string.ui_open), "cal:open:$id", undo = tr(R.string.act_delete), undoAction = "cal:del:$id"); res(true) { put("id", id) } },
                { e -> val why = if (e.message == "no_calendar") tr(R.string.act_cal_no_calendar) else tr(R.string.act_cal_rejected)
                       act("📅", tr(R.string.act_cal_add_failed, title), why, state = "fail"); err("calendar_failed", why.replaceFirstChar { it.uppercase() }) })
        }
        "calendar_delete" -> {
            val q = a.str("title")?.lowercase() ?: return err("no_title", tr(R.string.act_cal_del_which))
            val from = a.str("date")?.let { Phone.parseIso(it)?.first } ?: (System.currentTimeMillis() - 86_400_000L)
            val found = Phone.io { Phone.events(context, from, from + 60 * 86_400_000L) }.filter { e -> q.split(' ').filter { it.length > 2 }.any { e.title.lowercase().contains(it.take(5)) } }
            val e = found.firstOrNull() ?: return err("not_found", tr(R.string.act_cal_del_not_found, q))
            val when_ = if (e.allDay) Phone.dayHm(e.begin).substringBeforeLast(',') + tr(R.string.act_cal_all_day_tail) else Phone.dayHm(e.begin)
            if (!ask(Policy.ASK, tr(R.string.act_cal_del_title, e.title), when_)) declined
            else Phone.deleteEvent(context, e.id).fold(
                { act("📅", tr(R.string.act_cal_del_done, e.title), when_); res(true) { if (found.size > 1) put("note", tr(R.string.act_cal_del_ambiguous, found.size)) } },
                { err("calendar_failed", tr(R.string.act_cal_del_failed)) })
        }
        "torch_set" -> {
            val on = a.bool("on") ?: true
            Phone.torch(context, on).fold(
                { act("🔦", if (on) tr(R.string.conv_torch_on) else tr(R.string.conv_torch_off), tr(R.string.conv_on_phone), undo = if (on) tr(R.string.conv_turn_off) else null, undoAction = if (on) "torch:off" else null); res(true) },
                { err("no_flash", tr(R.string.act_torch_failed)) })
        }
        "volume_set" -> {
            val stream = a.str("stream") ?: "media"
            Phone.volume(context, stream, a.int("percent"), a.int("step")).fold(
                { (was, now) -> act("🔊", tr(R.string.act_volume_title, Phone.streamTitles[stream] ?: "", now), if (was == now) tr(R.string.act_volume_same) else tr(R.string.act_volume_was, was),
                      undo = if (was == now) null else tr(R.string.act_undo), undoAction = if (was == now) null else "vol:$stream:$was")
                  res(true) { put("was", was); put("now", now) } },
                { err("volume_failed", tr(R.string.act_volume_unchanged)) })
        }
        "dnd_set" -> {
            val on = a.bool("on") ?: true
            if (!Phone.dndGranted(context)) {
                act("🌙", tr(R.string.act_dnd_no_access), tr(R.string.act_dnd_no_access_sub), tr(R.string.act_dnd_open_access), "dndaccess", state = "fail")
                err("no_access", tr(R.string.act_dnd_no_access_long))
            } else {
                // Срок: «до 9 утра» (until) или «на два часа» (minutes). Только при включении, не дальше недели.
                val now = System.currentTimeMillis()
                val at = if (!on) null else a.str("until")?.let { u ->
                    Phone.parseIso(u)?.takeIf { !it.second }?.first ?: return err("bad_time", tr(R.string.act_dnd_until_format))
                } ?: a.int("minutes")?.let { now + it.coerceIn(1, 7 * 1440) * 60_000L }
                if (at != null && (at <= now + 30_000 || at > now + 7 * 86_400_000L)) return err("bad_time", tr(R.string.act_dnd_until_range))
                if (at != null && !ask(policy, tr(R.string.act_dnd_on), tr(R.string.act_dnd_until, Phone.dayHm(at)))) declined
                else Phone.dnd(context, on).fold(
                { before ->
                    at?.let { DndTimer.schedule(context, it); exactHint() }
                    val sameDay = at != null && Phone.dayHm(at).substringBeforeLast(',') == Phone.dayHm(now).substringBeforeLast(',')
                    val sub = at?.let { tr(R.string.act_dnd_until, if (sameDay) Phone.hm(it) else Phone.dayHm(it)) } ?: tr(R.string.conv_on_phone)
                    act("🌙", if (on) tr(R.string.act_dnd_on) else tr(R.string.act_dnd_off), sub, undo = tr(R.string.act_cancel), undoAction = "dnd:$before")
                    res(true) { at?.let { put("until", Phone.iso(it)); if (!DndTimer.exact(context)) put("note", tr(R.string.act_dnd_until_note)) } } },
                { err("dnd_failed", tr(R.string.act_dnd_failed)) })
            }
        }
        "media_control" -> {
            val action = a.str("action") ?: "toggle"
            val word = mapOf("play" to tr(R.string.act_media_playing), "pause" to tr(R.string.act_media_paused), "next" to tr(R.string.act_media_next), "previous" to tr(R.string.act_media_prev)).getOrDefault(action, tr(R.string.act_media_toggled))
            val back = when (action) { "pause" -> tr(R.string.act_media_play) to "media:play"; "play" -> tr(R.string.act_media_pause) to "media:pause"; else -> null }
            Phone.media(context, action).fold({ act("🎵", tr(R.string.act_media_title, word), tr(R.string.act_media_sub), undo = back?.first, undoAction = back?.second); res(true) },
                { err("media_failed", tr(R.string.act_media_nothing)) })
        }
        "location_get" -> {
            if (!ask(policy, tr(R.string.act_location_title), tr(R.string.act_location_ask_sub))) declined
            else {
                val l = Phone.location(context) ?: return err("no_location", tr(R.string.act_location_failed))
                val addr = Phone.address(context, l)
                act("📍", tr(R.string.act_location_done, addr ?: "%.4f, %.4f".format(l.latitude, l.longitude)), tr(R.string.act_location_accuracy, l.accuracy.toInt()), tr(R.string.act_location_map), tr(R.string.act_location_map_action, l.latitude, l.longitude), state = "info")
                res(true) { put("lat", l.latitude); put("lon", l.longitude); put("accuracy_m", l.accuracy.toInt()); addr?.let { put("address", it) } }
            }
        }
        "photos_search" -> {
            val from = a.str("from")?.let { Phone.parseIso(it)?.first ?: return err("bad_date", tr(R.string.act_cal_date_format)) }
            val to = a.str("to")?.let { (Phone.parseIso(it)?.first ?: return err("bad_date", tr(R.string.act_cal_date_format))) + 86_400_000L }
            val lat = a.dbl("lat")?.takeIf { it in -90.0..90.0 }; val lon = a.dbl("lon")?.takeIf { it in -180.0..180.0 }
            val q = Photos.Query(from, to, a.str("album"), null, lat.takeIf { lon != null }, lon.takeIf { lat != null },
                (a.dbl("radius_km") ?: 50.0).coerceIn(1.0, 3000.0), a.str("kind") ?: "any")
            if (!ask(policy, tr(R.string.act_photos_ask), tr(R.string.act_photos_ask_sub))) declined
            else {
                val f = Photos.search(context, q)
                val n = f.items.size
                val day = java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale("ru"))
                if (n == 0) {
                    val why = when {
                        q.byPlace && f.noGeo > 0 -> tr(R.string.act_photos_no_geo, f.noGeo)
                        q.byPlace && f.partial -> tr(R.string.act_photos_partial)
                        else -> tr(R.string.act_photos_none_sub)
                    }
                    act("🖼", tr(R.string.act_photos_none), why, state = "info")
                    res(true) { put("count", 0); if (q.byPlace) { put("without_geotag", f.noGeo); put("note", tr(R.string.act_photos_geo_note)) } }
                } else {
                    val first = f.items.first(); val last = f.items.last()
                    val span = day.format(java.util.Date(first.taken)).let { a1 -> day.format(java.util.Date(last.taken)).let { b1 -> if (a1 == b1) a1 else "$a1 – $b1" } }
                    val videos = f.items.count { it.video }
                    val title = tr(if (videos == 0) R.string.act_photos_found else if (videos == n) R.string.act_photos_found_video else R.string.act_photos_found_mixed, n)
                    act("🖼", title, span, tr(R.string.ui_open), "photo:" + first.uri, state = "info")
                    // В ленту — не всё найденное, а девять кадров равномерно по съёмке; остальное — в галерее.
                    val shown = if (n <= 9) f.items else (0 until 9).map { f.items[it * (n - 1) / 8] }
                    report(FeedItem.Files(0, images = shown.map { it.uri.toString() }))
                    res(true) {
                        put("count", n); put("shown", shown.size); put("first", Phone.iso(first.taken)); put("last", Phone.iso(last.taken))
                        // Названия альбомов — личное: мозгу уходят, только если человек сам искал по альбому.
                        if (q.album != null) put("albums", f.items.mapNotNull { it.album }.distinct().take(3).joinToString(", "))
                        if (q.byPlace && f.noGeo > 0) put("without_geotag", f.noGeo)
                        if (f.partial) put("note", tr(R.string.act_photos_partial))
                    }
                }
            }
        }
        "ringer_set" -> {
            val mode = a.str("mode")?.takeIf { it in listOf("sound", "vibrate", "silent") } ?: return err("bad_mode", tr(R.string.act_ringer_bad))
            if (!Phone.dndGranted(context)) {
                // Без этого доступа Android не даёт ни включить «без звука», ни вывести телефон из «Не беспокоить».
                act("🔊", tr(R.string.act_dnd_no_access), tr(R.string.act_dnd_no_access_sub), tr(R.string.act_dnd_open_access), "dndaccess", state = "fail")
                err("no_access", tr(R.string.act_dnd_no_access_long))
            } else if (!ask(policy, tr(when (mode) { "silent" -> R.string.act_ringer_silent; "vibrate" -> R.string.act_ringer_vibrate; else -> R.string.act_ringer_sound }), "")) declined
            else Phone.ringer(context, mode).fold(
                { before -> act("🔊", tr(when (mode) { "silent" -> R.string.act_ringer_silent; "vibrate" -> R.string.act_ringer_vibrate; else -> R.string.act_ringer_sound }), tr(R.string.conv_on_phone),
                      undo = tr(R.string.act_undo), undoAction = "ring:$before"); res(true) },
                { err("ringer_failed", tr(R.string.act_ringer_failed)) })
        }
        "music_play" -> {
            val q = a.str("query") ?: return err("no_query", tr(R.string.act_music_need_query))
            val have = Music.installed(context)
            val named = Music.byId(a.str("app"))
            if (named != null && named !in have) return err("not_installed", tr(R.string.act_route_not_installed, named.title))
            val app = named ?: Music.byId(s().musicApp)?.takeIf { it in have } ?: have.singleOrNull()
            if (app == null && have.size > 1)
                return res(false) { put("error", "choose_app"); put("options", have.joinToString(", ") { "${it.id} — ${it.title}" }); put("message", tr(R.string.act_music_choose)) }
            if (!ask(policy, tr(R.string.act_music_title, q), app?.title ?: "")) return declined
            if (named != null && s().musicApp != named.id) App.instance.conversation.updateSettings { it.copy(musicApp = named.id) }
            if (app == null) Music.playAny(context, q).fold({ act("🎵", tr(R.string.act_music_title, q), tr(R.string.conv_on_phone)); res(true) }, { err("no_app", tr(R.string.act_music_no_app)) })
            else Music.play(context, app, q).fold(
                { playing -> act("🎵", tr(R.string.act_music_title, q), app.title + if (playing) "" else " · " + tr(R.string.act_music_search_only))
                  res(true) { put("app", app.title); if (!playing) put("note", tr(R.string.act_music_search_note, app.title)) } },
                { err("no_app", tr(R.string.act_music_failed, app.title)) })
        }
        "reminder_set" -> {
            val text = a.str("text")?.take(200) ?: return err("no_text", tr(R.string.act_rem_need_text))
            val now = System.currentTimeMillis()
            val at = a.str("at")?.let { Phone.parseIso(it)?.takeIf { p -> !p.second }?.first ?: return err("bad_time", tr(R.string.act_rem_time_format)) }
                ?: a.int("minutes")?.let { now + it.coerceIn(1, 366 * 1440) * 60_000L } ?: return err("bad_time", tr(R.string.act_rem_time_format))
            if (at <= now + 20_000) return err("bad_time", tr(R.string.act_rem_past))
            val whenText = if (Phone.dayHm(at).substringBeforeLast(',') == Phone.dayHm(now).substringBeforeLast(',')) Phone.hm(at) else Phone.dayHm(at)
            if (!ask(policy, tr(R.string.act_rem_title, whenText), text)) declined
            else {
                val r = Reminders.add(context, at, text)
                act("🔔", tr(R.string.act_rem_title, whenText), text, at = at, undo = tr(R.string.act_cancel), undoAction = "rem:${r.id}")
                exactHint()
                res(true) { put("at", Phone.iso(at)); if (!DndTimer.exact(context)) put("note", tr(R.string.act_rem_inexact)) }
            }
        }
        "reminder_list" -> {
            val l = Reminders.list(context)
            act("🔔", if (l.isEmpty()) tr(R.string.act_rem_none) else tr(R.string.act_rem_count, l.size), l.firstOrNull()?.let { Phone.dayHm(it.at) + " · " + it.text } ?: "", state = "info")
            buildJsonObject { put("ok", true); put("reminders", buildJsonArray { l.forEach { add(buildJsonObject { put("at", Phone.iso(it.at)); put("text", it.text) }) } }) }.toString()
        }
        "reminder_cancel" -> {
            val q = a.str("text")?.lowercase() ?: return err("no_text", tr(R.string.act_rem_need_text))
            // Лучшее совпадение — где нашлось больше слов запроса; несколько одинаково подходящих — не гадаем, отдаём список мозгу.
            val words = q.split(' ').filter { it.length > 2 }.map { it.take(5) }
            val scored = Reminders.list(context).map { r -> r to words.count { r.text.lowercase().contains(it) } }.filter { it.second > 0 }
            val best = scored.maxOfOrNull { it.second } ?: return err("not_found", tr(R.string.act_rem_not_found, q))
            val top = scored.filter { it.second == best }.map { it.first }
            if (top.size > 1) return res(false) { put("error", "ambiguous"); put("message", tr(R.string.act_rem_which)); put("candidates", top.joinToString("; ") { Phone.dayHm(it.at) + " — " + it.text }) }
            val r = top.single()
            if (!ask(policy, tr(R.string.act_rem_cancel_ask), Phone.dayHm(r.at) + " · " + r.text)) declined
            else {
                Reminders.remove(context, r.id)
                act("🔔", tr(R.string.act_rem_cancelled), Phone.dayHm(r.at) + " · " + r.text, undo = tr(R.string.act_rem_restore), undoAction = "remadd:${r.at}:${r.text}")
                res(true)
            }
        }
        "city_get" -> {
            // Город — тоже местоположение: слушаемся настройки «Местоположение» (нельзя — молчим, спрашивать — спрашиваем),
            // на заблокированном экране не отвечаем, а в ленте оставляем строку — человек видит, что ушло мозгу.
            val unknown = res(false) { put("error", "unknown"); put("message", tr(R.string.act_city_unknown)) }
            val loc = Registry.policy(settings(), "location.get")
            if (loc == Policy.OFF || context.getSystemService(KeyguardManager::class.java).isKeyguardLocked) return unknown
            if (loc == Policy.ASK && !confirm(tr(R.string.act_city_ask), tr(R.string.act_city_ask_sub))) return unknown
            val c = Phone.city(context) ?: return unknown
            act("📍", tr(R.string.act_city_title, c.first), tr(R.string.act_city_sub), state = "info")
            res(true) { put("city", c.first) }
        }
        "route_open" -> {
            val to = a.str("to") ?: return err("no_to", tr(R.string.act_route_need_to))
            val have = Nav.installed(context)
            val named = Nav.byId(a.str("app"))
            if (named != null && named !in have) return err("not_installed", tr(R.string.act_route_not_installed, named.title))
            val app = named ?: Nav.byId(s().navApp)?.takeIf { it in have } ?: have.singleOrNull()
            if (app == null && have.size > 1)
                return res(false) { put("error", "choose_app"); put("options", have.joinToString(", ") { "${it.id} — ${it.title}" }); put("message", tr(R.string.act_route_choose)) }
            if (!ask(policy, tr(R.string.act_route_title, to), app?.title ?: "")) declined
            else {
                val from = a.str("from")
                // Google Карты и Waze ищут по тексту сами — для них телефон и геокодер не трогаем вовсе.
                val needLl = app == null || !Nav.takesText(app)
                val fromLl = if (needLl) from?.let { Nav.geocode(context, it) } else null
                val ll = if (needLl) Nav.geocode(context, to, around = fromLl) else null
                val look = a.bool("look") == true || from != null
                val fromOk = from == null || (app != null && Nav.fromSupported(app, ll, fromLl))
                // Названное приложение запоминаем: в следующий раз не спрашиваем (сменить — в настройках действий).
                if (named != null && s().navApp != named.id) App.instance.conversation.updateSettings { it.copy(navApp = named.id) }
                (if (app != null) Nav.open(context, app, to, ll, look, from.takeIf { fromOk }, fromLl) else Nav.openAny(context, to, ll)).fold(
                    { act("🧭", tr(if (look) R.string.act_route_look_title else R.string.act_route_title, if (from != null && fromOk) "$from → $to" else to), app?.title ?: tr(R.string.act_route_any))
                      res(true) { app?.let { put("app", it.title) }; if (look) put("note", tr(R.string.act_route_look_note)); if (!fromOk) put("warning", tr(R.string.act_route_from_ignored, app?.title ?: "")); if (ll == null && needLl) put("warning_address", tr(R.string.act_route_no_geo)) } },
                    { err("no_app", tr(R.string.act_route_failed)) })
            }
        }
        "photos_cloud_search" -> {
            val link = App.instance.immichLink() ?: return err("not_connected", tr(R.string.act_cloud_off))
            val day = Regex("\\d{4}-\\d{2}-\\d{2}")
            val from = a.str("from")?.also { if (!day.matches(it)) return err("bad_date", tr(R.string.act_cal_date_format)) }
            val to = a.str("to")?.also { if (!day.matches(it)) return err("bad_date", tr(R.string.act_cal_date_format)) }
            val query = a.str("query"); val person = a.str("person")
            if (query == null && person == null && from == null && to == null && a.str("city") == null && a.str("country") == null) return err("empty", tr(R.string.act_cloud_empty))
            if (!ask(policy, tr(R.string.act_cloud_ask), listOfNotNull(query, person).joinToString(" · "))) declined
            else {
                val f = runCatching { Immich.search(link, query, from, to, person, a.str("city"), a.str("country"), a.str("kind") ?: "any") }.getOrElse { e ->
                    val why = when { e is Immich.Refused && (e.code == 401 || e.code == 403) -> tr(R.string.immich_check_auth); e is Immich.Refused -> tr(R.string.hermes_check_http, e.code); else -> tr(R.string.hermes_check_net) }
                    act("🖼", tr(R.string.act_cloud_failed), why, state = "fail")
                    return err("cloud_failed", why)
                }
                val n = f.items.size
                if (n == 0) {
                    val why = f.personMissing?.let { tr(R.string.act_cloud_no_person, it) } ?: tr(R.string.act_cloud_none_sub)
                    act("🖼", tr(R.string.act_photos_none), why, state = "info")
                    res(true) { put("count", 0); put("note", why) }
                } else {
                    // Поиск по смыслу отдаёт от самых похожих к менее похожим — показываем первые девять как есть.
                    val shown = f.items.take(9)
                    val paths = kotlinx.coroutines.withTimeoutOrNull(25_000) { Immich.previews(link, shown, ru.poneslas.vahter.media.Attachments.brainDir(context)) }.orEmpty()
                    val videos = f.items.count { it.video }
                    val title = tr(if (videos == 0) R.string.act_photos_found else if (videos == n) R.string.act_photos_found_video else R.string.act_photos_found_mixed, n).let { if (f.more) tr(R.string.act_cloud_more, it) else it }
                    val dates = f.items.map { it.taken.take(10) }.filter { it.isNotEmpty() }.sorted()
                    act("🖼", title, listOfNotNull(tr(R.string.act_cloud_where), listOfNotNull(query, person).joinToString(" · ").ifEmpty { null }).joinToString(" · "),
                        tr(R.string.ui_open), "url:" + Immich.pageUrl(link, shown.first().id), state = "info")
                    if (paths.isNotEmpty()) report(FeedItem.Files(0, images = paths))
                    res(true) {
                        put("count", n); put("shown", paths.size)
                        if (f.more) put("more", tr(R.string.act_cloud_more_note))
                        dates.firstOrNull()?.let { put("first", it) }; dates.lastOrNull()?.let { put("last", it) }
                        put("places", f.items.mapNotNull { it.place }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(3).joinToString("; ") { it.key })
                        if (!query.isNullOrBlank()) put("note", tr(R.string.act_cloud_smart_note))
                    }
                }
            }
        }
        "app_open" -> {
            val nm = a.str("name") ?: return err("no_name", tr(R.string.act_app_need_name))
            val app = Phone.findApp(context, nm) ?: return err("not_found", tr(R.string.act_app_not_found, nm))
            Phone.openApp(context, app.pkg).fold({ act("📱", tr(R.string.act_app_opened, app.label), tr(R.string.conv_on_phone)); res(true) { put("opened", app.label) } },
                { err("open_failed", tr(R.string.act_app_failed, app.label)) })
        }
        "settings_open" -> {
            val sc = a.str("screen") ?: "main"
            Phone.openSettings(context, sc).fold({ title -> act("⚙️", tr(R.string.act_settings_title, title), tr(R.string.act_settings_opened)); res(true) }, { err("unknown_screen", tr(R.string.act_settings_not_found)) })
        }
        "call_dial" -> {
            val who = a.str("who") ?: return err("no_who", tr(R.string.act_call_whom))
            val digits = who.filter { it.isDigit() || it == '+' }
            val (name, number) = if (digits.count(Char::isDigit) >= 3) who to digits
                else Phone.io { Phone.contacts(context, who) }.firstOrNull()?.let { it.name to it.number } ?: return err("not_found", tr(R.string.act_call_not_found, who))
            if (!ask(policy, tr(R.string.act_call_title, name), number)) declined
            else Phone.dial(context, number).fold({ act("📞", tr(R.string.act_call_done, name), tr(R.string.act_call_done_sub)); res(true) }, { err("dial_failed", tr(R.string.act_call_failed)) })
        }
        "message_draft" -> {
            val app = a.str("app") ?: "sms"
            val text = a.str("text") ?: return err("no_text", tr(R.string.act_message_need_text))
            val to = a.str("to")
            val contact = if (to == null || app == "telegram") null else {
                val digits = to.filter { it.isDigit() || it == '+' }
                if (digits.count(Char::isDigit) >= 3) to to digits else Phone.io { Phone.contacts(context, to) }.firstOrNull()?.let { it.name to it.number }
                    ?: return err("not_found", tr(R.string.act_call_not_found, to))
            }
            val appTitle = mapOf("sms" to "SMS", "whatsapp" to "WhatsApp", "telegram" to "Telegram")[app] ?: app
            if (!ask(Policy.ASK, tr(R.string.act_message_title, appTitle, contact?.let { " · ${it.first}" } ?: ""), text)) declined
            else Phone.draft(context, app, contact?.second, text).fold(
                { act("💬", tr(R.string.act_message_done, appTitle), (contact?.first?.let { "$it · " } ?: "") + tr(R.string.act_message_done_sub)); res(true) },
                { err("no_app", tr(R.string.act_message_failed, appTitle)) })
        }
        else -> err("unknown_tool", tr(R.string.act_no_such_tool))
    }

}
