package app.vahter.assistant

import app.vahter.assistant.actions.DndTimer
import app.vahter.assistant.actions.Immich
import app.vahter.assistant.actions.Reminders
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.collectLatest
import app.vahter.assistant.core.Provider
import kotlinx.coroutines.flow.first
import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import app.vahter.assistant.actions.ImmichLink
import app.vahter.assistant.core.files
import kotlinx.coroutines.flow.MutableStateFlow
import app.vahter.assistant.brain.ApiBrain
import app.vahter.assistant.brain.Brain
import app.vahter.assistant.brain.FakeBrain
import app.vahter.assistant.brain.HermesBrain
import app.vahter.assistant.brain.HermesLink
import app.vahter.assistant.core.BrainDesc
import app.vahter.assistant.core.Brains
import app.vahter.assistant.core.Conversation
import app.vahter.assistant.core.Mode
import app.vahter.assistant.core.Secrets
import app.vahter.assistant.core.Store
import app.vahter.assistant.notify.Notifier
import app.vahter.assistant.assistant.SheetEvents
import app.vahter.assistant.voice.Voice
import android.content.pm.ApplicationInfo
import app.vahter.assistant.assistant.Sheet
import app.vahter.assistant.media.Attachments

/**
 * Строка интерфейса из ресурсов (мультиязычность). Работает и в Compose, и вне его —
 * тексты, которые раньше были зашиты в код, перенесены в res/values/strings.xml.
 */
fun tr(@androidx.annotation.StringRes id: Int, vararg args: Any?): String = App.instance.getString(id, *args)

/** Множественное число из ресурсов: «1 шаг / 2 шага / 5 шагов» — правила языка знает Android. */
fun trp(@androidx.annotation.PluralsRes id: Int, n: Int): String = App.instance.resources.getQuantityString(id, n, n)

/** Один процесс: сервис помощника, лист и приложение делят один разговор. */
class App : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var conversation: Conversation
        private set
    lateinit var secrets: Secrets
        private set
    lateinit var voice: Voice
        private set

    /** Приложение на экране — уведомление об ответе не нужно. */
    val appVisible = MutableStateFlow(false)
    /** Ключ мозга есть — меняется при вставке ключа. */
    val keyVersion = MutableStateFlow(0)

    private val fake = FakeBrain()
    private val fakeHermes = FakeBrain { tr(R.string.hermes_no_link) }
    private val apiBrains = mutableMapOf<String, ApiBrain>()

    fun apiBrain(d: BrainDesc) = apiBrains.getOrPut(d.url + "|" + d.model + "|" + d.project) { ApiBrain(d, { secrets.get("key:${d.id}") }) }

    /** Подключить мозг по ключу: сервис, адрес (только у своего сервера), модель и сам ключ. Сначала описание, потом настройки — экран перечитает уже новое. */
    fun setApiBrain(p: Provider, url: String, model: String, key: String, folder: String = "") {
        if (p.id != conversation.state.value.settings.brainService) conversation.forgetApiHistories()
        val s = conversation.state.value.settings.copy(brainService = p.id, brainUrl = if (p.custom) url else "", brainModel = model, brainFolder = folder)
        Brains.use(s)
        conversation.updateSettings { it.copy(brainService = s.brainService, brainUrl = s.brainUrl, brainModel = s.brainModel, brainFolder = s.brainFolder) }
        setKey(Brains.API, key)
    }

    /** Hermes: адрес — в настройках, ключ телефона — в Keystore; сессии режимов — в разговоре. */
    val hermesBrain: HermesBrain by lazy {
        HermesBrain(Brains.hermes, ::hermesLink, { id -> conversation.hermesSession(id) }, { id, sid -> conversation.setHermesSession(id, sid) }, Attachments.brainDir(this))
    }

    fun hermesLink(): HermesLink? {
        val url = conversation.state.value.settings.hermesUrl.takeIf { it.isNotBlank() } ?: return null
        val token = secrets.get("key:hermes") ?: return null
        return HermesLink(url, token)
    }

    /** Подключить или отключить (null) Hermes: адрес и ключ телефона вместе; сессии режимов на старом сервере забываем. */
    fun setHermes(link: HermesLink?) {
        secrets.put("key:hermes", link?.token)
        conversation.updateSettings { it.copy(hermesUrl = link?.url.orEmpty()) }
        conversation.clearHermesSessions()
        keyVersion.value++
    }

    fun immichLink(): ImmichLink? {
        val url = conversation.state.value.settings.immichUrl.takeIf { it.isNotBlank() } ?: return null
        return ImmichLink(url, secrets.get("key:immich") ?: return null)
    }

    /** Подключить или отключить (null) фотосервер Immich: адрес и ключ вместе. */
    fun setImmich(link: ImmichLink?) {
        secrets.put("key:immich", link?.key)
        conversation.updateSettings { it.copy(immichUrl = link?.url.orEmpty()) }
        keyVersion.value++
    }

    fun hasKey(brainId: String) = secrets.has("key:$brainId")
    /** Сохранённый ключ мозга — для проверки при входе на страницу и «sk-…3f9a» (не показываем целиком). */
    fun storedKey(brainId: String): String? = secrets.get("key:$brainId")

    fun setKey(brainId: String, key: String?) {
        secrets.put("key:$brainId", key)
        keyVersion.value++
    }

    private fun brainFor(mode: Mode): Brain {
        val d = Brains.byId(mode.brain)
        return when {
            d.kind == BrainDesc.Kind.HERMES -> if (hermesLink() != null) hermesBrain else fakeHermes
            hasKey(d.id) -> apiBrain(d)
            else -> fake
        }
    }

    @OptIn(FlowPreview::class)
    override fun onCreate() {
        super.onCreate()
        instance = this
        secrets = Secrets(this)
        HermesBrain.debuggable = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        Immich.debuggable = HermesBrain.debuggable
        Notifier.init(this)
        conversation = Conversation(this, scope, Store(this), ::brainFor, { mode, text -> Notifier.answer(this, mode, text) }, { if (hermesLink() != null) hermesBrain else null })
        // Ходы Hermes переживают закрытие приложения: дочитать при запуске и каждый раз, когда приложение или лист снова на экране.
        conversation.resumePending()
        scope.launch { appVisible.collect { if (it) conversation.resumePending() } }
        scope.launch { Sheet.visible.collect { if (it) conversation.resumePending() } }
        // Уборка вложений: при запуске и после каждой перемены (тише 5 с) — стёртое из разговора стирается и с телефона.
        conversation.state.map { it.saved }.distinctUntilChanged { a, b -> a === b }.debounce(5_000)
            .onEach { s -> withContext(Dispatchers.IO) { runCatching { Attachments.sweep(this@App, s.files()) } } }.launchIn(scope)
        Brains.use(conversation.state.value.settings)
        voice = Voice(this, scope)
        // Запись останавливаем сами: после hide() система микрофон не выключает.
        SheetEvents.onHide = { voice.cancel() }
        // Модель голоса грузим, только когда приложение или лист на экране: процесс теперь стартует и без экрана
        // (будильник напоминания, перезагрузка телефона, запрос модели от Писаря) — там 172 МБ в памяти не нужны.
        // Показали: греем модель. Три минуты не на экране: выгружаем, чтобы не держать память весь день.
        scope.launch {
            kotlinx.coroutines.flow.combine(appVisible, Sheet.visible) { a, b -> a || b }.distinctUntilChanged().drop(1).collect { shown ->
                if (shown) { voice.keep(); voice.warmUp() } else voice.releaseLater()
            }
        }
        // Сроки «Не беспокоить» и напоминаний — не на главном потоке.
        scope.launch(Dispatchers.IO) { DndTimer.check(this@App); Reminders.restore(this@App) }
    }

    companion object {
        lateinit var instance: App
            private set
    }
}
