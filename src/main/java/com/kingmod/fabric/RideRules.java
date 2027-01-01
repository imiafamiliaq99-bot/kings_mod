package com.kingmod.fabric;

import net.minecraft.world.entity.Entity;

/** Разрешение «сесть на игрока» действует только на время вызова из способности короля. */
public final class RideRules {
    private static Entity rider, mount;

    private RideRules() {}

    static void allow(Entity newRider, Entity newMount) {
        rider = newRider;
        mount = newMount;
    }

    static void clear() {
        rider = null;
        mount = null;
    }

    public static boolean allowed(Entity r, Entity m) {
        return r != null && r == rider && m == mount;
    }
}
