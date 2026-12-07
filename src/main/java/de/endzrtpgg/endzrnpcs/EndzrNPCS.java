package de.endzrtpgg.endzrnpcs;

import org.bukkit.plugin.java.JavaPlugin;

public final class EndzrNPCS extends JavaPlugin {

    @Override
    public void onEnable() {
        getLogger().info("Endzr-NPCS enabled.");
        // Command registration and NPC systems will be initialized here.
    }

    @Override
    public void onDisable() {
        getLogger().info("Endzr-NPCS disabled.");
    }
}
