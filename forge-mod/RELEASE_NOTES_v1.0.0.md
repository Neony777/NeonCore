# NeonCore — v1.0.0

**Minecraft 1.21.1 · NeoForge 21.1.228+ · side = BOTH (install on both client and server)**
**Author:** Neo (Neonekpro)

A drop-in all-in-one SMP mod that adds the systems most survival/PvP servers want, with deep `.toml` customization for every feature. No external dependencies. Works on a vanilla NeoForge dedicated server and in single-player.

---

## Installation

1. Install [NeoForge 21.1.228+](https://neoforged.net/) for Minecraft **1.21.1**.
2. Drop `skullmod-1.0.0.jar` into your `mods/` folder on **both** the client and the server.
3. Launch once — the mod auto-creates `config/skullmod/*.toml` files. Edit them and run `/skull reload` (or just `/skull tabreload` for tab-only changes) to apply without restarting.

---

## Features

### Skulls (visible kill punishment)
- Killing another player gives you a `[SKULL]` tab tag for a configurable time.
- Skull expires automatically; `/skull info <player>` shows time left.
- `/skull give`, `/skull remove`, `/skull list` — admin tools.

### Item-backed Economy
- Currency is a configurable item (default: gold ingot). No virtual money — your balance is the items in your inventory + your bank.
- Configurable currency name, symbol, and display item.

### Pay Signs
- Place a sign with `[Pay]` on the first line, an amount on the second, and a player name on the third — right-clicking it transfers the amount.
- **Acts like a vanilla button**: every adjacent door, trapdoor, fence gate, and redstone lamp opens / lights up briefly and closes back automatically. No redstone-block placement, nothing destroyed.
- Doorbell layout supported: place the sign on the wall directly beside the door (8-direction × 3-Y-level scan covers diagonals and 2-tall doors).
- Owner-self-clicks fire the pulse for free with no transfer.

### Chest Shops
- Place a sign on top of a chest with `[Shop]` header and BUY/SELL prices to create a per-stack shop.
- Floating 3D item hologram above the chest, plus colored `BUY` / `SELL` price labels (BUY label is **orange** by default for visibility against the green price text).
- Hologram lines: owner (gold, top), enchantments (aqua), item name (white), prices, then the floating item — all configurable.
- "OUT OF STOCK" auto-shown when the chest can't fulfil the trade.
- Anvil-renamed items keep their custom name.

### Customizable Tab List (TAB-plugin-style)
- 4-column grid: online players sorted by money (left) + all-time deaths leaderboard (right).
- Multi-line header & footer with placeholders.
- **Animations**: `<a:frame1|frame2|frame3>` cycles through frames at a configurable interval.
- **Conditional placeholders**: `<if:COND?THEN|ELSE>` — conditions include `op`, `notop`, `world=<id>`, and numeric comparisons on `bal`, `kills`, `deaths`, `lives`, `online`, `perm` (e.g. `bal>1000`, `perm>=2`).
- **Placeholders**: `{player} {online} {max} {balance} {balance_formatted} {symbol} {currency} {tps} {server_mspt} {motd} {kills} {deaths} {kdr} {world} {time} {date} {day} {rank} {ping} {playtime} {lives} {lives_max} {hearts} {top1_money_name} {top1_money_amount} {top1_deaths_name} {top1_deaths_count}` and color codes `&0..&f &k &l &m &n &o &r`.
- `/skull tabreload` force-redraws every player's tab after a config edit — no restart needed.
- Real players are unlisted from the vanilla list to avoid duplicate rows; their skin faces still appear in the leaderboard rows.

### Lives System & Red Life Bottles
- Each player has a configurable max lives count (heart row in tab footer).
- Red Life Bottles restore hearts and lives; consume animation + sound.

### Lightning on Death
- Harmless visual lightning bolt strikes a player when they die. Toggle in `general.toml`.

### Help & Reload Commands
- `/skullhelp`, `/skhelp`, `/help skulls` — full command reference.
- `/skull reload` — re-apply tab suffixes + redraw every player's tab from current config.
- `/skull tabreload` — lighter, tab-only redraw.

---

## Configuration files (`config/skullmod/`)

| File | Controls |
|------|----------|
| `general.toml`   | Skulls, lightning, lives system, messages |
| `economy.toml`   | Currency item, symbol, name, display |
| `signs.toml`     | Pay signs (button pulse length, header) and chest shop hologram colors |
| `tab.toml`       | Tab list layout, header/footer, animations, conditionals, refresh rate |

NeoForge auto-reloads these files when you edit them on disk. Run `/skull reload` to apply visual changes immediately.

---

## Compatibility

- Server-side: works alone on a vanilla NeoForge dedicated server.
- Client-side: required (uses small client mixins to hide head/ping icons on spacer rows in the tab list).
- No conflicts known with vanilla data packs or common QoL mods.

---

## Credits

Created by **Neo (Neonekpro)** for survival/SMP servers.
