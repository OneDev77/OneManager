package com.onemanager.faction;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * Persistent record for an individual custom State Villager synced from OneTrade
 * (displayed on the Influence Board, Faction Followers tab, and Villager Dossier).
 */
public class NpcVillagerEntry {

    public static final int MINUTES_PER_GAME_DAY = 72;
    public static final int DEFAULT_SPROTA_COOLDOWN_MINUTES = 24; // 3x per 72-minute day

    public enum IncomeType {
        SPROTA("Шпоры ($PR)"),
        STATE_BRAND("Гос. Марки"),
        ITEM("Предмет");

        private final String displayName;

        IncomeType(String displayName) {
            this.displayName = displayName;
        }

        public String getDisplayName() {
            return displayName;
        }

        public static IncomeType fromString(String raw) {
            if (raw == null || raw.isEmpty()) return SPROTA;
            try {
                return IncomeType.valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                return SPROTA;
            }
        }
    }

    private static final String KEY_ID = "id";
    private static final String KEY_NAME = "name";
    private static final String KEY_PROFESSION = "profession";
    private static final String KEY_RANK = "rank";
    private static final String KEY_LOCATION = "location";
    private static final String KEY_FACTION_ID = "faction_id";
    private static final String KEY_RECRUITED_DATE = "recruited_date";
    private static final String KEY_RECRUITED_DAY = "recruited_day";
    private static final String KEY_WEEKLY_INCOME = "weekly_income";
    private static final String KEY_INCOME_TYPE = "income_type";
    private static final String KEY_INCOME_ITEM_ID = "income_item_id";
    private static final String KEY_INCOME_AMOUNT = "income_amount";
    private static final String KEY_INCOME_COOLDOWN_MIN = "income_cooldown_min";
    private static final String KEY_CUSTOM_VILLAGER = "custom_villager";

    private final UUID id;
    private String name;
    private String profession;
    private int rank;
    private String location;
    @Nullable
    private UUID factionId;
    private String recruitedDate;
    private int recruitedDay;
    private int weeklyIncome;
    private IncomeType incomeType;
    private String incomeItemId;
    private int incomeAmount;
    private int incomeCooldownMinutes;
    private boolean customVillager;

    public NpcVillagerEntry(
            UUID id,
            String name,
            String profession,
            int rank,
            String location,
            @Nullable UUID factionId,
            String recruitedDate,
            int recruitedDay
    ) {
        this(
                id, name, profession, rank, location, factionId, recruitedDate, recruitedDay,
                defaultWeeklyIncomeForRank(rank),
                IncomeType.SPROTA, "", defaultCycleAmountForRank(rank), DEFAULT_SPROTA_COOLDOWN_MINUTES, true
        );
    }

    public NpcVillagerEntry(
            UUID id,
            String name,
            String profession,
            int rank,
            String location,
            @Nullable UUID factionId,
            String recruitedDate,
            int recruitedDay,
            int weeklyIncome
    ) {
        this(
                id, name, profession, rank, location, factionId, recruitedDate, recruitedDay,
                weeklyIncome,
                IncomeType.SPROTA, "", defaultCycleAmountForRank(rank), DEFAULT_SPROTA_COOLDOWN_MINUTES, true
        );
    }

    public NpcVillagerEntry(
            UUID id,
            String name,
            String profession,
            int rank,
            String location,
            @Nullable UUID factionId,
            String recruitedDate,
            int recruitedDay,
            int weeklyIncome,
            IncomeType incomeType,
            String incomeItemId,
            int incomeAmount,
            int incomeCooldownMinutes,
            boolean customVillager
    ) {
        this.id = Objects.requireNonNullElseGet(id, UUID::randomUUID);
        this.name = cleanText(name, "Житель");
        this.profession = cleanText(profession, "Безработный");
        this.rank = clampRank(rank);
        this.location = cleanText(location, "Поселение");
        this.factionId = factionId;
        this.recruitedDate = factionId != null ? cleanText(recruitedDate, "День 1") : "";
        this.recruitedDay = factionId != null ? Math.max(1, recruitedDay) : 0;
        this.incomeType = incomeType != null ? incomeType : IncomeType.SPROTA;
        this.incomeItemId = incomeItemId != null ? incomeItemId.trim() : "";
        this.incomeAmount = Math.max(0, incomeAmount);
        this.incomeCooldownMinutes = Math.max(1, incomeCooldownMinutes);
        this.weeklyIncome = Math.max(0, weeklyIncome);
        this.customVillager = customVillager;
    }

    private static String cleanText(String value, String fallback) {
        if (value == null) return fallback;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? fallback : trimmed;
    }

    public static int clampRank(int rank) {
        return Math.max(1, Math.min(5, rank));
    }

    /**
     * Standard 5 vanilla villager levels (matching vanilla Russian localization).
     */
    public static String formatRank(int rank) {
        int clamped = clampRank(rank);
        return switch (clamped) {
            case 1 -> "Новичок (1)";
            case 2 -> "Подмастерье (2)";
            case 3 -> "Ремесленник (3)";
            case 4 -> "Эксперт (4)";
            case 5 -> "Мастер (5)";
            default -> "Новичок (1)";
        };
    }

    public static int defaultCycleAmountForRank(int rank) {
        return switch (clampRank(rank)) {
            case 1 -> 5;
            case 2 -> 9;
            case 3 -> 14;
            case 4 -> 20;
            case 5 -> 30;
            default -> 5;
        };
    }

    public static int defaultWeeklyIncomeForRank(int rank) {
        return switch (clampRank(rank)) {
            case 1 -> 15;
            case 2 -> 25;
            case 3 -> 40;
            case 4 -> 60;
            case 5 -> 85;
            default -> 25;
        };
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = cleanText(name, "Житель");
    }

    public String getProfession() {
        return profession;
    }

    public void setProfession(String profession) {
        this.profession = cleanText(profession, "Безработный");
    }

    public int getRank() {
        return rank;
    }

    public void setRank(int rank) {
        this.rank = clampRank(rank);
    }

    public String formatRank() {
        return formatRank(this.rank);
    }

    public String getLocation() {
        return location;
    }

    public void setLocation(String location) {
        this.location = cleanText(location, "Поселение");
    }

    @Nullable
    public UUID getFactionId() {
        return factionId;
    }

    public void setFactionId(@Nullable UUID factionId) {
        this.factionId = factionId;
        if (factionId == null) {
            this.recruitedDate = "";
            this.recruitedDay = 0;
        }
    }

    public boolean isRecruited() {
        return factionId != null;
    }

    public String getRecruitedDate() {
        return recruitedDate;
    }

    public void setRecruitedDate(String recruitedDate) {
        this.recruitedDate = this.factionId != null && recruitedDate != null ? recruitedDate.trim() : "";
    }

    public int getRecruitedDay() {
        return recruitedDay;
    }

    public void setRecruitedDay(int recruitedDay) {
        this.recruitedDay = this.factionId != null ? Math.max(1, recruitedDay) : 0;
    }

    public int getDaysRecruited(int currentTotalDays) {
        if (this.factionId == null || this.recruitedDay <= 0) {
            return 0;
        }
        return Math.max(0, currentTotalDays - this.recruitedDay);
    }

    public int getWeeklyIncome() {
        return weeklyIncome;
    }

    public void setWeeklyIncome(int weeklyIncome) {
        this.weeklyIncome = Math.max(0, weeklyIncome);
    }

    public IncomeType getIncomeType() {
        return incomeType;
    }

    public void setIncomeType(IncomeType incomeType) {
        this.incomeType = incomeType != null ? incomeType : IncomeType.SPROTA;
    }

    public String getIncomeItemId() {
        return incomeItemId;
    }

    public void setIncomeItemId(String incomeItemId) {
        this.incomeItemId = incomeItemId != null ? incomeItemId.trim() : "";
    }

    public int getIncomeAmount() {
        return incomeAmount;
    }

    public void setIncomeAmount(int incomeAmount) {
        this.incomeAmount = Math.max(0, incomeAmount);
    }

    public int getIncomeCooldownMinutes() {
        return incomeCooldownMinutes;
    }

    public void setIncomeCooldownMinutes(int incomeCooldownMinutes) {
        this.incomeCooldownMinutes = Math.max(1, incomeCooldownMinutes);
    }

    public boolean isCustomVillager() {
        return customVillager;
    }

    public void setCustomVillager(boolean customVillager) {
        this.customVillager = customVillager;
    }

    public String formatCooldownLabel() {
        if (incomeCooldownMinutes >= MINUTES_PER_GAME_DAY && incomeCooldownMinutes % MINUTES_PER_GAME_DAY == 0) {
            int days = incomeCooldownMinutes / MINUTES_PER_GAME_DAY;
            return days + " дн.";
        }
        return incomeCooldownMinutes + " мин";
    }

    public String formatIncomeMarkerText() {
        if (incomeAmount <= 0) {
            return "Без дохода";
        }
        String unit = switch (incomeType) {
            case SPROTA -> "$PR";
            case STATE_BRAND -> "мар.";
            case ITEM -> "шт.";
        };
        return "+" + incomeAmount + " " + unit + " / " + formatCooldownLabel();
    }

    public CompoundTag toNBT() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID(KEY_ID, id);
        tag.putString(KEY_NAME, name);
        tag.putString(KEY_PROFESSION, profession);
        tag.putInt(KEY_RANK, rank);
        tag.putString(KEY_LOCATION, location);
        tag.putInt(KEY_WEEKLY_INCOME, weeklyIncome);
        tag.putString(KEY_INCOME_TYPE, incomeType.name());
        tag.putString(KEY_INCOME_ITEM_ID, incomeItemId);
        tag.putInt(KEY_INCOME_AMOUNT, incomeAmount);
        tag.putInt(KEY_INCOME_COOLDOWN_MIN, incomeCooldownMinutes);
        tag.putBoolean(KEY_CUSTOM_VILLAGER, customVillager);
        if (factionId != null) {
            tag.putUUID(KEY_FACTION_ID, factionId);
            tag.putString(KEY_RECRUITED_DATE, recruitedDate);
            tag.putInt(KEY_RECRUITED_DAY, recruitedDay);
        } else {
            tag.putString(KEY_RECRUITED_DATE, "");
            tag.putInt(KEY_RECRUITED_DAY, 0);
        }
        return tag;
    }

    public static NpcVillagerEntry fromNBT(CompoundTag tag) {
        UUID id = tag.hasUUID(KEY_ID) ? tag.getUUID(KEY_ID) : UUID.randomUUID();
        String name = tag.contains(KEY_NAME, Tag.TAG_STRING) ? tag.getString(KEY_NAME) : "Житель";
        String profession = tag.contains(KEY_PROFESSION, Tag.TAG_STRING) ? tag.getString(KEY_PROFESSION) : "Безработный";
        int rank = tag.contains(KEY_RANK, Tag.TAG_ANY_NUMERIC) ? tag.getInt(KEY_RANK) : 1;
        String location = tag.contains(KEY_LOCATION, Tag.TAG_STRING) ? tag.getString(KEY_LOCATION) : "Поселение";
        UUID factionId = tag.hasUUID(KEY_FACTION_ID) ? tag.getUUID(KEY_FACTION_ID) : null;
        String recruitedDate = tag.contains(KEY_RECRUITED_DATE, Tag.TAG_STRING) ? tag.getString(KEY_RECRUITED_DATE) : "";
        int recruitedDay = tag.contains(KEY_RECRUITED_DAY, Tag.TAG_ANY_NUMERIC) ? tag.getInt(KEY_RECRUITED_DAY) : 0;
        int weeklyIncome = tag.contains(KEY_WEEKLY_INCOME, Tag.TAG_ANY_NUMERIC)
                ? tag.getInt(KEY_WEEKLY_INCOME)
                : defaultWeeklyIncomeForRank(rank);
        IncomeType incomeType = tag.contains(KEY_INCOME_TYPE, Tag.TAG_STRING)
                ? IncomeType.fromString(tag.getString(KEY_INCOME_TYPE))
                : IncomeType.SPROTA;
        String incomeItemId = tag.contains(KEY_INCOME_ITEM_ID, Tag.TAG_STRING) ? tag.getString(KEY_INCOME_ITEM_ID) : "";
        int incomeAmount = tag.contains(KEY_INCOME_AMOUNT, Tag.TAG_ANY_NUMERIC)
                ? tag.getInt(KEY_INCOME_AMOUNT)
                : defaultCycleAmountForRank(rank);
        int incomeCooldownMin = tag.contains(KEY_INCOME_COOLDOWN_MIN, Tag.TAG_ANY_NUMERIC)
                ? tag.getInt(KEY_INCOME_COOLDOWN_MIN)
                : DEFAULT_SPROTA_COOLDOWN_MINUTES;
        boolean customVillager = tag.contains(KEY_CUSTOM_VILLAGER, Tag.TAG_BYTE)
                && tag.getBoolean(KEY_CUSTOM_VILLAGER);
        return new NpcVillagerEntry(
                id, name, profession, rank, location, factionId, recruitedDate, recruitedDay,
                weeklyIncome, incomeType, incomeItemId, incomeAmount, incomeCooldownMin, customVillager
        );
    }
}
