HellnahCore [![Version](https://img.shields.io/badge/version-1.0-ff2a2a)](https://github.com)
[![Paper](https://img.shields.io/badge/Paper-26.3%20(%23277)-344ceb)](https://papermc.io/downloads/paper)
[![Java](https://img.shields.io/badge/Java-25-orange)](https://adoptium.net/)
[![PacketEvents](https://img.shields.io/badge/PacketEvents-2.15.1-00b894)](https://github.com/retrooper/packetevents)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)
[![Discord](https://img.shields.io/badge/Discord-Join%20Server-5865F2?logo=discord&logoColor=ffffff)](https://discord.gg/PMvhgpTQxe)
===========

A modular, high-performance Minecraft Survival core plugin engineered natively for **Paper 26.3+ (Java 25)**. HellnahCore unifies essential commands, Paper Native Dialog UI (Java) & Cumulus 7+1 Forms (Bedrock), a standalone multi-currency Vault economy, a modular shop with PacketEvents live worth lore and additive boost stacking, timed/unlimited flight, anti-cheat redeem codes, and live in-game/console configuration editing.

**Support and Community:**
- Join our [Discord Server](https://discord.gg/PMvhgpTQxe)
- Website: [hellnah.id](https://hellnah.id/)

Features
------
* **Zero Chest GUIs (Dual-Platform UI):** Uses Paper Native Dialog API on Java Edition and Cumulus 7+1 compliant Forms on Bedrock Edition (Floodgate / Geyser) across `/home`, `/warp`, `/rtp`, `/shop`, `/kit`, `/redeem`, `/update`, `/leaderboard`, and `/language`.
* **Built-in 2-Language System:** Supports Bahasa Indonesia (`id_ID`) and English (`en_US`) via `/language` (`/bahasa`, `/lang`) with automatic client locale detection and first-join prompt.
* **Standalone Multi-Currency Economy & Vault Provider:** Unlimited custom currencies (`money`, `shards`, `coins`, etc.) defined in `currencies.yml` with automatic Vault registration, `/bal`, `/pay`, `/eco`, and 3-category `/leaderboard` (`Top Money`, `Top Kills`, `Top Deaths`).
* **Modular Survival Shop, Live Worth Lore & Additive Boosts:** Category-based catalog (`shops/*.yml`), `/shop`, `/sellhand`, `/sell all` with custom-item protection, client-side PacketEvents `2.15.1` live worth lore (`/worth toggle`), and additive Server + Personal Shop Boost stacking (`Effective = 1.0 + (ServerMult - 1.0) + (PlayerMult - 1.0)`).
* **Survival Essentials & Utilities:**
  * Teleportation: `/tpa`, `/tpahere`, `/tpaccept`, `/tpdeny`, `/tptoggle`, `/spawn`, `/setspawn`, death-only `/back`, and 3-world `/rtp` (Overworld unlocked; Nether & The End locked until unlocked globally or per-player via `/hellnah rtp`).
  * Messaging & Announcements: `/msg`, `/r`, `/msgtoggle`, `/socialspy`, `/sc`, `/broadcast`, `/broadcasttitle`, and live in-game/console `/autobc` (`/hellnah autobroadcast`).
  * Visuals & HUD: Toggleable persisted `/scoreboard` (`/sb`), unified `tab-nametag.yml`, and customizable `chat.yml` editable live via `/hellnah chat|tab|nametag|setprefix`.
  * Timed & Unlimited `/fly`: Fly Time drains **only** while flight is toggled ON (paused when OFF, offline, or entering restricted worlds). Overworld is unrestricted; Nether & The End require `hellnah.fly.world.<target>` or `/hellnah fly allowworld`.
  * Anti-Cheat `/redeem`: Dialog & instant code redemption with atomic claim locks, 1x UUID cap, per-IP anti-alt limits, brute-force cooldown/lockout, playtime gates, flexible expiry dates, and multi-command console rewards.
  * Quality of Life & Security: Combat Tag & `/pvp`, Join/Leave default + 4 templates, `/sit`/`/lay`/`/crawl`, offline `/mail`, `/kit`, Smart `/clearlag`, `/update` (`/changelog` + live `/hellnah changelog`), `/gm`, `/speed`, `/feed`, `/heal`, `/afk`, `/craft`, `/ec`, `/vanish`, `/seen`, Overworld+Nether Anti-Xray `/orecheck`/`/oretoggle`, and whitelist-based `command-protection.yml`.

How To (Server Admins)
------
### Requirements
* **Server:** Paper `26.3` (Build `#277` or newer)
* **Runtime:** Java `25`
* **Optional Soft Dependencies:** `LuckPerms`, `Vault`, `PlaceholderAPI`, `packetevents` (`2.15.1`), `floodgate`, `Geyser (Velocity/Spigot)`

### Installation
1. Download `HellnahCore-1.0.jar` from Releases (or compile from source).
2. Drop the jar into your server's `plugins/` folder.
3. Start the server once to generate all modular YAML files and the default SQLite database (`plugins/HellnahCore/hellnahcore.db`).
4. Configure `server-id` in `config.yml` if running LuckPerms across multiple servers, or switch `database.type` to `MYSQL` for network sync.
5. Apply live edits anytime with `/hellnah reload`.

### Modular Configuration Structure
`config.yml` strictly stores server mechanics and behavior. All visual, catalog, and messaging data is isolated in dedicated files:

| File | Purpose |
| :--- | :--- |
| `config.yml` | Core server mechanics (DB, TPA warmup, home quotas, combat, fly, clearlag, redeem limits) |
| `command-protection.yml` | Strict command whitelist, tab-complete hiding, and namespaced command blocking |
| `chat.yml` | Public chat format, hover tooltips, and per-group chat prefixes/suffixes |
| `tab-nametag.yml` | Unified Tablist header/footer, TAB entry format, and overhead nametag sorting |
| `scoreboard.yml` | Personal toggleable sidebar scoreboard layout and refresh rate |
| `autobroadcast.yml` | Scheduled auto-broadcast entries (live editable via `/autobc`) |
| `warps.yml` / `spawn.yml` | Server warps (`/hellnah createwarp`) and spawn coordinates |
| `currencies.yml` | Multi-currency definitions and Vault primary currency settings |
| `shop.yml` & `shops/*.yml` | Shop behavior, PacketEvents worth lore format, and modular category catalogs |
| `shop_boosts.yml` | Scheduled and instant server shop sell boost events |
| `rtp.yml` | 3-world RTP radius, safety bounds, and global Nether/End lock flags |
| `join-leave.yml` | Default join/leave messages plus 4 customizable rank templates |
| `kits.yml` | Survival kit definitions and cooldowns |
| `changelog.yml` | Native `/update` dialog entries (live editable via `/hellnah changelog`) |
| `languages/id_ID.yml`, `en_US.yml` | Full Bahasa Indonesia and English localization bundles |

### Essential Admin Commands (`/hellnah` / `/hn`)
All `/hellnah` administrative commands work from both **In-Game (`group.admin`+)** and **Server Console**:
* `/hellnah createwarp <name> <icon> <"button text"> <tooltip...>` | `delwarp` | `listwarps`
* `/hellnah autobroadcast <add|edit|addline|setline|delline|remove|list|interval|toggle|send>`
* `/hellnah chat|tab|nametag|setprefix ...`
* `/hellnah currency <create|delete|list|info>` | `/hellnah eco <give|take|set|reset>`
* `/hellnah shopboost <give|clear|check|start|create|stop|toggle|delete|list|setcap>`
* `/hellnah rtp <unlock|lock> <nether|end> <player|all>` | `status [player]`
* `/hellnah fly <give|take|set|unlimited|allowworld|denyworld|check> <player> [value]`
* `/hellnah homelimit <give|take|set|check> <player> [amount]`
* `/hellnah kit <create|delete|give|list>`
* `/hellnah changelog <setversion|settitle|add|edit|remove|list|toggle>`
* `/hellnah redeem <create|addcmd|removecmd|setexpiry|setmax|setip|setplaytime|toggle|info|list|delete>`
* `/hellnah reload`

How To (Plugin Developers & API)
------
HellnahCore exposes clean manager APIs, a standard Vault `Economy` service provider, and a built-in PlaceholderAPI expansion (`%hellnah_*%`).

### Dependency Setup
Add `HellnahCore` to your plugin's `plugin.yml` (`depend` or `softdepend: [HellnahCore]`) and compile against the local or repository artifact:

#### Gradle (Kotlin DSL)
```kotlin
dependencies {
    compileOnly("io.papermc.paper:paper-api:26.3.build.277-stable")
    compileOnly(files("libs/HellnahCore-1.0.jar"))
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}
```

#### Maven
```xml
<dependency>
    <groupId>com.harukiyu</groupId>
    <artifactId>HellnahCore</artifactId>
    <version>1.0</version>
    <scope>provided</scope>
</dependency>
```

### Java API Usage Examples
```java
HellnahCore core = (HellnahCore) Bukkit.getPluginManager().getPlugin("HellnahCore");
if (core != null) {
    /* Multi-currency balance operations */
    double shards = core.getEconomyManager().getBalance(player.getUniqueId(), "shards");
    core.getEconomyManager().deposit(player.getUniqueId(), player.getName(), "shards", 50.0);

    /* Additive Shop Boost inspection & granting */
    double effectiveBoost = core.getShopBoostManager().getEffectiveMultiplier(player.getUniqueId(), "mining");
    core.getShopBoostManager().givePlayerBoost(player.getUniqueId(), 1.5, 3600L, "all");

    /* Standardized Hellnah chat dispatch */
    core.getMessageService().sendStatus(player, MessageStatus.SUCCESS,
            "Reward claimed: " + MessageService.hl(MessageStatus.SUCCESS, "50 Shards"));
}
```

### Vault Integration
Any third-party plugin using the standard Vault `net.milkbowl.vault.economy.Economy` API automatically interacts with HellnahCore's primary currency (`vault-primary: true` in `currencies.yml`).

### PlaceholderAPI Reference (`%hellnah_*%`)

| Placeholder | Description |
| :--- | :--- |
| `%hellnah_rank%` | Player's resolved primary LuckPerms group name |
| `%hellnah_language%` / `%hellnah_language_name%` | Active language code (`id_ID`/`en_US`) or display name |
| `%hellnah_balance%` / `%hellnah_balance_formatted%` | Primary currency balance (raw or formatted) |
| `%hellnah_balance_<id>%` / `%hellnah_balance_formatted_<id>%` | Specific custom currency balance (e.g. `shards`, `coins`) |
| `%hellnah_homes_count%` / `%hellnah_homes_max%` | Current saved homes and total home slot quota |
| `%hellnah_homes_base%` / `%hellnah_homes_extra%` | Base rank home quota and dynamic `/homelimit` bonus slots |
| `%hellnah_warps_count%` | Total registered server warps |
| `%hellnah_boost_server%` / `%hellnah_boost_player%` | Active Server and Personal shop sell multipliers |
| `%hellnah_boost_total%` / `%hellnah_boost_player_time%` | Combined additive sell multiplier and remaining personal time |
| `%hellnah_fly_active%` / `%hellnah_fly_unlimited%` | Active flight toggle state and unlimited status |
| `%hellnah_fly_time%` / `%hellnah_fly_time_seconds%` | Remaining timed Fly balance (formatted or raw seconds) |
| `%hellnah_rtp_nether_unlocked%` / `%hellnah_rtp_end_unlocked%` | Whether Nether or The End RTP is unlocked for the player |
| `%hellnah_combat_tagged%` / `%hellnah_combat_time%` | Combat tag state and remaining countdown seconds |
| `%hellnah_pvp_enabled%` / `%hellnah_scoreboard_enabled%` | Personal `/pvp` and `/scoreboard` toggle states |
| `%hellnah_tpa_enabled%` / `%hellnah_msg_enabled%` / `%hellnah_worth_enabled%` | Personal TPA, MSG, and live Worth Lore toggle states |
| `%hellnah_afk%` / `%hellnah_vanished%` / `%hellnah_mail_unread%` | AFK status, staff vanish state, and unread mail count |

How To (Compiling Jar From Source)
------
To compile HellnahCore from source, you need **JDK 25** (or JDK 21+ with Gradle toolchain auto-provisioning) and an internet connection.

Clone this repository and run the Gradle wrapper from your terminal:

#### Linux / macOS
```bash
./gradlew clean build
```

#### Windows (PowerShell)
```powershell
.\gradlew.bat clean build
```

The shaded plugin jar will be generated at `build/libs/HellnahCore-1.0.jar`.
To run only the automated compliance and regression test suite (`ComplianceAuditTest`), execute:
```bash
./gradlew test
```

How To (Pull Request)
------
See [Contributing](CONTRIBUTING.md).

License
------
HellnahCore is licensed under the **GNU General Public License v3.0**. See [LICENSE](LICENSE) for the full license text.

Support & Discord
------
Need help setting up HellnahCore, reporting a bug, or suggesting a new Survival feature?
Join our community on Discord:

[![Join Hellnah Discord](https://img.shields.io/badge/Discord-Join%20Hellnah%20Community-5865F2?style=for-the-badge&logo=discord&logoColor=ffffff)](https://discord.gg/PMvhgpTQxe)
