# Вахтёр

Голосовой помощник для Android вместо системного. Зажал кнопку, сказал, готово.

> **Vahter** is a voice assistant for Android that replaces the system one. Speech is recognized on the phone, simple commands run without network, everything else goes to the AI model you connect with your own key.

## Что умеет

- **Окно поверх любого экрана.** Вызывается так же, как системный помощник: кнопкой или жестом.
- **Голос не уходит с телефона.** Распознавание речи работает на самом устройстве (GigaAM), модель общая с приложением Гига Писарь.
- **Команды без интернета.** Будильник, таймер, фонарик, звук, «Не беспокоить».
- **Команды через нейросеть.** Календарь, звонки, сообщения, маршруты, музыка, поиск по фото, открытие приложений. Нейросеть подключается своим ключом: DeepSeek, OpenAI, OpenRouter, Google Gemini, Groq, Claude, GigaChat, Яндекс или любой совместимый адрес. Можно подключить и свой сервер Hermes.
- **Агенты.** Переводчик, «Что это?», Гастрогид и свои: у каждого своя задача и свои правила.
- **Последнее слово за телефоном.** У каждой команды правило: разрешено, спрашивать или не разрешено.
- **Заблокированный экран.** Доступны только будильник, таймер, фонарик и вопросы. Всё остальное сначала просит разблокировать телефон.
- **Без слежки.** Нет аналитики, рекламы и сервисов Google. Сеть нужна только для выбранной нейросети.

## Установка

Нужен Android 13 или новее.

1. Собрать приложение (см. ниже) и установить APK.
2. В настройках телефона выбрать Вахтёра цифровым помощником.
3. Открыть Вахтёра, разрешить микрофон и уведомления.
4. На странице «Команды через нейросеть» вставить ключ.

Ключи хранятся только на телефоне.

## Свой сервер Hermes

В папке `server/` лежит всё, чтобы подключить телефоны к своему [Hermes Agent](https://github.com/NousResearch/hermes-agent):

- `server/skill/vahter/`: навык Hermes, который выдаёт и отзывает приглашения для телефонов;
- `server/host/`: Caddy перед сервером Hermes, страница приглашения, приём файлов с телефона. Установка: `install.sh`, свои пути и адрес указываются в `site.env` (образец: `site.env.example`).

## Сборка

Kotlin и Jetpack Compose. Сеть через `HttpURLConnection`, распознавание через onnxruntime, камера через CameraX.

```
./gradlew :app:assembleDebug          # отладочная, ставится рядом с выпускной
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleRelease        # выпускная: подпись из local.properties, ключ вне репозитория
```

Тексты интерфейса лежат в `app/src/main/res/values/strings.xml`.

## Спасибо

- [GigaAM](https://github.com/salute-developers/GigaAM) (MIT): распознавание речи;
- [Гига Писарь для Android](https://github.com/moznoazachem/giga-pisar-android) (MIT): запись и распознавание;
- [Hermes Agent](https://github.com/NousResearch/hermes-agent): агент на своём сервере;
- [onnxruntime](https://github.com/microsoft/onnxruntime) (MIT).

## Лицензия

[MIT](LICENSE).
