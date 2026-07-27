package com.cory.mineplexqueue.testserver;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class MineplexQueueTestPlugin extends JavaPlugin implements Listener, CommandExecutor, TabCompleter {
    private static final String TITLE_BROWSER = "Game Browser";
    private static final String KIND_COMPASS = "compass";
    private static final String KIND_CATEGORY = "category";
    private static final String KIND_SERVER = "server";
    private static final int INVENTORY_SIZE = 54;
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private final Map<String, CategorySpec> categories = new LinkedHashMap<>();
    private NamespacedKey kindKey;
    private NamespacedKey categoryKey;
    private NamespacedKey serverKey;

    @Override
    public void onEnable() {
        kindKey = new NamespacedKey(this, "kind");
        categoryKey = new NamespacedKey(this, "category");
        serverKey = new NamespacedKey(this, "server");
        registerFakeCategories();

        getServer().getPluginManager().registerEvents(this, this);
        getCommand("sv").setExecutor(this);
        getCommand("sv").setTabCompleter(this);
        getCommand("mpqtest").setExecutor(this);
        getCommand("mpqtest").setTabCompleter(this);

        getLogger().info("Mineplex Queue test browser enabled with " + categories.size() + " fake categories.");
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        giveCompass(event.getPlayer());
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        ItemStack item = event.getItem();
        if (!isTagged(item, KIND_COMPASS)) {
            return;
        }

        event.setCancelled(true);
        Player player = event.getPlayer();
        player.openInventory(createBrowserInventory());
        getLogger().info(player.getName() + " opened fake Game Browser with compass.");
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        String title = PLAIN.serialize(event.getView().title());
        if (!TITLE_BROWSER.equals(title) && !categories.containsKey(title)) {
            return;
        }

        event.setCancelled(true);
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType().isAir()) {
            return;
        }

        Player player = (Player) event.getWhoClicked();
        String kind = tag(clicked, kindKey);
        if (KIND_CATEGORY.equals(kind)) {
            String category = tag(clicked, categoryKey);
            CategorySpec spec = categories.get(category);
            if (spec == null) {
                player.sendMessage(prefix().append(Component.text("Unknown fake category: " + category, NamedTextColor.RED)));
                return;
            }

            player.openInventory(createCategoryInventory(spec));
            getLogger().info(player.getName() + " clicked fake category " + spec.name() + " at slot " + event.getRawSlot() + ".");
            return;
        }

        if (KIND_SERVER.equals(kind)) {
            String server = tag(clicked, serverKey);
            player.sendMessage(prefix().append(Component.text("Fake entry click: /sv " + server, NamedTextColor.GREEN)));
            getLogger().info(player.getName() + " clicked fake server " + server + " in " + title + ".");
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("sv")) {
            if (args.length == 0) {
                sender.sendMessage(prefix().append(Component.text("Usage: /sv <server>", NamedTextColor.YELLOW)));
                return true;
            }

            String target = args[0].toUpperCase(Locale.ROOT);
            sender.sendMessage(prefix().append(Component.text("Fake join accepted for " + target + ".", NamedTextColor.GREEN)));
            getLogger().info(sender.getName() + " ran fake /sv " + target + ".");
            return true;
        }

        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command is player-only.");
            return true;
        }

        if (args.length == 0 || args[0].equalsIgnoreCase("browser")) {
            player.openInventory(createBrowserInventory());
            return true;
        }

        if (args[0].equalsIgnoreCase("give")) {
            giveCompass(player);
            player.sendMessage(prefix().append(Component.text("Game Browser compass refreshed.", NamedTextColor.GREEN)));
            return true;
        }

        if (args[0].equalsIgnoreCase("category")) {
            if (args.length < 2) {
                player.sendMessage(prefix().append(Component.text("Usage: /mpqtest category <category>", NamedTextColor.YELLOW)));
                return true;
            }

            String requested = String.join(" ", List.of(args).subList(1, args.length));
            CategorySpec spec = categoryByName(requested);
            if (spec == null) {
                player.sendMessage(prefix().append(Component.text("Unknown category: " + requested, NamedTextColor.RED)));
                return true;
            }

            player.openInventory(createCategoryInventory(spec));
            return true;
        }

        player.sendMessage(prefix().append(Component.text("Usage: /mpqtest <give|browser|category>", NamedTextColor.YELLOW)));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (command.getName().equalsIgnoreCase("sv")) {
            return matching(args.length == 0 ? "" : args[0], fakeServerNames());
        }

        if (args.length == 1) {
            return matching(args[0], List.of("give", "browser", "category"));
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("category")) {
            return matching(args[1], new ArrayList<>(categories.keySet()));
        }
        return List.of();
    }

    private void giveCompass(Player player) {
        player.getInventory().setItem(0, taggedItem(
                Material.COMPASS,
                name("Game Browser", NamedTextColor.AQUA),
                List.of(
                        line("Right Click: Open fake Mineplex browser", NamedTextColor.GRAY),
                        line("Private Mineplex Queue test harness", NamedTextColor.DARK_GRAY)
                ),
                KIND_COMPASS,
                null,
                null
        ));
    }

    private Inventory createBrowserInventory() {
        Inventory inventory = getServer().createInventory(null, INVENTORY_SIZE, Component.text(TITLE_BROWSER));
        int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21};
        int index = 0;
        for (CategorySpec spec : categories.values()) {
            if (index >= slots.length) {
                break;
            }

            inventory.setItem(slots[index++], taggedItem(
                    spec.icon(),
                    name(spec.name(), NamedTextColor.GREEN),
                    List.of(
                            line("Multiple fake servers", NamedTextColor.GRAY),
                            line("Left Click: Open", NamedTextColor.YELLOW)
                    ),
                    KIND_CATEGORY,
                    spec.name(),
                    null
            ));
        }
        return inventory;
    }

    private Inventory createCategoryInventory(CategorySpec spec) {
        Inventory inventory = getServer().createInventory(null, INVENTORY_SIZE, Component.text(spec.name()));
        for (ServerEntry entry : spec.entries()) {
            int slot = Math.max(0, Math.min(INVENTORY_SIZE - 1, entry.slot()));
            inventory.setItem(slot, serverItem(spec, entry));
        }
        return inventory;
    }

    private ItemStack serverItem(CategorySpec spec, ServerEntry entry) {
        String serverName = spec.name() + " Server " + entry.number();
        String shortcut = spec.joinPrefix() + "-" + entry.number();
        List<Component> lore = new ArrayList<>();
        lore.add(line("Players: " + entry.players() + "/" + entry.maxPlayers(), NamedTextColor.YELLOW));
        lore.add(line("Platform: Crossplay", NamedTextColor.WHITE));
        if (!entry.currentGame().isBlank()) {
            lore.add(line("Current Game: " + entry.currentGame(), NamedTextColor.AQUA));
        }
        lore.add(line("Map: " + entry.map(), NamedTextColor.WHITE));
        lore.add(Component.empty());
        lore.add(line(entry.status(), statusColor(entry.status())));
        lore.add(Component.empty());
        lore.add(line("Left Click: Join", NamedTextColor.YELLOW));

        return taggedItem(
                entry.icon(),
                name(serverName, NamedTextColor.GREEN),
                lore,
                KIND_SERVER,
                spec.name(),
                shortcut
        );
    }

    private ItemStack taggedItem(Material material, Component displayName, List<Component> lore, String kind, String category, String server) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(displayName);
        meta.lore(lore);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
        PersistentDataContainer container = meta.getPersistentDataContainer();
        container.set(kindKey, PersistentDataType.STRING, kind);
        if (category != null) {
            container.set(categoryKey, PersistentDataType.STRING, category);
        }
        if (server != null) {
            container.set(serverKey, PersistentDataType.STRING, server);
        }
        item.setItemMeta(meta);
        return item;
    }

    private boolean isTagged(ItemStack item, String kind) {
        return item != null && kind.equals(tag(item, kindKey));
    }

    private String tag(ItemStack item, NamespacedKey key) {
        if (item == null || !item.hasItemMeta()) {
            return "";
        }
        return item.getItemMeta().getPersistentDataContainer().getOrDefault(key, PersistentDataType.STRING, "");
    }

    private CategorySpec categoryByName(String value) {
        String normalized = normalize(value);
        for (CategorySpec spec : categories.values()) {
            if (normalize(spec.name()).equals(normalized)) {
                return spec;
            }
        }
        return null;
    }

    private List<String> fakeServerNames() {
        List<String> names = new ArrayList<>();
        for (CategorySpec spec : categories.values()) {
            for (ServerEntry entry : spec.entries()) {
                names.add(spec.joinPrefix() + "-" + entry.number());
            }
        }
        return names;
    }

    private List<String> matching(String typed, List<String> values) {
        String normalizedTyped = typed == null ? "" : typed.toLowerCase(Locale.ROOT);
        return values.stream()
                .filter(value -> value.toLowerCase(Locale.ROOT).startsWith(normalizedTyped))
                .toList();
    }

    private Component prefix() {
        return Component.text("[MPQTest] ", NamedTextColor.AQUA);
    }

    private Component name(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }

    private Component line(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }

    private NamedTextColor statusColor(String status) {
        if (status.equalsIgnoreCase("Recruiting")) {
            return NamedTextColor.GREEN;
        }
        if (status.equalsIgnoreCase("In Progress")) {
            return NamedTextColor.GOLD;
        }
        return NamedTextColor.GRAY;
    }

    private String normalize(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
    }

    private void registerFakeCategories() {
        categories.put("Mixed Arcade", new CategorySpec("Mixed Arcade", "MIN", Material.NOTE_BLOCK, List.of(
                new ServerEntry(1, 0, 16, "Snake", "Garden", "Recruiting", Material.SLIME_BLOCK, 10),
                new ServerEntry(2, 5, 16, "Sheep Quest", "Village", "Recruiting", Material.WHITE_WOOL, 11),
                new ServerEntry(3, 8, 16, "Runner", "Whirlpool", "Recruiting", Material.FEATHER, 12),
                new ServerEntry(4, 10, 16, "Micro Battles", "Plexworld", "Recruiting", Material.DIAMOND_SWORD, 13),
                new ServerEntry(5, 16, 16, "Snake", "Temple", "In Progress", Material.SLIME_BLOCK, 14),
                new ServerEntry(6, 3, 16, "Bomb Lobbers", "Courtyard", "Recruiting", Material.TNT, 19),
                new ServerEntry(7, 12, 16, "Gladiators", "Cosmos", "Recruiting", Material.IRON_SWORD, 20),
                new ServerEntry(8, 1, 16, "Death Tag", "National Park", "Recruiting", Material.SKELETON_SKULL, 21)
        )));
        categories.put("The Bridges", new CategorySpec("The Bridges", "BR", Material.EMERALD_BLOCK, List.of(
                new ServerEntry(12, 18, 40, "", "Glacial", "Recruiting", Material.EMERALD, 10),
                new ServerEntry(13, 0, 40, "", "Volcanic Islands", "Recruiting", Material.DIAMOND, 11),
                new ServerEntry(14, 39, 40, "", "Skylands", "In Progress", Material.IRON_PICKAXE, 12)
        )));
        categories.put("Cake Wars", new CategorySpec("Cake Wars", "CW", Material.CAKE, List.of(
                new ServerEntry(1, 2, 16, "", "Sweet Tooth", "Recruiting", Material.CAKE, 10),
                new ServerEntry(2, 8, 16, "", "Frosting", "Recruiting", Material.PINK_WOOL, 11),
                new ServerEntry(3, 16, 16, "", "Bakery", "In Progress", Material.BREAD, 12)
        )));
        categories.put("Super Smash Mobs", new CategorySpec("Super Smash Mobs", "SSM", Material.DIAMOND_SWORD, List.of(
                new ServerEntry(1, 3, 8, "", "Skylands", "Recruiting", Material.DIAMOND_SWORD, 10),
                new ServerEntry(2, 8, 8, "", "Fortress", "In Progress", Material.IRON_SWORD, 11)
        )));
        categories.put("Nano Games", new CategorySpec("Nano Games", "NANO", Material.CLOCK, List.of(
                new ServerEntry(1, 4, 16, "", "Rotation", "Recruiting", Material.CLOCK, 10),
                new ServerEntry(2, 15, 16, "", "Rotation", "Recruiting", Material.REPEATER, 11)
        )));
        categories.put("Champions", new CategorySpec("Champions", "CH", Material.BEACON, List.of(
                new ServerEntry(1, 1, 10, "", "Ruins", "Recruiting", Material.BEACON, 10),
                new ServerEntry(2, 10, 10, "", "Sanctuary", "In Progress", Material.SHIELD, 11)
        )));
        categories.put("Turf Wars", new CategorySpec("Turf Wars", "TF", Material.SHEARS, List.of(
                new ServerEntry(1, 10, 16, "", "Castle", "Recruiting", Material.SHEARS, 10),
                new ServerEntry(2, 16, 16, "", "Factory", "In Progress", Material.BOW, 11)
        )));
        categories.put("Super Paintball", new CategorySpec("Super Paintball", "PB", Material.SNOWBALL, List.of(
                new ServerEntry(1, 6, 16, "", "Paint Park", "Recruiting", Material.SNOWBALL, 10),
                new ServerEntry(2, 16, 16, "", "Splatter", "In Progress", Material.ORANGE_DYE, 11)
        )));
        categories.put("Speed Builders", new CategorySpec("Speed Builders", "SB", Material.BRICKS, List.of(
                new ServerEntry(1, 4, 12, "", "Workshop", "Recruiting", Material.BRICKS, 10),
                new ServerEntry(2, 11, 12, "", "Studio", "Recruiting", Material.CRAFTING_TABLE, 11)
        )));
        categories.put("Minestrike", new CategorySpec("Minestrike", "MS", Material.CROSSBOW, List.of(
                new ServerEntry(1, 7, 10, "", "Dust", "Recruiting", Material.CROSSBOW, 10),
                new ServerEntry(2, 10, 10, "", "Cache", "In Progress", Material.IRON_INGOT, 11)
        )));
    }

    private record CategorySpec(String name, String joinPrefix, Material icon, List<ServerEntry> entries) {
    }

    private record ServerEntry(
            int number,
            int players,
            int maxPlayers,
            String currentGame,
            String map,
            String status,
            Material icon,
            int slot
    ) {
    }
}
