package fr.kyzy.sell;

import org.bukkit.plugin.java.JavaPlugin;

public class KyzrySell extends JavaPlugin {

    @Override
    public void onEnable() {
        getLogger().info("Kyzry Sell est activé !");
    }

    @Override
    public void onDisable() {
        getLogger().info("Kyzry Sell est désactivé !");
    }
}
