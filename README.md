# StaffCore

Server-side moderation, staff authentication, disguise, punishment, and GUI management mod (`staffcore`). Requires no client-side installation.

- **Minecraft**: `1.21.1` – `26.3` (Java `21` / `25`)
- **Loaders**: Fabric, NeoForge (Architectury)
- **Environment**: Server-side (vanilla client compatible)
- **Localization**: `en_us`, `ru_ru`, `tr_tr` (auto-detected per client locale)
- **License**: MIT

---

<p><img src="https://raw.githubusercontent.com/Heysh1n/heynight-mods/main/docs/banners/about.png" alt="About" width="260"></p>

StaffCore provides server-side staff lifecycle control, salted SHA-256 PIN verification, isolated duty inventories, packet-level vanish, ArmorStand freeze anchors, the `staffcore:demorgan` containment dimension, Pacifist PvP protection, content-creator mob disguises (`/mediapanel`), and localized 54-slot chest GUIs with real player heads via `SkinResolver`.

---

<p><img src="https://raw.githubusercontent.com/Heysh1n/heynight-mods/main/docs/banners/features.png" alt="Features" width="260"></p>

- **PIN Gate (`PinGateManager`, `PinHasher`)**: 3-stage onboarding (`PENDING_PIN_SETUP` -> `COOLDOWN_ACTIVE` -> `READY`), per-user salted iterated SHA-256 (`pinHash` and `pinSalt` marked `transient`), 60s inactivity kick, full input/chat/command lock until verified.
- **Duty Profiles & Anti-Cheat (`DutyManager`, `ProfileSnapshot`)**: Separate `_survival.dat` and `_admin.dat` snapshots validated with `PathSecurity` and NBT bounds; blocks item drops and container/entity transfers while `ON_DUTY` for non-Owner staff.
- **Packet-Level Vanish (`DisguiseManager`)**: Drops entity spawn, metadata, equipment, movement, effect, and TAB packets for viewers without vanish permission; silences sprint particles, potion swirls, and footsteps.
- **Freeze Anchor (`ManualFreezeManager`)**: Mounts target onto an invisible, invulnerable, zero-gravity marker `ArmorStand` immune to pistons, fluids, and fishing hooks; resets `fallDistance` and grants 4s `Slow Falling` on unfreeze.
- **Demorgan Dimension (`PunishmentManager`)**: Dedicated `staffcore:demorgan` void dimension with 9x9 bedrock platform, 200x200 hard border, cancelled explosions, blocked fluid/snow/mob buckets, `END_CRYSTAL`, `RESPAWN_ANCHOR`, `SpawnEggItem`, natural/unauthorized mob spawns, and teleport commands (bypass restricted to `OWNER`/Hidden OP). Guarantees cross-dimension teleport directly onto the open bedrock surface with 2 clear air blocks above (handles sleeping, riding, elytra gliding, flight, and chunk loading). Auto-rescues players below `Y < -100` via radial/downward bedrock column scanning. `/demorgan tp` saves origin and toggles return (also via `/demorgan back`).
- **Pacifist Mode (`PunishmentManager`)**: Timed or permanent PvP block preventing melee, ranged, projectile, and nearby explosive/lava hazards with overhead marker (`U+262E`).
- **Smart Nickname & Skin Disguise (`/fc`)**: Calling `/fc` without arguments rolls a random alias affecting nick and TAB only (skin unchanged). Calling `/fc <customNick> [skinSource]` resolves and applies a matching skin asynchronously via SSRF-guarded `SkinResolver` (or explicit trusted whitelist URL/username).
- **Unified Media / Troll Panel (`/mediapanel`, `/mp`, `MobDisguiseManager`, `MediaTrollManager`)**: Paged 54-slot GUI (`Page 1: Media Disguises` with 13 vanilla mobs + `Reset`, `Page 2: Troll Actions` with 7 harmless pranks and Prev/Next Page navigation). Strict hierarchy: `MEDIA` (`rank 0`, lowest role) sees and accesses **only Page 1** (`TrollPanel` button hidden and blocked); `MODER`, `ADMIN`, and `OWNER` access both pages with rank protection preventing troll actions against equal or higher ranks.
- **Automatic Bidirectional LuckPerms Integration (`LuckPermsBridge`)**: When LuckPerms is installed (soft reflection, zero hard dependency), **LuckPerms holds authoritative priority**: StaffCore reads the player's primary group and `staffcore.group.<media|moder|admin|owner>` / `staffcore.role.<...>` nodes on login and on `UserDataRecalculateEvent`. Executing `/setstaff <player> <group>` or `/setstaff remove <player>` automatically synchronizes both permission nodes and parent group back into LuckPerms so `/setstaff` and `/lp user <nick> parent set <group>` never conflict.
- **Localized Chest GUIs & Audit Logs (`StaffGuiPanels`, `StaffAuditManager`)**: Theft-proof 54-slot panels (`/mp` / `/mediapanel`, `/mt`, `/moderpanel`, `/ap`, `/staffcore:ownerpanel`) with compact chest titles, live Inventory/EnderChest inspector, Staff Roster, IP & simultaneous Alt tracker, Name History, and daily `logs/staff_audit/YYYY-MM-DD.log` files.
- **Placeholders**: Soft reflection registration for Patbox Text Placeholder API and MiniPlaceholders (`staffcore:prefix`, `display_name`, `real_name`, `fake_name`, `rank`, `duty`, `vanished`).

---

<p><img src="https://raw.githubusercontent.com/Heysh1n/heynight-mods/main/docs/banners/commands.png" alt="Commands" width="260"></p>

| Command | Aliases | Required Role | Description |
| :--- | :--- | :--- | :--- |
| `/setstaff <player> <MEDIA\|MODER\|ADMIN\|OWNER>` | — | `OWNER` | Assigns or updates role and syncs nodes + parent group to LuckPerms when installed (`MEDIA` skips PIN gate). |
| `/setstaff bypass <player>` | — | `OWNER` | Bypasses onboarding cooldown immediately or pre-bypasses before PIN setup. |
| `/setstaff remove <player>` | — | `OWNER` | Demotes to `PLAYER`, clears duty/vanish/mob disguise, archives PIN hash. |
| `/staffcore resetpin <player>` | `/setstaff resetpin <player>` | `OWNER` | Clears PIN hash/salt, exits duty, forces `/pin setup`. |
| `/staffcore reload` | `/setstaff reload` | `OWNER` | Reloads `config/staffcore.json` and refreshes TAB/tags. |
| `/pin setup <4-6 digits>` | — | Assigned staff | Configures salted PIN and starts onboarding cooldown. |
| `/pin <code>` | — | Staff (`READY`) | Verifies session PIN and lifts login freeze. |
| `/staff` | `/aduty` (`ADMIN`+) | `MODER`+ | Toggles `ON_DUTY` / `NO_ADMIN` (`MODER` remains on duty). |
| `/staff status` | — | `MODER`+ | Lists online moderation staff (excludes Hidden OPs and `MEDIA`). |
| `/vanish` | `/v`, `/staff vanish` | `MODER`+ | Toggles full packet-level vanish. |
| `/fakechange [newNick] [skinSource]` | `/fc [newNick] [skinSource]` | `MODER`+ | Random alias (nick/TAB only) or custom nick with SSRF-guarded skin lookup. |
| `/aa <msg>` / `/aa toggle` | `/adminchat`, `/chat a`, `/chat global` | `MODER`+ | Private staff chat channel and channel toggle. |
| `/freeze <player>` / `/unfreeze <player>` | — | `MODER`+ | Locks/unlocks target onto ArmorStand freeze anchor. |
| `/demorgan <player> <min> <reason>` | `/undemorgan <player> [reason]` | `ADMIN`+ | Sends to or releases from `staffcore:demorgan`. |
| `/demorgan tp` | `/demorgan back` | `OWNER` | Teleports to Demorgan saving origin; repeats or `/demorgan back` returns. |
| `/pacifist <player> [min]` | `/unpacifist <player>` | `ADMIN`+ | Enables (`0` = permanent) or removes Pacifist mode. |
| `/stafflog <player> [limit]` | — | `ADMIN`+ | Prints recent buffered audit entries (default 15, max 50). |
| `/mediapanel [reset\|troll]` | `/mp [reset\|troll]` | `MEDIA`+ (`troll`: `MODER`+) | Opens unified Media/Troll panel (Page 1: MobDisguise; Page 2: Troll Actions for `MODER`+). |
| `/mt` | — | `MODER`+ | Opens Page 2 (Troll Actions) of the unified Media/Troll panel directly. |
| `/moderpanel` | `/modpanel` | `MODER`+ | Opens Moderator Panel GUI. |
| `/ap` | — | `ADMIN`+ | Opens Admin Panel GUI. |
| `/staffcore:ownerpanel` | `/staffcore:op`, `/staffcore op` | `OWNER` | Opens Owner Panel GUI. |

---

<p><img src="https://raw.githubusercontent.com/Heysh1n/heynight-mods/main/docs/banners/permissions.png" alt="Permissions" width="260"></p>

### Role Access Matrix

| Capability | `PLAYER` | `MEDIA` (`rank 0`) | `MODER` (`rank 1`) | `ADMIN` (`rank 2`) | `OWNER` (`rank 3` / Hidden OP) |
| :--- | :---: | :---: | :---: | :---: | :---: |
| `/mediapanel`, `/mp` (Page 1: MobDisguise) | — | Allowed | Allowed | Allowed | Allowed |
| Troll Panel (Page 2 of `/mp`, `/mt`) | — | — | Allowed (lower ranks) | Allowed (lower ranks) | Allowed (all) |
| PIN Gate & Duty Mode (`/staff`) | — | — | Required (`ON_DUTY`) | Required (toggle) | Required (toggle) |
| `/vanish`, `/freeze`, `/moderpanel`, `/fc`, `/aa` | — | — | Allowed | Allowed | Allowed |
| `/ap`, `/demorgan`, `/pacifist`, `/stafflog` | — | — | — | Allowed | Allowed |
| `/setstaff`, `/staffcore:ownerpanel`, `/demorgan tp` | — | — | — | — | Allowed |
| Bypass Demorgan / Duty Anti-Cheat / Cooldown | — | — | — | — | Allowed |

### Permission Nodes & LuckPerms Priority

When LuckPerms is present, LuckPerms is the primary source of truth (`UserDataRecalculateEvent` + login check). `/setstaff` mirrors changes back to LuckPerms nodes and parent groups.

| Node | Fallback OP | Scope |
| :--- | :---: | :--- |
| `staffcore.group.media` / `staffcore.role.media` / `staffcore.media` | `5` (explicit) | `MEDIA` role (Page 1 `/mp` only; zero Troll or moderation access) |
| `staffcore.group.moder` / `staffcore.role.moder` / `staffcore.moder` | `2` | `MODER` role |
| `staffcore.group.admin` / `staffcore.role.admin` / `staffcore.admin` | `3` | `ADMIN` role |
| `staffcore.group.owner` / `staffcore.role.owner` / `staffcore.owner` | `4` | `OWNER` / Hidden OP role |
| `staffcore.command.<cmd>` | Role OP | `setstaff`, `resetpin`, `staff`, `aduty`, `vanish`, `fakechange`, `stafflog`, `staffchat`, `freeze`, `demorgan`, `demorgan.tp`, `pacifist`, `mp`, `ap`, `mt`, `mediapanel`, `ownerpanel` |
| `staffcore.bypass.<rule>` | `4` (`5` punish) | `cooldown`, `anticheat`, `demorgan`, `freeze`, `pacifist`, `punish` |
| `staffcore.see_vanished` / `staffcore.see_real_name` | `4` | View vanished/PIN-locked staff entities, TAB entries, and real identities |

---

### Configuration & Data Paths

```text
config/staffcore.json               # Theme, language, roles, PIN/cooldown, Demorgan/Pacifist, LuckPerms/TAB toggles
world/data/staffcore/
├── staff_profiles.json             # Staff UUIDs, roles, salted PIN hashes, onboarding stage
├── player_history.json             # Nickname & IP history for alt detection
├── demorgan.json                   # Active sentences & pending offline releases
├── pacifists.json                  # Active Pacifist records
└── profiles/<uuid>_{survival,admin}.dat
logs/staff_audit/YYYY-MM-DD.log     # Daily staff audit logs
```

---

<p><img src="https://raw.githubusercontent.com/Heysh1n/heynight-mods/main/docs/banners/dependencies.png" alt="Dependencies" width="260"></p>

<p>
  <a href="https://github.com/Heysh1n/HeyNightLib"><img src="https://raw.githubusercontent.com/Heysh1n/heynight-mods/main/docs/icons/HNLib.png" alt="HeyNightLib" width="64" height="64"></a>
</p>

- **Required**: [HeyNightLib](https://github.com/Heysh1n/HeyNightLib) (`>= 1.0.0`)
- **Required**: [Architectury API](https://github.com/architectury/architectury-api) (`>= 13.0.0`)
- **Required (Fabric only)**: [Fabric API](https://github.com/FabricMC/fabric)
- **Optional (Soft Reflection)**: LuckPerms, Patbox Text Placeholder API, MiniPlaceholders

---

<p><img src="https://raw.githubusercontent.com/Heysh1n/heynight-mods/main/docs/banners/architecture.png" alt="Architecture" width="260"></p>

```text
modules/staffcore/
├── common/src/
│   ├── main/java/com/hs1n/staffcore/
│   │   ├── audit/{AuditCategory, AuditEntry, StaffAuditManager}.java
│   │   ├── auth/{ManualFreezeManager, PinGateManager}.java
│   │   ├── command/StaffCommands.java
│   │   ├── compat/{BlockBreakCallback, BlockClickCallback, LuckPermsBridge, ResolvedIdentity, StaffPlaceholders}.java
│   │   ├── config/{ColorTheme, StaffCoreConfig, StaffGroup, StaffStyle}.java
│   │   ├── disguise/{DisguiseManager, MobDisguiseManager, RandomNameGenerator}.java
│   │   ├── duty/{DutyManager, ProfileSnapshot}.java
│   │   ├── gui/{GuiItemBuilder, StaffGuiMenu, StaffGuiPanels}.java
│   │   ├── i18n/StaffLang.java
│   │   ├── mixin/*
│   │   ├── punish/PunishmentManager.java
│   │   ├── staff/{PinHasher, PlayerRecordManager, StaffChatManager, StaffPermissions, StaffProfile, StaffProfileManager}.java
│   │   └── troll/MediaTrollManager.java
│   ├── mc_1_21_1/java/com/hs1n/staffcore/{compat/StaffCompat, mixin/PlayerListMixin, mixin/ServerCommonPacketListenerImplMixin, mixin/ServerLevelExplosionMixin}.java
│   ├── mc_1_21_11/java/com/hs1n/staffcore/{compat/StaffCompat, mixin/PlayerListMixin, mixin/ServerCommonPacketListenerImplMixin, mixin/ServerLevelExplosionMixin}.java
│   └── mc_26/java/com/hs1n/staffcore/{compat/StaffCompat, mixin/PlayerListMixin, mixin/ServerCommonPacketListenerImplMixin, mixin/ServerLevelExplosionMixin}.java
├── fabric/
└── neoforge/
```
