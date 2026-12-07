# Endzr-NPCS

Advanced Minecraft NPC plugin for **Paper 1.21.11**.

## Requirements

- Paper 1.21.11
- Java 21
- Maven 3.9+

## Build

```bash
mvn clean package
```

The plugin JAR will be generated at `target/Endzr-NPCS.jar`.

## Planned features

- Create named NPCs and batches of randomly named/skinned NPCs.
- Remove one NPC or all NPCs managed by this plugin.
- Player-like NPC appearance, player skins, and tab-list visibility.
- Autonomous navigation, sprinting, jumping, obstacle avoidance, and hazard avoidance.
- Combat AI with player/NPC targets, shield use, shield-breaking behavior, and cobweb tactics.
- Every player can attack NPCs by default; individual NPCs can optionally be protected.
- Copy the command sender's inventory as a kit and give it to all NPCs.
- Persist NPC data and settings across server restarts.
- Admin permissions, command tab completion, configuration, and reload support.

Teams and group mechanics are intentionally excluded.

## Commands (planned)

| Command | Description |
|---|---|
| `/EndzrNPCS create <Name>` | Create an NPC |
| `/EndzrNPCS create random <Amount>` | Create randomly named/skinned NPCs |
| `/EndzrNPCS remove <Name>` | Remove one NPC |
| `/EndzrNPCS remove all` | Remove all plugin-managed NPCs |
| `/EndzrNPCS target <NPC> <Player>` | Set an NPC's target |
| `/EndzrNPCS target <NPC> none` | Clear an NPC's target |
| `/EndzrNPCS targetall <Player>` | Set the target for all NPCs |
| `/EndzrNPCS attackable <NPC> all` | Allow all players to attack an NPC |
| `/EndzrNPCS attackable <NPC> none` | Prevent players from damaging an NPC |
| `/EndzrNPCS attackableall all` | Make all NPCs attackable |
| `/EndzrNPCS Kit giveall` | Give all NPCs a copy of the sender's inventory |
| `/EndzrNPCS reload` | Reload plugin configuration |

Commands and features are the project specification; implementation is in progress.
