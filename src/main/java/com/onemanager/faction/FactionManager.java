package com.onemanager.faction;

import com.onemanager.data.CharacterWorldData;
import com.onemanager.data.PlayerCharacterData;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Shared (client + server) faction influence math, sorting, member lookups, and starter seeding.
 */
public final class FactionManager {

    public static final int DEFAULT_TEST_TOTAL_NPC = 0;
    public static final int DEFAULT_TEST_NEUTRAL_NPC = 0;

    public static final int[] DEFAULT_PALETTE = {
            0x2B7EC1, // Arcane Blue
            0xC93030, // Crimson
            0x3BA54A, // Emerald
            0xE88B1A, // Amber
            0x8E44AD, // Royal Violet
            0x16A085, // Teal
            0xD4AF37, // Gold
            0xE84393  // Rose
    };

    private FactionManager() {}

    public static int pickPaletteColor(int index) {
        return DEFAULT_PALETTE[Math.abs(index) % DEFAULT_PALETTE.length];
    }

    /**
     * Effective total NPC count in the settlement, guaranteed >= sum(recruited) + neutral.
     */
    public static int getEffectiveTotalNpcPopulation(CharacterWorldData worldData) {
        if (worldData == null) return 0;
        int sumRecruited = 0;
        for (FactionData f : worldData.getAllFactions()) {
            sumRecruited += Math.max(0, f.getRecruitedNpcCount());
        }
        int neutral = Math.max(0, worldData.getNeutralNpcCount());
        return Math.max(worldData.getTotalNpcPopulation(), sumRecruited + neutral);
    }

    /**
     * Integer influence percentage (0..100) for a faction based on its recruited NPC count.
     */
    public static int getInfluencePercent(CharacterWorldData worldData, FactionData faction) {
        if (worldData == null || faction == null) return 0;
        int total = getEffectiveTotalNpcPopulation(worldData);
        if (total <= 0) return 0;
        return Math.max(0, Math.min(100, Math.round((faction.getRecruitedNpcCount() * 100.0f) / total)));
    }

    /**
     * Exact influence share [0.0..1.0] for rendering donut segments.
     */
    public static double getInfluenceShare(CharacterWorldData worldData, FactionData faction) {
        if (worldData == null || faction == null) return 0.0;
        int total = getEffectiveTotalNpcPopulation(worldData);
        if (total <= 0) return 0.0;
        return Math.max(0.0, faction.getRecruitedNpcCount() / (double) total);
    }

    public static int getNeutralPercent(CharacterWorldData worldData) {
        if (worldData == null) return 0;
        int total = getEffectiveTotalNpcPopulation(worldData);
        if (total <= 0) return 0;
        return Math.max(0, Math.min(100, Math.round((Math.max(0, worldData.getNeutralNpcCount()) * 100.0f) / total)));
    }

    /**
     * IDs of the dominant faction(s) — those with the strictly highest recruitedNpcCount > 0.
     */
    public static Set<UUID> getDominantFactionIds(CharacterWorldData worldData) {
        Set<UUID> result = new HashSet<>();
        if (worldData == null) return result;
        int maxNpc = 0;
        for (FactionData f : worldData.getAllFactions()) {
            if (f.getRecruitedNpcCount() > maxNpc) {
                maxNpc = f.getRecruitedNpcCount();
            }
        }
        if (maxNpc <= 0) return result;
        for (FactionData f : worldData.getAllFactions()) {
            if (f.getRecruitedNpcCount() == maxNpc) {
                result.add(f.getId());
            }
        }
        return result;
    }

    /**
     * Returns all factions sorted by recruitedNpcCount DESC, createdAt ASC, name ASC.
     */
    public static List<FactionData> getFactionsSortedByInfluence(CharacterWorldData worldData) {
        if (worldData == null) return List.of();
        List<FactionData> list = new ArrayList<>(worldData.getAllFactions());
        list.sort(Comparator.comparingInt(FactionData::getRecruitedNpcCount).reversed()
                .thenComparingLong(FactionData::getCreatedAt)
                .thenComparing(FactionData::getName, String.CASE_INSENSITIVE_ORDER));
        return list;
    }

    public static int getPlayerMemberCount(CharacterWorldData worldData, UUID factionId) {
        if (worldData == null || factionId == null) return 0;
        String idStr = factionId.toString();
        int count = 0;
        for (PlayerCharacterData pd : worldData.getAllPlayerData().values()) {
            if (idStr.equals(pd.getFactionId())) {
                count++;
            }
        }
        return count;
    }

    public static List<PlayerCharacterData> getFactionMembers(CharacterWorldData worldData, UUID factionId) {
        if (worldData == null || factionId == null) return List.of();
        String idStr = factionId.toString();
        List<PlayerCharacterData> members = new ArrayList<>();
        for (PlayerCharacterData pd : worldData.getAllPlayerData().values()) {
            if (idStr.equals(pd.getFactionId())) {
                members.add(pd);
            }
        }
        return members;
    }

    /**
     * Seeds the initial 4 test factions with 20 total NPCs:
     * 50% (10), 25% (5), 10% (2), 5% (1) + 2 neutral (10%).
     */
    public static void seedInitialTestFactions(CharacterWorldData worldData) {
        if (worldData == null) return;
        long baseTime = 1700000000000L;
        worldData.setTotalNpcPopulation(20);
        worldData.setNeutralNpcCount(2);

        FactionData mages = new FactionData(
                UUID.fromString("11111111-1111-4111-8111-111111111101"),
                "Гильдия Магов",
                "Хранители Тайного Знания",
                "Люди, Эльфы",
                "Объединение учёных, алхимиков и чародеев поселения.",
                "", "", 0x2B7EC1, true, "", FactionBannerData.empty(), 10, baseTime
        );
        FactionData knights = new FactionData(
                UUID.fromString("11111111-1111-4111-8111-111111111102"),
                "Орден Рыцарей",
                "Щит Государства",
                "Люди, Дворфы",
                "Воинское братство, стоящее на страже законов и порядка.",
                "", "", 0xC93030, true, "", FactionBannerData.empty(), 5, baseTime + 1
        );
        FactionData merchants = new FactionData(
                UUID.fromString("11111111-1111-4111-8111-111111111103"),
                "Союз Торговцев",
                "Золотые Весы",
                "Любые",
                "Купеческая гильдия, развивающая ремёсла, караваны и торговлю.",
                "", "", 0x3BA54A, true, "", FactionBannerData.empty(), 2, baseTime + 2
        );
        FactionData forest = new FactionData(
                UUID.fromString("11111111-1111-4111-8111-111111111104"),
                "Лесной Клан",
                "Клыки Леса",
                "Эльфы, Зверолюды",
                "Дети диких чащ, чтущие древние традиции и духов леса.",
                "", "", 0xE88B1A, true, "", FactionBannerData.empty(), 1, baseTime + 3
        );

        mages.setFoundedDay(1);
        mages.addHistoryEntry(new FactionHistoryEntry(FactionHistoryEntry.Type.MONEY_INCOME, 250, "Сбор подати с жителей (10 чел.)", "День 1 • 12:40", 10L));
        mages.addHistoryEntry(new FactionHistoryEntry(FactionHistoryEntry.Type.NPC_RECRUIT, 2, "Завербованы новые жители: 2 чел.", "День 1 • 12:15", 8L));
        mages.addHistoryEntry(new FactionHistoryEntry(FactionHistoryEntry.Type.NPC_LOSS, -1, "Потерян житель: -1 чел.", "День 1 • 11:30", 5L));
        mages.refreshPublicHistorySnapshot(10L);

        knights.setFoundedDay(1);
        knights.addHistoryEntry(new FactionHistoryEntry(FactionHistoryEntry.Type.MONEY_INCOME, 125, "Сбор подати с жителей (5 чел.)", "День 1 • 12:40", 10L));
        knights.addHistoryEntry(new FactionHistoryEntry(FactionHistoryEntry.Type.NPC_RECRUIT, 1, "Завербован новый житель: 1 чел.", "День 1 • 12:00", 6L));
        knights.refreshPublicHistorySnapshot(10L);

        merchants.setFoundedDay(1);
        merchants.addHistoryEntry(new FactionHistoryEntry(FactionHistoryEntry.Type.MONEY_INCOME, 60, "Торговый сбор с жителей (2 чел.)", "День 1 • 12:40", 10L));
        merchants.refreshPublicHistorySnapshot(10L);

        forest.setFoundedDay(1);
        forest.addHistoryEntry(new FactionHistoryEntry(FactionHistoryEntry.Type.MONEY_INCOME, 25, "Лесной оброк (1 чел.)", "День 1 • 12:40", 10L));
        forest.addHistoryEntry(new FactionHistoryEntry(FactionHistoryEntry.Type.NPC_LOSS, -1, "Житель покинул клан: -1 чел.", "День 1 • 11:45", 4L));
        forest.refreshPublicHistorySnapshot(10L);

        worldData.putSeededFaction(mages);
        worldData.putSeededFaction(knights);
        worldData.putSeededFaction(merchants);
        worldData.putSeededFaction(forest);
        worldData.setFactionsSeeded(true);
        seedNpcVillagersMatchingCounts(worldData);
    }

    public record VillagerGridLayout(int rows, int cols, int cellSize, int gap) {}

    /**
     * Computes a responsive villager-head grid layout capped at 3 rows maximum.
     * Dynamically scales down cell size and gap so any number of villagers fits within {@code maxWidthPx}.
     */
    public static VillagerGridLayout computeVillagerGridLayout(int villagerCount, int maxWidthPx) {
        if (villagerCount <= 0) {
            return new VillagerGridLayout(0, 0, 0, 0);
        }
        int safeMaxWidth = Math.max(80, maxWidthPx);
        int rows = villagerCount <= 10 ? 1 : (villagerCount <= 24 ? 2 : 3);
        int cols = (int) Math.ceil(villagerCount / (double) rows);
        int cellSize = rows == 1 ? 24 : (rows == 2 ? 22 : 18);
        int gap = rows == 1 ? 5 : (rows == 2 ? 4 : 3);

        while (cols > 1 && (cols * cellSize + (cols - 1) * gap) > safeMaxWidth && cellSize > 8) {
            cellSize--;
            if (cellSize <= 14 && gap > 2) {
                gap = 2;
            }
        }
        return new VillagerGridLayout(rows, cols, cellSize, gap);
    }

    private static final String[] SAMPLE_VILLAGER_NAMES = {
            "Алрик Ворн", "Мирабель Тейн", "Корвин Блек", "Лира Серебряная", "Тадеуш Грей",
            "Элоиза Шторм", "Годрик Стальной", "Сильвия Кров", "Бранд Железный", "Авелин Райт",
            "Даррен Холт", "Ровена Вейс", "Торвальд Дорн", "Селина Марш", "Каспар Финч",
            "Марта Брук", "Освин Вест", "Берта Крест", "Йенс Коваль", "Нейтан Лоу"
    };

    private static final String[] SAMPLE_PROFESSIONS = {
            "Алхимик", "Библиотекарь", "Кузнец", "Бронник", "Оружейник",
            "Картограф", "Фермер", "Торговец", "Каменщик", "Ткач",
            "Рыбак", "Кожевник", "Мясник", "Лучник", "Пастух",
            "Плотник", "Травник", "Стеклодув", "Ювелир", "Писарь"
    };

    private static final int[] SAMPLE_RANKS = {
            4, 3, 2, 5, 2,
            4, 3, 2, 1, 3,
            4, 3, 2, 4, 2,
            3, 2, 1, 2, 1
    };

    private static final String[] SAMPLE_LOCATIONS = {
            "Башня Арканов", "Квартал Магов", "Восточная Цитадель", "Северные ворота",
            "Торговая площадь", "Рыночные ряды", "Лесная застава", "Окраина поселения"
    };

    /**
     * Populates {@link CharacterWorldData#getNpcVillagers()} to match each faction's recruitedNpcCount
     * plus neutralNpcCount. Retained only for legacy unit tests; production worlds rely solely
     * on custom villagers synced from OneTrade.
     */
    public static void seedNpcVillagersMatchingCounts(CharacterWorldData worldData) {
        if (worldData == null) return;
        worldData.clearNpcVillagers();

        List<FactionData> sorted = getFactionsSortedByInfluence(worldData);
        int currentTotalDays = Math.max(1, worldData.getTotalDays());
        int index = 0;

        for (FactionData f : sorted) {
            int count = Math.max(0, f.getRecruitedNpcCount());
            String location = pickLocationForFaction(f);
            for (int k = 0; k < count; k++) {
                UUID id = UUID.nameUUIDFromBytes(("onemanager:npc:" + index).getBytes(StandardCharsets.UTF_8));
                String name = index < SAMPLE_VILLAGER_NAMES.length
                        ? SAMPLE_VILLAGER_NAMES[index]
                        : "Житель #" + (index + 1);
                String prof = SAMPLE_PROFESSIONS[index % SAMPLE_PROFESSIONS.length];
                int rank = SAMPLE_RANKS[index % SAMPLE_RANKS.length];
                int ageDays = (index * 3 + k) % Math.max(1, currentTotalDays + 14);
                int recDay = Math.max(1, currentTotalDays - (ageDays % Math.max(1, currentTotalDays)));
                String recDate = "День " + recDay;
                NpcVillagerEntry entry = new NpcVillagerEntry(
                        id, name, prof, rank, location, f.getId(), recDate, recDay
                );
                entry.setCustomVillager(false);
                worldData.addNpcVillager(entry);
                index++;
            }
        }

        int neutral = Math.max(0, worldData.getNeutralNpcCount());
        for (int n = 0; n < neutral; n++) {
            UUID id = UUID.nameUUIDFromBytes(("onemanager:npc:" + index).getBytes(StandardCharsets.UTF_8));
            String name = index < SAMPLE_VILLAGER_NAMES.length
                    ? SAMPLE_VILLAGER_NAMES[index]
                    : "Житель #" + (index + 1);
            String prof = SAMPLE_PROFESSIONS[index % SAMPLE_PROFESSIONS.length];
            int rank = SAMPLE_RANKS[index % SAMPLE_RANKS.length];
            String location = SAMPLE_LOCATIONS[6 + (n % 2)];
            NpcVillagerEntry entry = new NpcVillagerEntry(
                    id, name, prof, rank, location, null, "", 0
            );
            entry.setCustomVillager(false);
            worldData.addNpcVillager(entry);
            index++;
        }
    }

    private static String pickLocationForFaction(FactionData f) {
        String lower = f.getName().toLowerCase();
        if (lower.contains("маг")) return "Башня Арканов";
        if (lower.contains("рыцар")) return "Восточная Цитадель";
        if (lower.contains("торгов")) return "Торговая площадь";
        if (lower.contains("лес")) return "Лесная застава";
        return f.getResidence().isEmpty() ? "Центр поселения" : f.getResidence();
    }
}
