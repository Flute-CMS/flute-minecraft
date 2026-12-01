<a href="https://flute-cms.com">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset=".github/banner-dark.png">
    <img alt="flute-minecraft, плагин для Flute CMS" src=".github/banner-light.png">
  </picture>
</a>

<p align="center">
  Связывает сервер Minecraft с сайтом на Flute CMS: плагин для Paper и Folia, моды для Fabric и NeoForge. Только исходящий HTTPS, без открытых портов.
</p>

<p align="center">
  <a href="LICENSE"><img alt="License: GPL-3.0" src="https://img.shields.io/badge/license-GPL--3.0-blue"></a>
  <a href="https://papermc.io"><img alt="Paper | Folia" src="https://img.shields.io/badge/Paper%20%7C%20Folia-1.20.4%20%E2%80%93%2026.3-555"></a>
  <a href="https://fabricmc.net"><img alt="Fabric | NeoForge" src="https://img.shields.io/badge/Fabric%20%7C%20NeoForge-26.3-555"></a>
</p>

<p align="center"><a href="README.md">English</a> · <b>Русский</b></p>

<p align="center">
  <img src=".github/demo.gif" width="420" alt="Меню сайта в виде сундука, как его показывает предпросмотр в админке">
</p>

> На живом сервере с настоящим сайтом Flute ещё не запускался.

## Что умеет

- <img src=".github/icons/server-square.svg" width="18" height="18" align="top"> Передаёт сайту игроков онлайн с группами LuckPerms, TPS, MSPT, память, аптайм, карту, MOTD и режим форвардинга.
- <img src=".github/icons/programming.svg" width="18" height="18" align="top"> Выполняет команды сайта: консольные команды и действия (кик, сообщение, title, группа, экономика, бан, блокировка чата, предметы). На каждую уходит подтверждение, защита от повторов держит 24 часа.
- <img src=".github/icons/bell.svg" width="18" height="18" align="top"> Сообщает о входах, выходах, смертях, голосах NuVotifier, шлёт `player.stats`, а также баны и муты из LiteBans, AdvancedBan, EssentialsX или ванильного списка.
- <img src=".github/icons/link-round.svg" width="18" height="18" align="top"> `/link <code>` привязывает аккаунт, `/login` даёт одноразовую ссылку для входа, `/balance` показывает баланс на сайте. Игроки Bedrock через Floodgate.
- <img src=".github/icons/flag.svg" width="18" height="18" align="top"> `/report [name]` выбирает игрока и причину в сундуке и отправляет последние строки его чата.
- <img src=".github/icons/widget.svg" width="18" height="18" align="top"> `/menu` открывает меню сайта в виде сундука.

## Что нужно на сайте

| Функция плагина | Модуль сайта | Цена |
|---|---|---|
| Привязка аккаунта, ссылка для входа, баланс, меню сайта, игроки онлайн | Ядро Flute | бесплатный |
| Баны, муты и гэги | [Sentinel](https://flute-cms.com) | платный |
| Статистика игроков | [Stats](https://flute-cms.com) | бесплатный |
| Жалобы на игроков | [Reports](https://flute-cms.com) | платный |
| Выдача групп и привилегий | [GiveCore](https://flute-cms.com) | бесплатный |
| Голоса NuVotifier | [Votes](https://flute-cms.com) | платный |

## Требования

- Paper или Folia 1.20.4 – 26.3 (Purpur и Pufferfish тоже), Java 17 или новее. Spigot и CraftBukkit не подходят.
- Или Fabric 26.3 с Fabric API, или NeoForge 26.3; модам нужна Java 25.

## Установка

1. Скачайте из [Releases](https://github.com/Flute-CMS/flute-minecraft/releases): `flute-minecraft-paper-1.0.0.jar` в `plugins/` (Paper, Folia) или `flute-minecraft-fabric-1.0.0.jar` / `flute-minecraft-neoforge-1.0.0.jar` в `mods/`. Запустите сервер.
2. На сайте: Админка → Серверы → ваш сервер → **GameLink** → скопируйте токен.
3. В консоли сервера:

   ```
   flutelink setup https://ваш-сайт.example flute_srv_xxxxxxxx
   ```

4. Должно появиться `✔ Connected (site server #N).` Проверка в любой момент: `/flutelink status`.

## Настройки

`plugins/FluteMCLink/config.yml` (у модов `config/flutemclink/config.yml`), применяется командой `/flutelink reload`. Что меняют в первую очередь:

| Ключ | По умолчанию | Смысл |
|---|---|---|
| `raw-commands.allowed` | `false` | выполнять консольные команды сайта; `false` оставляет только типовые действия |
| `allow-insecure-http` | `false` | разрешить адрес сайта с `http://` (только для сайта на этой же машине) |
| `groups.allow-privileged` | `false` | разрешить сайту выдавать группы из `groups.forbidden` и любые группы с `*`, op или правкой LuckPerms |
| `raw-commands.blacklist` | `[stop, restart, reload, rl, op, deop, plugman, flutelink, fmclink, fmcl]` | команды, которые сайт не выполнит никогда |
| `menu.enabled` | `true` | `false` выключает меню-сундук на этом сервере |
| `reports.enabled` | `true` | `false` выключает `/report` |

Токен не покидает сервер: в каждом запросе id ключа и подпись, а из неподписанного ответа плагин ничего не выполняет. `flutelink setup` работает только в консоли сервера.

Все ключи, команды и права, интеграции, плейсхолдеры, API и совместимость: [docs/connect](docs/connect/README.ru.md).

## Ссылки

[Flute CMS](https://flute-cms.com) · [Все плагины](https://github.com/Flute-CMS) · [Полная документация](docs/connect/README.ru.md) · Лицензия: [GPL-3.0](LICENSE)
