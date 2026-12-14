package com.harukiyu.hellnahcore.economy;

import com.harukiyu.hellnahcore.util.TextUtil;
import org.jetbrains.annotations.NotNull;

/*
 * Immutable currency definition loaded from currencies.yml.
 */
public record CurrencyDefinition(
        @NotNull String id,
        @NotNull String displayName,
        @NotNull String symbol,
        boolean symbolPrefix,
        boolean decimals,
        double startingBalance,
        boolean payable,
        boolean vaultPrimary
) {

    /*
     * Formats an amount using this currency's symbol placement and decimal rules.
     */
    public @NotNull String format(double amount) {
        String num = TextUtil.formatNumber(amount, decimals);
        if (symbol.isBlank()) {
            return num + " " + displayName;
        }
        return symbolPrefix ? (symbol + num) : (num + " " + symbol);
    }

    /*
     * Normalizes an amount according to this currency's decimal precision.
     */
    public double normalize(double amount) {
        if (!decimals) {
            return Math.floor(Math.max(0.0, amount));
        }
        return Math.round(Math.max(0.0, amount) * 100.0) / 100.0;
    }
}
