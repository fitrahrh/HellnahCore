package com.harukiyu.hellnahcore.economy;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.database.DatabaseManager;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.ServicePriority;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/*
 * Standalone asynchronous multi-currency economy engine backed by currencies.yml and hn_balances.
 * Automatically registers HellnahVaultEconomy as the Vault Economy provider when enabled.
 */
public final class EconomyManager {

    private final HellnahCore plugin;
    private final DatabaseManager db;
    private final File currenciesFile;

    private final Map<String, CurrencyDefinition> currencies = new LinkedHashMap<>();
    private final Map<UUID, Map<String, Double>> balances = new ConcurrentHashMap<>();
    private final Map<UUID, String> cachedUsernames = new ConcurrentHashMap<>();
    private CurrencyDefinition primaryCurrency;
    private @Nullable HellnahVaultEconomy vaultProvider;
    private @Nullable PlayerPointsBridge playerPointsBridge;

    /*
     * Initializes currencies from currencies.yml, loads balances asynchronously, and hooks Vault.
     */
    public EconomyManager(@NotNull HellnahCore plugin, @NotNull DatabaseManager db) {
        this.plugin = plugin;
        this.db = db;
        this.currenciesFile = new File(plugin.getDataFolder(), "currencies.yml");
        reloadCurrencies();
        loadBalancesAsync();
        registerVaultProvider();
    }

    /*
     * Reloads all currency definitions from currencies.yml.
     */
    public synchronized void reloadCurrencies() {
        plugin.getConfigManager().ensureResource("currencies.yml");
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(currenciesFile);
        currencies.clear();
        primaryCurrency = null;

        ConfigurationSection sec = yaml.getConfigurationSection("currencies");
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                ConfigurationSection sub = sec.getConfigurationSection(key);
                if (sub == null) {
                    continue;
                }
                String id = key.trim().toLowerCase(Locale.ROOT);
                CurrencyDefinition def = new CurrencyDefinition(
                        id,
                        sub.getString("display-name", id),
                        sub.getString("symbol", "$"),
                        sub.getBoolean("symbol-prefix", true),
                        sub.getBoolean("decimals", true),
                        Math.max(0.0, sub.getDouble("starting-balance", 0.0)),
                        sub.getBoolean("payable", true),
                        sub.getBoolean("vault-primary", false)
                );
                currencies.put(id, def);
                if (def.vaultPrimary() && primaryCurrency == null) {
                    primaryCurrency = def;
                }
            }
        }
        if (currencies.isEmpty()) {
            CurrencyDefinition fallback = new CurrencyDefinition("money", "Money", "$", true, true, 500.0, true, true);
            currencies.put("money", fallback);
            primaryCurrency = fallback;
        } else if (primaryCurrency == null) {
            primaryCurrency = currencies.values().iterator().next();
        }
    }

    /*
     * Registers HellnahVaultEconomy with Bukkit ServicesManager if Vault is present and configured.
     */
    public void registerVaultProvider() {
        if (!plugin.getConfig().getBoolean("economy.register-vault-provider", true)) {
            return;
        }
        if (!Bukkit.getPluginManager().isPluginEnabled("Vault")) {
            return;
        }
        try {
            this.vaultProvider = new HellnahVaultEconomy(plugin, this);
            Bukkit.getServicesManager().register(Economy.class, vaultProvider, plugin, ServicePriority.High);
            plugin.getVaultHook().refresh();
            plugin.getLogger().info("Registered HellnahCore primary currency as Vault Economy provider.");
        } catch (Throwable ignored) {
        }
    }

    /*
     * Loads all stored player balances from hn_balances asynchronously on startup.
     */
    public void loadBalancesAsync() {
        db.executeAsync(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("SELECT * FROM " + db.getPrefix() + "balances");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    UUID uuid = UUID.fromString(rs.getString("player_uuid"));
                    String cur = rs.getString("currency_id").toLowerCase(Locale.ROOT);
                    String user = rs.getString("username");
                    double bal = rs.getDouble("balance");
                    cachedUsernames.put(uuid, user);
                    balances.computeIfAbsent(uuid, k -> new ConcurrentHashMap<>()).put(cur, bal);
                }
            }
        });
    }

    /*
     * Returns the primary Vault-bound currency definition.
     */
    public @NotNull CurrencyDefinition getPrimaryCurrency() {
        return primaryCurrency;
    }

    /*
     * Finds a currency definition by lowercase ID.
     */
    /*
     * Attaches the optional external PlayerPoints MySQL bridge for synchronized hn-saldo access.
     */
    public void setPlayerPointsBridge(@Nullable PlayerPointsBridge playerPointsBridge) {
        this.playerPointsBridge = playerPointsBridge;
    }

    /*
     * Returns whether the given currency should delegate reads and writes to PlayerPointsBridge.
     */
    private boolean isBridgeCurrency(@NotNull CurrencyDefinition def) {
        return playerPointsBridge != null
                && playerPointsBridge.isActive()
                && playerPointsBridge.matchesCurrency(def.id());
    }

    public @Nullable CurrencyDefinition getCurrency(@Nullable String id) {
        if (id == null || id.isBlank()) {
            return primaryCurrency;
        }
        String normalized = id.trim().toLowerCase(Locale.ROOT);
        CurrencyDefinition direct = currencies.get(normalized);
        if (direct != null) {
            return direct;
        }
        if (normalized.equals("hnsaldo") || normalized.equals("hn_saldo")) {
            return currencies.get("hn-saldo");
        }
        if (playerPointsBridge != null && playerPointsBridge.matchesCurrency(normalized)) {
            return currencies.get(playerPointsBridge.getLinkedCurrencyId());
        }
        return null;
    }

    /*
     * Returns all registered currencies.
     */
    public @NotNull Collection<CurrencyDefinition> getCurrencies() {
        return currencies.values();
    }

    /*
     * Dynamically creates a new currency and saves it to currencies.yml.
     */
    public synchronized boolean createCurrency(@NotNull String rawId,
                                               @NotNull String displayName,
                                               @NotNull String symbol,
                                               double startBalance) {
        String id = rawId.trim().toLowerCase(Locale.ROOT);
        if (!id.matches("^[a-z0-9_]{1,24}$") || currencies.containsKey(id)) {
            return false;
        }
        CurrencyDefinition def = new CurrencyDefinition(
                id, displayName, symbol, false, false, Math.max(0.0, startBalance), true, false
        );
        currencies.put(id, def);
        saveCurrencies();
        return true;
    }

    /*
     * Deletes a non-primary custom currency from currencies.yml.
     */
    public synchronized boolean deleteCurrency(@NotNull String rawId) {
        String id = rawId.trim().toLowerCase(Locale.ROOT);
        CurrencyDefinition existing = currencies.get(id);
        if (existing == null || existing.id().equals(primaryCurrency.id())) {
            return false;
        }
        currencies.remove(id);
        saveCurrencies();
        return true;
    }

    /*
     * Saves all current currency definitions back to currencies.yml.
     */
    private void saveCurrencies() {
        YamlConfiguration yaml = new YamlConfiguration();
        for (CurrencyDefinition def : currencies.values()) {
            String path = "currencies." + def.id();
            yaml.set(path + ".display-name", def.displayName());
            yaml.set(path + ".symbol", def.symbol());
            yaml.set(path + ".symbol-prefix", def.symbolPrefix());
            yaml.set(path + ".decimals", def.decimals());
            yaml.set(path + ".starting-balance", def.startingBalance());
            yaml.set(path + ".payable", def.payable());
            yaml.set(path + ".vault-primary", def.vaultPrimary());
        }
        plugin.getConfigManager().saveYaml(yaml, currenciesFile);
    }

    /*
     * Returns a player's current balance for a given currency ID, initializing starting balance if absent.
     */
    public double getBalance(@NotNull UUID uuid, @NotNull String currencyId) {
        CurrencyDefinition def = getCurrency(currencyId);
        if (def == null) {
            return 0.0;
        }
        if (isBridgeCurrency(def)) {
            return playerPointsBridge.getCachedPoints(uuid);
        }
        Map<String, Double> map = balances.computeIfAbsent(uuid, k -> new ConcurrentHashMap<>());
        return map.computeIfAbsent(def.id(), k -> def.startingBalance());
    }

    /*
     * Returns whether a player holds at least the requested amount in a currency.
     */
    public boolean has(@NotNull UUID uuid, @NotNull String currencyId, double amount) {
        return getBalance(uuid, currencyId) + 0.0001 >= amount;
    }

    /*
     * Deposits a positive amount into a player's currency account asynchronously.
     */
    public boolean deposit(@NotNull UUID uuid, @NotNull String username, @NotNull String currencyId, double amount) {
        CurrencyDefinition def = getCurrency(currencyId);
        if (def == null || amount <= 0.0 || Double.isNaN(amount) || Double.isInfinite(amount)) {
            return false;
        }
        if (isBridgeCurrency(def)) {
            int delta = (int) Math.round(def.normalize(amount));
            if (delta <= 0) {
                return false;
            }
            return playerPointsBridge.offsetPoints(uuid, delta, "HellnahCore deposit (" + username + ")");
        }
        double next = def.normalize(getBalance(uuid, def.id()) + amount);
        setBalance(uuid, username, def.id(), next);
        return true;
    }

    /*
     * Withdraws a positive amount from a player's currency account if sufficient funds exist.
     */
    public boolean withdraw(@NotNull UUID uuid, @NotNull String username, @NotNull String currencyId, double amount) {
        CurrencyDefinition def = getCurrency(currencyId);
        if (def == null || amount <= 0.0 || Double.isNaN(amount) || Double.isInfinite(amount)) {
            return false;
        }
        if (isBridgeCurrency(def)) {
            int delta = (int) Math.round(def.normalize(amount));
            if (delta <= 0) {
                return false;
            }
            return playerPointsBridge.offsetPoints(uuid, -delta, "HellnahCore withdraw (" + username + ")");
        }
        double current = getBalance(uuid, def.id());
        if (current + 0.0001 < amount) {
            return false;
        }
        setBalance(uuid, username, def.id(), def.normalize(Math.max(0.0, current - amount)));
        return true;
    }

    /*
     * Sets a player's balance for a currency and persists asynchronously to hn_balances.
     */
    public void setBalance(@NotNull UUID uuid, @NotNull String username, @NotNull String currencyId, double amount) {
        CurrencyDefinition def = getCurrency(currencyId);
        if (def == null) {
            return;
        }
        if (isBridgeCurrency(def)) {
            int next = Math.max(0, (int) Math.round(def.normalize(amount)));
            playerPointsBridge.setPoints(uuid, next, "HellnahCore set (" + username + ")");
            return;
        }
        double normalized = def.normalize(Math.max(0.0, amount));
        cachedUsernames.put(uuid, username);
        balances.computeIfAbsent(uuid, k -> new ConcurrentHashMap<>()).put(def.id(), normalized);

        long now = System.currentTimeMillis();
        db.executeAsync(conn -> {
            String sql = db.isMysql()
                    ? "INSERT INTO " + db.getPrefix() + "balances (player_uuid, currency_id, username, balance, updated_at) VALUES (?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE username=VALUES(username), balance=VALUES(balance), updated_at=VALUES(updated_at)"
                    : "INSERT OR REPLACE INTO " + db.getPrefix() + "balances (player_uuid, currency_id, username, balance, updated_at) VALUES (?, ?, ?, ?, ?)";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                ps.setString(2, def.id());
                ps.setString(3, username);
                ps.setDouble(4, normalized);
                ps.setLong(5, now);
                ps.executeUpdate();
            }
        });
    }

    /*
     * Transfers currency between two players atomically in memory and persists asynchronously.
     */
    public boolean transfer(@NotNull UUID fromUuid,
                            @NotNull String fromName,
                            @NotNull UUID toUuid,
                            @NotNull String toName,
                            @NotNull String currencyId,
                            double amount) {
        CurrencyDefinition def = getCurrency(currencyId);
        if (def == null || !def.payable() || amount <= 0.0) {
            return false;
        }
        if (!withdraw(fromUuid, fromName, def.id(), amount)) {
            return false;
        }
        deposit(toUuid, toName, def.id(), amount);
        return true;
    }

    /*
     * Returns a snapshot of all known player balances for a given currency ID (for leaderboards).
     */
    public @NotNull Map<String, Double> getLeaderboardSnapshot(@NotNull String currencyId) {
        CurrencyDefinition def = getCurrency(currencyId);
        if (def == null) {
            return Map.of();
        }
        if (isBridgeCurrency(def)) {
            return playerPointsBridge.getLeaderboardSnapshot();
        }
        Map<String, Double> snapshot = new LinkedHashMap<>();
        for (Map.Entry<UUID, Map<String, Double>> entry : balances.entrySet()) {
            UUID uuid = entry.getKey();
            Double val = entry.getValue().get(def.id());
            if (val == null) {
                continue;
            }
            String name = cachedUsernames.get(uuid);
            if (name == null) {
                OfflinePlayer op = Bukkit.getOfflinePlayer(uuid);
                name = op.getName() != null ? op.getName() : uuid.toString().substring(0, 8);
            }
            snapshot.put(name, val);
        }
        return snapshot;
    }
}
