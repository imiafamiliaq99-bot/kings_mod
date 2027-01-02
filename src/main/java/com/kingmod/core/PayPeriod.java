package com.kingmod.core;

/** Окно, в пределах которого действуют лимиты выплат. Считается по часам и переживает перезапуск. */
public final class PayPeriod {
    private PayPeriod() {}

    public static long of(long epochMillis, int minutes) {
        return epochMillis / (minutes * 60_000L);
    }
}
