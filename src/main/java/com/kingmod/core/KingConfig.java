package com.kingmod.core;

import java.util.Properties;

/** Все настраиваемые параметры. Некорректные значения заменяются значениями по умолчанию. */
public record KingConfig(int reignSeconds, int serviceSeconds, int serviceReward, int servicePaymentsPerReign,
                         int treasuryStipend, int treasuryStipendCap, int maxTip, int eventIntervalSeconds,
                         double eventChance, int payPeriodMinutes, int uprisingKillReward) {

    public static KingConfig defaults() {
        return from(new Properties());
    }

    public static KingConfig from(Properties p) {
        return new KingConfig(
                integer(p, "reignSeconds", 60, 10),
                integer(p, "serviceSeconds", 30, 5),
                integer(p, "serviceReward", 5, 0),
                integer(p, "servicePaymentsPerReign", 2, 0),
                integer(p, "treasuryStipend", 20, 0),
                integer(p, "treasuryStipendCap", 500, 0),
                integer(p, "maxTip", 25, 1),
                integer(p, "eventIntervalSeconds", 45, 5),
                chance(p, "eventChance", 0.35),
                integer(p, "payPeriodMinutes", 10, 1),
                integer(p, "uprisingKillReward", 50, 0));
    }

    private static int integer(Properties p, String key, int fallback, int min) {
        try {
            return Math.max(min, Integer.parseInt(p.getProperty(key, "").trim()));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static double chance(Properties p, String key, double fallback) {
        try {
            double v = Double.parseDouble(p.getProperty(key, "").trim());
            return v >= 0 && v <= 1 ? v : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
