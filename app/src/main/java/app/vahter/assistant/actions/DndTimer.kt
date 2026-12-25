package app.vahter.assistant.actions

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * «Не беспокоить» до названного времени: режим включаем сразу, а выключение ставим в системный будильник приложения.
 * Срок помнится в настройках приложения — после перезагрузки телефона и перезапуска приложения он ставится заново.
 *
 * Есть системный доступ «Будильники и напоминания» — будильник точный, минута в минуту. Нет — неточный: режим
 * выключится не раньше срока, а насколько позже — решает система (на спящем телефоне задержка заметная). Поэтому
 * без доступа в ленте появляется строка с кнопкой, которая его открывает.
 */
object DndTimer {
    private const val KEY = "until"
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("dnd_timer", Context.MODE_PRIVATE)
    private fun intent(ctx: Context) = PendingIntent.getBroadcast(ctx, 0, Intent(ctx, DndOff::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    /** Когда режим выключится сам; null — срока нет. */
    fun until(ctx: Context): Long? = prefs(ctx).getLong(KEY, 0).takeIf { it > 0 }

    fun schedule(ctx: Context, at: Long) {
        prefs(ctx).edit().putLong(KEY, at).apply()
        val am = ctx.getSystemService(AlarmManager::class.java)
        if (am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent(ctx))
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent(ctx))   // неточный, но срабатывает и в спящем режиме
    }

    /** Выключение сработает минута в минуту (есть доступ «Будильники и напоминания»). */
    fun exact(ctx: Context) = ctx.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    /** Системная страница доступа «Будильники и напоминания» для нашего приложения. */
    fun openExactAccess(ctx: Context) = Launch.activity(ctx, Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, android.net.Uri.parse("package:" + ctx.packageName)))

    fun cancel(ctx: Context) {
        if (until(ctx) == null) return
        prefs(ctx).edit().remove(KEY).apply()
        ctx.getSystemService(AlarmManager::class.java).cancel(intent(ctx))
    }

    /** Срок вышел — выключить режим; не вышел — поставить будильник заново (запуск приложения, перезагрузка телефона). */
    fun check(ctx: Context) {
        val at = until(ctx) ?: return
        if (System.currentTimeMillis() < at - 30_000) { schedule(ctx, at); return }
        prefs(ctx).edit().remove(KEY).apply()
        val nm = ctx.getSystemService(NotificationManager::class.java)
        // Человек мог выключить режим сам — тогда трогать нечего.
        if (nm.isNotificationPolicyAccessGranted && nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL)
            runCatching { nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL) }
    }
}

/** Срок «Не беспокоить» вышел или телефон перезагрузился. Снаружи не вызывается. */
class DndOff : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        DndTimer.check(context.applicationContext)
        // Тот же приёмник ловит перезагрузку телефона — заодно поставить заново напоминания.
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) Reminders.restore(context.applicationContext)
    }
}
