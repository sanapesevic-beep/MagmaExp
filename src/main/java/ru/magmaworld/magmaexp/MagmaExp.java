package ru.magmaworld.magmaexp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerExpChangeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;

import java.util.*;

public class MagmaExp extends JavaPlugin implements CommandExecutor, TabCompleter, Listener {

    private NamespacedKey expKey;
    private NamespacedKey levelKey;
    private final List<Integer> allowedLevels = List.of(15, 30, 50, 100);
    private final Map<UUID, Integer> autoConvertMap = new HashMap<>();
    private final MiniMessage mm = MiniMessage.miniMessage();

    private static class ExpMenuHolder implements InventoryHolder {
        @Override
        public @NotNull Inventory getInventory() {
            return null;
        }
    }

    @Override
    public void onEnable() {
        expKey = new NamespacedKey(this, "stored_exp");
        levelKey = new NamespacedKey(this, "stored_level");

        Objects.requireNonNull(getCommand("exp")).setExecutor(this);
        Objects.requireNonNull(getCommand("exp")).setTabCompleter(this);
        Bukkit.getPluginManager().registerEvents(this, this);
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Команда доступна только игрокам.");
            return true;
        }

        if (args.length == 0) {
            openExpMenu(player);
            return true;
        }

        if (args[0].equalsIgnoreCase("auto")) {
            if (args.length < 2) {
                if (autoConvertMap.containsKey(player.getUniqueId())) {
                    autoConvertMap.remove(player.getUniqueId());
                    player.sendMessage(mm.deserialize("<gradient:#9D00FF:#FF2A1F><bold>MagmaExp</bold></gradient> <dark_gray>» <white>Авто-переработка опыта <red>выключена<white>."));
                } else {
                    player.sendMessage(mm.deserialize("<gradient:#9D00FF:#FF2A1F><bold>MagmaExp</bold></gradient> <dark_gray>» <white>Используйте: <yellow>/exp auto <15|30|50|100|off>"));
                }
                return true;
            }

            if (args[1].equalsIgnoreCase("off")) {
                autoConvertMap.remove(player.getUniqueId());
                player.sendMessage(mm.deserialize("<gradient:#9D00FF:#FF2A1F><bold>MagmaExp</bold></gradient> <dark_gray>» <white>Авто-переработка опыта <red>выключена<white>."));
                return true;
            }

            int level = parseLevel(args[1]);
            if (!allowedLevels.contains(level)) {
                player.sendMessage(mm.deserialize("<gradient:#9D00FF:#FF2A1F><bold>MagmaExp</bold></gradient> <dark_gray>» <red>Доступные уровни: 15, 30, 50, 100."));
                return true;
            }

            Integer current = autoConvertMap.get(player.getUniqueId());
            if (current != null && current == level) {
                autoConvertMap.remove(player.getUniqueId());
                player.sendMessage(mm.deserialize("<gradient:#9D00FF:#FF2A1F><bold>MagmaExp</bold></gradient> <dark_gray>» <white>Авто-переработка на <yellow>" + level + " ур. <red>выключена<white>."));
            } else {
                autoConvertMap.put(player.getUniqueId(), level);
                player.sendMessage(mm.deserialize("<gradient:#9D00FF:#FF2A1F><bold>MagmaExp</bold></gradient> <dark_gray>» <white>Авто-переработка на <yellow>" + level + " ур. <green>включена<white>!"));
                tryAutoConvert(player, level);
            }
            return true;
        }

        int level = parseLevel(args[0]);
        if (!allowedLevels.contains(level)) {
            openExpMenu(player);
            return true;
        }

        convertExp(player, level, false);
        return true;
    }
      private void openExpMenu(Player player) {
        Inventory inv = Bukkit.createInventory(new ExpMenuHolder(), 27, mm.deserialize("<gradient:#9D00FF:#FF2A1F><bold>Обменник опыта</bold></gradient> <dark_gray>| <gray>MagmaWorld"));

        ItemStack blackGlass = createGlass(Material.BLACK_STAINED_GLASS_PANE);
        ItemStack purpleGlass = createGlass(Material.PURPLE_STAINED_GLASS_PANE);

        int[] purpleSlots = {0, 1, 7, 8, 9, 17, 18, 19, 25, 26};
        for (int i = 0; i < 27; i++) {
            inv.setItem(i, blackGlass);
        }
        for (int slot : purpleSlots) {
            inv.setItem(slot, purpleGlass);
        }

        inv.setItem(14, purpleGlass);

        int currentExp = getTotalExperience(player);
        int emptyBottles = countEmptyBottles(player);

        int[] bottleSlots = {10, 11, 12, 13};
        for (int i = 0; i < allowedLevels.size(); i++) {
            int lvl = allowedLevels.get(i);
            inv.setItem(bottleSlots[i], createMenuBottleItem(lvl, currentExp, emptyBottles));
        }

        inv.setItem(16, createAutoExpMenuItem(player, emptyBottles));
        player.openInventory(inv);
    }

    private ItemStack createGlass(Material material) {
        ItemStack glass = new ItemStack(material);
        ItemMeta meta = glass.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.empty());
            glass.setItemMeta(meta);
        }
        return glass;
    }

    private ItemStack createMenuBottleItem(int level, int currentExp, int emptyBottles) {
        int requiredExp = getExpForLevel(level);
        boolean hasExp = currentExp >= requiredExp;
        boolean hasBottle = emptyBottles > 0;
        boolean canCraft = hasExp && hasBottle;

        ItemStack item = new ItemStack(canCraft ? Material.EXPERIENCE_BOTTLE : Material.GLASS_BOTTLE);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(mm.deserialize("<!i><gradient:#9D00FF:#FF2A1F><bold>Склянка опыта [" + level + " ур.]</bold></gradient>"));

            String expStatus = hasExp ? "<green>✔ Достаточно <gray>(" + currentExp + "/" + requiredExp + ")" : "<red>✖ Не хватает <gray>(" + currentExp + "/" + requiredExp + ")";
            String bottleStatus = hasBottle ? "<green>✔ В наличии <gray>(" + emptyBottles + " шт.)" : "<red>✖ Нужна пустая бутылочка";
            String actionLine = canCraft ? "<green>▶ Нажмите, чтобы обменять" : "<red>▶ Недостаточно ресурсов";

            List<Component> lore = List.of(
                    Component.empty(),
                    mm.deserialize("<!i><gray>Требования для создания:"),
                    mm.deserialize("<!i> <dark_gray>• <white>Опыт: " + expStatus),
                    mm.deserialize("<!i> <dark_gray>• <white>Тара: " + bottleStatus),
                    Component.empty(),
                    mm.deserialize("<!i>" + actionLine)
            );
            meta.lore(lore);

            if (canCraft) {
                meta.addEnchant(Enchantment.UNBREAKING, 1, true);
                meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
            }

            meta.getPersistentDataContainer().set(levelKey, PersistentDataType.INTEGER, level);
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack createAutoExpMenuItem(Player player, int emptyBottles) {
        Integer activeLevel = autoConvertMap.get(player.getUniqueId());
        boolean isEnabled = activeLevel != null;

        ItemStack item = new ItemStack(isEnabled ? Material.REPEATING_COMMAND_BLOCK : Material.STRUCTURE_VOID);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(mm.deserialize("<!i><gradient:#9D00FF:#FF2A1F><bold>Авто-переработка [AutoExp]</bold></gradient>"));

            List<Component> lore = new ArrayList<>();
            lore.add(Component.empty());
            lore.add(mm.deserialize("<!i><gray>Автоматически запечатывает опыт"));
            lore.add(mm.deserialize("<!i><gray>при его подборе, если есть бутылочки."));
            lore.add(Component.empty());

            if (isEnabled) {
                lore.add(mm.deserialize("<!i><white>Статус: <green><bold>ВКЛЮЧЕНО</bold>"));
                lore.add(mm.deserialize("<!i><white>Выбранный объём: <yellow>" + activeLevel + " ур."));
                lore.add(mm.deserialize("<!i><white>Пустых бутылочек: <aqua>" + emptyBottles + " шт."));
                lore.add(Component.empty());
                lore.add(mm.deserialize("<!i><yellow>ЛКМ <gray>— сменить уровень <dark_gray>(15→30→50→100)"));
                lore.add(mm.deserialize("<!i><red>ПКМ <gray>— выключить авто-режим"));

                meta.addEnchant(Enchantment.UNBREAKING, 1, true);
                meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
            } else {
                lore.add(mm.deserialize("<!i><white>Статус: <red><bold>ВЫКЛЮЧЕНО</bold>"));
                lore.add(mm.deserialize("<!i><white>Пустых бутылочек: <aqua>" + emptyBottles + " шт."));
                lore.add(Component.empty());
                lore.add(mm.deserialize("<!i><green>▶ Нажмите, чтобы включить (15 ур.)"));
            }

            meta.lore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    @EventHandler
    public void onMenuClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof ExpMenuHolder)) return;
        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (event.getClickedInventory() == null || event.getClickedInventory() != event.getView().getTopInventory()) return;

        int slot = event.getSlot();

        if (slot >= 10 && slot <= 13) {
            ItemStack clicked = event.getCurrentItem();
            if (clicked == null || !clicked.hasItemMeta()) return;
            Integer targetLevel = clicked.getItemMeta().getPersistentDataContainer().get(levelKey, PersistentDataType.INTEGER);
            if (targetLevel != null) {
                if (convertExp(player, targetLevel, false)) {
                    openExpMenu(player);
                } else {
                    player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
                }
            }
            return;
        }

        if (slot == 16) {
            Integer current = autoConvertMap.get(player.getUniqueId());
            if (event.getClick() == ClickType.RIGHT || event.getClick() == ClickType.SHIFT_RIGHT) {
                if (current != null) {
                    autoConvertMap.remove(player.getUniqueId());
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1f, 0.8f);
                    openExpMenu(player);
                }
                return;
            }

            int nextLevel;
            if (current == null) {
                nextLevel = allowedLevels.get(0);
            } else {
                int idx = allowedLevels.indexOf(current);
                nextLevel = allowedLevels.get((idx + 1) % allowedLevels.size());
            }

            autoConvertMap.put(player.getUniqueId(), nextLevel);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1f, 1.2f);
            tryAutoConvert(player, nextLevel);
            openExpMenu(player);
        }
    }
      private int parseLevel(String input) {
        try {
            return Integer.parseInt(input);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private int countEmptyBottles(Player player) {
        int count = 0;
        for (ItemStack item : player.getInventory().getContents()) {
            if (item != null && item.getType() == Material.GLASS_BOTTLE) {
                count += item.getAmount();
            }
        }
        return count;
    }

    private boolean convertExp(Player player, int targetLevel, boolean silent) {
        int requiredExp = getExpForLevel(targetLevel);
        int currentExp = getTotalExperience(player);

        if (currentExp < requiredExp) {
            if (!silent) {
                player.sendMessage(mm.deserialize("<gradient:#9D00FF:#FF2A1F><bold>MagmaExp</bold></gradient> <dark_gray>» <red>Недостаточно опыта! Нужно минимум <yellow>" + targetLevel + " ур. <gray>(" + requiredExp + " очк.)"));
            }
            return false;
        }

        if (!player.getInventory().contains(Material.GLASS_BOTTLE)) {
            if (!silent) {
                player.sendMessage(mm.deserialize("<gradient:#9D00FF:#FF2A1F><bold>MagmaExp</bold></gradient> <dark_gray>» <red>В инвентаре нет пустой стеклянной бутылочки!"));
            }
            return false;
        }

        removeOneBottle(player);
        setTotalExperience(player, currentExp - requiredExp);

        ItemStack expBottle = createExpBottle(targetLevel, requiredExp);
        HashMap<Integer, ItemStack> leftover = player.getInventory().addItem(expBottle);
        if (!leftover.isEmpty()) {
            player.getWorld().dropItemNaturally(player.getLocation(), expBottle);
        }

        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.2f);
        if (!silent) {
            player.sendMessage(mm.deserialize("<gradient:#9D00FF:#FF2A1F><bold>MagmaExp</bold></gradient> <dark_gray>» <white>Вы запечатали <yellow>" + targetLevel + " ур. <white>опыта в склянку!"));
        }
        return true;
    }

    private void tryAutoConvert(Player player, int targetLevel) {
        while (convertExp(player, targetLevel, true)) {
            // Перерабатывает, пока хватает опыта и бутылочек
        }
    }

    private void removeOneBottle(Player player) {
        ItemStack[] contents = player.getInventory().getContents();
        for (int i = 0; i < contents.length; i++) {
            ItemStack item = contents[i];
            if (item != null && item.getType() == Material.GLASS_BOTTLE) {
                if (item.getAmount() > 1) {
                    item.setAmount(item.getAmount() - 1);
                } else {
                    player.getInventory().setItem(i, null);
                }
                return;
            }
        }
    }

    private ItemStack createExpBottle(int level, int expPoints) {
        ItemStack item = new ItemStack(Material.EXPERIENCE_BOTTLE);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(mm.deserialize("<!i><gradient:#9D00FF:#FF2A1F><bold>Склянка опыта [" + level + " ур.]</bold></gradient>"));
            List<Component> lore = List.of(
                    Component.empty(),
                    mm.deserialize("<!i><gray>Запечатано: <yellow>" + expPoints + " очк. опыта"),
                    mm.deserialize("<!i><green>▶ Нажмите ПКМ<gray>, чтобы поглотить.")
            );
            meta.lore(lore);
            meta.addEnchant(Enchantment.UNBREAKING, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);

            meta.getPersistentDataContainer().set(expKey, PersistentDataType.INTEGER, expPoints);
            meta.getPersistentDataContainer().set(levelKey, PersistentDataType.INTEGER, level);
            item.setItemMeta(meta);
        }
        return item;
    }

    @EventHandler
    public void onBottleUse(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;

        ItemStack item = event.getItem();
        if (item == null || item.getType() != Material.EXPERIENCE_BOTTLE) return;

        ItemMeta meta = item.getItemMeta();
        if (meta == null) return;

        Integer storedExp = meta.getPersistentDataContainer().get(expKey, PersistentDataType.INTEGER);
        if (storedExp == null) return;

        event.setCancelled(true);
        Player player = event.getPlayer();

        if (item.getAmount() > 1) {
            item.setAmount(item.getAmount() - 1);
        } else {
            player.getInventory().setItemInMainHand(null);
        }

        setTotalExperience(player, getTotalExperience(player) + storedExp);
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.3f);
    }

    @EventHandler
    public void onExpPickup(PlayerExpChangeEvent event) {
        Player player = event.getPlayer();
        Integer targetLevel = autoConvertMap.get(player.getUniqueId());
        if (targetLevel == null) return;

        Bukkit.getScheduler().runTask(this, () -> {
            if (player.isOnline() && autoConvertMap.containsKey(player.getUniqueId())) {
                tryAutoConvert(player, targetLevel);
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        autoConvertMap.remove(event.getPlayer().getUniqueId());
    }

    private int getExpForLevel(int level) {
        if (level <= 16) {
            return level * level + 6 * level;
        } else if (level <= 31) {
            return (int) (2.5 * level * level - 40.5 * level + 360);
        } else {
            return (int) (4.5 * level * level - 162.5 * level + 2220);
        }
    }

    private int getTotalExperience(Player player) {
        int exp = Math.round(getExpAtLevel(player.getLevel()) * player.getExp());
        int currentLevel = player.getLevel();
        while (currentLevel > 0) {
            currentLevel--;
            exp += getExpAtLevel(currentLevel);
        }
        return exp;
    }

    private int getExpAtLevel(int level) {
        if (level <= 15) {
            return 2 * level + 7;
        } else if (level <= 30) {
            return 5 * level - 38;
        } else {
            return 9 * level - 158;
        }
    }

    private void setTotalExperience(Player player, int exp) {
        player.setExp(0);
        player.setLevel(0);
        player.setTotalExperience(0);

        int amount = exp;
        while (amount > 0) {
            int expToLevel = getExpAtLevel(player.getLevel());
            amount -= expToLevel;
            if (amount >= 0) {
                player.giveExp(expToLevel);
            } else {
                amount += expToLevel;
                player.giveExp(amount);
                amount = 0;
            }
        }
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (args.length == 1) {
            return List.of("15", "30", "50", "100", "auto");
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("auto")) {
            return List.of("15", "30", "50", "100", "off");
        }
        return Collections.emptyList();
    }
}
