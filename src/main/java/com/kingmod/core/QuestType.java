package com.kingmod.core;

public enum QuestType {
    POTATOES("Картофельный налог", "Принесите королю 16 картофелин", 16, 15, 300),
    FOLLOW("Королевская свита", "Следуйте за королём 30 секунд", 30, 15, 120),
    TOWER("Зодчий", "Постройте башню из 5 блоков", 5, 15, 180),
    STAY_NEAR("Придворный", "Находитесь рядом с королём 40 секунд", 40, 15, 120),
    MOB_LOOT("Охотничьи трофеи", "Принесите 5 предметов, выпадающих из мобов", 5, 25, 300),
    VALUABLE("Дань", "Передайте королю ценный предмет", 1, 25, 300),
    COOK("Королевская кухня", "Приготовьте 8 единиц еды", 8, 15, 300),
    BOW("Поклоны", "Поклонитесь королю 10 раз", 10, 15, 90);

    public final String title, description;
    public final int goal, reward, limitSeconds;

    QuestType(String title, String description, int goal, int reward, int limitSeconds) {
        this.title = title;
        this.description = description;
        this.goal = goal;
        this.reward = reward;
        this.limitSeconds = limitSeconds;
    }
}
