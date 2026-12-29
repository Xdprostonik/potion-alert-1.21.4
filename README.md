# Potion Alert

Клиентский мод для **Minecraft 1.21.4 (Fabric)**: за **5 секунд (100 тиков)** до конца действия
зелья **Силы (Strength)** или **Скорости (Speed)** он проигрывает ваш собственный звук из папки
`config/potion-alert/sounds/`.

* Работает на любом сервере и в одиночной игре (сервер о моде не знает).
* Звук — внешний `.ogg` / `.wav`, лежит в конфиге, пересобирать мод не нужно.
* Громкость и питч меняются командами `/potionalert volume` и `/potionalert pitch` и сохраняются в конфиг.
* У Силы и Скорости **общий** таймер уведомления, а флаг не даёт звуку спамить каждый тик.

---

## 1. Что вписать в Fabric Template Generator

| Поле | Значение |
|---|---|
| **Mod Name** | `Potion Alert` |
| **Mod ID** | `potion-alert` (строчные буквы и дефис, менять нельзя — он в `fabric.mod.json`) |
| **Package Name** | `com.example.potionalert` (или свой домен, например `ru.vashnick.potionalert`) |
| **Minecraft Version** | `1.21.4` ✅ |

### Advanced Options — галочки

| Опция | Галочка | Почему |
|---|---|---|
| Kotlin Programming Language | ❌ снять | мод на Java 21 |
| Mojang Mappings | ❌ снять | используем Yarn (`1.21.4+build.8`) |
| Data Generation | ❌ снять | генерация ресурсов не нужна |
| Split client and common sources | ❌ снять | один source set `src/main`; «клиентскость» задаётся через `ClientModInitializer` + `"environment": "client"` в `fabric.mod.json` |
| Kotlin Build Script | ❌ снять | Groovy `build.gradle` |

Итог: **все галочки сняты**. Именно такой шаблон лежит в этом репозитории.

---

## 2. Быстрый старт (Windows / PowerShell)

```powershell
# 0. Перейти в папку проекта (та, что распакована из ZIP генератора)
cd "$HOME\Desktop\potion-alert"

# 1. Проверить окружение: нужен JDK 21 или новее
java -version
$env:JAVA_HOME          # должен указывать на JDK 21+
.\gradlew --version     # Gradle + JVM, которые увидит сборка

# Если PowerShell блокирует скрипт:
Set-ExecutionPolicy -Scope Process -ExecutionPolicy Bypass

# 2. Собрать
.\gradlew build --console=plain

# 3. Отдельно только компиляция (быстрая проверка кода)
.\gradlew compileJava --console=plain

# 4. Запустить клиент с модом (dev-окружение, папка run/)
.\gradlew runClient
```

Готовый jar: `build\libs\potion-alert-1.0.0.jar`
(файл `-sources.jar` — только исходники, в игру его кидать не надо).

### Залить чистый шаблон на GitHub

```powershell
cd "$HOME\Desktop\potion-alert"

git init
git add .
git commit -m "Initial Fabric template (1.21.4)"
git branch -M main

# создать пустой репозиторий potion-alert на github.com (без README/gitignore!)
git remote add origin https://github.com/<ваш-ник>/potion-alert.git
git push -u origin main
```

Проверка перед push, что мусор не попал в индекс:

```powershell
git status
git ls-files | Select-String "build/|\.gradle/|run/"
```

---

## 3. Структура проекта

```
src/main/java/com/example/potionalert/
├── PotionAlert.java            # entrypoint: папки, конфиг, тик, запуск звука
├── PotionAlertConfig.java      # config/potion-alert/config.json (Gson)
├── PotionAlertCommand.java     # /potionalert volume|pitch|toggle|test|list|sound|reload|status
├── EffectAlertTracker.java     # логика «за 5 секунд» + флаг от спама
└── audio/
    ├── SoundLibrary.java       # папка sounds/, поиск .ogg/.wav, README.txt
    └── ExternalSoundPlayer.java# декод + воспроизведение (громкость, питч)
src/main/resources/fabric.mod.json
```

### Как работает таймер и защита от спама

* Каждый клиентский тик (`ClientTickEvents.END_CLIENT_TICK`) берётся **минимальный** остаток
  среди `StatusEffects.STRENGTH` и `StatusEffects.SPEED` — это и есть «общий таймер».
* Если остаток `<= 100` тиков и флаг `alerted == false` → играем звук и ставим `alerted = true`.
  Дальше, пока остаток падает 100 → 0, звук больше не повторяется.
* Флаг сбрасывается, когда:
  * эффектов нет (`remaining == MAX_VALUE`);
  * эффект обновили / выпили заново (остаток снова стал `> 100`);
  * эффект наложили повторно, и остаток вырос по сравнению с предыдущим тиком;
  * мод выключен командой `/potionalert toggle` или игрок вышел из мира.

### Как играется внешний звук

* `.ogg` — декодируется ванильным `OggAudioStream` (тот же декодер, что у звуков игры).
* `.wav` — через `javax.sound.sampled` (стандартная Java), при необходимости конвертируется в PCM 16 бит.
* Далее PCM отдаётся в `SourceDataLine` в отдельном потоке:
  * **громкость** = множитель амплитуды (0–100 %);
  * **питч** = коэффициент ресемплинга (0.5–2.0): как параметр `pitch` у ванильных звуков —
    выше тон, короче звук.
* Файл читается с диска в момент срабатывания → замена звука не требует перезапуска игры.

---

## 4. Команды в чате

| Команда | Что делает |
|---|---|
| `/potionalert` (или `/pa`) | статус: вкл/выкл, громкость, питч, файл, остаток эффекта |
| `/potionalert volume <0-100>` | громкость в процентах |
| `/potionalert pitch <0.5-2.0>` | тональность/скорость |
| `/potionalert toggle` | включить/выключить уведомления |
| `/potionalert test` | проиграть звук сейчас |
| `/potionalert list` | список файлов в папке sounds |
| `/potionalert sound alert.ogg` | выбрать конкретный файл |
| `/potionalert reload` | перечитать config.json с диска |

## 5. Файлы на диске

```
.minecraft/config/potion-alert/
├── config.json          # громкость, питч, warningTicks, enabled, soundFile
└── sounds/
    ├── README.txt       # создаётся модом автоматически
    └── alert.ogg        # <- сюда свой звук (.ogg или .wav)
```

`config.json` по умолчанию:

```json
{
  "volume": 0.8,
  "pitch": 1.0,
  "warningTicks": 100,
  "enabled": true,
  "soundFile": ""
}
```

`warningTicks` можно поменять вручную (20–1200), чтобы предупреждать не за 5, а за другое время.

---

## 6. Что коммитить в GitHub

**Коммитим (исходники и сборка):**

* `src/` (все `.java`, `fabric.mod.json`, иконка)
* `build.gradle`, `settings.gradle`, `gradle.properties`
* `gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar`, `gradle/wrapper/gradle-wrapper.properties`
  — **jar обёртки коммитить обязательно**, иначе `.\gradlew` не заработает у других
* `.gitignore`, `.gitattributes`, `LICENSE`, `README.md`, `.github/workflows/build.yml`

**Не коммитим (уже в `.gitignore`):**

* `.gradle/`, `build/`, `out/`, `classes/` — кэш и артефакты сборки
* `run/` — dev-мир, логи, `run/config/potion-alert/` с вашими звуками
* `.idea/`, `*.iml`, `.vscode/`, `.settings/`
* `*.jar` (кроме `gradle-wrapper.jar`) — релизные jar выкладываются в **GitHub Releases**, не в git
* `hs_err_*.log`, `replay_*.log`, `*.hprof`

> Звуки пользователя (`alert.ogg`) в репозиторий не кладём: это локальный контент.
> Если хочется показать пример — положите короткий файл в `examples/` и упомяните в README.

---

## 7. Если что-то не так

| Симптом | Причина / решение |
|---|---|
| `build` падает с `invalid source release: 21` | Gradle взял старую JVM: поставьте JDK 21+ и `JAVA_HOME`, проверьте `.\gradlew --version` |
| `.\gradlew` не запускается | `Set-ExecutionPolicy -Scope Process -ExecutionPolicy Bypass` или вызывайте `.\gradlew.bat` |
| Звук не играет, в логе «нет .ogg/.wav файлов» | положите файл в `.minecraft/config/potion-alert/sounds/`, затем `/potionalert reload` или `/potionalert test` |
| Слышен «динь» вместо своего звука | файла нет/не найден → мод играет ванильный `BLOCK_NOTE_BLOCK_PLING` как страховку |
| Файл есть, но тишина | это не настоящий Ogg Vorbis/WAV (переименованный mp3 не работает) — перекодируйте в Audacity; смотрите `latest.log` |
| Звук есть, но не повторяется при повторном зелье | проверьте `/potionalert status`: если остаток эффекта всё ещё `<= 5 сек`, флаг сбросится только при обновлении эффекта |

---

## Версии

| Компонент | Версия |
|---|---|
| Minecraft | 1.21.4 |
| Yarn mappings | 1.21.4+build.8 |
| Fabric Loader | 0.20.1 |
| Fabric API | 0.119.4+1.21.4 |
| Java | 21 |

## Лицензия

CC0-1.0 (см. `LICENSE`).
