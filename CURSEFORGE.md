# StaffCore

Server-side moderation, PIN authentication, vanish/disguise, Demorgan dimension, MobDisguise, and interactive chest GUI suite (`staffcore`, Fabric & NeoForge, `1.21.1` – `26.3`, vanilla client compatible, `en_us` / `ru_ru` / `tr_tr`).

---

<p><img src="https://raw.githubusercontent.com/Heysh1n/heynight-mods/main/docs/banners/about.png" alt="About" width="260"></p>

StaffCore runs entirely server-side without requiring client installation. It manages staff authentication via salted SHA-256 PINs, isolated survival/admin duty inventories, packet-level vanish, ArmorStand freeze anchors, the `staffcore:demorgan` punishment dimension, Pacifist PvP protection, content-creator mob disguises (`/mediapanel`), and localized 54-slot chest panels with player skins resolved asynchronously through `SkinResolver`.

---

<p><img src="https://raw.githubusercontent.com/Heysh1n/heynight-mods/main/docs/banners/features.png" alt="Features" width="260"></p>

- **PIN Gate**: 3-stage onboarding (`PENDING_PIN_SETUP` -> `COOLDOWN_ACTIVE` -> `READY`), per-user salted SHA-256 (`transient` credentials), 60s timeout kick, full action/chat/command freeze until verified.
- **Duty Profiles & Anti-Cheat**: Isolated `_survival.dat` and `_admin.dat` snapshots protected by `PathSecurity`; blocks item drops and transfers while `ON_DUTY` for non-Owner staff.
- **Packet-Level Vanish**: Drops entity spawn, metadata, equipment, movement, effect, and TAB packets for unauthorized viewers; silences sprint particles, potion swirls, and footsteps.
- **Freeze Anchor**: Pins target to an invisible, invulnerable, zero-gravity marker `ArmorStand` immune to pistons, fluids, and fishing hooks; grants 4s `Slow Falling` upon unfreeze.
- **Demorgan Dimension (`staffcore:demorgan`)**: 9x9 bedrock platform, 200x200 hard border, cancelled explosions, blocked fluid/snow/mob buckets, `END_CRYSTAL`, `RESPAWN_ANCHOR`, `SpawnEggItem`, natural/unauthorized mob spawns, and teleport commands (bypass: `OWNER`/Hidden OP). Guarantees cross-dimension teleport directly onto the open bedrock surface with 2 clear air blocks above. Auto-rescues players below `Y < -100` via smart bedrock-column scan. `/demorgan tp` saves origin and toggles return (`/demorgan back`).
- **Pacifist Mode**: Timed or permanent PvP and nearby hazard block with overhead indicator (`U+262E`).
- **Smart `/fakechange` (`/fc`)**: No-argument `/fc` assigns a random alias changing nick/TAB only without altering skin; `/fc <customNick> [skinSource]` resolves and applies a matching skin via SSRF-guarded `SkinResolver` or whitelisted URL/username.
- **Unified Media / Troll Panel (`/mediapanel`, `/mp`)**: Paged 54-slot GUI (`Page 1: Media Disguises` with 13 vanilla mobs + `Reset`; `Page 2: Troll Actions` with 7 pranks and Prev/Next Page navigation). `MEDIA` (`rank 0`, lowest role) accesses **only Page 1**; `MODER`, `ADMIN`, and `OWNER` access both pages with rank protection against trolling equal/higher ranks.
- **Automatic Bidirectional LuckPerms Sync**: When LuckPerms is installed (zero hard dependency), LuckPerms holds priority — StaffCore reads primary group and `staffcore.group.<media|moder|admin|owner>` / `staffcore.role.*` nodes on join and `UserDataRecalculateEvent`, and `/setstaff` syncs nodes + parent group back to LuckPerms.
- **Localized Chest GUIs & Audit Logs**: 54-slot panels (`/mp` / `/mediapanel`, `/mt`, `/moderpanel`, `/ap`, `/staffcore:ownerpanel`) with compact chest titles, live Inventory/EnderChest inspector, Staff Roster, IP & simultaneous Alt tracker, Name History, and daily `logs/staff_audit/YYYY-MM-DD.log` files.

---

<p><img src="https://raw.githubusercontent.com/Heysh1n/heynight-mods/main/docs/banners/commands.png" alt="Commands" width="260"></p>

| Command | Aliases | Required Role | Description |
| :--- | :--- | :--- | :--- |
| `/setstaff <player> <MEDIA\|MODER\|ADMIN\|OWNER>` | — | `OWNER` | Assigns or updates role (`MEDIA` skips PIN gate; moderation roles preserve PIN). |
| `/setstaff bypass <player>` | — | `OWNER` | Bypasses onboarding cooldown. |
| `/setstaff remove <player>` | — | `OWNER` | Demotes to `PLAYER` and clears active sessions/disguises. |
| `/staffcore resetpin <player>` | `/setstaff resetpin <player>` | `OWNER` | Resets PIN hash/salt and requires `/pin setup`. |
| `/staffcore reload` | `/setstaff reload` | `OWNER` | Reloads `config/staffcore.json` and refreshes TAB/tags. |
| `/pin setup <4-6 digits>` / `/pin <code>` | — | Staff | Sets up or verifies session PIN. |
| `/staff` / `/aduty` | `/staff status` | `MODER`+ | Toggles duty (`ADMIN`+) or lists online moderation staff. |
| `/vanish` | `/v`, `/staff vanish` | `MODER`+ | Toggles packet-level vanish. |
| `/fakechange [newNick] [skinSource]` | `/fc [newNick] [skinSource]` | `MODER`+ | Random nick (skin untouched) or custom nick + skin lookup. |
| `/aa <msg>` / `/aa toggle` | `/adminchat`, `/chat a`, `/chat global` | `MODER`+ | Private staff chat channel. |
| `/freeze <player>` / `/unfreeze <player>` | — | `MODER`+ | Toggles ArmorStand freeze lock. |
| `/demorgan <player> <min> <reason>` | `/undemorgan <player> [reason]` | `ADMIN`+ | Sends to or releases from `staffcore:demorgan`. |
| `/demorgan tp` | `/demorgan back` | `OWNER` | Teleports to Demorgan saving origin; repeat or `back` returns. |
| `/pacifist <player> [min]` | `/unpacifist <player>` | `ADMIN`+ | Toggles Pacifist mode (`0` = permanent). |
| `/stafflog <player> [limit]` | — | `ADMIN`+ | Prints recent audit log entries (max 50). |
| `/mediapanel [reset\|troll]` | `/mp [reset\|troll]` | `MEDIA`+ (`troll`: `MODER`+) | Opens unified Media/Troll GUI (Page 1: MobDisguise; Page 2: Troll Actions for `MODER`+). |
| `/mt`, `/moderpanel`, `/ap`, `/staffcore:ownerpanel` | `/modpanel`, `/staffcore:op` | Role-gated | Opens Troll Panel (Page 2), Moderator, Admin, or Owner chest GUI. |

---

<p><img src="https://raw.githubusercontent.com/Heysh1n/heynight-mods/main/docs/banners/permissions.png" alt="Permissions" width="260"></p>

| Capability | `PLAYER` | `MEDIA` (`rank 0`) | `MODER` (`rank 1`) | `ADMIN` (`rank 2`) | `OWNER` (`rank 3` / Hidden OP) |
| :--- | :---: | :---: | :---: | :---: | :---: |
| `/mediapanel`, `/mp` (Page 1: MobDisguise) | — | Allowed | Allowed | Allowed | Allowed |
| Troll Panel (Page 2 of `/mp`, `/mt`) | — | — | Allowed (lower ranks) | Allowed (lower ranks) | Allowed (all) |
| PIN Gate & Duty Mode (`/staff`) | — | — | Required | Required | Required |
| `/vanish`, `/freeze`, `/moderpanel`, `/fc`, `/aa` | — | — | Allowed | Allowed | Allowed |
| `/ap`, `/demorgan`, `/pacifist`, `/stafflog` | — | — | — | Allowed | Allowed |
| `/setstaff`, `/staffcore:ownerpanel`, `/demorgan tp` | — | — | — | — | Allowed |
| Bypass Demorgan / Anti-Cheat / Cooldown | — | — | — | — | Allowed |

Granular nodes (LuckPerms has priority when installed): `staffcore.group.{media,moder,admin,owner}`, `staffcore.role.{media,moder,admin,owner}`, `staffcore.command.<cmd>`, `staffcore.bypass.{cooldown,anticheat,demorgan,freeze,pacifist,punish}`, `staffcore.see_vanished`, `staffcore.see_real_name`.

---

### Configuration

- `config/staffcore.json` — theme (`DARK_RED`, `CYBER_BLUE`, `GOLD_CLASSIC`, `CUSTOM`), `defaultLanguage`, per-role prefix/color/disguise, PIN/cooldown timers, Demorgan border/TAB mode, Pacifist radius/symbol, LuckPerms & external TAB/chat toggles.
- `world/data/staffcore/` — `staff_profiles.json`, `player_history.json`, `demorgan.json`, `pacifists.json`, `profiles/<uuid>_{survival,admin}.dat`.
- `logs/staff_audit/YYYY-MM-DD.log` — daily persistent audit log.

---

<p><img src="https://raw.githubusercontent.com/Heysh1n/heynight-mods/main/docs/banners/dependencies.png" alt="Dependencies" width="260"></p>

<p>
  <a href="https://www.curseforge.com/minecraft/mc-mods/heynightlib"><img src="https://raw.githubusercontent.com/Heysh1n/heynight-mods/main/docs/icons/HNLib.png" alt="HeyNightLib" width="64" height="64"></a>
</p>

- **Required**: [HeyNightLib](https://www.curseforge.com/minecraft/mc-mods/heynightlib) (`>= 1.0.0`)
- **Required**: [Architectury API](https://www.curseforge.com/minecraft/mc-mods/architectury-api) (`>= 13.0.0`)
- **Required (Fabric only)**: [Fabric API](https://www.curseforge.com/minecraft/mc-mods/fabric-api)
- **Optional**: [LuckPerms](https://www.curseforge.com/minecraft/mc-mods/luckperms), Patbox Text Placeholder API, MiniPlaceholders
