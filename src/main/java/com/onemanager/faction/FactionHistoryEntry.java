package com.onemanager.faction;

import com.onemanager.data.CharacterWorldData;
import net.minecraft.nbt.CompoundTag;

import java.util.List;

/**
 * Single log entry in a faction's 2-day (2h 24m = 144 min = 172,800 ticks) history:
 * money income from residents, NPC recruitment, or NPC loss.
 */
public record FactionHistoryEntry(
        Type type,
        int delta,
        String description,
        String timestamp,
        long gameTick
) {
    /** 1 full OneHouse3 long cycle = 2h 24m = 144 min = 2 in-game days = 172,800 ticks. */
    public static final long HISTORY_DAY_TICKS = CharacterWorldData.TWO_DAY_CYCLE_TICKS;

    public static final String KEY_TYPE = "type";
    public static final String KEY_DELTA = "delta";
    public static final String KEY_DESC = "desc";
    public static final String KEY_TIME = "time";
    public static final String KEY_TICK = "tick";

    public enum Type {
        MONEY_INCOME,
        NPC_RECRUIT,
        NPC_LOSS;

        public static Type byName(String s) {
            if (s != null) {
                for (Type t : values()) {
                    if (t.name().equalsIgnoreCase(s)) {
                        return t;
                    }
                }
            }
            return MONEY_INCOME;
        }
    }

    public record HistorySummary(int totalMoneyDelta, int totalNpcDelta) {}

    public FactionHistoryEntry {
        type = type != null ? type : Type.MONEY_INCOME;
        description = description != null ? description : "";
        timestamp = timestamp != null ? timestamp : "";
        gameTick = Math.max(0L, gameTick);
    }

    public static HistorySummary computeSummary(List<FactionHistoryEntry> entries) {
        if (entries == null || entries.isEmpty()) {
            return new HistorySummary(0, 0);
        }
        int money = 0;
        int npcs = 0;
        for (FactionHistoryEntry e : entries) {
            if (e.type() == Type.MONEY_INCOME) {
                money += e.delta();
            } else {
                npcs += e.delta();
            }
        }
        return new HistorySummary(money, npcs);
    }

    public CompoundTag toNBT() {
        CompoundTag tag = new CompoundTag();
        tag.putString(KEY_TYPE, type.name());
        tag.putInt(KEY_DELTA, delta);
        tag.putString(KEY_DESC, description);
        tag.putString(KEY_TIME, timestamp);
        tag.putLong(KEY_TICK, gameTick);
        return tag;
    }

    public static FactionHistoryEntry fromNBT(CompoundTag tag) {
        if (tag == null) {
            return new FactionHistoryEntry(Type.MONEY_INCOME, 0, "", "", 0L);
        }
        Type type = Type.byName(tag.getString(KEY_TYPE));
        int delta = tag.getInt(KEY_DELTA);
        String desc = tag.getString(KEY_DESC);
        String time = tag.getString(KEY_TIME);
        long tick = tag.getLong(KEY_TICK);
        return new FactionHistoryEntry(type, delta, desc, time, tick);
    }
}
