# Endzr-NPCS

Packet-based player-style NPC foundation for **Paper 1.21.11**.

## Requirements

- Paper 1.21.11
- Java 21
- **PacketEvents 2.11.1** installed as a separate server plugin
- Citizens is **not** required

## Build

```bash
mvn clean verify
```

The JAR is generated at `target/Endzr-NPCS.jar`. GitHub Actions builds it on pushes to `main`; download the `Endzr-NPCS` artifact from the successful Actions run.

## Implemented in the PacketEvents migration

- Creates client-side player-shaped NPCs using PacketEvents' NPC packet API
- Creates named NPCs and batches of randomly named NPCs
- Removes one managed NPC or all managed NPCs without touching unrelated entities
- Persists NPC names, UUIDs, entity IDs and locations
- Sends NPCs to players in the same world and removes them from the client when they leave/change world
- Basic autonomous roaming with simple obstacle step-up and destination checks
- Optional movement toward a selected online player, or toward a shared target
- Basic checks to avoid lava, fire, magma and unsafe roaming destinations

## Commands currently available

| Command | Description |
|---|---|
| `/EndzrNPCS create <Name>` | Create a named packet NPC |
| `/EndzrNPCS create random <Amount>` | Create 1–25 randomly named NPCs |
| `/EndzrNPCS remove <Name>` | Remove one managed NPC |
| `/EndzrNPCS remove all` | Remove all NPCs managed by this plugin |
| `/EndzrNPCS target <NPC> <Player>` | Make an NPC move toward an online player |
| `/EndzrNPCS target <NPC> none` | Clear the movement target |
| `/EndzrNPCS targetall <Player>` | Set the movement target for all NPCs |
| `/EndzrNPCS targetall none` | Clear all movement targets |
| `/EndzrNPCS reload` | Save current NPC data |

## Not implemented yet

This migration is the first Citizens-free packet-NPC foundation, **not the full feature set**. Skin texture lookup, real server-side hitboxes and damage handling, equipment synchronization, inventory copying, attack protection, advanced navigation, and combat behaviors are not implemented in this build. Packet NPCs are client-side player models; they are not yet full server-side player entities.

Teams and group mechanics remain intentionally excluded.
