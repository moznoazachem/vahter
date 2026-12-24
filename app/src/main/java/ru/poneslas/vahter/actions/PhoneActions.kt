package ru.poneslas.vahter.actions

import android.content.Context
import android.content.Intent
import android.provider.AlarmClock

/**
 * Действия на телефоне через интенты «Часов» (класс D: отмена не гарантирована, Архитектура 7).
 * Проверено пробником: Google DeskClock принимает все шесть интентов; Samsung Clock — П17.
 */
object PhoneActions {

    fun setTimer(context: Context, seconds: Int, label: String? = null): Result<Unit> = runCatching {
        val intent = Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (label != null) intent.putExtra(AlarmClock.EXTRA_MESSAGE, label)
        context.startActivity(intent)
    }

    /** [days] — дни повтора (java.util.Calendar.MONDAY…); пусто — один раз. */
    fun setAlarm(context: Context, hour: Int, minute: Int, label: String? = null, days: List<Int> = emptyList()): Result<Unit> = runCatching {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, minute)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (days.isNotEmpty()) intent.putIntegerArrayListExtra(AlarmClock.EXTRA_DAYS, ArrayList(days))
        if (label != null) intent.putExtra(AlarmClock.EXTRA_MESSAGE, label)
        context.startActivity(intent)
    }

    fun showTimers(context: Context) = runCatching {
        context.startActivity(Intent(AlarmClock.ACTION_SHOW_TIMERS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

}

/** Локальные правила: короткие точные команды, без сети и без мозга (Архитектура, 5). */
object Rules {
    sealed interface Match {
        data class Timer(val seconds: Int, val title: String) : Match
        data class Alarm(val hour: Int, val minute: Int) : Match
        data class Torch(val on: Boolean) : Match
        /**
         * Действие телефона с готовыми параметрами: выполняется тем же кодом, что и по просьбе мозга ([PhoneTools]),
         * только без мозга и без сети. [toolId] — строка в «Действиях на телефоне», чью настройку слушаем.
         */
        data class Tool(val fn: String, val args: String, val toolId: String) : Match
    }

    /** «до семи», «до девяти» — числительные в родительном падеже; цифры и именительный берёт [number]. */
    private val hoursGen = mapOf("часа" to 1, "двух" to 2, "трех" to 3, "четырех" to 4, "пяти" to 5, "шести" to 6, "семи" to 7, "восьми" to 8,
        "девяти" to 9, "десяти" to 10, "одиннадцати" to 11, "двенадцати" to 12)

    /**
     * Короткие однозначные команды, которые телефон выполняет сам: «Не беспокоить» (в том числе «до 9 утра» и «на два часа»),
     * режим звука, громкость, управление музыкой, будильник по дням. Фраза должна совпасть целиком — всё, что длиннее или
     * сказано иначе, уходит мозгу.
     */
    private fun tool(phrase: String, now: Long): Match.Tool? {
        val w = phrase.lowercase().replace('ё', 'е').replace(Regex("[.,!?«»\"]"), " ").replace(Regex("\\s+"), " ").trim()
        if (w.split(' ').size > 7) return null
        fun m(re: String) = Regex("^(?:$re)$").find(w)
        val please = "(?:пожалуйста )?"

        // — Не беспокоить
        val dnd = "(?:режим )?не беспоко(?:ить|й)(?: меня)?"
        m("$please(?:выключи|отключи|сними|убери) $dnd")?.let { return Match.Tool("dnd_set", """{"on":false}""", "dnd.set") }
        m("$please(?:включи |поставь )?$dnd")?.let { return Match.Tool("dnd_set", """{"on":true}""", "dnd.set") }
        m("$please(?:включи |поставь )?$dnd на (\\S+) (минут\\S*|час\\S*)")?.let { r ->
            val n = number(r.groupValues[1]) ?: return null
            return Match.Tool("dnd_set", """{"on":true,"minutes":${if (r.groupValues[2].startsWith("час")) n * 60 else n}}""", "dnd.set")
        }
        m("$please(?:включи |поставь )?$dnd на (час|полчаса)")?.let { r ->
            return Match.Tool("dnd_set", """{"on":true,"minutes":${if (r.groupValues[1] == "час") 60 else 30}}""", "dnd.set")
        }
        m("$please(?:включи |поставь )?$dnd до (\\S+)(?: час\\S*)?(?: (утра|дня|вечера|ночи))?(?: (завтра|завтрашнего дня))?")?.let { r ->
            val t = r.groupValues[1]
            var (h, min) = hhmm(t) ?: ((number(t) ?: hoursGen[t])?.let { it to 0 } ?: return null)
            if (h !in 0..23) return null
            when (r.groupValues[2]) { "вечера", "дня" -> if (h < 12) h += 12; "ночи" -> if (h == 12) h = 0 }
            val c = java.util.Calendar.getInstance().apply { timeInMillis = now; set(java.util.Calendar.HOUR_OF_DAY, h); set(java.util.Calendar.MINUTE, min); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0) }
            // Время уже прошло — значит, речь о завтрашнем дне («до 9 утра» вечером).
            if (c.timeInMillis <= now + 60_000) c.add(java.util.Calendar.DAY_OF_YEAR, 1)
            return Match.Tool("dnd_set", """{"on":true,"until":"${Phone.iso(c.timeInMillis)}"}""", "dnd.set")
        }

        // — Режим звука
        m("$please(?:включи|поставь)(?: на)? (?:вибрацию|виброрежим|вибро)|на вибрацию|вибрация")?.let { return Match.Tool("ringer_set", """{"mode":"vibrate"}""", "volume.set") }
        m("$please(?:включи |поставь (?:на )?)?(?:без звука|беззвучный(?: режим)?)|выключи звук")?.let { return Match.Tool("ringer_set", """{"mode":"silent"}""", "volume.set") }
        m("$please(?:включи звук|со звуком|верни звук|режим со звуком)")?.let { return Match.Tool("ringer_set", """{"mode":"sound"}""", "volume.set") }

        // — Громкость
        m("$please(?:сделай )?(?:по)?громче")?.let { return Match.Tool("volume_set", """{"stream":"media","step":1}""", "volume.set") }
        m("$please(?:сделай )?(?:по)?тише")?.let { return Match.Tool("volume_set", """{"stream":"media","step":-1}""", "volume.set") }
        m("$please(?:поставь |сделай )?громкость на (\\S+)(?: процент\\S*)?")?.let { r ->
            val p = when (val t = r.groupValues[1]) { "половину" -> 50; "максимум", "полную" -> 100; "минимум" -> 10; else -> number(t.trimEnd('%')) } ?: return null
            if (p !in 0..100) return null
            return Match.Tool("volume_set", """{"stream":"media","percent":$p}""", "volume.set")
        }

        // — Музыка, которая уже играет
        m("$please(?:пауза|поставь на паузу|останови музыку|стоп музыка)")?.let { return Match.Tool("media_control", """{"action":"pause"}""", "media.control") }
        m("$please(?:продолжи|продолжай|играй дальше|сними с паузы)")?.let { return Match.Tool("media_control", """{"action":"play"}""", "media.control") }
        m("$please(?:дальше|следующ(?:ий|ая|ую)(?: трек| песня| песню)?|включи следующ(?:ий|ую)(?: трек| песню)?)")?.let { return Match.Tool("media_control", """{"action":"next"}""", "media.control") }
        m("$please(?:предыдущ(?:ий|ая|ую)(?: трек| песня| песню)?|включи предыдущ(?:ий|ую)(?: трек| песню)?)")?.let { return Match.Tool("media_control", """{"action":"previous"}""", "media.control") }

        // — Будильник по дням
        m("$please(?:поставь |заведи )?будильник на (\\S+)(?: (утра|вечера))? (по будням|каждый день|по выходным|ежедневно)")?.let { r ->
            val t = r.groupValues[1]
            var (h, min) = hhmm(t) ?: (number(t)?.let { it to 0 } ?: return null)
            if (r.groupValues[2] == "вечера" && h < 12) h += 12
            if (h !in 0..23) return null
            val days = when (r.groupValues[3]) { "по будням" -> """"mon","tue","wed","thu","fri""""; "по выходным" -> """"sat","sun""""; else -> """"mon","tue","wed","thu","fri","sat","sun"""" }
            return Match.Tool("alarm_set", """{"time":"%d:%02d","days":[$days]}""".format(h, min), "alarm.set")
        }
        return null
    }

    private val numbers = mapOf(
        "одну" to 1, "одна" to 1, "один" to 1, "две" to 2, "два" to 2, "три" to 3, "четыре" to 4, "пять" to 5,
        "шесть" to 6, "семь" to 7, "восемь" to 8, "девять" to 9, "десять" to 10, "пятнадцать" to 15,
        "двадцать" to 20, "тридцать" to 30, "сорок" to 40,
    )

    private fun number(word: String): Int? = word.toIntOrNull() ?: numbers[word]

    /** «7:30», «07.30» → часы и минуты; вне 0–23 и 0–59 («25:70») — null. Одно место и для правил, и для alarm_set мозга. */
    fun hhmm(s: String?): Pair<Int, Int>? {
        val m = Regex("^(\\d{1,2})[:.](\\d{2})$").find(s ?: return null) ?: return null
        val h = m.groupValues[1].toInt(); val min = m.groupValues[2].toInt()
        return if (h in 0..23 && min in 0..59) h to min else null
    }

    /** «Начни заново», «забудь разговор», «очисти чат» — стереть разговор режима (с подтверждением). */
    fun isRestart(phrase: String): Boolean {
        val w = phrase.lowercase().replace('ё', 'е').replace(Regex("[.,!?]"), " ").trim()
        if (w.split(Regex("\\s+")).size > 5) return false
        return Regex("(начн(и|ем)|давай) (все |разговор )?(заново|сначала|с начала)|(забудь|сотри|очисти|удали) (этот |весь |наш )?(разговор|чат|переписку|историю|контекст)|новый (разговор|чат)").containsMatchIn(w)
    }

    /** Связки между просьбами: «и», «а ещё», «потом», «затем», «плюс», запятая, точка с запятой. */
    private val joiner = Regex("(?iu)\\s*(?:[,;]\\s*(?:а потом|а затем|а ещё|а еще|а также|и потом|и ещё|и еще|потом|затем|и|а)?|\\s(?:а потом|а затем|а ещё|а еще|а также|и потом|и ещё|и еще|потом|затем|плюс|и)\\s)\\s*")

    /** Части составной фразы; одна часть — фраза одиночная (Бэклог №19). */
    fun parts(phrase: String): List<String> = phrase.split(joiner).map { it.trim(' ', '.', '!', '?') }.filter { it.isNotBlank() }

    /** В фразе больше одной просьбы: по связке или по двум разным действиям — такую фразу локальное правило не берёт. */
    fun isCompound(phrase: String): Boolean {
        val w = phrase.lowercase()
        val kinds = listOf("таймер", "будильник", "фонар").count { w.contains(it) }
        return kinds > 1 || parts(phrase).size > 1
    }

    fun match(phrase: String, now: Long = System.currentTimeMillis()): Match? {
        tool(phrase, now)?.let { return it }
        val words = phrase.lowercase().replace(Regex("[.,!?]"), " ").split(Regex("\\s+")).filter { it.isNotBlank() }
        // «включи / выключи фонарик» — коротко и без вариантов
        if (words.size <= 3 && words.any { it.startsWith("фонар") }) {
            if (words.any { it.startsWith("выкл") || it == "погаси" || it == "убери" }) return Match.Torch(false)
            if (words.any { it.startsWith("вкл") || it == "зажги" || it == "посвети" } || words.size == 1) return Match.Torch(true)
        }
        if ("таймер" in words) {
            val i = words.indexOfFirst { it.startsWith("минут") || it.startsWith("секунд") || it.startsWith("час") }
            if (i > 0) {
                val n = number(words[i - 1]) ?: return null
                val unit = words[i]
                val seconds = when {
                    unit.startsWith("секунд") -> n
                    unit.startsWith("час") -> n * 3600
                    else -> n * 60
                }
                val title = when {
                    unit.startsWith("секунд") -> "0:%02d".format(n)
                    unit.startsWith("час") -> "$n:00:00"
                    else -> "$n:00"
                }
                return Match.Timer(seconds, title)
            }
        }
        if ("будильник" in words) {
            val na = words.indexOf("на")
            if (na >= 0 && na + 1 < words.size) {
                val t = words[na + 1]
                hhmm(t)?.let { (h, m) -> return Match.Alarm(h, m) }
                number(t)?.takeIf { it in 0..23 }?.let { return Match.Alarm(it, 0) }
            }
        }
        return null
    }
}
