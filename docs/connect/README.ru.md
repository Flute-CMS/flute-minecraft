# FluteMCLink

[English](README.md)

Плагин для Paper и Folia и моды для Fabric и NeoForge, которые связывают сервер Minecraft с сайтом на [Flute CMS](https://flute-cms.com) по GameLink v1. Сервер сам ходит на сайт по HTTPS, своих портов не открывает, а сайт к серверу не подключается.

Здесь описано, что плагин делает с API GameLink сайта.

Версия 1.0.0. На живом сервере с настоящим сайтом Flute плагин ещё не запускался, поэтому игроки в online-mode, Velocity и BungeeGuard, Geyser с Floodgate, LiteBans, Vault, LuckPerms на Folia и настоящий клиент 26.3 на модах не проверены.

## Что делает

- При каждой синхронизации сообщает о сервере: игроки в сети с группами LuckPerms, TPS, MSPT, RAM, аптайм, карта, MOTD и режим пересылки.
- Выполняет то, что ставит в очередь сайт: консольные команды и типизированные действия (кик, сообщение, заголовок, группа, экономика, бан, блокировка чата, предметы). На каждую команду приходит ответ; доставка «хотя бы один раз», повторы отсекаются 24 ч, очередь переживает перезапуск.
- Отправляет события: вход, выход, смерть, голоса NuVotifier, по желанию чат, `player.stats` по игрокам, теги PvP, а также баны и муты, выданные или снятые на сервере.
- `/link <code>` привязывает аккаунт Minecraft к аккаунту сайта, `/login` даёт одноразовую ссылку для входа, `/balance` показывает баланс на сайте.
- `/menu` открывает меню сайта (магазин, профиль, настройки) в виде сундука. Меню строит и списывает деньги сайт, плагин его только показывает.
- `/report [name]` даёт выбрать в сундуке игрока и причину; сайт получает `chat.report` с последними строками чата нарушителя.
- Один jar работает на Paper и Folia. На Folia всё, что касается игрока, выполняется в его регионе, остальное в глобальном.
- Игроки Bedrock через Floodgate, как `minecraft_bedrock` (XUID), и только когда сервер может им доверять.
- Сообщения игрокам на английском, русском и украинском, по языку клиента.

## Требования

- Paper или Folia от 1.20.4 до 26.3, либо Fabric 26.3 с Fabric API, либо NeoForge 26.3.
- Java 17 для Paper 1.20.4, 21 для 1.20.5–1.21.x, 25 и новее для 26.x. Модам нужна Java 25.
- Сервер в online-mode, Velocity с modern forwarding или BungeeCord с BungeeGuard. Серверы в offline-mode работают, когда админ сайта задаёт серверу режим аутентификации, см. [Серверы в offline-mode](#серверы-в-offline-mode).
- Сайт на Flute CMS с GameLink v1 и записью для этого сервера, доступный с игровой машины.

Purpur и Pufferfish работают как форки Paper. Paper 1.20–1.20.3 загружает плагин (`api-version: '1.20'`), но там он не проверялся: jar собран под 1.20.4. Spigot и CraftBukkit его не запустят: плагин использует API, которые есть только в Paper (компоненты Adventure, `Player#kick(Component)`, `Player#showTitle`, `Player#locale()`, планировщики регионов). Forge, старые Fabric и NeoForge и Sponge не поддерживаются, разве что через [гибрид](#гибридные-серверы).

При запуске плагин пишет в журнал найденную платформу, например `Running on Folia [regional-scheduler] (…)`.

## Установка

1. Скачайте из [Releases](https://github.com/Flute-CMS/flute-minecraft/releases) `flute-minecraft-paper-1.0.0.jar` в `plugins/` (Paper, Folia) или `flute-minecraft-fabric-1.0.0.jar` (вместе с Fabric API) / `flute-minecraft-neoforge-1.0.0.jar` в `mods/`. Запустите сервер. Плагин создаст `plugins/FluteMCLink/config.yml` и `messages.yml` (у модов `config/flutemclink/`) и напишет:

   ```
   [FluteMCLink] not configured yet. Run /flutelink setup <site-url> <token> (token: Admin → Servers → server → GameLink).
   ```

2. На сайте: Админка → Серверы → ваш сервер → GameLink, скопируйте токен: `flute_srv_` и 48 шестнадцатеричных символов в нижнем регистре. Токен сам определяет сервер, id сервера настраивать не нужно. У каждого игрового сервера, включая каждый бэкенд сети, своя запись на сайте и свой токен.
3. В консоли сервера или через RCON (в игре команда отклоняется даже для операторов):

   ```
   flutelink setup https://your-site.example flute_srv_<48 hex>
   ```

   Команда проверяет URL (`https://`; `http://` только с `allow-insecure-http: true`) и формат токена, записывает `web-url` и `token` в `config.yml`, перезагружает плагин и запускает синхронизацию. `✔ Connected (site server #3).` значит, что всё работает. `✘ Connection failed: <code>` называет причину, см. [Решение проблем](#решение-проблем).

   Можно и вручную поправить `config.yml` и выполнить `/flutelink reload`.

Пока настройка не сделана, `/link`, `/login` и `/balance` отвечают `common.unavailable`, а `/menu` сообщает, что меню выключено.

Для проверки выполните `/flutelink status`: должно быть `configured: true`, `last-sync: …s ago` без ошибки и список `actions`. На сайте сервер появится в сети со списком игроков, а тестовая команда из очереди сайта (`say hello`) выполнится за несколько секунд. Игрок получает код на сайте (профиль → Настройки → Интеграции) и вводит `/link <code>`; `/menu` открывает меню сайта, если админ включил его для этого сервера.

Необязательные плагины (Vault, LuckPerms, LiteBans, AdvancedBan, EssentialsX, SkinsRestorer, PlaceholderAPI, NuVotifier) подхватываются при запуске FluteMCLink. Поставили позже? Выполните `/flutelink reload`.

Чтобы удалить плагин, остановите сервер, удалите jar и `plugins/FluteMCLink/`, на сайте сбросьте или удалите токен. В `plugins/FluteMCLink/queue.json` лежат ещё не выполненные команды: сохраните его, если собираетесь поставить плагин снова.

Подключение GameLink на странице сервера в админке Flute (Серверы → сервер → Плагины):

![Подключение GameLink в админке Flute](https://raw.githubusercontent.com/Flute-CMS/flute-minecraft/main/docs/images/connect-ru.webp)

Игроки привязывают игровой аккаунт в профиле: Настройки → Привязанные аккаунты → «Получить код».

![Привязка игрового аккаунта в профиле](https://raw.githubusercontent.com/Flute-CMS/flute-minecraft/main/docs/images/profile-link-ru.gif)

## Настройка

`plugins/FluteMCLink/config.yml` (у модов `config/flutemclink/config.yml`). `/flutelink reload` применяет изменения и перезапускает все сервисы; ждущие команды сохраняются и восстанавливаются.

Плагин считается настроенным, когда `web-url` начинается с `https://` (или `http://` при `allow-insecure-http`), а `token` не пуст. Ключа интервала синхронизации нет: его задаёт сайт через `next_sync` (5–10 с, пока ждут команды, 30–60 с в остальное время).

| Ключ | По умолчанию | Смысл |
|---|---|---|
| `web-url` | `""` | URL сайта, `https://`. Слэши в конце убираются; установка в подкаталог подходит. |
| `allow-insecure-http` | `false` | Принять `web-url` с `http://`. Тогда всё, включая команды, идёт открытым текстом. Только для сайта на той же машине. |
| `token` | `""` | Токен сервера `flute_srv_<48 hex>`. |
| `commands-per-tick` | `5` | Команд за тик сервера (минимум 1). |
| `persistent-queue` | `true` | Хранить отложенные команды, неотправленные ответы и список повторов за 24 ч в `plugins/FluteMCLink/queue.json`. Выключайте, только если готовы к повторному выполнению или потере команд после падения. |
| `max-queue-size` | `10000` | Сколько команд держать локально (минимум 100). Когда очередь полна, новые не берутся, и сайт предложит их позже. |
| `raw-commands.allowed` | `false` | Выполнять консольные команды `kind: raw` с сайта. При `false` остаются только структурированные действия (`raw` получает `failed: unsupported_action`). |
| `raw-commands.blacklist` | `[stop, restart, reload, rl, op, deop, plugman, flutelink, fmclink, fmcl]` | Команды, которые сайт никогда не выполнит (ответ `failed: invalid_args`). См. [Консольные команды](#консольные-команды). |
| `groups.allow-privileged` | `false` | Разрешить `group.add` выдавать любую группу. Выключено: группы из `groups.forbidden` и группы LuckPerms, дающие `*`, op или правку LuckPerms, отклоняются (ответ `failed: forbidden: …`). |
| `groups.forbidden` | `[owner, admin, administrator, superadmin, root, op, operator]` | Имена групп, которые `group.add` не выдаёт никогда (без учёта регистра), пока `groups.allow-privileged` выключен. |
| `http.connect-timeout` | `10` | Секунды. |
| `http.call-timeout` | `20` | Секунды на весь обмен, включая тело ответа. Ответ больше 2 МБ отклоняется (`network_error`). |
| `menu.enabled` | `true` | `false` выключает меню-сундук и перестаёт сообщать о возможностях меню, так что сайт его не предлагает. Сайт тоже может выключить меню для сервера (`menu_enabled`). |
| `reports.enabled` | `true` | `false` выключает `/report` (команда отвечает `report.disabled`). |
| `reports.reasons` | `[cheat, abuse, grief, other]` | Коды причин в сундуке, в этом порядке; сайт получает код. Слова в нижнем регистре (`a-z`, `0-9`, `_`, `-`, до 32 символов). Сундук показывает `report.reason.<code>` из `messages*.yml` или сам код. Показывается не больше 28. |
| `reports.same-target-seconds` | `300` | Одна жалоба на одного и того же игрока за столько секунд. |
| `reports.max-reports`, `reports.window-seconds` | `3`, `600` | Не больше стольких жалоб от одного игрока за столько секунд. |
| `reports.chat-lines` | `10` | Сколько последних строк чата нарушителя уходит с жалобой (0 = ни одной, максимум 20). Чат хранится только в памяти, по игроку, и сбрасывается при выходе. |
| `reports.chat-seconds` | `300` | Только строки за последние столько секунд. |
| `events.chat` | `false` | Отправлять `chat.message` на каждое сообщение чата. На людных серверах это много. |
| `events.votes` | `true` | Отправлять `vote` (NuVotifier). |
| `events.stats` | `true` | Отправлять `player.stats` и `tags` у `player.death`, см. [Отправляемые события](#отправляемые-события). |
| `track-playtime` | `true` | Добавлять время игры (в тиках) в `players[].extra`. |
| `debug` | `false` | Писать в журнал каждый запрос (метод, путь, тело) и ответ. Токен не пишется никогда, но в телах есть данные игроков. |

Ключи `integrations.*` (все `true`) перечислены в разделе [Интеграции](#интеграции): каждый плагин используется, только если установлен, `false` заставляет его игнорировать. Лимиты жалоб считаются по жалобщику и переживают перезаход, но не перезапуск. У `player.join`, `player.quit` и событий банов и мутов переключателя нет: последние сайт ждёт как подтверждение своих действий.

У модов есть только `integrations.economy` (Common Economy API, Fabric) и `integrations.luckperms`, а `events.votes` нет.

Все строки, которые видят игроки, лежат в `messages.yml`, `messages_ru.yml` и `messages_uk.yml`. Игрок с русским языком игры получает `messages_ru.yml`, с украинским `messages_uk.yml`, все остальные (и консоль) `messages.yml`. Ключ, которого нет в вашем файле, берётся из файла этого языка по умолчанию в jar, затем из английского, так что частичные переопределения безопасны. Работают и старые цвета через `&` (`&a`, `&#ff0000`), и теги MiniMessage; `{prefix}` вставляет ключ `prefix`. Вывод для админа (`/flutelink setup`, `status`…) только на английском. Подписи, цены и описания меню приходят с сайта на языке игрока.

## Команды

Командам игроков нужно право `flutelink.link` (по умолчанию у всех). Все обращения к сайту идут не в основном потоке.

| Команда | Псевдонимы | Что делает |
|---|---|---|
| `/flink <code>` | `/link` | Занимает код привязки с сайта (профиль → Настройки → Интеграции: 8 символов, 10 минут, одноразовый, регистр не важен). Владелец аккаунта подтверждает привязку на сайте, результат приходит сообщением в чат. |
| `/flogin` | `/login` | Присылает кликабельную одноразовую ссылку для входа в привязанный аккаунт (действует около 10 мин). |
| `/fbalance` | `/balance` | Показывает баланс привязанного аккаунта на сайте. |
| `/fmenu [settings]` | `/menu`, `/flute` | Открывает меню сайта в виде сундука; `settings` сразу открывает страницу настроек. |
| `/freport [name]` | `/report` | Сундук с игроками в сети, затем сундук с причинами. С ником (или его частью) сразу переходит к причинам, если подходит один игрок. |

Те же пять работают как `/flutelink link|login|balance|menu|report`. Если короткое имя занято другим плагином (`/balance` у EssentialsX, `/login` у AuthMe), побеждает он, и игроки пользуются именем с `f`. Поменяйте `help.player` в `messages.yml`, чтобы помощь показывала работающие имена.

Команды админа: `/flutelink` (псевдонимы `/fmclink`, `/fmcl`), право `flutelink.admin` (по умолчанию: op), работают и из консоли.

| Подкоманда | Что делает |
|---|---|
| `setup <site-url> <token>` | Только консоль сервера или RCON. Проверяет URL и токен, пишет их в `config.yml`, перезагружает плагин и запускает пробную синхронизацию. |
| `status` | Настроен ли плагин, `web-url`, id сервера на сайте, последняя синхронизация (давность и код ошибки), техобслуживание, меню вкл/выкл, размер очереди, заявленные действия, `forwarding`, `bedrock`. |
| `sync` | Запускает синхронизацию сейчас и печатает результат. |
| `queue` | Сколько команд в очереди, сколько команд локального API ждут своего игрока, неотправленные ответы. |
| `reload` | Перечитывает `config.yml` и `messages.yml`, перезапускает все сервисы. |

Без аргумента или с неизвестным `/flutelink` печатает помощь. Автодополнение показывает только то, что доступно отправителю.

| Узел | По умолчанию | Даёт |
|---|---|---|
| `flutelink.link` | `true` | команды игроков |
| `flutelink.admin` | `op` | `/flutelink status`, `sync`, `queue`, `reload` (`setup` только из консоли или RCON) |

У команд намеренно нет права в `plugin.yml`: команду с правом клиент прячет, и игрок увидел бы «unknown command» вместо внятного ответа. Обработчики проверяют узлы сами.

Ответы берутся из `messages.yml`: `common.not-linked` (аккаунт ещё не привязан), `link.invalid-code` (неверный, истёкший или использованный код), `link.already-linked` (аккаунт привязан к другому пользователю сайта), `common.rate-limited` (больше 5 попыток привязки в минуту), `common.offline-mode` (сервер в offline-mode без плагина авторизации, `identity_unverified`), `common.login-first` (игрок ещё не вошёл в AuthMe / nLogin), `common.unavailable` (плагин не настроен), `menu.disabled` (меню выключено локально или сайтом). `/report` отвечает `report.disabled`, `report.nobody` / `report.not-found` (больше никого в сети, ник не найден), `report.sent`, `report.same` (на этого игрока уже жаловались в пределах `reports.same-target-seconds`), `report.many` (`reports.max-reports` исчерпан, сообщается до открытия сундука) и `report.gone` (нарушитель вышел до выбора причины).

## Интеграции

Все необязательны и определяются при запуске или по `/flutelink reload`. `/flutelink status` → `actions` показывает, что сейчас работает.

| Плагин | Ключ | Что даёт |
|---|---|---|
| Vault + экономика (EssentialsX Economy, CMI, …) | `integrations.economy` | `economy.deposit` / `economy.withdraw`, `extra.flutemclink.balance`, `%flutelink_balance%` |
| LuckPerms | `integrations.luckperms` | `group.add` / `group.remove`, `players[].groups`, `%flutelink_groups%` |
| LiteBans | `integrations.litebans` | баны и блокировки чата через LiteBans, события банов и мутов, в том числе офлайн |
| AdvancedBan | `integrations.advancedban` | то же через AdvancedBan, если нет LiteBans |
| EssentialsX | `integrations.essentials` | `muted` / `jailed` в `extra.flutemclink.essentials`, события мутов, `comms.gag` / `comms.unblock`, если мутить больше нечем |
| SkinsRestorer | `integrations.skinsrestorer` | текстура скина (`value`, `signature`) в `extra.flutemclink.skin` |
| NuVotifier | `events.votes` | события `vote` |
| AuthMe, nLogin | нет | серверы в offline-mode: игроки передаются только после входа |
| PlaceholderAPI | нет | `%flutelink_*%` и `track_placeholders` с сайта |
| Floodgate (+ Geyser) | нет | игроки Bedrock как `minecraft_bedrock` |
| BungeeGuard | нет | устаревшая пересылка BungeeCord считается безопасной (`metrics.forwarding: bungeeguard`) |

Через что подключается: LuckPerms 5.4 API, API LiteBans, SkinsRestorer v15 API, PlaceholderAPI 2.11+; к Vault, AdvancedBan, EssentialsX, SkinsRestorer, NuVotifier, Floodgate и Geyser-Spigot плагин обращается через reflection. На Folia LuckPerms работает, EssentialsX нет, Vault поддержку Folia не заявляет (VaultUnlocked заявляет, но его не пробовали), остальные не проверены. На Folia проверено то, что делает сам плагин; загрузится ли там каждый из этих плагинов, зависит от него самого.

### Vault

Нужны Vault и зарегистрированный провайдер экономики. С одним Vault в журнале будет `Vault is loaded but no economy provider is registered.`, и действия экономики не заявляются. Зачисления и списания работают и для игроков не в сети, насколько это позволяет провайдер; отклонённая операция получает `failed: economy transaction refused`. Это игровая валюта. Баланс сайта отдельный: `/balance`, покупки в меню и `FluteLinkAPI.chargeBalance` работают с сайтом.

### LuckPerms

Работает через API, без консольных команд. `group.add` добавляет родительскую группу; с `expires_at` это временная группа, которую LuckPerms снимет сам. `group.remove` снимает родительскую группу, постоянную и временную. Оба работают и для игроков не в сети. В `players[].groups` попадают унаследованные группы каждого игрока в сети. Без LuckPerms `group.*` не заявляется, и сайту остаются команды `raw`.

### Баны и блокировки чата

Выполняет один плагин: LiteBans, иначе AdvancedBan, иначе ванильный бан-лист для банов и EssentialsX для мутов. Слушаются все установленные.

| Установлено | `ban.apply` / `ban.lift` | `comms.gag` / `comms.unblock` | Что сообщается сайту |
|---|---|---|---|
| LiteBans | `litebans:ban` / `unban`, модератор через `--sender=` | `litebans:mute` / `unmute` | каждый бан и мут, в сети игрок или нет (API LiteBans) |
| AdvancedBan | `advancedban:ban` / `tempban` / `unban` | `advancedban:mute` / `tempmute` / `unmute` | каждый бан и мут (его события Bukkit) |
| только EssentialsX | ванильный бан-лист, модератор как источник бана | мут EssentialsX | муты (его событие), баны из ванильного списка |
| ничего | ванильный бан-лист | недоступно: `unsupported_action` | баны и разбаны из ванильного списка |

`comms.gag` / `comms.unblock` попадают в `capabilities.actions`, только когда есть чем мутить. `comms.mute` (голос) не попадает никогда: голосового чата в Minecraft нет, и ни один поддерживаемый плагин не даёт голосового мута. Бан или мут, который просто истёк, не сообщается. Игрок называется ником с сайта, если это допустимый ник Minecraft, иначе ником, известным серверу, иначе UUID. Длительность переводится в самую крупную целую единицу (`1d`, `90m`, `45s`); без длительности бан бессрочный. Текст с сайта, попадающий в команду (причина, имя админа), обрезается до одной строки без управляющих символов, кавычек и `;`, не длиннее 128 символов для причины и 64 для имени.

- LiteBans: `litebans:ban <name> [--sender=<admin>] [duration] [-- reason]`, `litebans:mute …`, `litebans:unban` / `unmute <name> [--sender=<admin>]`. `--sender` задаёт «кем забанен» (пробелы в имени с сайта заменяются на `_`); `--` не даёт прочитать причину как флаги. События приходят из `entryAdded` / `entryRemoved`. Записи только по IP, предупреждения и кики не сообщаются; на разбан по маске и на наказания с другого сервера сети LiteBans событий не шлёт.
- AdvancedBan: `advancedban:ban` / `tempban <name> <duration> [reason]`, `mute` / `tempmute`, `unban`, `unmute`. Из консоли «кем забанен» у него всегда `CONSOLE`. События: `PunishmentEvent` / `RevokePunishmentEvent`; снятие не говорит, кто снял, поэтому в `ban.lifted` / `comms.lifted` админа нет. Баны по IP, предупреждения, кики и заметки не сообщаются.
- Ванильный бан-лист: список банов профилей, источником пишется `admin` (или `Flute`); `/ban` из EssentialsX пишет в тот же список. События бана в Bukkit нет, поэтому список сравнивается раз в секунду: баны и разбаны из игры, из консоли и для игроков не в сети сообщаются все, источник уходит как `admin_name`. Баны, которые уже были в списке при запуске, не сообщаются. Список отслеживается, только когда нет плагина банов.
- EssentialsX: `MuteStatusChangeEvent` превращается в `comms.issued` / `comms.lifted`. `comms.gag` / `comms.unblock` идут через API пользователей Essentials; если Essentials игрока ни разу не видел, действие не выполнится. Поля «кем замучен» у Essentials нет, поэтому `admin` только возвращается сайту.

### SkinsRestorer

Отправляет текущую текстуру скина, чтобы сайт мог её показать; если API SkinsRestorer нет или он изменился, молча ничего не отправляет. Скины с сайта в игре сами не появляются. Если Minecraft-модуль сайта раздаёт скины (`minecraft.skin_api` в данных синхронизации, например `https://site/api/skin-api`), направьте SkinsRestorer на PNG: игроки выполняют `/skin url https://site/api/skin-api/skins/<name>.png [classic|slim]`, админ `/sr set <player> https://site/api/skin-api/skins/<name>.png` (синтаксис зависит от версии SkinsRestorer, смотрите `/sr help`). `https://site/api/skin-api/profile/<name>` говорит, есть ли у игрока свой скин (`skin.default`) и какая у него модель (`skin.slim`). SkinsRestorer загружает скины по URL через MineSkin, поэтому каждая смена занимает несколько секунд и ограничена по частоте.

### NuVotifier

Слушает `VotifierEvent` (через reflection; без NuVotifier плагин работает, сам NuVotifier должен стоять под именем `Votifier`). Каждый голос становится событием `vote` с названием сервиса; награду решают модули сайта. Identity передаётся, только если сервер знает UUID голосующего (в сети или из кэша), иначе только ник.

### Geyser и Floodgate

| Схема | Игроки Bedrock передаются как |
|---|---|
| Floodgate на этом бэкенде (предпочтительно) | `minecraft_bedrock` с XUID, как подтверждает Floodgate |
| Geyser и Floodgate только на Velocity, modern forwarding | `minecraft_bedrock` по форме UUID Floodgate `00000000-0000-0000-<xuid in hex>`, которую может выдать только прокси |
| Floodgate только на прокси BungeeCord с устаревшей пересылкой | не передаются, их `/link`, `/login`, `/balance`, `/menu` отклоняются: форму можно подделать. Поставьте Floodgate и на бэкенд |
| Geyser с `validate-bedrock-login: false` (`advanced.bedrock`) | не передаются вообще, что бы ещё ни стояло |

Текущим сборкам Geyser нужен Minecraft 1.20.5 или новее на бэкенде. Floodgate знает только игроков в сети: бан на сервере для игрока Bedrock, которого не было с последнего перезапуска, не сообщается (если впереди нет Velocity). Игрок Bedrock, связавший в Floodgate Java-аккаунт, играет под ним и передаётся как `minecraft`, а XUID лежит в `extra.flutemclink.xuid`. Minecraft-модуль сайта регистрирует `minecraft_bedrock` как проверенный тип, так что серверу в online-mode больше ничего не нужно; серверу в offline-mode, который пускает и игроков Floodgate, на сайте нужен режим аутентификации `mixed`.

## Прокси и пересылка

Ставьте плагин на каждый бэкенд и никогда на прокси. При запуске плагин определяет схему пересылки и передаёт её как `metrics.forwarding`:

| Схема | `metrics.forwarding` | Игроки |
|---|---|---|
| `online-mode=true`, без прокси | `none` | `minecraft`, `auth_mode: online` |
| Velocity, modern forwarding (`paper-global.yml` → `proxies.velocity.enabled` + `online-mode`) | `velocity` | `minecraft`, `auth_mode: online` |
| BungeeCord / Waterfall с включённым BungeeGuard и настоящим токеном в `allowed-tokens` | `bungeeguard` | `minecraft`, `auth_mode: online` |
| BungeeCord / Waterfall с устаревшей пересылкой IP (`spigot.yml` → `settings.bungeecord`) без BungeeGuard | `bungeecord` | `auth_mode: offline`: любой, кто достучится до порта бэкенда, может назваться любым UUID |
| Offline-mode, без пересылки | `none` | `minecraft_offline` |

BungeeGuard, который установлен, но выключен или содержит только токен из примера, считается устаревшей пересылкой. Моды сообщают `auth_mode: online` только при собственном `online-mode` сервера: FabricProxy-Lite доказывает, откуда пришёл игрок, но не то, что прокси его проверил.

## Серверы в offline-mode

У игроков в offline-mode UUID версии 3, выведенные из ника. Плагин отправляет их как `minecraft_offline` (UUID от Mojang остаются `minecraft`) с `platform.auth_mode: offline`. Сайт принимает их, только если админ задал серверу подходящий режим аутентификации (Админка → Серверы → сервер → GameLink):

- Offline: без плагина авторизации. Игроки могут сделать `/link`, передаются на сайт и получают команды, но `/login`, списания через `/balance` и действия от их аккаунта в `/menu` отклоняются (`403 identity_unverified`, игрок видит `common.offline-mode`; меню показывается как гостю). Любой, кто зайдёт под ником, получит то, что куплено на этот ник.
- Offline с плагином авторизации (`offline_protected`): AuthMe, LimboAuth, nLogin и подобные заставляют каждого войти под своим ником, поэтому действия от аккаунта разрешены.

Если оставить Online (по умолчанию), сайт отбрасывает всех игроков `minecraft_offline` и отклоняет их `/link` с `bad_request`. Сервер в offline-mode никогда не может говорить от имени аккаунта Mojang.

С AuthMe или nLogin на бэкенде зашедший игрок ждёт события входа (AuthMe `LoginEvent`, nLogin `AuthenticateEvent`, вход по сессии тоже считается). До этого его нет в `players`, его события не отправляются (`player.join` уходит при входе), команды сайта для него получают `deferred`, а `/link`, `/login`, `/balance`, `/menu` отвечают `common.login-first`. Если он выйдет до входа, он просто пропадает. LimboAuth работает на прокси Velocity, поэтому бэкенд видит только уже вошедших игроков.

Проверка игроков для сервера настраивается там же, в блоке «Для опытных»:

![Настройка проверки игроков](https://raw.githubusercontent.com/Flute-CMS/flute-minecraft/main/docs/images/auth-ru.webp)

## Fabric и NeoForge

По одному jar на загрузчик, только для Minecraft 26.3 и только на выделенных серверах; на клиенты ничего ставить не нужно. Настройки в `config/flutemclink/`. Меню здесь ванильный сундук (`GENERIC_9x3` / `9x6`) с той же раскладкой, команды на Brigadier, `raw` выполняется от консоли сервера, `flutelink setup` работает только из консоли сервера или RCON, `group.*` в обоих случаях идёт через LuckPerms. Чем моды отличаются от плагина:

| | Fabric | NeoForge |
|---|---|---|
| Права | `flutelink.link`, `flutelink.admin` через fabric-permissions-api (LuckPerms) | узлы PermissionAPI (LuckPerms) |
| Без мода прав | `link` у всех, админ-командам нужен уровень оператора 4 | так же |
| Баны, события банов | ванильный бан-лист | так же |
| `comms.*`, события мутов | не поддерживаются (`unsupported_action`) | так же |
| Счётчики `player.stats` | `damage`, `npcs`, `animals`, `gathered` (в Fabric API нет событий установки блока и крафта) | `damage`, `npcs`, `animals`, `built`, `gathered`, `crafted` |
| `economy.*`, баланс | Common Economy API (любой мод экономики, который его реализует) | не поддерживается |
| Пересылка через прокси | FabricProxy-Lite с заданным `secret` → `velocity`, иначе `none` | `none` |
| Bedrock | Floodgate, `config/Geyser-Fabric/config.yml` | Floodgate, `config/Geyser-NeoForge/config.yml` |
| Нет | NuVotifier, PlaceholderAPI, SkinsRestorer, EssentialsX, LiteBans, AdvancedBan, Java API | так же |

## Гибридные серверы

На сервере Forge или старом Fabric плагин для Paper работает через гибрид, который загружает плагины Bukkit рядом с модами. Ведёт он себя там так же и при запуске пишет в журнал, на каком гибриде работает, например `Running on Mohist [forge-hybrid] (…)`. Прикладывайте эту строку к сообщениям об ошибках; большинство проблем гибридов решается его обновлением.

Mohist и Magma (Forge 1.20.x) нужны в сборке с Paper Adventure API. Arclight (Forge / NeoForge 1.21.x) выпускается как jar `-forge-` или `-neoforge-`. У Banner (Fabric 1.20.x–1.21.x) покрытие Paper API зависит от сборки, и на старых сборках скорее всего не сработают заголовки. Cardboard (Fabric 1.17–1.19) слишком старый.

Гибрид должен давать `Player#sendMessage(Component)`, `Player#kick(Component)`, `Player#showTitle`, `Player#locale()` и `Bukkit.createInventory(holder, size, Component)`; без них плагин падает при запуске или на первом сообщении либо меню. Замените лаунчер Forge на jar гибрида той же версии Minecraft, положите jar плагина в `plugins/` (моды остаются в `mods/`) и продолжайте по [Установке](#установка). Mohist 1.20.x может показывать `ping` 0 у клиентов Forge, это безвредно. Arclight загружает плагины после модов, поэтому плагину, который использует `FluteLinkAPI`, нужен `softdepend` на FluteMCLink. Чтобы показать на сайте данные мода, напишите небольшой плагин Bukkit, который регистрирует `DataContributor` (см. [API для других плагинов](#api-для-других-плагинов)).

## Плейсхолдеры

Расширение PlaceholderAPI `flutelink` регистрируется, если PlaceholderAPI установлен при запуске. Командам с сайта плейсхолдеры не нужны: сайт сам подставляет `{player}`, `{uuid}`, `{user_id}` … перед отправкой.

| Плейсхолдер | Значение |
|---|---|
| `%flutelink_connected%` | `true`, когда заданы `web-url` и `token` (только настройка, не живая проверка) |
| `%flutelink_last_sync_ok%` | `true`, если последняя синхронизация прошла |
| `%flutelink_maintenance%` | `true`, пока сайт на техобслуживании |
| `%flutelink_queue_size%` | команд в локальной очереди |
| `%flutelink_server_id%` | id сервера на сайте (0 до первой синхронизации) |
| `%flutelink_balance%` | игровой баланс Vault в формате `0.00`; `0` без Vault |
| `%flutelink_groups%` | группы LuckPerms через запятую; пусто без LuckPerms |
| `%flutelink_site_balance%` | баланс на сайте из ключа синхронизации `site_balances`; `0`, если сайт его не присылает |
| `%flutelink_vote_goal_active%`, `%flutelink_vote_goal_completed%` | `true` / `false`; completed, когда current ≥ target |
| `%flutelink_vote_goal_current%`, `%flutelink_vote_goal_target%`, `%flutelink_vote_goal_remaining%` | голосов сейчас, цель, `target − current` (≥ 0) |
| `%flutelink_vote_goal_percent%`, `%flutelink_vote_goal_progress%` | 0–100 целым числом; процент с одним знаком после запятой, например `24.6` |
| `%flutelink_vote_goal_reward%`, `%flutelink_vote_goal_period%`, `%flutelink_vote_goal_resets_in%` | текст награды; например `monthly`; например `3d 5h 12m` |

Плейсхолдеры цели голосования заполняются, только если модуль сайта присылает `vote_goal`; без него флаги равны `false`, числа `0`, текст пустой. Модуль сайта может ещё перечислить плейсхолдеры в `track_placeholders`: плагин вычисляет их для каждого игрока в сети и отправляет результат в `players[].extra.flutemclink.placeholders`, пропуская невычисленные.

## Действия сайта

`platform.capabilities.actions` перечисляет только то, что этот сервер может выполнить прямо сейчас.

| Действие | На сервере | Нужно |
|---|---|---|
| `raw` | консольная команда как есть (по умолчанию выключено); команда, вернувшая `false`, получает `Unknown command` | `raw-commands.allowed` |
| `player.kick` | кик с `reason`; игрок не в сети означает `done` | |
| `message.player`, `message.broadcast` | сообщение в чат одному игроку или всем | игрок в сети для `message.player` |
| `message.title` | заголовок и подзаголовок, `fade_in` / `stay` / `fade_out` в тиках (10/70/20) | игрок в сети |
| `notify.player` | заголовок и строка в чате | игрок в сети |
| `ban.apply`, `ban.lift` | см. [Баны и блокировки чата](#баны-и-блокировки-чата); игрока в сети кикает | |
| `comms.gag`, `comms.unblock` (`type` `gag` / `all`) | см. [Баны и блокировки чата](#баны-и-блокировки-чата) | LiteBans, AdvancedBan или EssentialsX |
| `group.add`, `group.remove` | API LuckPerms, `expires_at` даёт временную группу | LuckPerms |
| `economy.deposit`, `economy.withdraw` | Vault, `amount > 0` | Vault и экономика |
| `admin.reload`, `vip.reload` | здесь ничего не кэшируется, ответ `done` | |
| `menu.refresh` | сбрасывает кэш меню (одного игрока или всех) | |
| `minecraft.item.give` | выдаёт стак предметов, всё или ничего | игрок в сети |

`comms.mute`, `comms.unblock` с `type: mute` и любое неизвестное имя получают `failed: unsupported_action`; отсутствующие или кривые аргументы `failed: invalid_args`. В тексте работают цветовые коды `&`.

### `minecraft.item.give`

| Аргумент | | |
|---|---|---|
| `item` | обязателен | id с пространством имён, `minecraft:diamond_sword` или `diamond_sword`; строчные латинские буквы, цифры, `_ . - /` |
| `amount` | по умолчанию 1 | целое число ≥ 1, не больше 100 стаков этого предмета |
| `components` | необязателен | компоненты предмета (`[custom_name='"Gem"',max_stack_size=16]`, Minecraft 1.20.5+) или NBT `{…}` (1.20.4); разбирает их парсер самого сервера, поэтому синтаксис тот, что у версии сервера |
| `name` | необязателен | отображаемое имя, цветовые коды `&`, без курсива, обрезается до 64 символов |
| `on_full` | по умолчанию `defer` | `defer` или `drop` |
| `ref` | необязателен | плагин его не трогает, хранит сайт |

Место считается по 36 слотам хранения до того, как что-то сдвинется (пустые слоты плюс неполные стаки того же предмета).

| Случай | Ответ |
|---|---|
| выдано всё | `done` |
| неизвестный предмет, воздух, неверные `components`, `amount` < 1, не целое или больше 100 стаков, неверный `on_full` | `failed: invalid_args` |
| игрок не в сети | `deferred: player_offline` |
| игрок мёртв | `deferred: player_dead`, `retry_in: 30` |
| нет места, `on_full: defer` | `deferred: inventory_full`, `retry_in: 60`; ничего не выдаётся, игрок получает строку в чат |
| нет места, `on_full: drop` | `done`; что влезло, кладётся в инвентарь, остальное падает под ноги игроку |

Если инвентарь всё же принял меньше, чем посчитано, остаток падает под ноги игроку и не теряется.

### Доставка

- Команды выполняются по `commands-per-tick` за тик в глобальном регионе; `player.kick`, `message.player`, `message.title`, `notify.player` и `minecraft.item.give` выполняются в регионе игрока. Если игрок вышел раньше, команда получает `deferred: player_offline`.
- `delay` соблюдается; после `expires_at` команда получает `failed: expired` и не выполняется.
- Команда с `require_online` для игрока не в сети получает `deferred` и удаляется локально: источником правды остаётся сайт, он доставит её снова на синхронизации после входа игрока (вход или выход запускает синхронизацию примерно через 1 с). Действия, которым нужен игрок в сети, откладываются так же, с `retry_in: 60`, даже без `require_online`. В локальной очереди своего игрока ждут только команды `FluteLinkAPI#queueCommand`.
- Id успешно выполненных команд помнятся 24 ч; повторно доставленный id получает `done` без повторного выполнения. Действие для игрока без Minecraft-identity завершается `invalid_args`.
- Ответы на команды уходят в следующей синхронизации, не больше 100 за раз.

## Что отправляет плагин

Типы identity: `minecraft` (UUID от Mojang в нижнем регистре с дефисами, напрямую или через пересылку), `minecraft_offline` (UUID версии 3 в нижнем регистре с дефисами), `minecraft_bedrock` (XUID десятичным числом без ведущих нулей). Игрока, которого не передают (ждёт входа, Bedrock без подтверждения), нет ни в `players`, ни в событиях.

Синхронизация несёт `platform.game` = `minecraft`, `software` (название сервера и версия Bukkit; у модов `fabric` / `neoforge`), `plugin` = `FluteMCLink/<version>`; `players` с `name`, `ping`, `groups` и `extra`; `metrics`: `tps`, `mspt`, `ram_used_mb`, `ram_max_mb`, `map` (первый мир), `hostname` (MOTD без цветовых кодов), `version`, `forwarding`. В `extra.flutemclink` лежат `world`, `balance`, `playtime_ticks`, `skin`, `essentials`, `placeholders` и `xuid`, описанные выше; другие плагины добавляют `extra.<namespace>`. Часть каждого игрока читается в его регионе; если регион не ответил за 10 с, синхронизация уходит с теми игроками, что есть, и `full: false`.

Необязательные ключи, которые модуль сайта может положить в `data` ответа синхронизации (Minecraft-модуль присылает `site_balances` и `track_placeholders` внутри `data.minecraft`; плагин читает их там, а если нет, на верхнем уровне):

| Ключ | Форма | Для чего |
|---|---|---|
| `vote_goal` | `{current, target, reward, period, resets_at (unix s)}` | `%flutelink_vote_goal_*%` |
| `site_balances` | `{"<uuid>": 12.5, …}` | `%flutelink_site_balance%` |
| `track_placeholders` | `["%vault_eco_balance%", …]` | вычисляются для каждого игрока в `extra.flutemclink.placeholders` |

### Отправляемые события

| Тип | Когда | `data` |
|---|---|---|
| `player.join` | вход | `{}` |
| `player.quit` | выход | `seconds` |
| `player.death` | смерть | `weapon` (id предмета в основной руке убийцы, `""`, если его нет), `headshot: false`; `attacker` и `attacker_name` только для убийцы-игрока, которого сайту можно видеть; `tags`, если есть (`events.stats`): `blind`, `domination` (4-е убийство жертвы подряд), `revenge` |
| `player.stats` | каждые 60 с, пока последняя синхронизация прошла, при выходе и при остановке, только для игрока с новыми данными (`events.stats`) | `counters`, приросты с прошлого раза: `damage`, `npcs`, `animals`, `built`, `gathered`, `crafted`; на Paper и Folia ещё `shots`, `hits` |
| `chat.message` | чат, только при `events.chat: true` | `text` |
| `chat.report` | `/report`; identity это жалобщик | `target`, `target_name`, `reason`, `recent_chat` `[{at, text}]` от старых к новым. Нет `team`, `map`, `match_id`, `round`, `tick` и `target_stats`: в игре нет командного чата и матчей |
| `vote` | голос NuVotifier (`events.votes`) | `service`; identity, только если UUID голосующего известен |
| `ban.issued`, `ban.lifted` | бан или разбан (не истечение) в LiteBans, AdvancedBan или ванильном списке | `reason` и `duration` (секунды, `0` = навсегда) для бана, `admin`?, `admin_name`?, `source` (`litebans` / `advancedban` / `vanilla`), `ref`? |
| `comms.issued`, `comms.lifted` | мут или размут в LiteBans, AdvancedBan или EssentialsX | `type: gag`, дальше как у событий банов (`source` может быть `essentials`) |

Плюс всё, что другие плагины отправляют через `FluteLinkAPI.sendEvent`. События уходят каждые 5 с пачками до 100. Каждое при попадании в буфер получает `id` (`<12 hex of this run>-<counter>`), так что пачка, отправленная дважды, засчитывается один раз. Пока сайт недоступен, в буфере держится до 1000 событий, старые выбрасываются первыми; пачка, отклонённая с неповторяемым 4xx, выбрасывается, кроме `401`: тогда события ждут рабочего токена. Каждое выполненное действие `ban.*` / `comms.*` плагин помнит 30 с: событие плагина банов для него уходит с `ref` этого действия или не уходит вовсе, если `ref` не было. `admin` отправляется, когда известен UUID модератора.

### Меню

Заявленные возможности меню: без картинок, HTML, QR-кодов и ввода текста; описания и цвета есть; не больше 28 пунктов на странице и заголовки до 32 символов (`max_items_per_page`, `max_title_len`). Меню это сундук на 6 рядов в рамке из стеклянных панелей: в слоте 4 предмет самой страницы с описанием и «Page X of Y», 28 пунктов заполняют ряды 1–4, нижний ряд отвечает за навигацию. Материал предмета берётся из `icon_game` (имя Material), иначе из общего `icon` (`user` → голова игрока, `shop` → изумруд, …), иначе книга, бумага или дубовая табличка. Действия `confirm` открывают окно Confirm / Cancel; у каждого запроса свежий `request_id`, так что повторная отправка не спишет деньги дважды. Ответы: `message` → чат, `notify` → заголовок, `open_url` → кликабельная ссылка в чате, `refresh` → меню загружается заново. Меню кэшируется для каждого игрока, пока не сменится `menu_version`, не придёт `menu.refresh`, игрок не выйдет или не привяжет аккаунт. Сам плагин ничего не списывает и действия меню не выполняет.

## API для других плагинов

Компилируйте против jar FluteMCLink (`compileOnly`) и добавьте `softdepend: [FluteMCLink]` в свой `plugin.yml`. Только Paper и Folia: у модов Java API нет.

```java
FluteLinkAPI api = Bukkit.getServicesManager().load(FluteLinkAPI.class);
if (api == null) return;   // FluteMCLink not installed / not enabled yet
```

Сервис регистрируется ещё до `/flutelink setup`. Без `softdepend` ждите `PluginEnableEvent` для `FluteMCLink`.

| Метод | Что делает |
|---|---|
| `boolean isConnected()` | `true`, если последняя синхронизация прошла. |
| `int serverId()` | id сервера на сайте из последней синхронизации, `0` до неё. |
| `void queueCommand(String command, UUID player, String name, boolean requireOnline)` | Выполняет консольную команду через локальную очередь, сайту о ней не сообщается. `requireOnline` держит её, пока игрок не зайдёт. Сохраняется при `persistent-queue`; пока плагин не настроен, выбрасывается с предупреждением. |
| `void sendEvent(String type, UUID player, String name, Map<String,Object> data)` | Добавляет событие в следующую пачку; модули сайта получают его как `flute.gamelink.event`. Давайте типам своё пространство имён: `myplugin.quest_done`. `player` может быть null. |
| `CompletableFuture<ChargeResult> chargeBalance(UUID player, double amount, String reason, String reference, String idempotencyKey)` | Списывает с баланса игрока на сайте. Нужно разрешение на списание баланса (Allow balance charge) для сервера в админке. |
| `void registerDataContributor(DataContributor c)` / `unregisterDataContributor(c)` | Добавляет данные игрока в каждую синхронизацию. |
| `void forceSync()` | Запускает синхронизацию сейчас (не блокирует). |

`chargeBalance` возвращает `ChargeResult(double charged, double balance, String currency)` не в основном потоке. Используйте один `idempotencyKey` на покупку и повторяйте его при повторах: тогда сайт вернёт первый ответ, а не спишет дважды. Ошибки завершают future исключением `com.flutemc.link.api.ApiException` (возможно, обёрнутым в `CompletionException`); разбирайте по `code()`: `insufficient_funds`, `not_linked`, `charge_disabled`, `purchases_blocked`, `idempotency_conflict`, `too_many_requests`, `network_error`, `not_configured`. `retryable()` говорит, есть ли смысл повторять.

```java
api.chargeBalance(p.getUniqueId(), 49.9, "Case: Dragon", "order-8812", "order-8812")
   .whenComplete((res, err) -> Bukkit.getScheduler().runTask(this, () -> {
       Throwable t = err instanceof CompletionException ? err.getCause() : err;
       if (t == null) giveCase(p);
       else if (t instanceof ApiException e) p.sendMessage("Payment failed: " + e.code());
   }));
```

У `DataContributor` два метода: `String namespace()` (например `"com.example.ranks"`) и `Map<String, Object> contribute(Player p)` (null или пустая карта пропускаются). Он вызывается в регионе игрока (на Paper в основном потоке) для каждого игрока в сети, пока собирается синхронизация; карта попадает в `players[].extra.<namespace>`. Пусть он будет дешёвым, а пространство имён постоянным. Исключение пишется в журнал, и это пространство имён для этого игрока пропускается.

| Событие | Когда | Методы |
|---|---|---|
| `com.flutemc.link.event.FluteLinkSyncEvent` | глобальный регион (на Paper основной поток), после каждой успешной синхронизации | `commandsQueued()`, `maintenance()` |
| `com.flutemc.link.event.PlayerLinkedEvent` | регион игрока, когда на `/link` пришёл ответ `linked: true`; код, ждущий подтверждения на сайте, его не вызывает | `player()`, `websiteUser()` |

`FluteLinkAPI`, `DataContributor`, `FluteLinkSyncEvent`, `PlayerLinkedEvent` и `ApiException` это стабильный API: в минорных версиях только добавления, ломающие изменения только в мажорной.

## Безопасность

Всё, что хочет сделать сайт, приходит командой в ответе синхронизации и выполняется от консоли. Кто управляет админкой сайта, тот может выполнить любую консольную команду, которую пропустит плагин, поэтому защищайте админку и используйте HTTPS. Покупки в меню и `chargeBalance` списывает сайт; цены и балансы плагин не решает.

Токен никогда не покидает игровой сервер. Он хранится открытым текстом в `config.yml`: не кладите этот файл в общие бэкапы, git-репозитории и на скриншоты. Чтобы сменить токен, сбросьте его на сайте (старый сразу перестаёт работать, плагин пишет `unauthorized`) и выполните `/flutelink setup <url> <new-token>`. Каждый запрос несёт:

```
X-Flute-Key:       <first 32 hex of sha256(sha256(token))>
X-Flute-Timestamp: <unix ms, strictly increasing>
X-Flute-Nonce:     <fresh random hex>
X-Flute-Signature: sha256=<hex HMAC-SHA256>
```

HMAC считается ключом `sha256(token)` по времени, методу, пути с query, `sha256(body)` и nonce. Сайт допускает расхождение часов ±60 с и принимает каждую подпись один раз, поэтому держите часы сервера синхронизированными (NTP). Принимается только ответ, подписанный по этому nonce, статусу и телу; всё остальное (неверная подпись, неподписанный ответ, страница ошибки прокси) считается сетевой ошибкой: из него ничего не выполняется, очередь и события сохраняются, синхронизация откладывается. `401` тоже ничего не меняет. Другого режима, в который можно было бы откатиться, нет. URL с `http://` отклоняется и `setup`, и при запуске, если не задано `allow-insecure-http: true`. Сертификат проверяется по хранилищу доверенных сертификатов JVM; самоподписанный нужно туда импортировать. Подписи защищают связь и тогда, когда JVM запущена с `-Djdk.internal.httpclient.disableHostnameVerification` или другой плагин подменил её SSL-контекст по умолчанию.

`flutelink setup` работает только в консоли сервера или через RCON и никогда из игры, что бы ни говорили `flutelink.admin`, уровень оператора или мод прав; командные блоки и `execute as` тоже отклоняются. Иначе админ в игре мог бы направить плагин на свой сайт и забрать токен.

Коды привязки одноразовые, действуют 10 минут, сайт допускает 5 попыток на игрока в минуту. Ссылки `/login` одноразовые и истекают примерно через 10 минут; у аккаунтов с 2FA второй фактор всё равно спрашивается. Клик в меню отправляет только id пункта, а сайт заново строит меню для этого игрока, поэтому поддельные и устаревшие id отклоняются (`unknown_menu_item`).

### Консольные команды

`raw-commands.allowed` по умолчанию `false`. Если владелец включит его, `raw-commands.blacklist` проверяется в каждой части через `;` и в каждой команде, которую может запустить строка: после любого слова `run` (`execute … run` любой вложенности, `return run`) и после `sudo <player>`. Правило совпадает со всей командой или её первыми словами; кавычки, регистр, лишние пробелы, `/` в начале и `namespace:` игнорируются (`minecraft:stop` = `stop`). Команда с переносом строки или другим управляющим символом отклоняется. `stop`, `restart`, `reload`, `rl`, `op`, `deop`, `plugman`, `datapack` и `flutelink` / `fmclink` / `fmcl` отклоняются всегда, даже если убрать их из списка: список только добавляет к ним. Псевдонимы из `commands.yml` и других плагинов не раскрываются, добавляйте их в список сами.

`group.add` отказывается выдавать админские группы, если не задано `groups.allow-privileged: true`: имена из `groups.forbidden` и любую группу LuckPerms, которая вместе с унаследованным даёт `*`, `luckperms.*`, правку пользователей или групп LuckPerms либо op. Отказ пишется в журнал, ответ `failed: forbidden: group '…' grants admin rights`. `group.remove` не ограничен.

## Решение проблем

Начните с `/flutelink status`: `last-sync` показывает, как давно была последняя синхронизация, а после сбоя ещё и код ошибки в скобках. За подробностями поставьте `debug: true`, выполните `/flutelink reload` и `/flutelink sync` и смотрите консоль.

| Код | Где | Причина и что делать |
|---|---|---|
| `unauthorized` | синхронизация, setup | Токена нет, он неверный или сброшен: скопируйте его заново и выполните `flutelink setup <url> <token>` в консоли. Либо сайт старше подписанных запросов этого плагина: обновите сайт. |
| `invalid_signature` | синхронизация, setup | Часы сервера ушли больше чем на 60 с (настройте NTP), или прокси переписывает путь, query или тело. |
| `too_many_requests` | везде | Лимит на токен сервера; плагин ждёт `Retry-After`. Два сервера с одним токеном? Дайте каждому свой. |
| `network_error` | везде | Сайт недоступен: URL, DNS, файрвол, сертификат TLS, тайм-аут (`http.*`) или неподписанный ответ. Если с игровой машины `curl -X POST -d '{}' <web-url>/api/v1/link/sync` отвечает JSON `401 unauthorized`, сеть в порядке. |
| `server_error` | везде | Ошибка 5xx на стороне сайта. Смотрите журналы сайта; плагин повторяет с увеличением паузы. |
| `http_404` / другие `http_*` | везде | Ответ не от GameLink: неверный `web-url` (забыт подкаталог?), страница CDN или WAF, или сайт без GameLink v1. |
| `bad_request` | везде | Кривой запрос, обычно неподдерживаемый тип identity. Сообщите об этом с журналом `debug`. |
| `not_linked` | `/login`, `/balance`, меню, `chargeBalance` | Игрок ещё не привязал аккаунт. |
| `link_code_invalid` | `/link` | Код неверный, истёк (10 мин) или уже использован. |
| `already_linked` | `/link` | Этот аккаунт Minecraft привязан к другому аккаунту сайта; сначала отвяжите его там. |
| `feature_disabled` | меню | Админ выключил меню для этого сервера. |
| `unknown_menu_item` / `menu_item_disabled` | меню | Меню за это время изменилось; плагин загружает его заново. |
| `charge_disabled`, `insufficient_funds`, `purchases_blocked`, `idempotency_conflict` | `chargeBalance` | Сайт отказал в списании: списание для этого сервера выключено, не хватает баланса, у аккаунта открыт возврат платежа (chargeback) или тот же запрос пришёл повторно с другим телом. |

После 429, 5xx и сетевых ошибок пауза растёт: 5, 10, 20 … до 300 с, или берётся `Retry-After`, если он пришёл. Прочие 4xx при синхронизации повторяются раз в 60 с. Облачный прокси перед сайтом (Cloudflare и т. п.) должен пропускать `/api/v1/link/*` без проверки браузера; страница проверки видна как `http_403` / `http_503`.

Команды с сайта не выполняются:

1. Последняя синхронизация прошла и действие есть в `actions`? Действие не из списка (`group.add` без LuckPerms) получает `failed: unsupported_action`.
2. Команды для игрока не в сети получают `deferred` и остаются на сайте, а не в `/flutelink queue`.
3. `raw` по умолчанию выключен. Команда `raw`, остановленная чёрным списком, пишет в журнал `refused by raw-commands.blacklist`; `'<unparsed>'` там значит перенос строки или другой управляющий символ. `Unknown command` значит, что команду отклонила консоль.
4. Предупреждения в консоли `command #N … failed: <reason>` показывают результат. Команды после `expires_at` получают `failed: expired`.

Другие проблемы:

- `/balance` или `/login` запускают другой плагин: пользуйтесь `/fbalance`, `/flogin`, `/fmenu`, `/flink` или `/flutelink <sub>`.
- `menu.disabled`: меню выключено в `config.yml`, для этого сервера на сайте, или плагин не настроен. Пункты выглядят как бумага: `icon_game` не является допустимым именем Material в этой версии Minecraft.
- Нет игроков Bedrock: `/flutelink status` → `bedrock` объясняет почему, см. [Geyser и Floodgate](#geyser-и-floodgate).
- Игроки за BungeeCord передаются как offline: устаревшая пересылка без BungeeGuard. Перейдите на modern forwarding в Velocity или поставьте BungeeGuard с настоящим токеном и перезапустите сервер; `/flutelink status` → `forwarding` показывает, что нашёл плагин.
- Нет событий чата: `events.chat` по умолчанию `false`. Нет голосов: NuVotifier должен стоять под именем `Votifier`, и нужен `events.votes: true`.
- `not connecting to http://…` при запуске: в `web-url` обычный `http://`.

Не помогло? Приложите вывод `/flutelink status`, журнал `debug` одного `/flutelink sync` и журнал сайта для этого запроса.

## Сборка из исходников

`cd connect && ./gradlew build` (JDK 25; байт-код плагина 17) прогоняет тесты и кладёт `FluteMCLink-1.0.0.jar`, `FluteMCLink-1.0.0-fabric.jar` и `FluteMCLink-1.0.0-neoforge.jar` в `connect/build/libs/`. В релизах они выходят как `flute-minecraft-paper-1.0.0.jar`, `flute-minecraft-fabric-1.0.0.jar` и `flute-minecraft-neoforge-1.0.0.jar`. На Windows собирайте из пути только с символами ASCII: из пути с кириллицей или иероглифами тесты падают с `ClassNotFoundException`.

## Лицензия

GPL-3.0, см. [LICENSE](https://github.com/Flute-CMS/flute-minecraft/blob/main/LICENSE).
