# NeonCore

**Modular SMP toolkit for Minecraft 1.21.1 (NeoForge)** — by **Neo (Neonekpro)**.

NeonCore is an all-in-one server / single-player mod that bundles the systems most survival and PvP servers want, with deep `.toml` customization and **every feature individually toggleable** so you can mix and match. No external dependencies.

> [Download the latest release](../../releases/latest) · [Open an issue](../../issues)

## Features

| Feature | What it does |
|---|---|
| **Skulls** | Killing another player gives you a visible `[SKULL]` tab tag for a configurable time. `/skull info /give /remove /list`. |
| **Item-backed economy** | Currency is a real item (default: gold ingot). Configurable name, symbol, and display item. |
| **Pay signs** | `[Pay] / amount / player` signs that transfer money on right-click. Behave like a real vanilla button: the **sign itself briefly turns into a pressed stone button** and every adjacent door, trapdoor, fence gate or redstone lamp pulses open / lights up. Doorbell layouts (sign on the wall beside a door) are detected automatically. |
| **Chest shops** | `[Shop]` signs on chests, with a floating 3D item hologram and colored BUY/SELL price labels. Anvil-renamed items keep their custom name. "OUT OF STOCK" is shown automatically when the chest can't fulfil the trade. |
| **Customizable tab list** | 4-column grid (online players sorted by money, all-time deaths leaderboard). Multi-line header / footer with **animations** `<a:f1\|f2\|f3>`, **conditionals** `<if:bal>1000?VIP\|>` and dozens of placeholders (ping, playtime, tps, top1, lives, hearts, ...). |
| **Lives & red Life Bottles** | Per-player lives count with a heart row in the tab footer. Red Life Bottles restore hearts and lives. |
| **Lightning on death** | Harmless visual lightning bolt on every death. Toggle in config. |

## Installation

1. Install [NeoForge 21.1.228+](https://neoforged.net/) for **Minecraft 1.21.1**.
2. Drop `skullmod-1.0.0.jar` into `mods/` on **both** the client and the server.
3. Launch once — the mod auto-creates `config/skullmod/*.toml` files. Edit them, then run `/skull reload` (or just `/skull tabreload` for tab-only changes) to apply without restarting.

## Configuration

| File | Controls |
|------|----------|
| `general.toml` | Skulls, lightning, lives, messages |
| `economy.toml` | Currency item, symbol, display |
| `signs.toml`   | Pay signs, press animation, chest shops, hologram colors |
| `tab.toml`     | Tab list grid, header/footer, animations, conditionals |

## Commands

`/skullhelp` · `/skhelp` · `/help skulls` — full reference.
`/skull reload` — reapply tab suffixes + redraw all tabs.
`/skull tabreload` — lighter, tab-only redraw.

## Compatibility

- Server-side: works alone on a vanilla NeoForge dedicated server.
- Client-side: required (small client mixins hide head/ping icons on spacer rows in the tab list).
- No conflicts known with vanilla data packs or common QoL mods.

## License

[MIT](LICENSE) — do whatever you want, just keep the copyright notice.

---

Made with care by **Neo (Neonekpro)** for survival / SMP servers.
