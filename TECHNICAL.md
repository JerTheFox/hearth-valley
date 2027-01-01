# Technical notes

Versions, settings, content files, datapacks, the API and building from source. For what the mod is, see the [README](README.md).

## Versions

| | Needed | Built and tested with |
|---|---|---|
| Minecraft | 1.21.1 | 1.21.1 |
| NeoForge | 21.1.268 or newer | 21.1.268 |
| Java | 21 | 21 |
| MineColonies | 1.1.1448 or newer 1.1.x | 1.1.1457, also tested on 1.1.1448 |
| Structurize | as MineColonies needs | 1.0.840-1.21.1-snapshot |
| BlockUI | as MineColonies needs | 1.0.212-1.21.1-snapshot |
| Domum Ornamentum | as MineColonies needs | 1.0.237-snapshot |

The server and every client need the same version of Hearth Valley. The mod makes no network connections of its own beyond the game's client and server.

Create: Numismatics is optional. With it installed, requests are paid in its coins by default.

## Client settings

In `config/hearthvalley-client.toml`, or the Config screen in the mod list.

| Setting | Default | What it does |
|---|---|---|
| `swapTalkClick` | `false` | A plain right-click opens the talk menu, and Shift + right-click opens the MineColonies window |
| `bubbles` | `true` | Speech bubbles over citizens' heads |
| `chatCopy` | `PERSONAL` | Which lines also go to the chat: `ALL`, `PERSONAL` (only what is said to you) or `NONE`. With bubbles off, every line goes to the chat unless this is `NONE` |
| `typingDots` | `true` | Dots while a citizen is about to speak |

`helpSeen` is set by the mod once you've opened the book's help.

## Server settings

In `config/hearthvalley-server.toml`.

| Setting | Default | What it does |
|---|---|---|
| `barks` | `NORMAL` | How often citizens talk in passing: `OFF`, `RARE`, `NORMAL`, `OFTEN` |
| `bonuses` | `true` | Cohesion and friendship make citizens walk and learn faster and give guards more health. Below 40 cohesion citizens walk and learn slower |
| `bonusStrength` | `1.0` | How strong those bonuses and the slowdown below 40 are, from 0 to 2. At 0 there is neither |
| `care` | `true` | Friends treat and feed you, give you effects, and guards step in |
| `calendar` | `true` | The colony calendar. When it's off, the date stands still and there are no birthdays, holidays or letters. The chronicle stays on that one date too |
| `letters` | `true` | Letters from close friends |
| `holidays` | `true` | What holidays do in the game. When it's off, a holiday is only a date, words and the bell |
| `currency` | `AUTO` | What requests are paid in: `AUTO` (coins if Create: Numismatics is installed, otherwise emeralds), `EMERALD` or `NUMISMATICS` |
| `emeraldInSpurs` | `8` | What an emerald is worth in spurs, from 1 to 4096 |

There's no switch for requests yet.

## Commands

`/hearthvalley` needs permission level 2, so in singleplayer cheats have to be on. The replies are in English only, but in singleplayer what is quoted from the chronicle is in your game's language.

- The colony is the one you stand in, or else your own.
- `<colonist>` is an id from `/hearthvalley colonists`, a first name, or the full name in quotes. Ids start at 1 in every colony, so a colonist is looked for in that one colony only. If a name fits several people, nothing changes and you get their ids.
- Without `[player]` a command is about you. The player has to be online.
- If a player's name is a number, `friendship 1 7` could mean them or the value 7. The command then changes nothing and shows how to write each.
- The console and command blocks have no colony of their own. Run the command as a player who is online: `execute as <player> run hearthvalley colonists`.
- Changes are reported to the other operators and to the server log, like the game's own commands.

| Command | What it does |
|---|---|
| `help` | Shows this list in the game |
| `colonists` | Everyone in the colony: id, character, friendship with you |
| `character <colonist> [character]` | Shows or changes a character |
| `friendship <colonist> [value] [player]` | Shows or sets friendship with a player, -100 to 100 |
| `bond <colonist> <other> [value]` | Shows or sets how two colonists get along, -100 to 100 |
| `bonds <colonist>` | How they get along with everyone they know |
| `tastes <colonist>` | What they like and dislike, and what you know of it |
| `tastes <colonist> learn [player]` | The player learns everything they like |
| `gifts reset <colonist> [player]` | This week's gifts from the player start over |
| `title` | Who holds a title and for how long |
| `title give\|take <colonist> <title>` | Gives a title or takes it away |
| `memory <colonist> [player]` | Which requests done by the player they remember |
| `grief <colonist>` | Whom they mourn and for how long |
| `village` | The numbers on the book's Village page |
| `cohesion` | Cohesion and what it is made of |
| `mood` | The village's mood and what stirred it |
| `lonely` | Who is lonely |
| `needs` | Who needs the mayor and why |
| `feed` | The news of the last 7 days |
| `calendar` | The colony's date, today's holiday and the next ones |
| `calendar set <season> <day>` | Changes the date |
| `holiday <holiday>` | Makes today that holiday |
| `birthday <colonist>` | When their birthday is |
| `birthday <colonist> today` | Moves their birthday to today |
| `festival` | How today's holiday is going |
| `festival reset` | Starts today's holiday over |
| `festival candle [name]` | A candle for the Night of Remembrance, for the dead colonist of that name |
| `festival box [name]` | A box for the Gift Exchange, for the colonist of that name |
| `chronicle [year]` | The village's chronicle of a year, this one unless you say otherwise |
| `chronicle past <colonist>` | What has happened to them, but for what is between them and a player |
| `chronicler` | Who writes the chronicle |
| `chronicler <colonist>` | Hands the chronicle over to them |
| `request` | The colony's requests: the open ones and the last five that are over |
| `request give <colonist> <kind> [difficulty]` | They ask for help now, easy unless you say otherwise |
| `request done <colonist>` | Counts a request somebody took as done, they can come for the reward and keep the things they got for it |
| `request close <colonist>` | Ends their request without blame; whoever took it keeps the things they got for it |
| `book [player]` | Hands over a mayor's book of your colony |
| `advancements [player]` | The mod's advancements and how far the player is |
| `advancements give\|take <advancement> [player]` | Gives an advancement or takes it back |
| `reload` | Reads config/hearthvalley/content again |

## Content files

On first start the mod writes its tables to `config/hearthvalley/content/`:

| File | What's in it |
|---|---|
| `archetypes.json` | Characters |
| `gifts.json`, `gifts/<mod>.json` | Gift tastes, and tastes for things from 21 other mods |
| `friendship.json` | Friendship levels and how they grow and cool |
| `cohesion.json`, `moods.json`, `needs.json` | Cohesion, colony moods, and who needs the mayor |
| `care.json` | How friends look after you |
| `calendar.json` | Seasons, holidays, letters, and how long someone has to be in the colony for a day to count |
| `requests.json`, `request_things.json`, `request_hunts.json` | Deadlines and pay, things to bring or carry, monsters to hunt |
| `catchphrases.json` | Short lines and quotes said in passing |

After editing, restart the server or run `/hearthvalley reload`. A file you haven't touched is updated along with the mod. A file you've edited is kept, and the log warns you when there's a newer default. To get the default back, delete the file.

You can change the length of a season in `calendar.json` in the middle of a game. What the chronicle already has stays in the season it was written in.

Request defaults:

| | Days to finish | Emeralds |
|---|---|---|
| Easy | 3 | 3-6 |
| Medium | 5 | 8-14 |
| Hard | 10 | 20-32 |

Each player can have two accepted requests at a time in a colony. For the deadline, only days when that player spent at least a minute in the colony count. The other two waits go by the world's days, whether anyone visits the colony or not: a request nobody takes goes away after two days, and after a failed request that citizen doesn't ask the same player for 14.

## Datapacks

Presents in letters are loot tables under `data/hearthvalley/loot_table/letters/`:

- `<job>/common`, `<job>/good`, `<job>/special_1` to `special_3`
- `character/<character>`, `holiday/<holiday>`, `event/<event>`, `child`
- `mods/<mod>/<list>`, read only when that mod is installed. There are lists for 24 mods.

To add presents, put a table at the same path in your own namespace, for example `data/yourpack/loot_table/letters/baker/good.json`. To replace a list, override the file in the `hearthvalley` namespace. Each entry counts as one possible present, with its weight.

Advancements are in `data/hearthvalley/advancement/`, and the Community research branch is in `data/hearthvalley/researches/`.

## API for other mods

The API is experimental until 1.0 and may change in any version. The changelog will say how.

There are only events for now. Handlers run on the server thread.

```java
HearthValleyApi.events().on(RequestDone.class, event -> {
    // event.citizen(), event.kind(), event.player()
});
```

The events are records in `me.bytefox.hearthvalley.api.event`. They cover talking, gifts, friendship, letters, the calendar, the colony's mood, citizens growing up or dying, who writes the chronicle, and each step of a request.

## Known limits

- Requests are shown in the MineColonies citizen window through one of its internal classes. If a MineColonies update changes that class, new requests stop and the deadlines of accepted ones freeze. The rest of the mod keeps working.
- With `forceloadcolony` turned off in MineColonies, a large colony may have no new requests in the morning until you walk up to its center.
- If you run `/time set day` every evening instead of sleeping, the calendar stands still.
- So far we've run Hearth Valley in only one large modpack, our own, and never in a real colony with more than about ten adults. Colonies of up to 150 were simulated.

## Building from source

You need JDK 21.

```bash
./gradlew build      # development jar in build/libs/, named -debug
./gradlew build -Ppublic  # the jar as published
./gradlew test       # unit and scenario tests, MineColonies stood in by Mockito
./gradlew runClient  # development client with MineColonies
./gradlew runServer  # local dedicated server
```
