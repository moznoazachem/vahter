package app.vahter.assistant.voice

import app.vahter.assistant.App
import app.vahter.assistant.assistant.Sheet
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.vahter.assistant.pisar.audio.AudioRecorder
import app.vahter.assistant.pisar.model.ModelDownload
import app.vahter.assistant.pisar.model.ModelManager
import app.vahter.assistant.pisar.speech.GigaAmOnnxRecognizer
import app.vahter.assistant.pisar.text.Dashes
import app.vahter.assistant.pisar.audio.LevelMeter

/**
 * Голос — как в Гига Писаре для Android (пакет `pisar`): запись с первого касания, GigaAM v3 e2e
 * с пунктуацией целиком после отпускания, модель — один файл с двух зеркал. Здесь только склейка с листом.
 */
class Voice(private val context: Context, private val scope: CoroutineScope) {
    sealed interface Result {
        data class Text(val text: String) : Result
        /** Короче 0,2 с — случайное касание, молча назад (как у Писаря). */
        data object TooShort : Result
        data object Empty : Result
        data class Failed(val message: String) : Result
    }

    val model = ModelManager(context)
    private val recognizer = GigaAmOnnxRecognizer(context, model)

    /** Сработал предел записи (5 минут): интерфейс отправляет то, что есть. */
    var onTimeout: (() -> Unit)? = null
    private val recorder = AudioRecorder(onTimeout = { scope.launch { onTimeout?.invoke() } })

    /** Есть чем распознавать: своя модель или Гига Писарь с моделью ([PisarLink]). */
    private val _installed = MutableStateFlow(model.isInstalled())
    val installed: StateFlow<Boolean> = _installed
    /** Голос берём у Гига Писаря: он на телефоне, подпись своя, v4 у него готова. Своя копия модели тогда не нужна. */
    private val _fromPisar = MutableStateFlow(false)
    val fromPisar: StateFlow<Boolean> = _fromPisar
    /** Стоит старая GigaAM v3 (с выпусков до v4): работает, но интерфейс предлагает скачать v4 — она понимает английские слова. */
    private val _legacy = MutableStateFlow(model.isLegacyInstalled() && !model.isNewInstalled())
    val legacy: StateFlow<Boolean> = _legacy
    private val _recording = MutableStateFlow(false)
    val recording: StateFlow<Boolean> = _recording

    init {
        scope.launch {
            ModelDownload.state.collect {
                if (it is ModelDownload.State.Done) { syncState(); warmUp(); if (hidden()) releaseLater() }
            }
        }
        refresh()
    }

    private fun syncState() {
        _installed.value = _fromPisar.value || model.isInstalled()
        _legacy.value = !_fromPisar.value && model.isLegacyInstalled() && !model.isNewInstalled()
    }

    /** Перечитать, на месте ли Писарь с моделью: его могли поставить или удалить. Зовётся при запуске, возврате в приложение и перед записью. */
    fun refresh() {
        scope.launch(Dispatchers.IO) {
            _fromPisar.value = PisarLink.ready(context)
            syncState()
        }
    }

    /**
     * Распознать: у Писаря, если он на месте; не вышло — своей моделью, пока она есть. После первого удачного ответа Писаря
     * своя копия удаляется: модель на телефоне одна.
     */
    private fun recognize(pcm: ShortArray): String {
        if (_fromPisar.value) {
            val remote = runCatching { PisarLink.transcribe(context, pcm) }
            remote.getOrNull()?.let { text ->
                if (model.isInstalled()) { recognizer.close(); model.removeAll(); syncState() }
                return text
            }
            _fromPisar.value = PisarLink.ready(context)
            syncState()
            if (!model.isInstalled()) throw remote.exceptionOrNull()!!
        }
        return recognizer.transcribe(pcm)
    }

    /** Громкость 0..1, подстроенная под микрофон ([LevelMeter]). */
    val level: Float get() = recorder.level

    fun hasMic() = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun start(): Boolean {
        if (_recording.value) return true
        if (!recorder.start()) return false
        // Пока человек говорит, Писарь успевает загрузить модель в память.
        scope.launch(Dispatchers.IO) { _fromPisar.value = PisarLink.prepare(context); syncState() }
        _recording.value = true
        return true
    }

    suspend fun stop(): Result {
        if (!_recording.value) return Result.Empty
        _recording.value = false
        return withContext(Dispatchers.IO) {
            val audio = recorder.stop()
            if (audio.size < AudioRecorder.SAMPLE_RATE / 5) return@withContext Result.TooShort
            runCatching { Dashes.removed(recognize(audio)).trim() }.fold(
                { if (it.isBlank()) Result.Empty else Result.Text(it) },
                { Result.Failed(it.message ?: it.javaClass.simpleName) },
            )
        }
    }

    fun cancel() {
        if (!_recording.value) return
        _recording.value = false
        recorder.cancel()
    }

    /** Вахтёра давно нет на экране: модель из памяти убираем (около 172 МБ), при следующем показе она загрузится снова. */
    private var releaseJob: kotlinx.coroutines.Job? = null
    /** Вахтёр на экране: выгрузку отменяем. */
    fun keep() { releaseJob?.cancel(); releaseJob = null }
    /** Вахтёра нет на экране: через три минуты убираем модель из памяти. Зовётся и после распознавания для другого приложения. */
    fun releaseLater() {
        releaseJob?.cancel()
        releaseJob = scope.launch {
            kotlinx.coroutines.delay(180_000)
            if (!recording.value) withContext(Dispatchers.IO) { runCatching { recognizer.close() } }
        }
    }
    private fun hidden() = !App.instance.appVisible.value && !Sheet.visible.value

    /** Первое распознавание грузит модель: делаем его заранее, на секунде тишины. */
    fun warmUp() {
        if (!model.isInstalled()) return
        // Голос у Писаря — свою модель в память не грузим.
        scope.launch(Dispatchers.IO) { if (!PisarLink.ready(context)) runCatching { recognizer.prepare() } }   // v4 тишину не распознаёт — открываем сессии напрямую
    }

    /** Распознать готовую запись — для системного распознавателя ([RecognizerService]) и отладки. */
    fun transcribe(pcm: ShortArray): String = Dashes.removed(recognize(pcm)).also { if (hidden()) releaseLater() }   // v4 пишет длинные тире — как в Писаре, в запятые
}
