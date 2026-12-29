package com.tudysmp.tudyblock;

import com.tudysmp.tudyblock.storage.StorageFactory;
import com.tudysmp.tudyblock.storage.StorageProvider;
import com.tudysmp.tudyblock.util.UpdateChecker;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class TudyBlockPlugin extends JavaPlugin implements TabExecutor, Listener {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final Set<String> PM_COMMANDS = Set.of(
            "msg", "emsg", "tell", "etell", "w", "whisper", "ewhisper", "m", "pm", "epm", "message", "emessage"
    );
    private static final Set<String> REPLY_COMMANDS = Set.of("r", "er", "reply", "ereply");

    private StorageProvider storageProvider;
    private YamlConfiguration messagesConfig;
    // blockerUuid -> (blockedUuid -> blockedName)
    private final Map<UUID, Map<UUID, String>> blocks = new ConcurrentHashMap<>();
    // playerUuid -> last private-message partner UUID (for /r blocking)
    private final Map<UUID, UUID> lastPmPartner = new ConcurrentHashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getConfig().options().copyDefaults(true);
        saveConfig();
        reloadMessages();

        this.storageProvider = StorageFactory.create(this, "data/tudyblock.db");
        storageProvider.init()
                .thenCompose(v -> storageProvider.loadAll())
                .thenAccept(blocks::putAll);

        getServer().getPluginManager().registerEvents(this, this);

        for (String cmdName : List.of("block", "unblock", "tudyblock")) {
            PluginCommand cmd = getCommand(cmdName);
            if (cmd != null) {
                cmd.setExecutor(this);
                cmd.setTabCompleter(this);
            }
        }

        new UpdateChecker(this).checkAsync();
        getComponentLogger().info(Component.text("TudyBlock başarıyla yüklendi! (Depolama: SQLite)", NamedTextColor.AQUA));
    }

    @Override
    public void onDisable() {
        if (storageProvider != null) {
            storageProvider.shutdown();
        }
    }

    private void reloadMessages() {
        ensureLocaleFile("en");
        ensureLocaleFile("tr");
        String locale = getConfig().getString("locale", "en").trim().toLowerCase(Locale.ROOT);
        Path path = getDataPath().resolve("locale").resolve("messages_" + locale + ".yml");
        if (!Files.isRegularFile(path)) {
            path = getDataPath().resolve("locale").resolve("messages_en.yml");
        }
        this.messagesConfig = YamlConfiguration.loadConfiguration(path.toFile());
    }

    private void ensureLocaleFile(String code) {
        String resource = "locale/messages_" + code + ".yml";
        Path path = getDataPath().resolve("locale").resolve("messages_" + code + ".yml");
        if (!Files.isRegularFile(path)) {
            try {
                if (getResource(resource) != null) {
                    saveResource(resource, false);
                }
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    // ==================== PUBLIC API (Used by TudyTpa & others) ====================

    public boolean isBlocked(UUID blocker, UUID blocked) {
        if (blocker == null || blocked == null) return false;
        Map<UUID, String> map = blocks.get(blocker);
        return map != null && map.containsKey(blocked);
    }

    // ==================== LISTENERS ====================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAsyncChat(AsyncChatEvent event) {
        UUID senderId = event.getPlayer().getUniqueId();
        event.viewers().removeIf(audience ->
                audience instanceof Player viewer && isBlocked(viewer.getUniqueId(), senderId)
        );
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPrivateMessageCommand(PlayerCommandPreprocessEvent event) {
        String raw = event.getMessage().trim();
        if (!raw.startsWith("/")) return;
        String[] parts = raw.substring(1).split("\\s+");
        if (parts.length == 0) return;

        String cmd = parts[0].toLowerCase(Locale.ROOT);
        if (cmd.contains(":")) {
            cmd = cmd.substring(cmd.indexOf(':') + 1);
        }

        Player sender = event.getPlayer();

        if (PM_COMMANDS.contains(cmd) && parts.length >= 2) {
            Player target = Bukkit.getPlayerExact(parts[1]);
            if (target == null) target = Bukkit.getPlayer(parts[1]);
            if (target == null || target.getUniqueId().equals(sender.getUniqueId())) return;

            if (isBlocked(target.getUniqueId(), sender.getUniqueId())) {
                event.setCancelled(true);
                send(sender, "pm-blocked", Placeholder.unparsed("target", target.getName()));
                return;
            }
            lastPmPartner.put(sender.getUniqueId(), target.getUniqueId());
            lastPmPartner.put(target.getUniqueId(), sender.getUniqueId());
            return;
        }

        if (REPLY_COMMANDS.contains(cmd) && parts.length >= 2) {
            UUID partnerId = lastPmPartner.get(sender.getUniqueId());
            if (partnerId == null) return;
            if (isBlocked(partnerId, sender.getUniqueId())) {
                event.setCancelled(true);
                OfflinePlayer p = Bukkit.getOfflinePlayer(partnerId);
                String name = p.getName() != null ? p.getName() : "Oyuncu";
                send(sender, "pm-blocked", Placeholder.unparsed("target", name));
            }
        }
    }

    // ==================== COMMANDS ====================

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);
        if ("tudyblock".equals(cmd)) {
            if (!sender.hasPermission("tudyblock.admin")) {
                send(sender, "no-permission");
                return true;
            }
            if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
                reloadConfig();
                reloadMessages();
                send(sender, "reloaded");
                return true;
            }
            sender.sendMessage(MM.deserialize("<gray>Kullanım: <white>/tudyblock reload</white></gray>"));
            return true;
        }

        if (!(sender instanceof Player player)) {
            send(sender, "only-players");
            return true;
        }

        if ("unblock".equals(cmd)) {
            if (args.length < 1) {
                showBlockList(player);
                return true;
            }
            handleUnblock(player, args[0]);
            return true;
        }

        // /block [oyuncu | liste]
        if (args.length == 0 || args[0].equalsIgnoreCase("list") || args[0].equalsIgnoreCase("liste")) {
            showBlockList(player);
            return true;
        }

        String targetArg = args[0];
        // If already blocked, toggle unblock
        Map<UUID, String> myBlocks = blocks.get(player.getUniqueId());
        if (myBlocks != null) {
            for (Map.Entry<UUID, String> e : myBlocks.entrySet()) {
                if (e.getValue().equalsIgnoreCase(targetArg)) {
                    myBlocks.remove(e.getKey());
                    storageProvider.removeBlock(player.getUniqueId(), e.getKey());
                    send(player, "unblocked-success", Placeholder.unparsed("target", e.getValue()));
                    return true;
                }
            }
        }

        Player onlineTarget = Bukkit.getPlayerExact(targetArg);
        OfflinePlayer target = onlineTarget != null ? onlineTarget : Bukkit.getOfflinePlayerIfCached(targetArg);
        if (target == null || (!target.hasPlayedBefore() && !target.isOnline())) {
            send(player, "player-not-found", Placeholder.unparsed("target", targetArg));
            return true;
        }

        if (target.getUniqueId().equals(player.getUniqueId())) {
            send(player, "cannot-block-self");
            return true;
        }

        if (onlineTarget != null && onlineTarget.hasPermission("tudyblock.exempt")) {
            send(player, "cannot-block-exempt", Placeholder.unparsed("target", onlineTarget.getName()));
            return true;
        }

        int maxBlocked = Math.max(1, getConfig().getInt("limits.max-blocked", 100));
        Map<UUID, String> map = blocks.computeIfAbsent(player.getUniqueId(), k -> new ConcurrentHashMap<>());
        if (map.size() >= maxBlocked && !map.containsKey(target.getUniqueId())) {
            send(player, "limit-reached", Placeholder.unparsed("max", String.valueOf(maxBlocked)));
            return true;
        }

        String resolvedName = target.getName() != null ? target.getName() : targetArg;
        map.put(target.getUniqueId(), resolvedName);
        storageProvider.addBlock(player.getUniqueId(), target.getUniqueId(), resolvedName, System.currentTimeMillis());
        send(player, "blocked-success", Placeholder.unparsed("target", resolvedName));
        return true;
    }

    private void handleUnblock(Player player, String targetArg) {
        Map<UUID, String> myBlocks = blocks.get(player.getUniqueId());
        if (myBlocks != null) {
            for (Map.Entry<UUID, String> e : myBlocks.entrySet()) {
                if (e.getValue().equalsIgnoreCase(targetArg)) {
                    myBlocks.remove(e.getKey());
                    storageProvider.removeBlock(player.getUniqueId(), e.getKey());
                    send(player, "unblocked-success", Placeholder.unparsed("target", e.getValue()));
                    return;
                }
            }
        }
        send(player, "not-blocked", Placeholder.unparsed("target", targetArg));
    }

    private void showBlockList(Player player) {
        Map<UUID, String> myBlocks = blocks.get(player.getUniqueId());
        if (myBlocks == null || myBlocks.isEmpty()) {
            send(player, "list-empty");
            return;
        }
        send(player, "list-header", Placeholder.unparsed("count", String.valueOf(myBlocks.size())));
        for (String name : myBlocks.values()) {
            Component removeBtn = Component.text("[Kaldır]", NamedTextColor.RED)
                    .clickEvent(ClickEvent.runCommand("/unblock " + name))
                    .hoverEvent(HoverEvent.showText(Component.text("Engeli kaldırmak için tıkla", NamedTextColor.GRAY)));
            player.sendMessage(Component.text(" • ", NamedTextColor.GRAY)
                    .append(Component.text(name + " ", NamedTextColor.WHITE))
                    .append(removeBtn));
        }
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);
        if ("tudyblock".equals(cmd)) {
            return args.length == 1 && sender.hasPermission("tudyblock.admin") ? List.of("reload") : List.of();
        }
        if (!(sender instanceof Player player) || args.length != 1) return List.of();
        String lower = args[0].toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        if ("unblock".equals(cmd)) {
            Map<UUID, String> my = blocks.get(player.getUniqueId());
            if (my != null) {
                for (String n : my.values()) {
                    if (n.toLowerCase(Locale.ROOT).startsWith(lower)) out.add(n);
                }
            }
            return out;
        }
        if ("liste".startsWith(lower)) out.add("liste");
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (!online.equals(player) && online.getName().toLowerCase(Locale.ROOT).startsWith(lower)) {
                out.add(online.getName());
            }
        }
        Map<UUID, String> my = blocks.get(player.getUniqueId());
        if (my != null) {
            for (String n : my.values()) {
                if (n.toLowerCase(Locale.ROOT).startsWith(lower) && !out.contains(n)) out.add(n);
            }
        }
        return out;
    }

    private void send(CommandSender sender, String key, TagResolver... resolvers) {
        String base = "messages." + key;
        String type = messagesConfig.getString(base + ".type", "CHAT").trim().toUpperCase(Locale.ROOT);
        String textRaw = messagesConfig.getString(base + ".text", "");
        if (textRaw == null || textRaw.isBlank()) return;
        Component comp = MM.deserialize(textRaw, resolvers);
        if (!(sender instanceof Player player)) {
            sender.sendMessage(comp);
            return;
        }
        switch (type) {
            case "ACTIONBAR" -> player.sendActionBar(comp);
            case "TITLE" -> {
                String sub = messagesConfig.getString(base + ".subtitle", "");
                player.showTitle(Title.title(comp, MM.deserialize(sub != null ? sub : "", resolvers),
                        Title.Times.times(Duration.ofMillis(200), Duration.ofMillis(1800), Duration.ofMillis(300))));
            }
            default -> player.sendMessage(comp);
        }
    }
}
