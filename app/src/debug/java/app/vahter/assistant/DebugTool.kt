package app.vahter.assistant

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.launch
import app.vahter.assistant.brain.ToolHost
import app.vahter.assistant.core.Modes

/**
 * Только отладочная сборка: вызвать действие телефона так, как его вызвал бы мозг, — без ключа и без сети.
 *   adb shell am broadcast -n app.vahter.assistant.dev/app.vahter.assistant.DebugTool --es fn photos_search --es args '{"from":"2025-03-01"}'
 * Строки итога появляются в ленте Ассистента, ответ мозгу — в logcat с тегом VahterTool.
 */
class DebugTool : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val fn = intent.getStringExtra("fn") ?: return
        val args = intent.getStringExtra("args") ?: "{}"
        val conv = App.instance.conversation
        val pending = goAsync()
        App.instance.scope.launch {
            try {
                val host = conv.javaClass.getDeclaredMethod("toolHost", String::class.java, String::class.java)
                    .apply { isAccessible = true }.invoke(conv, Modes.MAIN, "debug") as ToolHost
                val t = System.currentTimeMillis()
                Log.i("VahterTool", "$fn $args → ${System.currentTimeMillis() - t} мс: " + host.call(fn, args).let { r -> "${System.currentTimeMillis() - t} мс $r" })
            } catch (e: Throwable) {
                Log.e("VahterTool", "ошибка", e)
            } finally {
                pending.finish()
            }
        }
    }
}
