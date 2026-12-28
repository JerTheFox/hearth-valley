# Changelog

All notable changes to Hearth Valley are listed here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and versions follow [Semantic Versioning](https://semver.org/).

## [0.6.1] - 2026-12-29

### Changed

- Update the server and the clients together: 0.6.0 and 0.6.1 don't connect to each other.
- When you get the Mayor's Book, a line in the chat says how to talk to a citizen and where to find the help. It names the
  click from your own settings. The "A Friendly Hello" advancement names the default one, Shift + right-click.
- "Coming up" on the Village page lists what happens in the next 12 days, or in half a season if your server changed its
  length. With nothing that soon it names the next holiday in one line.
- A star by a name on the Citizens tab stays until you open that citizen's page, and what's new there is marked until you
  leave it. Moving the mouse over the list no longer clears it. If you don't look, the star goes away after 3 in-game
  days that you play.
- The star itself is now a gold spark with four rays and a dark outline, bigger than before.

### Fixed

- Somebody who moves into the colony no longer gets a birthday that is already today: the news never mentioned it.
- The village's news:
  - Loading a MineColonies backup into a running colony no longer repeats old deaths, births and buildings.
  - Nothing is lost when a hundred things happen within a few seconds.
  - Raiders who cross your colony on their way to a neighbor are no longer called a raid on yours.
  - A birth no longer links to an adult with the same name.
  - Two raids on one day are counted. For other mods: `FeedEntryAdded` comes with the kind `raid.many` from the second
    raid of a day on.
- If the citizen who brought the Mayor's Book dies before they speak, a newcomer no longer says their line.
- A citizen who needs you keeps the "!" over their head while they are hungry, resting or out in bad weather. It used to
  give way to MineColonies' own icon, and now it stands above it.
- Somebody's birthday today comes first in "Coming up", marked "today", with the gifts you know they like. It used to say
  the birthday was a whole year away.
- The Citizens tab has a star only while somebody in the list has one, so you can see who it's about.

## [0.6.0] - 2026-12-27

The first public version, an open beta. Back up your world before you try it.

### Added

- **Mayor's Book.** A citizen hands it to you when you come to the colony. It shows who needs you and why, the colony's
  news, what you know about everyone, the calendar, your letters and requests. The "?" in the corner opens the help.
- **Talking.** Shift + right-click opens a talk menu. Adults have one of 17 characters, and what they say depends on how
  they are and what has happened to them.
- **Friendship.** Every citizen gets to know each player separately. Friends bandage and feed you, and now and then give
  you an effect.
- **Gifts.** Tastes depend on job and character, and everyone has one odd favorite. Two gifts a week count. There are
  tastes for things from 21 other mods, where those are installed.
- **Requests** of five kinds: check on somebody, make peace after a quarrel, take things to neighbors, bring something, or
  go on a hunt. Citizens pay in emeralds or Create: Numismatics coins, in something from their trade, or both. They
  remember what you did for them, and the friendship suffers if you promise and don't do it.
- **Lives of their own.** Citizens become friends, fall out, feel lonely and mourn their dead. A child you were friends
  with still remembers you as an adult.
- **Cohesion and mood.** When people get along, they walk and learn faster and guards have more health. The hearth on the
  Village page shows how the village feels and why.
- **Calendar** of four seasons, with a birthday for everyone and seven holidays, each with something of its own to do.
- **Letters** from close friends, sometimes with a present.
- **A gift box** you can craft and fill for any day of the year.
- **16 advancements**, without rewards.
- **For servers and modpacks:** settings for the main systems, content files and loot tables you can edit, and
  `/hearthvalley` for operators. [Technical notes](TECHNICAL.md) list them all.
- **For other mods:** events for talking, gifts, friendship, letters, holidays and requests. They may change before 1.0.
- English and Russian.
