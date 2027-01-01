package com.kingmod.core;

public enum RoyalEvent {
    CHICKENS("Нашествие куриц", 30),
    REVERSE("День наоборот", 20),
    CIRCUS("Великий цирк", 30),
    WEDDING("Королевская свадьба", 60),
    JUBILATION("Народное ликование", 10),
    LUCK("Королевская удача", 30),
    ALL_SERVANTS("Все — слуги!", 30),
    KING_SICK("Король заболел", 15),
    FAN("Королевский фанат", 30);

    public final String title;
    public final int seconds;

    RoyalEvent(String title, int seconds) {
        this.title = title;
        this.seconds = seconds;
    }
}
