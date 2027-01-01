package com.kingmod.core;

import java.util.*;

/** Роли подданных. Всё сбрасывается при смене короля. */
public final class Court {
    public enum Role { SERVANT, BODYGUARD, JESTER, BELL_RINGER, JUMPER, COOK, PORTER }

    private final Map<UUID, EnumSet<Role>> roles = new HashMap<>();

    /** Повторное назначение снимает роль. Телохранитель только один. */
    public boolean toggle(UUID player, Role role) {
        if (has(player, role)) {
            roles.get(player).remove(role);
            return false;
        }
        if (role == Role.BODYGUARD) roles.values().forEach(s -> s.remove(Role.BODYGUARD));
        roles.computeIfAbsent(player, k -> EnumSet.noneOf(Role.class)).add(role);
        return true;
    }

    public boolean has(UUID player, Role role) {
        EnumSet<Role> s = roles.get(player);
        return s != null && s.contains(role);
    }

    public void forget(UUID player) { roles.remove(player); }
    public void clear() { roles.clear(); }
}
