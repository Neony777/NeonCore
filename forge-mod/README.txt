SkullMod for NeoForge — Minecraft 1.21.1
==========================================

A NeoForge port of the SkullPlugin. Marks player-killers with a skull
symbol next to their name in the tab list, shows an on-screen title,
and includes a self-contained customizable economy.

REQUIREMENTS
------------
- Minecraft 1.21.1
- NeoForge 21.1.228 (or later 21.1.x)
- Server-side mod (does NOT need to be installed on clients)

INSTALL
-------
1. Drop  skullmod-1.0.0.jar  into your server's  mods/  folder.
2. Start the server once. A config file will be created at:
       config/skullmod-common.toml
3. Edit values if desired, then save. NeoForge auto-reloads the file.

FEATURES
--------
- Killing another player adds a skull (☠) next to the victim's name in
  the tab list, shown via a vanilla scoreboard team suffix (works on
  any vanilla client — no client mod required).
- Victim sees a red title on death; killer sees a small subtitle.
- The skull is removed automatically when the marked player dies again
  (whether killed by another player, mob, or environment).
- Built-in economy:
    * Each player starts with a configurable balance.
    * Receiving a skull deducts a configurable amount (default $100).
    * Killing a player who already wears a skull rewards the killer
      with a configurable amount (default $200).
- Persistent storage: data is saved to
       <world>/serverconfig/skullmod_data.dat
  in NBT format and survives restarts.

CONFIG (config/skullmod-common.toml)
------------------------------------
[general]
removeOnDeath      — remove skull when bearer dies (any cause); default true
lightningOnDeath   — play a cosmetic lightning bolt + thunder at each player's
                     death location (visual/audio only — no damage, no fire,
                     no block or entity changes); default false

[skull]
suffix             — the symbol shown after the player name
show_title         — show on-screen title to the victim
title_text         — main title text
subtitle_text      — subtitle text
title_color        — red, gold, dark_red, etc.

[economy]
enabled            — turn the economy on/off
starting_balance   — balance for new players
skull_penalty      — money lost when receiving a skull
killer_reward      — money earned for killing a marked player
currency_symbol    — e.g. $
currency_name      — e.g. coins

COMMANDS
--------
Player:
  /balance                     show your own balance
  /pay <player> <amount>       transfer money to another player

Operator (permission level 2):
  /balance <player>            show another player's balance
  /eco add <player> <amount>
  /eco remove <player> <amount>
  /eco set <player> <amount>
  /skull give <player>         manually give the skull to a player
  /skull remove <player>       remove a player's skull
  /skull info <player>         show kill count and skull state
  /skull list                  list all players who currently have a skull
  /skull reload                refresh tab suffixes from config

LIVES SYSTEM
------------
Each player gets a limited number of lives (default: 3). Dying costs one
life, visible as a ❤❤❤ row in the tab list. Reaching 0 lives kicks the
player with a countdown message and starts a 24-hour temp-ban. When the
ban expires the player rejoins with 1 life restored.

Life Bottle — a drinkable potion item admins can dispense. Drinking it
grants the configured number of extra lives (default: +1), capped at
the configured maximum. Admins can put the bottle in an admin chest shop
so players can buy extra lives just like any other shop item.

Config (config/skullmod/lives.toml):
  [lives]
  startingLives        — lives a new player starts with (default: 3)
  maxLives             — hard cap; lives never exceed this (default: 10)
  banDurationHours     — ban length after reaching 0 lives (default: 24)
  livesRestoredAfterBan — lives after the ban expires (default: 1)
  loseOnNonPvp         — if false, only PvP deaths cost a life (default: true)

  [bottle]
  gainPerBottle  — lives gained by drinking one bottle (default: 1)
  displayName    — name shown on the item; & color codes supported
                   (default: "&c&lLife Bottle")
                   Red ❤ symbols are added automatically on each side.
  color          — potion liquid tint color name (default: red)
                   Accepts standard color names: red, light_purple, blue,
                   green, gold, white, gray, dark_gray, etc.
                   Unrecognised names fall back to red.

Player Commands:
  /lives          show your current lives + ban countdown (if applicable)

Admin Commands (permission level 2):
  /lives get <player>          view another player's lives
  /lives set <player> <n>      set exact life count
  /lives add <player> <n>      add lives
  /lives remove <player> <n>   remove lives
  /lives unban <player>        clear a lives temp-ban (online or offline player)
  /lives bottle <player> [n]   give n life bottle item(s) (default 1)
  /lives reload                re-apply tab heart suffixes from config

Putting the Life Bottle in an admin shop:
  1. Run: /lives bottle <your-name>  to get a sample bottle in your inventory.
  2. Hold it, look at a chest with a sign, run:
       /shop admin create 1 <price> 0
     (set sell-back to 0 if you don't want buyback)
  3. Players can now buy extra lives from the shop just like any other item.

Tab list placeholders (add to tab.toml infoRows or footerLines):
  {lives}       — current life count (number)
  {lives_max}   — configured max lives
  {hearts}      — colored heart glyphs, e.g. &c❤❤&8♥

FEEDBACK (config/skullmod/feedback.toml)
----------------------------------------
Tasteful particle bursts and soft sound cues for key game moments.
Everything runs server-side — no client mod or resource pack required.
All effects use vanilla sounds and particles only.

Master switch:
  [feedback]
  enabled        — false = disable all cues instantly (default: true)
  nearbyRadius   — radius in blocks within which nearby players hear sound
                   cues (default: 24.0, allowed: 1.0 – 128.0)

Per-event settings (each event has enabled / volume / particleCount):

  [feedback.shopBuy]
  enabled        — happy_villager burst at the chest + soft orb-pickup
                   sound for the buyer; quieter bell cue for the seller
                   if they are online (default: true)
  volume         — buyer confirmation sound volume (default: 0.4)
  particleCount  — number of happy_villager particles (default: 8)

  [feedback.shopSell]
  enabled        — composter particles + chime for the seller;
                   quieter bell notification for the shop owner if online
                   (default: true)
  volume         — seller confirmation sound volume (default: 0.35)
  particleCount  — number of composter particles (default: 6)

  [feedback.shopFail]
  enabled        — single low bass click played only to the player whose
                   transaction failed (no funds / out of stock / full inv).
                   Never plays on success (default: true)
  volume         — blocked-sound volume (default: 0.3)

  [feedback.skullGiven]
  enabled        — dark soul-particle ring around the newly marked player
                   + quiet ominous wither-ambient tone (default: true)
  volume         — ominous sound volume (default: 0.25)
  particleCount  — number of soul particles in the ring (default: 12)

  [feedback.skullCleared]
  enabled        — uplifting end_rod particle burst around the killer
                   + positive level-up sound, fired when a skull-bearer
                   is killed and the skull is removed (default: true)
  volume         — positive sound volume (default: 0.4)
  particleCount  — number of end_rod particles (default: 10)

  [feedback.lightning]
  enabled        — thunder-tail sound played after the cosmetic lightning
                   bolt on death. Only fires when general.toml
                   lightningOnDeath is also true (default: true)
  volume         — thunder sound volume (default: 0.5)

NOTES
-----
- The economy is built in because there is no widely-adopted economy
  framework on NeoForge 1.21.1 (no Vault equivalent yet).
- The tab suffix uses vanilla scoreboard teams, so the skull shows up on
  any unmodded client connected to the server.
- Lives bans are stored in the mod's own NBT file, independent of
  Minecraft's built-in /ban list. Admins can still use /ban separately.
- Source code is in the  forge-mod/  directory of the project.
