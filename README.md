# Endzr-NPCS

Advanced player-style NPC plugin for **Paper 1.21.11**.

## Requirements

- Paper 1.21.11
- Java 21
- Maven 3.9+
- **Citizens 2.0.35 or compatible** installed on the server (required for real player NPC entities, skins and navigation)

## Build

```bash
mvn clean verify
```

The plugin JAR is generated at `target/Endzr-NPCS.jar`. GitHub Actions builds it automatically on pushes to `main`; download the `Endzr-NPCS` artifact from the Actions run.

## Implemented

- Real player-type NPCs through Citizens, with skin lookup by player name
- Named NPC creation and batches of randomly named/skinned NPCs
- Removal of one managed NPC or all managed NPCs without touching unrelated entities
- Persistent list of NPCs managed by this plugin and per-NPC attack protection
- Explicit targets: online players or other managed NPCs; clear targets with `none`
- Global target assignment to all managed NPCs
- NPC navigation with water avoidance, faster-than-walk movement settings and idle roaming
- Basic hazard checks for roaming destinations (lava, fire and magma)
- Default player damage permission, with per-NPC and global protection controls
- Copy a player's inventory, armor and offhand to all spawned NPCs
- Command permissions, tab completion and configuration reload

## Commands

| Command | Description |
|---|---|
| `/EndzrNPCS create <Name>` | Create a named NPC using a matching skin name |
| `/EndzrNPCS create random <Amount>` | Create 1–25 randomly named/skinned NPCs |
| `/EndzrNPCS remove <Name>` | Remove one managed NPC |
| `/EndzrNPCS remove all` | Remove all NPCs managed by this plugin |
| `/EndzrNPCS target <NPC> <Player-or-NPC>` | Set a target |
| `/EndzrNPCS target <NPC> none` | Clear one NPC's target |
| `/EndzrNPCS targetall <Player>` | Set the target for all managed NPCs |
| `/EndzrNPCS targetall none` | Clear all explicit targets |
| `/EndzrNPCS attackable <NPC> all` | Allow players to damage an NPC |
| `/EndzrNPCS attackable <NPC> none` | Protect an NPC from damage |
| `/EndzrNPCS attackableall <all-or-none>` | Set damage permission for every managed NPC |
| `/EndzrNPCS Kit giveall` | Copy the sender's inventory, armor and offhand to all spawned NPCs |
| `/EndzrNPCS reload` | Reload configuration |

## Current limitations

This is a working first implementation, not a claim that every advanced behavior is finished. Advanced combat tactics, deliberate shield behavior, cobweb placement, and more sophisticated combat decision-making still need implementation and live-server testing. Citizens is a required server plugin; Endzr-NPCS does not bundle Citizens.

Teams and group mechanics are intentionally excluded.
