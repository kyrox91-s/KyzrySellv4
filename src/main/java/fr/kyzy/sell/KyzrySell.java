
package fr.kyzy.sell;

import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

public class KyzrySell extends JavaPlugin implements Listener {

    private static final String TITLE =
            ChatColor.DARK_GREEN + "Kyzry Sell";

    private static final int CONFIRM_SLOT = 48;
    private static final int CANCEL_SLOT = 50;

    private Economy economy;
    private final Map<Material, Double> prices = new HashMap<>();
    private double logsPrice = 0;
    private double woolPrice = 0;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadPrices();

        if (!setupEconomy()) {
            getLogger().severe("Vault ou l'économie est introuvable !");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        getServer().getPluginManager().registerEvents(this, this);
        getCommand("sell").setExecutor((sender, command, label, args) -> {
            if (!(sender instanceof Player player)) {
                sender.sendMessage("Cette commande est réservée aux joueurs.");
                return true;
            }

            openSellMenu(player);
            return true;
        });

        getLogger().info("Kyzry Sell est activé !");
    }

    @Override
    public void onDisable() {
        getLogger().info("Kyzry Sell est désactivé !");
    }

    private boolean setupEconomy() {
        if (getServer().getPluginManager().getPlugin("Vault") == null) {
            return false;
        }

        RegisteredServiceProvider<Economy> provider =
                getServer().getServicesManager().getRegistration(Economy.class);

        if (provider == null) {
            return false;
        }

        economy = provider.getProvider();
        return economy != null;
    }

    private void loadPrices() {
        File file = new File(getDataFolder(), "prices.yml");

        if (!file.exists()) {
            saveResource("prices.yml", false);
        }

        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection categories = yaml.getConfigurationSection("categories");

        if (categories == null) {
            getLogger().warning("Aucune catégorie trouvée dans prices.yml !");
            return;
        }

        for (String category : categories.getKeys(false)) {
            ConfigurationSection section =
                    categories.getConfigurationSection(category);

            if (section == null) continue;

            for (String key : section.getKeys(false)) {
                double price = section.getDouble(key);

                if (key.equalsIgnoreCase("LOGS")) {
                    logsPrice = price;
                    continue;
                }

                if (key.equalsIgnoreCase("WOOL")) {
                    woolPrice = price;
                    continue;
                }

                Material material = Material.matchMaterial(key);

                if (material != null) {
                    prices.put(material, price);
                } else {
                    getLogger().warning("Matériau inconnu : " + key);
                }
            }
        }
    }

    private void openSellMenu(Player player) {
        SellMenuHolder holder = new SellMenuHolder();
        Inventory inventory = Bukkit.createInventory(holder, 54, TITLE);
        holder.setInventory(inventory);

        ItemStack filler = createItem(
                Material.GRAY_STAINED_GLASS_PANE,
                " ",
                null
        );

        for (int slot = 45; slot < 54; slot++) {
            inventory.setItem(slot, filler);
        }

        inventory.setItem(CONFIRM_SLOT, createItem(
                Material.LIME_STAINED_GLASS_PANE,
                ChatColor.GREEN + "ACCEPTED",
                ChatColor.GRAY + "Clique pour vendre les objets"
        ));

        inventory.setItem(CANCEL_SLOT, createItem(
                Material.RED_STAINED_GLASS_PANE,
                ChatColor.RED + "DECLINED",
                ChatColor.GRAY + "Clique pour annuler la vente"
        ));

        player.openInventory(inventory);
    }

    private ItemStack createItem(Material material, String name, String lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();

        if (meta != null) {
            meta.setDisplayName(name);

            if (lore != null) {
                meta.setLore(java.util.Collections.singletonList(lore));
            }

            item.setItemMeta(meta);
        }

        return item;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder()
                instanceof SellMenuHolder)) {
            return;
        }

        if (event.isShiftClick()) {
            event.setCancelled(true);
            return;
        }

        int slot = event.getRawSlot();

        if (slot < 0) return;

        if (slot >= event.getView().getTopInventory().getSize()) {
            return;
        }

        if (slot == CONFIRM_SLOT) {
            event.setCancelled(true);

            if (event.getWhoClicked() instanceof Player player) {
                completeSale(player, event.getView().getTopInventory());
            }
            return;
        }

        if (slot == CANCEL_SLOT || slot >= 45) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!(event.getView().getTopInventory().getHolder()
                instanceof SellMenuHolder)) {
            return;
        }

        for (int slot : event.getRawSlots()) {
            if (slot >= 45 && slot < 54) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof SellMenuHolder)) {
            return;
        }

        if (!(event.getPlayer() instanceof Player player)) {
            return;
        }

        Inventory inventory = event.getInventory();

        for (int slot = 0; slot < 45; slot++) {
            ItemStack item = inventory.getItem(slot);

            if (item == null || item.getType().isAir()) {
                continue;
            }

            Map<Integer, ItemStack> leftovers =
                    player.getInventory().addItem(item.clone());

            for (ItemStack leftover : leftovers.values()) {
                player.getWorld().dropItemNaturally(
                        player.getLocation(), leftover
                );
            }

            inventory.clear(slot);
        }
    }

    private void completeSale(Player player, Inventory inventory) {
        double total = 0;
        boolean hasItems = false;

        for (int slot = 0; slot < 45; slot++) {
            ItemStack item = inventory.getItem(slot);

            if (item == null || item.getType().isAir()) {
                continue;
            }

            hasItems = true;

            Double price = getPrice(item.getType());

            if (price == null) {
                playDeclinedSound(player);
                player.sendMessage(ChatColor.RED
                        + "Cet objet ne peut pas être vendu !");
                return;
            }

            total += price * item.getAmount();
        }

        if (!hasItems || total <= 0) {
            playDeclinedSound(player);
            player.sendMessage(ChatColor.RED
                    + "Tu n'as aucun objet à vendre !");
            return;
        }

        EconomyResponse response = economy.depositPlayer(player, total);

        if (!response.transactionSuccess()) {
            playDeclinedSound(player);
            player.sendMessage(ChatColor.RED
                    + "Le paiement a échoué. Réessaie plus tard.");
            return;
        }

        for (int slot = 0; slot < 45; slot++) {
            inventory.clear(slot);
        }

        playConfirmedSound(player);

        player.sendMessage(ChatColor.GREEN
                + "Vente réussie ! Tu as reçu "
                + ChatColor.GOLD + total
                + ChatColor.GREEN + " kycoins.");

        player.closeInventory();
    }

    private Double getPrice(Material material) {
        if (prices.containsKey(material)) {
            return prices.get(material);
        }

        String name = material.name();

        if (logsPrice > 0 &&
                (name.endsWith("_LOG") ||
                 name.endsWith("_WOOD") ||
                 name.endsWith("_STEM") ||
                 name.endsWith("_HYPHAE") ||
                 name.equals("BAMBOO_BLOCK"))) {
            return logsPrice;
        }

        if (woolPrice > 0 && name.endsWith("_WOOL")) {
            return woolPrice;
        }

        return null;
    }

    private void playConfirmedSound(Player player) {
        player.playSound(
                player.getLocation(),
                Sound.ENTITY_EXPERIENCE_ORB_PICKUP,
                1.0f,
                1.0f
        );
    }

    private void playDeclinedSound(Player player) {
        player.playSound(
                player.getLocation(),
                Sound.BLOCK_NOTE_BLOCK_BASS,
                1.0f,
                0.7f
        );
    }

    private static class SellMenuHolder implements InventoryHolder {
        private Inventory inventory;

        public void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }
}
