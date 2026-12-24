package ru.poneslas.vahter.core

import ru.poneslas.vahter.R
import ru.poneslas.vahter.tr
import kotlinx.serialization.Serializable
import ru.poneslas.vahter.actions.Registry

/**
 * Модель данных — один к одному с прототипом (docs/design/prototype/model.js) и
 * Архитектурой (2.2 — мозги, 9.6.1 — режимы). Всё, что видно на экране режима, берётся из этих полей.
 */

@Serializable enum class Primary { VOICE, PHOTO }

@Serializable
data class Accepts(
    val voice: Boolean = true,
    val photo: Boolean = false,
    val file: Boolean = false,
)

/** Режим — отдельный разговор с готовым промптом. id постоянный: встроенные — слова, свои — «m-xxxx». */
@Serializable
data class Mode(
    val id: String,
    val title: String,
    val icon: String,
    val hint: String = "",
    val placeholder: String = tr(R.string.mode_assistant_hint),
    val prompt: String = "",
    val accepts: Accepts = Accepts(),
    val primary: Primary = Primary.VOICE,
    val brain: String = "deepseek",
    val tools: Boolean = false,
    val builtin: Boolean = false,
    /** Промпт встроенного режима изменён человеком — не обновлять из ресурсов. У Ассистента промпт — «свои правила». */
    val promptEdited: Boolean = false,
    val enabled: Boolean = true,
)

object Modes {
    const val MAIN = "main"

    val builtin = listOf(
        Mode(
            id = MAIN, title = tr(R.string.mode_assistant), icon = "spark", builtin = true, tools = true,
            hint = tr(R.string.mode_assistant_empty),
            placeholder = tr(R.string.mode_assistant_ph),
            accepts = Accepts(voice = true, photo = true, file = false),
        ),
        Mode(
            id = "translate", title = tr(R.string.mode_translator), icon = "transl", builtin = true,
            hint = tr(R.string.mode_translator_empty),
            placeholder = tr(R.string.mode_translator_ph),
            accepts = Accepts(voice = true, photo = true),
            prompt = tr(R.string.mode_translator_prompt),
        ),
        Mode(
            id = "whatsthis", title = tr(R.string.mode_whatsthis), icon = "lens", builtin = true, primary = Primary.PHOTO,
            hint = tr(R.string.mode_whatsthis_empty),
            placeholder = tr(R.string.mode_whatsthis_ph),
            accepts = Accepts(voice = true, photo = true),
            prompt = tr(R.string.mode_whatsthis_prompt),
        ),
    )

    /** Пример своего режима — как если бы его создали через «+». */
    val sample = Mode(
        id = "m-4c1e", title = tr(R.string.mode_gastro), icon = "food", primary = Primary.PHOTO,
        hint = tr(R.string.mode_gastro_empty),
        placeholder = tr(R.string.mode_gastro_ph),
        accepts = Accepts(voice = true, photo = true),
        prompt = tr(R.string.mode_gastro_prompt),
    )
}

/** Описание мозга. Ключ — в Keystore ([Secrets]), здесь не хранится. */
data class BrainDesc(
    val id: String,
    val kind: Kind,
    val title: String,
    val url: String = "",
    val model: String = "",
    val vision: Boolean = false,
    val tools: Boolean = false,
    val memory: Boolean = false,
    val server: Boolean = false,
    /** Наш лимит картинок в реплике; у DeepSeek API принимает не меньше (замер 18.10). */
    val maxImages: Int = 10,
    /** Модель, если основную сервер не узнал (DeepSeek переименовывает модели; 22.10 «deepseek-chat» выведен в пользу «deepseek-flash»). */
    val fallbackModel: String = "",
    /** Поиск в интернете через API провайдера (DeepSeek: /v1/tools/search тем же ключом). */
    val search: Boolean = false,
    /** Особый протокол: "giga" (GigaChat: пропуск на 30 минут, свой сертификат, функции по-своему), "yandex" (каталог в имени модели). Пусто: обычный. */
    val dialect: String = "",
    /** Яндекс: идентификатор каталога в облаке. */
    val project: String = "",
) {
    enum class Kind { API, HERMES }
}

/**
 * Облачный сервис для мозга. У человека есть ключ и название сервиса, а не адрес API: сервис узнаём по виду ключа и сами
 * подставляем адрес и подходящую модель. Список тот же, что в Гига Писаре (brain/BrainProviders.kt).
 */
data class Provider(
    val id: String, val title: String, val url: String,
    /** Модели по порядку предпочтения: берём первую, которая есть у сервиса. */
    val models: List<String>,
    /** Где взять ключ — показываем человеку. */
    val keys: String,
    val vision: Boolean = true,
    val search: Boolean = false,
    /** Свой сервер: адрес вводит человек. */
    val custom: Boolean = false,
    /** См. [BrainDesc.dialect]. Такой сервис по виду ключа не узнаём, его выбирают в списке. */
    val dialect: String = "",
)

object Providers {
    val deepseek = Provider("deepseek", "DeepSeek", "https://api.deepseek.com", listOf("deepseek-flash", "deepseek-chat"), "platform.deepseek.com", search = true)
    val openrouter = Provider("openrouter", "OpenRouter", "https://openrouter.ai/api/v1", listOf("google/gemini-2.5-flash", "openai/gpt-4.1-mini", "deepseek/deepseek-chat"), "openrouter.ai/keys")
    val openai = Provider("openai", "OpenAI", "https://api.openai.com/v1", listOf("gpt-4.1-mini", "gpt-4o-mini"), "platform.openai.com/api-keys")
    val groq = Provider("groq", "Groq", "https://api.groq.com/openai/v1", listOf("llama-3.3-70b-versatile"), "console.groq.com/keys", vision = false)
    val gemini = Provider("gemini", "Google Gemini", "https://generativelanguage.googleapis.com/v1beta/openai", listOf("gemini-2.5-flash", "gemini-2.0-flash"), "aistudio.google.com/apikey")
    val anthropic = Provider("anthropic", "Anthropic (Claude)", "https://api.anthropic.com/v1", listOf("claude-haiku-4-5"), "console.anthropic.com")
    /** Любой сервер с OpenAI-совместимым API по адресу, который ввёл человек. */
    val custom = Provider("custom", "Другой сервер (адрес)", "", listOf("gpt-4o-mini", "gpt-4.1-mini", "deepseek-chat", "gemini-2.5-flash", "llama-3.3-70b-versatile"), "", custom = true)

    /** GigaChat (Сбер): см. brain/GigaChat.kt. Картинки у него идут отдельной загрузкой файла, здесь не сделано. */
    val gigachat = Provider("gigachat", "GigaChat", "https://gigachat.devices.sberbank.ru/api/v1", listOf("GigaChat-2-Pro", "GigaChat-2"), "developers.sber.ru/studio", vision = false, dialect = "giga")
    /** Яндекс (Yandex AI Studio): модель Алисы и YandexGPT. Кроме ключа нужен идентификатор каталога. Картинки не проверены, выключены. */
    val yandex = Provider("yandex", "Яндекс (Alice AI, YandexGPT)", "https://ai.api.cloud.yandex.net/v1", listOf("aliceai-llm", "yandexgpt-5.1"), "aistudio.yandex.ru", vision = false, dialect = "yandex")

    val all = listOf(deepseek, openrouter, openai, groq, gemini, anthropic, gigachat, yandex, custom)
    fun byId(id: String?) = all.firstOrNull { it.id == id }

    private val deepSeekKey = Regex("^sk-[0-9a-f]{32}$")

    /** Сервис по виду ключа; null — такой ключ может быть чей угодно. */
    fun fromKey(raw: String): Provider? {
        val k = raw.trim()
        return when {
            k.startsWith("sk-or-") -> openrouter
            k.startsWith("sk-ant-") -> anthropic
            k.startsWith("gsk_") -> groq
            k.startsWith("AIza") -> gemini
            deepSeekKey.matches(k) -> deepseek
            // Просто «sk-» бывает у разных сервисов; уверенно узнаём только длинные ключи OpenAI.
            k.startsWith("sk-proj-") || k.startsWith("sk-svcacct-") || (k.startsWith("sk-") && k.length >= 45) -> openai
            else -> null
        }
    }

    /** Адрес своего сервера в рабочем виде или null: только https, с точкой в имени. Ключ по открытому http не шлём. */
    fun customUrl(address: String): String? {
        val base = address.trim().trimEnd('/')
        if (!base.startsWith("https://", ignoreCase = true) || !base.substringAfter("://").substringBefore("/").contains('.')) return null
        return if (base.endsWith("/v1", ignoreCase = true)) base else "$base/v1"
    }

    private val notChat = Regex("embed|whisper|tts|dall-e|moderation|image|audio|realtime|transcribe|search|guard|imagen|veo|aqa", RegexOption.IGNORE_CASE)

    /** Модель для работы: первая из предпочтительных, что есть у сервиса; список получить не вышло — первая предпочтительная. */
    fun pick(p: Provider, offered: List<String>): String {
        val chat = offered.map { it.removePrefix("models/") }.filterNot { notChat.containsMatchIn(it) }
        for (want in p.models) (chat.firstOrNull { it.equals(want, true) } ?: chat.firstOrNull { it.contains(want, true) })?.let { return it }
        return (if (p.custom) chat.firstOrNull() else null) ?: p.models.first()
    }
}

object Brains {
    /** Имя ячейки «мозг по ключу» в режимах и в хранилище ключей. Историческое: сервис в ней теперь любой ([Providers]). */
    const val API = "deepseek"

    fun apiDesc(p: Provider, url: String, model: String, project: String = "") = BrainDesc(
        id = API, kind = BrainDesc.Kind.API, title = if (p.custom) url.substringAfter("://").substringBefore("/").ifEmpty { p.title } else p.title,
        url = url.ifBlank { p.url }, model = model.ifBlank { p.models.first() },
        fallbackModel = p.models.firstOrNull { it != model.ifBlank { p.models.first() } }.orEmpty().takeIf { !p.custom }.orEmpty(),
        vision = p.vision, tools = true, search = p.search, dialect = p.dialect, project = project,
    )

    /** Мозг по ключу: какой сервис подключён сейчас (по умолчанию DeepSeek). Меняется при подключении ключа ([use]). */
    @Volatile var api: BrainDesc = apiDesc(Providers.deepseek, "", "")
        private set
    /** Сервис подключённого мозга. */
    @Volatile var provider: Provider = Providers.deepseek
        private set

    fun use(s: Settings) {
        provider = Providers.byId(s.brainService) ?: Providers.deepseek
        api = apiDesc(provider, s.brainUrl, s.brainModel, s.brainFolder)
    }

    /** Hermes через его встроенный OpenAI-совместимый API: инструменты выполняются на сервере, действий телефона у него нет (Архитектура 9.0). */
    val hermes = BrainDesc(
        id = "hermes", kind = BrainDesc.Kind.HERMES, title = "Hermes",
        model = "hermes-agent",
        vision = true, tools = false, memory = true, server = true,
    )
    val all get() = listOf(api, hermes)
    fun byId(id: String) = if (id == hermes.id) hermes else api
}

/** Действие на телефоне: «Разрешено» / «Спрашивать» / «Не разрешено» (Архитектура Б.2). */
@Serializable enum class Policy { AUTO, ASK, OFF }

/** Заблокированный экран: по умолчанию сначала разблокировка (Продукт 5.7). */
/** На заблокированном телефоне: ничего или безобидное (будильник, таймер, фонарик и вопросы нейросети без доступа к телефону). ON осталось от старых версий и работает как SAFE. */
@Serializable enum class LockScope { OFF, SAFE, ON }

@Serializable enum class ReturnToAssistant { MIN30, NEVER, ALWAYS }

@Serializable
data class Settings(
    val lockScope: LockScope = LockScope.OFF,
    val returnToAssistant: ReturnToAssistant = ReturnToAssistant.MIN30,
    /** Только то, что пользователь менял; остальное — по умолчанию из реестра ([Registry]). */
    val policy: Map<String, Policy> = emptyMap(),
    val onboarded: Boolean = false,
    /** Голосовой режим при вызове помощника сразу пишет (Бэклог №13). Только вызов — не уведомление и не возврат. */
    val listenOnCall: Boolean = true,
    /** Микрофон уже спрашивали системным окном: если доступа нет и объяснять уже нельзя — Android больше не спросит, ведём в настройки. */
    val micAsked: Boolean = false,
    /** Адрес сервера Hermes (https://…); ключ телефона — в Keystore ([Secrets], «key:hermes»). Пусто — Hermes не подключён. */
    val hermesUrl: String = "",
    /** Адрес своего фотосервера Immich (ключ — в защищённом хранилище); пусто — не подключён. */
    /** Сервис мозга по ключу ([Providers]; пусто — DeepSeek), адрес своего сервера и выбранная модель. */
    val brainService: String = "",
    val brainUrl: String = "",
    val brainModel: String = "",
    /** Яндекс: идентификатор каталога. */
    val brainFolder: String = "",
    val immichUrl: String = "",
    /** Навигатор для маршрутов (id из Nav.apps); пусто — спросить при первом маршруте. */
    val navApp: String = "",
    /** Приложение для музыки по запросу (id из Music.apps); пусто — спросить при первой просьбе. */
    val musicApp: String = "",
    /** Сообщать об ответе, пока лист закрыт (своя настройка: разрешение Android из приложения не отозвать). */
    val notifyAnswers: Boolean = true,
    /** Уведомления уже спрашивали системным окном — после второго отказа ведём в настройки (как [micAsked]). */
    val notifAsked: Boolean = false,
    /** Порядок режимов уже меняли — подсказку «Удерживайте режим…» больше не показываем. */
    val modesReordered: Boolean = false,
    /** Незнакомый телефон: проба «зажмите кнопку помощника» — null (не пробовали), true (лист открылся), false (нет). */
    val sideProbe: Boolean? = null,
)

/** Сессия режима в Hermes: id из заголовка X-Hermes-Session-Id и время последней реплики — после 30 минут тишины начинается новая (Архитектура 9.7). */
@Serializable
data class HermesSession(val id: String, val at: Long)

/** Незавершённый ход режима в Hermes: задача `/v1/runs` на сервере, последнее прочитанное событие, когда начат (Архитектура 9.0). */
@Serializable
data class HermesRun(val id: String, val seq: Int = -1, val at: Long = 0)

/** Элемент ленты разговора. */
@Serializable
sealed interface FeedItem {
    val id: Long

    /** Реплика пользователя. [via] — «голос», «клавиатура», «фото»… [images] — миниатюры (пути к файлам). */
    @Serializable
    data class Me(override val id: Long, val text: String, val via: String, val images: List<String> = emptyList(), val status: String? = null) : FeedItem

    /** Ответ мозга. [done] = false, пока идёт поток. */
    @Serializable
    data class Ai(override val id: Long, val text: String, val done: Boolean) : FeedItem

    /** Свёрнутая строка шагов работы мозга. */
    @Serializable
    data class Steps(override val id: Long, val titles: List<String>, val running: Boolean) : FeedItem

    /**
     * Строка итога действия на телефоне: заголовок с глаголом («Будильник поставлен · 7:00»), пояснение,
     * состояние значка ([state]: done — галочка, fail — крестик, info — без отметки), срок [at] —
     * «прозвенит через …» или живой отсчёт таймера ([countdown]); две кнопки: открыть и отменить.
     */
    @Serializable
    data class Act(
        override val id: Long,
        val icon: String,
        val title: String,
        val subtitle: String,
        val button: String? = null,
        val action: String? = null,
        val state: String = "done",
        val at: Long? = null,
        val countdown: Boolean = false,
        val undo: String? = null,
        val undoAction: String? = null,
    ) : FeedItem

    /** Карточка с кнопками: подтверждение действия, ошибка с «Начать заново»… */
    @Serializable
    data class Card(
        override val id: Long,
        val head: String,
        val title: String,
        val text: String = "",
        val buttons: List<Pair<String, String>> = emptyList(),
        val phone: Boolean = true,
    ) : FeedItem

    /** Ошибка по-русски. */
    @Serializable
    data class Err(override val id: Long, val text: String) : FeedItem

    /** Файлы от мозга (Hermes): картинки — сеткой, остальные — карточками по одному (Продукт, С10). */
    @Serializable
    data class Files(override val id: Long, val images: List<String> = emptyList(), val files: List<FileRef> = emptyList()) : FeedItem
}

/** Файл от мозга: имя, путь в кэше телефона (null — не доставлен, [note] почему). */
@Serializable
data class FileRef(val name: String, val path: String? = null, val note: String? = null)

/** Запись журнала действий (Архитектура Б.3): что, кто попросил, с какой фразы, чем кончилось. Только на телефоне. */
@Serializable
data class JournalEntry(
    val id: Long, val at: Long, val title: String, val who: String, val phrase: String,
    val tool: String, val params: String, val status: String, val locked: Boolean,
)
