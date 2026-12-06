<div align="center">
  <img src="https://i.imgur.com/FoGYdpr.png" alt="NightStaff" width="128" />
  <h1>NightStaff</h1>
  <p>Server-side moderation, staff duty, and isolation suite (<code>nightstaff</code>) for Fabric and NeoForge.</p>
  <p>
    <img src="https://img.shields.io/badge/Minecraft-1.21.1--26.3-blueviolet" alt="Minecraft" />
    <img src="https://img.shields.io/badge/Loaders-Fabric%20%7C%20NeoForge-ff4081" alt="Loaders" />
    <img src="https://img.shields.io/badge/Java-21%20%7C%2025-orange" alt="Java" />
  </p>
</div>

---

<p><img src="https://i.imgur.com/a95OeMy.png" alt="About"></p>

**NightStaff** provides role-based server administration with PIN-protected staff authentication, duty mode separation, a dedicated isolation dimension (`nightstaff:demorgan`), vanished inspection tools, and paged GUI panels.

---

<p><img src="https://i.imgur.com/hUmgCjE.png" alt="Features"></p>

- **PIN Gate & Staff Duty:** Forces staff accounts to authenticate via `/pin` on join before unlocking moderation commands and switching into `/duty` mode.
- **Demorgan Isolation (`nightstaff:demorgan`):** Teleports punished players to a locked bedrock platform with strict block, fluid, crystal, spawn-egg, and void-fall (`Y < -100`) protection.
- **Role Hierarchy & LuckPerms Sync:** Supports `MEDIA`, `MODER`, `ADMIN`, and `OWNER` roles with automatic synchronization via LuckPerms or `/setstaff`.
- **Paged Media & Troll Panels (`/mediapanel`, `/mp`):** Allows `MEDIA` and higher roles to switch into mob disguises (`MobDisguise`), while `MODER+` roles unlock the second page for staff troll actions.
- **Smart Nickname & Skin Disguise (`/fc`):** Randomizes display names in TAB or resolves custom skins via `SkinResolver` with SSRF protection.
- **Moderation & Audit:** Includes `/vanish`, `/freeze`, `/invsee`, `/sc` (staff chat), `/report`, and structured audit logging.

---

<p><img src="https://i.imgur.com/piXKIQv.png" alt="Commands"></p>

| Command | Alias | Minimum Role | Description |
| :--- | :--- | :--- | :--- |
| `/mediapanel` | `/mp` | `MEDIA` | Open mob disguise panel (`MODER+` also accesses the Troll page). |
| `/duty` | — | `MODER` | Toggle active staff duty mode and inventory state. |
| `/vanish` | `/v` | `MODER` | Toggle server-side invisibility from non-staff players. |
| `/freeze <player>` | — | `MODER` | Lock player movement and interactions during checks. |
| `/demorgan <player> <time> <reason>` | — | `MODER` | Send a player to the Demorgan isolation dimension (`/demorgan tp` to inspect/return). |
| `/fakechange [nick] [skin]` | `/fc` | `MODER` | Change TAB display name and optional skin. |
| `/setstaff <player> <role>` | — | `OWNER` | Assign staff role and sync with LuckPerms if installed. |

---

<p><img src="https://i.imgur.com/Z6dUxRR.png" alt="Permissions"></p>

| Role / Node | Hierarchy Level | Description |
| :--- | :--- | :--- |
| `PLAYER` (`nightstaff.player`) | `0` (Default) | Standard player access (`/report`). |
| `MEDIA` (`nightstaff.group.media`) | `0` (Isolated) | Access to `/mediapanel` (`/mp`) mob disguises only; zero moderation permissions. |
| `MODER` (`nightstaff.group.moder`) | `1` | Access to `/duty`, `/vanish`, `/freeze`, `/invsee`, `/demorgan`, `/fc`, `/sc`, and full Media/Troll panel. |
| `ADMIN` (`nightstaff.group.admin`) | `2` | Extended moderation controls, admin panel, and punishment management. |
| `OWNER` (`nightstaff.group.owner`) | `3` (`OP 4`) | Full access including `/setstaff` and bypass protections. |

---

<p><img src="https://i.imgur.com/O3GSUy9.png" alt="Dependencies"></p>

<p>
  <a href="https://modrinth.com/mod/heynightlib"><img src="https://i.imgur.com/PE97aWD.png" alt="HeyNightLib" width="96" height="96"></a>
</p>

- **HeyNightLib** (`>= 1.0.0`) — [Modrinth](https://modrinth.com/mod/heynightlib) (Required)
- **Architectury API** (`>= 13.0.0`) — [Modrinth](https://modrinth.com/mod/architectury-api) (Required)
- **Fabric API** — [Modrinth](https://modrinth.com/mod/fabric-api) (Required on Fabric)
- **LuckPerms** — [Modrinth](https://modrinth.com/plugin/luckperms) (Optional)
