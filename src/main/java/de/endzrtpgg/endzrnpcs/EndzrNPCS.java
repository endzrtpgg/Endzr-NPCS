package de.endzrtpgg.endzrnpcs;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

public final class EndzrNPCS extends JavaPlugin {
    @Override
    public void onEnable() {
        if (getCommand("endzrnpcs") != null) {
            getCommand("endzrnpcs").setExecutor(this::handleCommand);
        }
        getLogger().info("Endzr-NPCS enabled. NPC implementation is being built.");
    }

    private boolean handleCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage("§6Endzr-NPCS §7| §fPaper 1.21.11");
            sender.sendMessage("§eCommands: §f/EndzrNPCS create <Name>, remove <Name|all>, reload");
            return true;
        }

        switch (args[0].toLowerCase()) {
            case "reload" -> {
                reloadConfig();
                sender.sendMessage("§aEndzr-NPCS configuration reloaded.");
            }
            case "create", "remove" -> sender.sendMessage(
                    "§eThis command is registered, but the player-NPC system is not implemented yet."
            );
            default -> sender.sendMessage("§cUnknown subcommand. Use /EndzrNPCS for help.");
        }
        return true;
    }
}
