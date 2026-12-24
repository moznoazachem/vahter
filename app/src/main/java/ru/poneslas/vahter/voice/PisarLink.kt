package ru.poneslas.vahter.voice

import android.content.Context
import android.os.Bundle
import android.os.ParcelFileDescriptor
import ru.poneslas.vahter.BuildConfig
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread

/**
 * Общий голос с Гига Писарем: если Писарь стоит на телефоне и у него есть GigaAM v4, Вахтёр модель не качает и не грузит,
 * а отдаёт запись Писарю (share/SpeechProvider.kt) и получает текст. Модель на телефоне одна — на диске и в памяти.
 * Запись уходит только приложению с доверенной подписью ([Trust]) — подделка с тем же именем голос не получит.
 */
object PisarLink {
    /** Писарь; в отладочной сборке Вахтёра — ещё и отладочный Писарь (ставится рядом с боевым, -PdebugIdSuffix=.dev). */
    private val PACKAGES = if (BuildConfig.DEBUG) listOf("ru.gigapisar.dev", "ru.gigapisar") else listOf("ru.gigapisar")

    /** Только отладочная сборка: файл-метка files/no_pisar — вести себя так, будто Писаря на телефоне нет (посмотреть экраны). */
    private fun hidden(ctx: Context) = ru.poneslas.vahter.BuildConfig.DEBUG && java.io.File(ctx.filesDir, "no_pisar").exists()

    /** Адрес службы распознавания у доверенного Писаря или null. */
    private fun authority(ctx: Context): String? = if (hidden(ctx)) null else PACKAGES.firstNotNullOfOrNull { pkg ->
        val p = ctx.packageManager.resolveContentProvider("$pkg.speech", 0)
        if (p != null && p.packageName == pkg && Trust.packageTrusted(ctx, pkg)) "$pkg.speech" else null
    }

    private fun call(ctx: Context, authority: String, method: String, extras: Bundle?): Bundle? {
        // «Нестабильный» клиент: упал Писарь — у нас исключение, а не гибель процесса Вахтёра.
        val client = ctx.contentResolver.acquireUnstableContentProviderClient(authority) ?: return null
        try { return client.call(method, null, extras) } finally { client.close() }
    }

    /** Писарь на месте, подпись своя, модель v4 у него готова. Блокирующий вызов — не с главного потока. */
    fun ready(ctx: Context): Boolean = try {
        authority(ctx)?.let { call(ctx, it, "status", null)?.getBoolean("ready") } == true
    } catch (_: Exception) { false }

    /**
     * Человек начал говорить: пусть Писарь грузит модель, пока идёт запись, — иначе первая фраза после паузы ждёт загрузки.
     * Отвечает сразу. Старый Писарь этой просьбы не знает — тогда просто «готов / не готов». Не с главного потока.
     */
    fun prepare(ctx: Context): Boolean = try {
        authority(ctx)?.let { (call(ctx, it, "prepare", null) ?: call(ctx, it, "status", null))?.getBoolean("ready") } == true
    } catch (_: Exception) { false }

    /** У Писаря сохранён ключ этого мозга (например, «deepseek»). Сам ключ не передаётся. Не с главного потока. */
    fun hasBrainKey(ctx: Context, brainId: String): Boolean = try {
        authority(ctx)?.let { call(ctx, it, "brain_has", Bundle().apply { putString("provider", brainId) })?.getBoolean("has") } == true
    } catch (_: Exception) { false }

    /** Ключ мозга из Писаря — только по нажатию человека («Взять ключ из Гига Писаря»). Не с главного потока. */
    fun brainKey(ctx: Context, brainId: String): String? = try {
        authority(ctx)?.let { call(ctx, it, "brain_key", Bundle().apply { putString("provider", brainId) })?.getString("key") }
    } catch (_: Exception) { null }

    /** Распознать запись (16 кГц, моно) у Писаря. Бросает исключение, если Писарь недоступен или ответил ошибкой. */
    fun transcribe(ctx: Context, pcm: ShortArray): String {
        val authority = authority(ctx) ?: error("Гига Писарь недоступен")
        val (read, write) = ParcelFileDescriptor.createPipe()
        // Пишем в трубу отдельным потоком: вызов ниже ждёт, пока Писарь дочитает и распознает.
        val writer = thread(name = "pisar-pcm") {
            runCatching {
                ParcelFileDescriptor.AutoCloseOutputStream(write).use { out ->
                    val buf = ByteBuffer.allocate(64 * 1024).order(ByteOrder.LITTLE_ENDIAN)
                    var i = 0
                    while (i < pcm.size) {
                        buf.clear()
                        val n = minOf(buf.capacity() / 2, pcm.size - i)
                        buf.asShortBuffer().put(pcm, i, n)
                        out.write(buf.array(), 0, n * 2)
                        i += n
                    }
                }
            }
        }
        try {
            val res = call(ctx, authority, "transcribe", Bundle().apply { putParcelable("pcm", read) }) ?: error("Гига Писарь не ответил")
            res.getString("error")?.let { error(it) }
            return res.getString("text").orEmpty()
        } finally {
            runCatching { read.close() }
            runCatching { write.close() }   // Писарь не дочитал — писатель не должен висеть
            writer.join(2000)
        }
    }
}
