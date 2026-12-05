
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
            getLogger().severe("Vault ou économie introuvable !");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        getServer().getPluginManager().registerEvents(this, this);

        getCommand("sell").setExecutor((sender, command, label, args) -> {
            if (!(sender instanceof Player player)) {
                sender.sendMessage("Commande réservée aux joueurs.");
                return true;
            }

            openSellMenu(player);
            return true;
        });

        getLogger().info("Kyzry Sell activé !");
    }

    private boolean setupEconomy() {
        if (getServer().getPluginManager().getPlugin("Vault") == null) {
            return false;
        }

        RegisteredServiceProvider<Economy> provider =
                getServer().getServicesManager()
                        .getRegistration(Economy.class);

        if (provider == null) return false;

        economy = provider.getProvider();
        return economy != null;
    }

    private void loadPrices() {
        File file = new File(getDataFolder(), "prices.yml");

        if (!file.exists()) {
            saveResource("prices.yml", false);
        }

        YamlConfiguration yaml =
                YamlConfiguration.loadConfiguration(file);

        ConfigurationSection categories =
                yaml.getConfigurationSection("categories");

        if (categories == null) return;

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
                }
            }
        }
    }

    private void openSellMenu(Player player) {
        SellMenuHolder holder = new SellMenuHolder();

        Inventory inventory =
                Bukkit.createInventory(holder, 54, TITLE);

        holder.setInventory(inventory);

        ItemStack filler = createItem(
                Material.GRAY_STAINED_GLASS_PANE,
                " ",
                null
        );

        for (int slot = 45; slot < 54; slot++) {
            inventory.setItem(slot, filler);
        }

        inventory.setItem(CANCEL_SLOT, createItem(
                Material.RED_STAINED_GLASS_PANE,
                ChatColor.RED + "DECLINED",
                ChatColor.GRAY + "Clique pour annuler"
        ));

        updatePreview(inventory);

        player.openInventory(inventory);
    }

    private ItemStack createItem(
            Material material, String name, String lore) {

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

    private void updatePreview(Inventory inventory) {
        double total = 0;
        boolean hasItems = false;
        boolean invalid = false;

        for (int slot = 0; slot < 45; slot++) {
            ItemStack item = inventory.getItem(slot);

            if (item == null || item.getType().isAir()) continue;

            hasItems = true;

            Double price = getPrice(item.getType());

            if (price == null) {
                invalid = true;
                break;
            }

            total += price * item.getAmount();
        }

        String lore;

        if (invalid) {
            lore = ChatColor.RED + "Objet non accepté !";
        } else if (!hasItems) {
            lore = ChatColor.GRAY + "Dépose des objets pour voir le prix";
        } else {
            lore = ChatColor.YELLOW + "Total estimé : "
                    + ChatColor.GOLD
                    + String.format(java.util.Locale.US, "%.2f", total)
                    + " kycoins";
        }

        ItemStack button = createItem(
                Material.LIME_STAINED_GLASS_PANE,
                ChatColor.GREEN + "ACCEPTED",
                lore
        );

        inventory.setItem(CONFIRM_SLOT, button);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();

        if (!(top.getHolder() instanceof SellMenuHolder)) return;

        int slot = event.getRawSlot();

        if (slot < 0) return;

        if (slot == CANCEL_SLOT) {
            event.setCancelled(true);

            if (event.getWhoClicked() instanceof Player player) {
                playDeclinedSound(player);
                player.closeInventory();
            }
            return;
        }

        if (slot == CONFIRM_SLOT) {
            event.setCancelled(true);

            if (event.getWhoClicked() instanceof Player player) {
                completeSale(player, top);
            }
            return;
        }

        if (slot >= 45 && slot < 54) {
            event.setCancelled(true);
            return;
        }

        // MAJ + clic depuis l'inventaire du joueur
        if (event.isShiftClick()) {
            event.setCancelled(true);

            if (slot >= top.getSize()
                    && event.getWhoClicked() instanceof Player player) {

                ItemStack clicked = event.getCurrentItem();

                if (clicked == null || clicked.getType().isAir()) return;

                if (getPrice(clicked.getType()) == null) {
                    playDeclinedSound(player);
                    player.sendMessage(ChatColor.RED
                            + "Cet objet ne peut pas être vendu !");
                    return;
                }

                int remaining = addToSellInventory(top, clicked);

                if (remaining == clicked.getAmount()) return;

                if (remaining <= 0) {
                    event.setCurrentItem(null);
                } else {
                    clicked.setAmount(remaining);
                    event.setCurrentItem(clicked);
                }

                updatePreview(top);
            }
            return;
        }

        // Actualisation après les clics normaux
        Bukkit.getScheduler().runTask(this, () -> {
            if (top.getHolder() instanceof SellMenuHolder) {
                updatePreview(top);
            }
        });
    }

    private int addToSellInventory(
            Inventory inventory, ItemStack source) {

        ItemStack remaining = source.clone();

        // Fusionner avec les piles déjà présentes
        for (int slot = 0; slot < 45; slot++) {
            ItemStack existing = inventory.getItem(slot);

            if (existing == null || !existing.isSimilar(remaining)) {
                continue;
            }

            int space = existing.getMaxStackSize() - existing.getAmount();

            if (space <= 0) continue;

            int moved = Math.min(space, remaining.getAmount());

            existing.setAmount(existing.getAmount() + moved);
            remaining.setAmount(remaining.getAmount() - moved);

            if (remaining.getAmount() <= 0) return 0;
        }

        // Utiliser les emplacements vides
        for (int slot = 0; slot < 45; slot++) {
            ItemStack existing = inventory.getItem(slot);

            if (existing != null && !existing.getType().isAir()) {
                continue;
            }

            int moved = Math.min(
                    remaining.getAmount(),
                    remaining.getMaxStackSize()
            );

            ItemStack placed = remaining.clone();
            placed.setAmount(moved);

            inventory.setItem(slot, placed);
            remaining.setAmount(remaining.getAmount() - moved);

            if (remaining.getAmount() <= 0) return 0;
        }

        return remaining.getAmount();
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        Inventory top = event.getView().getTopInventory();

        if (!(top.getHolder() instanceof SellMenuHolder)) return;

        for (int slot : event.getRawSlots()) {
            if (slot >= 45 && slot < 54) {
                event.setCancelled(true);
                return;
            }
        }

        Bukkit.getScheduler().runTask(this, () -> updatePreview(top));
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        Inventory inventory = event.getInventory();

        if (!(inventory.getHolder() instanceof SellMenuHolder)) return;

        if (!(event.getPlayer() instanceof Player player)) return;

        for (int slot = 0; slot < 45; slot++) {
            ItemStack item = inventory.getItem(slot);

            if (item == null || item.getType().isAir()) continue;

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

            if (item == null || item.getType().isAir()) continue;

            hasItems = true;

            Double price = getPrice(item.getType());

            if (price == null) {
                playDeclinedSound(player);
                player.sendMessage(ChatColor.RED
                        + "Un objet n'est pas accepté !");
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
                    + "Le paiement a échoué !");
            return;
        }

        for (int slot = 0; slot < 45; slot++) {
            inventory.clear(slot);
        }

        playConfirmedSound(player);

        player.sendMessage(ChatColor.GREEN
                + "Vente réussie ! Tu as reçu "
                + ChatColor.GOLD
                + String.format(java.util.Locale.US, "%.2f", total)
                + " kycoins.");

        player.closeInventory();
    }

    private Double getPrice(Material material) {
        if (prices.containsKey(material)) {
            return prices.get(material);
        }

        String name = material.name();

        if (logsPrice > 0 &&
                (name.endsWith("_LOG")
                || name.endsWith("_WOOD")
                || name.endsWith("_STEM")
                || name.endsWith("_HYPHAE")
                || name.equals("BAMBOO_BLOCK"))) {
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
