<div align="center">

# StaffCore

[![Minecraft](https://img.shields.io/badge/Minecraft-1.21.1%20%E2%80%93%2026.3-62B47A?style=flat-square&logo=minecraft&logoColor=white)](https://www.minecraft.net/)
[![Loaders](https://img.shields.io/badge/Loaders-Fabric%20%7C%20NeoForge-5B7FFF?style=flat-square)](https://architectury.dev/)
[![Version](https://img.shields.io/badge/Version-1.0.0-F59E0B?style=flat-square)]()
[![Side](https://img.shields.io/badge/Side-Server--Side-EF4444?style=flat-square)]()
[![License](https://img.shields.io/badge/License-MIT-10B981?style=flat-square)](https://opensource.org/licenses/MIT)

*Complete server-side staff management, PIN security, vanish & disguise, punishment systems, interactive chest GUIs, and audit logging — with zero client mod required.*

</div>

---

## Overview

- **Pure server-side architecture** — vanilla clients connect without installing any mod while receiving rich 54-slot interactive GUIs, localized messages (`en_us`, `ru_ru`, `tr_tr` auto-detected from client locale), virtual overhead `TextDisplay` tags, and packet-level TAB/equipment masking.
- **Role hierarchy with Hidden OP support** (`MODER`, `ADMIN`, `OWNER`) — unlisted OP level 4 / `staffcore.owner` players act as **Hidden OPs** with full access while appearing as regular players and staying absent from all staff rosters.
- **3-stage SHA-256 PIN authentication & onboarding cooldown** (`PinGateManager`, `PinHasher`) — locks unverified staff on join with silent invisibility until `/pin setup` or `/pin <code>` succeeds, with configurable cooldown and failed-attempt alerts.
- **Isolated duty profiles & admin anti-cheat** (`DutyManager`, `ProfileSnapshot`) — saves survival inventory, armor, ender chest, XP, vitals, and coordinates (`_survival.dat`), loads isolated admin inventory/ender chest (`_admin.dat`), and blocks item drops/transfers while `ON_DUTY` for non-Owner staff.
- **Full `/vanish` with packet-level equipment hiding** — hides player body via particle-free invisibility and intercepts `ClientboundSetEquipmentPacket` (both standalone and inside `ClientboundBundlePacket`) to send `ItemStack.EMPTY` across all 6 equipment slots to non-senior viewers.
- **Hardcore `/freeze` inspection lock** (`ManualFreezeManager`) — locks exact position & head rotation (`x, y, z, yaw, pitch`), blocks movement, jumping, actions, and inventory interaction, grants invulnerability + clears mob aggro within 32 blocks, and applies infinite hidden `Blindness` + `Slowness 255`.
- **Demorgan void dimension & Pacifist mode** (`PunishmentManager`) — dedicated `staffcore:demorgan` dimension with a 9×9 bedrock platform, 200×200 boundary guard, and TAB hiding; Pacifist mode blocks PvP and hazardous items/blocks (`TNT`, crystals, respawn anchors, fire, lava) near players with an overhead `☮` marker.
- **Admin Chat (`/aa`), Media Troll (`/mt`), IP & Alt Tracker, and daily audit logs** (`StaffChatManager`, `MediaTrollManager`, `PlayerRecordManager`, `StaffAuditManager`).

---

## Features & Commands

### Commands Reference

| Command | Alias(es) | Required Rank / Node | Description |
| :--- | :--- | :--- | :--- |
| `/setstaff <player> <MODER\|ADMIN\|OWNER>` | — | `OWNER` / OP 4 (`staffcore.owner`) | Assigns a player to a staff role (stage 0: `PENDING_PIN_SETUP`) |
| `/setstaff bypass <player>` | — | `OWNER` / OP 4 | Bypasses the onboarding cooldown immediately or pre-bypasses before PIN setup |
| `/setstaff resetpin <player>` | — | `OWNER` / OP 4 | Clears PIN hash and resets onboarding stage back to `PENDING_PIN_SETUP` |
| `/setstaff remove <player>` | — | `OWNER` / OP 4 | Revokes staff profile, exits duty/vanish, and clears admin chat state |
| `/setstaff reload` | — | `OWNER` / OP 4 | Reloads `config/staffcore.json` and refreshes TAB/disguise tags |
| `/pin setup <4-6 digits>` | — | Assigned staff (stage 0) | Configures salted SHA-256 PIN and begins onboarding cooldown |
| `/pin <code>` | — | Staff (stage 2) | Authenticates the current session and unfreezes the PIN gate |
| `/staff` | `/aduty` (`ADMIN`+) | Ready staff | Toggles `ON_DUTY` / `NO_ADMIN` (for `ADMIN` & `OWNER`; `MODER` stays on duty) |
| `/staff status` | — | `MODER`+ | Lists online listed staff with `ON_DUTY` / `NO_ADMIN` status (never lists Hidden OPs) |
| `/vanish` | `/v`, `/staff vanish` | `MODER`+ | Toggles silent invisibility and hides all 6 equipment slots from regular players |
| `/aa <message>` | `/adminchat <message>` | Staff Chat (`staffcore.staffchat`) | Sends a message to the private `[AA]` admin chat channel |
| `/aa toggle` | `/adminchat toggle` | Staff Chat | Toggles persistent Admin Chat mode (routes regular chat directly to `[AA]`) |
| `/chat a` / `/chat global` | — | Staff Chat | Switches active chat channel between Admin Chat and Global Chat |
| `/freeze <player>` / `/unfreeze <player>` | — | `MODER`+ | Toggles strict freeze lock (position/look lock, invulnerability, 32-block aggro clear, `Blindness` + `Slowness 255`) |
| `/demorgan <player> <minutes> <reason>` | — | `ADMIN`+ | Sends target to `staffcore:demorgan` with TAB hiding, command restrictions, and timed release |
| `/demorgan tp` | — | `OWNER` / OP 4 | Teleports directly to the Demorgan spawn platform `(0.5, 64, 0.5)` |
| `/undemorgan <player> [reason]` | — | `ADMIN`+ | Releases target (online or offline pending return) back to their saved return coordinates |
| `/pacifist <player> [minutes]` | — | `ADMIN`+ | Enables Pacifist mode (`0` = permanent) blocking PvP and nearby hazards with overhead `☮` |
| `/unpacifist <player>` | — | `ADMIN`+ | Removes Pacifist mode from target |
| `/stafflog <player> [limit]` | — | `ADMIN`+ (`staffcore.logs`) | Displays recent buffered audit entries (default 15, max 50) in chat |
| `/mp` | — | `MODER`+ | Opens the 54-slot **Moderator Panel** GUI |
| `/ap` | — | `ADMIN`+ | Opens the 54-slot **Admin Panel** GUI (Duty, Roster/StaffLog, Name History, Media Troll, Time/Weather, Vanish, Admin Chat) |
| `/mt` | — | `ADMIN`+ | Opens the **Media Troll** target selector and prank panel (7 harmless actions) |
| `/staffcore:ownerpanel` | `/staffcore:op` | `OWNER` / OP 4 | Opens the **Owner Panel** GUI (Staff management, Rank picker, IP & simultaneous Alt tracker, Demorgan prisoners, Themes, Reload) |

### Interactive GUI Panels & Media Troll Actions

| Panel / Action | Access | Highlights |
| :--- | :--- | :--- |
| **Moderator Panel (`/mp`)** | `MODER`+ | Online player cards (`LMB` vanish-TP, `RMB` live Inventory/EnderChest inspector, `Shift+LMB` `/freeze`, `Shift+RMB` actions), Vanish toggle, Admin Chat toggle, clean layout with empty slots (`ItemStack.EMPTY`) |
| **Admin Panel (`/ap`)** | `ADMIN`+ | All `/mp` features plus Duty toggle, 3-status Staff Roster (`ON_DUTY` / `NO_ADMIN` / `OFFLINE`), live StaffLog viewer, Nickname History directory, Time & Weather controls, Demorgan & Pacifist controls |
| **Owner Panel (`/staffcore:op`)** | `OWNER` / OP 4 | Online & offline staff manager (Reset PIN, Bypass 1h Cooldown, Rank assignment), IP & Multi-Account Tracker (highlights simultaneous online alts), Demorgan prisoner manager, 4 color themes (`DARK_RED`, `CYBER_BLUE`, `GOLD_CLASSIC`, `CUSTOM`) |
| **Media Troll (`/mt`)** | `ADMIN`+ | `Fake Creeper`, `Sky Launch`, `Ghost Diamond`, `180° Spin`, `Warden/Enderman Screamer`, `Fireworks Burst`, `Levitation (5s)` |

### Permission Nodes

| Node | Default OP Fallback | Purpose |
| :--- | :--- | :--- |
| `staffcore.owner` | `4` | Full Owner / Hidden OP privileges and `/setstaff` / Owner Panel |
| `staffcore.admin` | `3` | Admin Panel (`/ap`), Demorgan, Pacifist, Media Troll, `/aduty` |
| `staffcore.moder` | `2` | Moderator Panel (`/mp`), `/freeze`, `/vanish`, `/staff status` |
| `staffcore.logs` | `3` | Access to `/stafflog` and StaffLog GUI |
| `staffcore.staffchat` | `2` | Access to `/aa`, `/adminchat`, `/chat a`, `/chat global` |
| `staffcore.see_real_name` | `4` | Always view real staff identities, TAB names, and vanished equipment |
| `staffcore.bypass_cooldown` | `4` | Automatically skip onboarding cooldown after `/pin setup` |

---

## Installation & Build

### Requirements

- **Java**: `21+` (Minecraft `1.21.x`) / `25` (Minecraft `26.x`)
- **Required Dependencies**: `heynightlib` (`>= 1.0.0`), Architectury API (`>= 13.0.0`), Fabric API (on Fabric)
- **Client Requirement**: None (vanilla clients are fully supported)

### Building from Source

```bash
# Build StaffCore (and HeyNightLib) for Minecraft 26.2
./gradlew build -Pmc=26.2

# Build for another version profile (1.21.1, 1.21.11, 26.2, 26.3)
./gradlew :modules:staffcore:build -Pmc=1.21.1
```

Compiled release JARs are copied automatically to `releases/staffcore/`.

### Configuration & Data Paths

```text
config/
└── staffcore.json                        # Theme, language, roles/prefixes, PIN & cooldown settings, Demorgan/Pacifist rules, audited commands

world/data/staffcore/
├── staff_profiles.json                   # Assigned staff UUIDs, roles, salted PIN hashes, onboarding stage
├── player_history.json                   # Recorded player usernames & IP history for alt detection
├── demorgan.json                         # Active Demorgan sentences & pending offline return points
├── pacifists.json                        # Active Pacifist records (timed & permanent)
└── profiles/
    ├── <uuid>_survival.dat               # Saved survival inventory, armor, ender chest, XP, vitals & location
    └── <uuid>_admin.dat                  # Isolated admin ON_DUTY inventory & ender chest

logs/staff_audit/
└── YYYY-MM-DD.log                        # Daily persistent staff audit logs
```

---

## Architecture

```text
modules/staffcore/
├── common/
│   ├── build.gradle
│   └── src/
│       ├── main/
│       │   ├── java/com/hs1n/staffcore/
│       │   │   ├── StaffCore.java
│       │   │   ├── StaffEventHooks.java
│       │   │   ├── audit/{AuditCategory.java, AuditEntry.java, StaffAuditManager.java}
│       │   │   ├── auth/{ManualFreezeManager.java, PinGateManager.java}
│       │   │   ├── command/StaffCommands.java
│       │   │   ├── compat/{BlockBreakCallback.java, ResolvedIdentity.java}
│       │   │   ├── config/{ColorTheme.java, StaffCoreConfig.java, StaffGroup.java, StaffStyle.java}
│       │   │   ├── disguise/{DisguiseManager.java, RandomNameGenerator.java}
│       │   │   ├── duty/{DutyManager.java, ProfileSnapshot.java}
│       │   │   ├── gui/{GuiItemBuilder.java, StaffGuiMenu.java, StaffGuiPanels.java}
│       │   │   ├── i18n/StaffLang.java
│       │   │   ├── mixin/
│       │   │   │   ├── ClientboundPlayerInfoUpdatePacketAccessor.java
│       │   │   │   ├── DisplayInvoker.java
│       │   │   │   ├── ServerCommonPacketListenerImplMixin.java
│       │   │   │   ├── ServerGamePacketListenerImplMixin.java
│       │   │   │   └── TextDisplayInvoker.java
│       │   │   ├── punish/PunishmentManager.java
│       │   │   ├── staff/
│       │   │   │   ├── PinHasher.java
│       │   │   │   ├── PlayerRecordManager.java
│       │   │   │   ├── StaffChatManager.java
│       │   │   │   ├── StaffPermissions.java
│       │   │   │   ├── StaffProfile.java
│       │   │   │   └── StaffProfileManager.java
│       │   │   └── troll/MediaTrollManager.java
│       │   └── resources/
│       │       ├── staffcore.mixins.json
│       │       ├── assets/staffcore/lang/{en_us.json, ru_ru.json, tr_tr.json}
│       │       └── data/staffcore/dimension/demorgan.json
│       ├── mc_1_21_1/
│       │   ├── java/com/hs1n/staffcore/{compat/StaffCompat.java, mixin/PlayerListMixin.java}
│       │   └── resources/data/staffcore/dimension_type/demorgan.json
│       ├── mc_1_21_11/
│       │   ├── java/com/hs1n/staffcore/{compat/StaffCompat.java, mixin/PlayerListMixin.java}
│       │   └── resources/data/staffcore/dimension_type/demorgan.json
│       └── mc_26/
│           ├── java/com/hs1n/staffcore/{compat/StaffCompat.java, mixin/PlayerListMixin.java}
│           └── resources/data/staffcore/dimension_type/demorgan.json
├── fabric/
│   ├── build.gradle
│   └── src/main/
│       ├── java/com/hs1n/staffcore/fabric/StaffCoreFabric.java
│       └── resources/fabric.mod.json
└── neoforge/
    ├── build.gradle
    └── src/main/
        ├── java/com/hs1n/staffcore/neoforge/StaffCoreNeoForge.java
        └── resources/META-INF/neoforge.mods.toml
```

---

## License

Licensed under the **MIT License**.
