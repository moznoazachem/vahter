package ru.poneslas.vahter.actions

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import ru.poneslas.vahter.R
import ru.poneslas.vahter.app.MainActivity
import ru.poneslas.vahter.tr

/**
 * Напоминания: «напомни в шесть позвонить маме». В назначенное время — уведомление телефона со звуком.
 * Список хранится в настройках приложения, на телефоне; после перезагрузки и перезапуска будильники ставятся заново,
 * а просроченное за время, пока телефон был выключен, показывается сразу.
 *
 * Точность — как у «Не беспокоить до времени» ([DndTimer]): с доступом «Будильники и напоминания» — минута в минуту,
 * без него — позже срока, насколько решит система.
 */
object Reminders {
    @Serializable data class Item(val id: Int, val at: Long, val text: String)

    private const val CHANNEL = "reminders"
    private val json = Json { ignoreUnknownKeys = true }
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("reminders", Context.MODE_PRIVATE)

    @Synchronized fun list(ctx: Context): List<Item> =
        runCatching { json.decodeFromString(ListSerializer(Item.serializer()), prefs(ctx).getString("list", "[]")!!) }.getOrDefault(emptyList()).sortedBy { it.at }

    private fun save(ctx: Context, l: List<Item>) = prefs(ctx).edit().putString("list", json.encodeToString(ListSerializer(Item.serializer()), l)).apply()

    private fun intent(ctx: Context, id: Int) = PendingIntent.getBroadcast(ctx, id, Intent(ctx, RemindFire::class.java).putExtra("id", id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun arm(ctx: Context, i: Item) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        if (am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, i.at, intent(ctx, i.id))
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, i.at, intent(ctx, i.id))   // неточный, но срабатывает и в спящем режиме
    }

    @Synchronized fun add(ctx: Context, at: Long, text: String): Item {
        val l = list(ctx)
        val item = Item((l.maxOfOrNull { it.id } ?: 0).coerceAtLeast(prefs(ctx).getInt("last", 0)) + 1, at, text)
        prefs(ctx).edit().putInt("last", item.id).apply()
        save(ctx, l + item); arm(ctx, item)
        return item
    }

    @Synchronized fun remove(ctx: Context, id: Int): Boolean {
        val l = list(ctx)
        if (l.none { it.id == id }) return false
        save(ctx, l.filter { it.id != id })
        ctx.getSystemService(AlarmManager::class.java).cancel(intent(ctx, id))
        return true
    }

    /** Запуск приложения и перезагрузка телефона: просроченное показать, остальное поставить заново. */
    fun restore(ctx: Context) {
        val now = System.currentTimeMillis()
        list(ctx).forEach { if (it.at <= now) fire(ctx, it.id) else arm(ctx, it) }
    }

    fun fire(ctx: Context, id: Int) {
        val item = list(ctx).firstOrNull { it.id == id } ?: return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, tr(R.string.rem_channel), NotificationManager.IMPORTANCE_HIGH))
        // Уведомления выключены — показать нечем: напоминание остаётся в списке (покажется при следующем запуске,
        // когда уведомления включат), но не дольше недели.
        if (!nm.areNotificationsEnabled()) { if (System.currentTimeMillis() - item.at > 7 * 86_400_000L) remove(ctx, id); return }
        remove(ctx, id)
        val open = PendingIntent.getActivity(ctx, id, Intent(ctx, ru.poneslas.vahter.assistant.TileOpen::class.java).putExtra(ru.poneslas.vahter.assistant.TileOpen.EXTRA_NOTE, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        nm.notify("reminder", id, Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_bell)
            .setContentTitle(tr(R.string.rem_title)).setContentText(item.text)
            .setStyle(Notification.BigTextStyle().bigText(item.text))
            .setCategory(Notification.CATEGORY_REMINDER)
            .setWhen(item.at).setShowWhen(true)
            .setContentIntent(open).setAutoCancel(true).build())
    }
}

/** Пришло время напоминания. Снаружи не вызывается. */
class RemindFire : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Reminders.fire(context.applicationContext, intent.getIntExtra("id", -1))
}
