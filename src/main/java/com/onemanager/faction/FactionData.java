package com.onemanager.faction;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Persistent world data entry for a player faction.
 */
public class FactionData {
    public static final String KEY_ID = "id";
    public static final String KEY_NAME = "name";
    public static final String KEY_SUBTITLE = "subtitle";
    public static final String KEY_RACES = "races";
    public static final String KEY_DESCRIPTION = "description";
    public static final String KEY_RESIDENCE = "residence";
    public static final String KEY_RESIDENCE_ADDRESS = "residence_address";
    public static final String KEY_COLOR_RGB = "color_rgb";
    public static final String KEY_OPEN_FOR_JOINING = "open_for_joining";
    public static final String KEY_LOGO_HASH = "logo_hash";
    public static final String KEY_BANNER = "banner";
    public static final String KEY_RECRUITED_NPC_COUNT = "recruited_npc_count";
    public static final String KEY_CREATED_AT = "created_at";
    public static final String KEY_FOUNDED_DAY = "founded_day";
    public static final String KEY_LIVE_HISTORY = "history_live";
    public static final String KEY_PUBLIC_HISTORY = "history_public_snapshot";
    public static final String KEY_LAST_SNAPSHOT_TICK = "history_snapshot_tick";

    public static final int MAX_HISTORY_ENTRIES = 200;

    public static final int MAX_NAME_LENGTH = 40;
    public static final int MAX_SUBTITLE_LENGTH = 60;
    public static final int MAX_RACES_LENGTH = 100;
    public static final int MAX_DESCRIPTION_LENGTH = 400;
    public static final int MAX_RESIDENCE_LENGTH = 80;
    public static final int MAX_RESIDENCE_ADDRESS_LENGTH = 120;

    private final UUID id;
    private String name;
    private String subtitle;
    private String races;
    private String description;
    private String residence;
    private String residenceAddress;
    private int colorRgb;
    private boolean openForJoining;
    private String logoHash;
    private FactionBannerData banner;
    private int recruitedNpcCount;
    private long createdAt;
    private int foundedDay = 1;
    private final List<FactionHistoryEntry> liveHistory = new ArrayList<>();
    private final List<FactionHistoryEntry> publicHistorySnapshot = new ArrayList<>();
    private long lastPublicSnapshotTick = 0L;

    public FactionData(UUID id, String name, String subtitle, String races, String description, int colorRgb) {
        this(id, name, subtitle, races, description, "", "", colorRgb, true, "", FactionBannerData.empty(), 0, System.currentTimeMillis());
    }

    public FactionData(
            UUID id,
            String name,
            String subtitle,
            String races,
            String description,
            String residence,
            String residenceAddress,
            int colorRgb,
            boolean openForJoining,
            String logoHash,
            FactionBannerData banner,
            int recruitedNpcCount,
            long createdAt
    ) {
        this.id = Objects.requireNonNull(id, "Faction id cannot be null");
        this.name = clampStr(name, MAX_NAME_LENGTH);
        this.subtitle = clampStr(subtitle, MAX_SUBTITLE_LENGTH);
        this.races = clampStr(races, MAX_RACES_LENGTH);
        this.description = clampStr(description, MAX_DESCRIPTION_LENGTH);
        this.residence = clampStr(residence, MAX_RESIDENCE_LENGTH);
        this.residenceAddress = clampStr(residenceAddress, MAX_RESIDENCE_ADDRESS_LENGTH);
        this.colorRgb = colorRgb & 0xFFFFFF;
        this.openForJoining = openForJoining;
        this.logoHash = logoHash != null ? logoHash : "";
        this.banner = banner != null ? banner.copy() : FactionBannerData.empty();
        this.recruitedNpcCount = Math.max(0, recruitedNpcCount);
        this.createdAt = createdAt > 0 ? createdAt : System.currentTimeMillis();
    }

    private static String clampStr(String s, int maxLen) {
        if (s == null) return "";
        String trimmed = s.trim();
        return trimmed.length() > maxLen ? trimmed.substring(0, maxLen) : trimmed;
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        String clean = clampStr(name, MAX_NAME_LENGTH);
        if (!clean.isEmpty()) {
            this.name = clean;
        }
    }

    public String getSubtitle() {
        return subtitle;
    }

    public void setSubtitle(String subtitle) {
        this.subtitle = clampStr(subtitle, MAX_SUBTITLE_LENGTH);
    }

    public String getRaces() {
        return races;
    }

    public void setRaces(String races) {
        this.races = clampStr(races, MAX_RACES_LENGTH);
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = clampStr(description, MAX_DESCRIPTION_LENGTH);
    }

    public String getResidence() {
        return residence;
    }

    public void setResidence(String residence) {
        this.residence = clampStr(residence, MAX_RESIDENCE_LENGTH);
    }

    public String getResidenceAddress() {
        return residenceAddress;
    }

    public void setResidenceAddress(String residenceAddress) {
        this.residenceAddress = clampStr(residenceAddress, MAX_RESIDENCE_ADDRESS_LENGTH);
    }

    public int getColorRgb() {
        return colorRgb & 0xFFFFFF;
    }

    public void setColorRgb(int colorRgb) {
        this.colorRgb = colorRgb & 0xFFFFFF;
    }

    public boolean isOpenForJoining() {
        return openForJoining;
    }

    public void setOpenForJoining(boolean openForJoining) {
        this.openForJoining = openForJoining;
    }

    public String getLogoHash() {
        return logoHash;
    }

    public void setLogoHash(String logoHash) {
        this.logoHash = logoHash != null ? logoHash : "";
    }

    public FactionBannerData getBanner() {
        return banner;
    }

    public void setBanner(FactionBannerData banner) {
        this.banner = banner != null ? banner.copy() : FactionBannerData.empty();
    }

    public int getRecruitedNpcCount() {
        return recruitedNpcCount;
    }

    public void setRecruitedNpcCount(int recruitedNpcCount) {
        this.recruitedNpcCount = Math.max(0, recruitedNpcCount);
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(long createdAt) {
        this.createdAt = createdAt;
    }

    public int getFoundedDay() {
        return Math.max(1, foundedDay);
    }

    public void setFoundedDay(int foundedDay) {
        this.foundedDay = Math.max(1, foundedDay);
    }

    public void addHistoryEntry(FactionHistoryEntry entry) {
        if (entry == null) return;
        this.liveHistory.add(0, entry);
        while (this.liveHistory.size() > MAX_HISTORY_ENTRIES) {
            this.liveHistory.remove(this.liveHistory.size() - 1);
        }
    }

    public List<FactionHistoryEntry> getLiveHistory() {
        return Collections.unmodifiableList(liveHistory);
    }

    /**
     * Returns live history entries within the last 2h 24m (172,800 ticks) window.
     */
    public List<FactionHistoryEntry> getRecentLiveHistory(long currentTick) {
        List<FactionHistoryEntry> recent = new ArrayList<>();
        for (FactionHistoryEntry e : liveHistory) {
            if (currentTick < e.gameTick() || (currentTick - e.gameTick()) <= FactionHistoryEntry.HISTORY_DAY_TICKS) {
                recent.add(e);
            }
        }
        return Collections.unmodifiableList(recent);
    }

    public List<FactionHistoryEntry> getPublicHistorySnapshot() {
        return Collections.unmodifiableList(publicHistorySnapshot);
    }

    public long getLastPublicSnapshotTick() {
        return lastPublicSnapshotTick;
    }

    /**
     * Copies the recent live history into the public snapshot (called once per 2 in-game days = 2h 24m).
     */
    public void refreshPublicHistorySnapshot(long currentTick) {
        this.publicHistorySnapshot.clear();
        this.publicHistorySnapshot.addAll(getRecentLiveHistory(currentTick));
        this.lastPublicSnapshotTick = Math.max(0L, currentTick);
    }

    public void addPublicSnapshotEntryDirect(FactionHistoryEntry entry) {
        if (entry != null) {
            this.publicHistorySnapshot.add(entry);
        }
    }

    public CompoundTag toNBT() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID(KEY_ID, id);
        tag.putString(KEY_NAME, name);
        tag.putString(KEY_SUBTITLE, subtitle);
        tag.putString(KEY_RACES, races);
        tag.putString(KEY_DESCRIPTION, description);
        tag.putString(KEY_RESIDENCE, residence);
        tag.putString(KEY_RESIDENCE_ADDRESS, residenceAddress);
        tag.putInt(KEY_COLOR_RGB, colorRgb & 0xFFFFFF);
        tag.putBoolean(KEY_OPEN_FOR_JOINING, openForJoining);
        tag.putString(KEY_LOGO_HASH, logoHash);
        tag.put(KEY_BANNER, banner.toNBT());
        tag.putInt(KEY_RECRUITED_NPC_COUNT, recruitedNpcCount);
        tag.putLong(KEY_CREATED_AT, createdAt);
        tag.putInt(KEY_FOUNDED_DAY, getFoundedDay());
        tag.putLong(KEY_LAST_SNAPSHOT_TICK, lastPublicSnapshotTick);

        ListTag liveList = new ListTag();
        for (FactionHistoryEntry e : liveHistory) {
            liveList.add(e.toNBT());
        }
        tag.put(KEY_LIVE_HISTORY, liveList);

        ListTag pubList = new ListTag();
        for (FactionHistoryEntry e : publicHistorySnapshot) {
            pubList.add(e.toNBT());
        }
        tag.put(KEY_PUBLIC_HISTORY, pubList);
        return tag;
    }

    public static FactionData fromNBT(CompoundTag tag) {
        UUID id;
        if (tag.hasUUID(KEY_ID)) {
            id = tag.getUUID(KEY_ID);
        } else if (tag.contains(KEY_ID, Tag.TAG_STRING)) {
            id = UUID.fromString(tag.getString(KEY_ID));
        } else {
            id = UUID.randomUUID();
        }
        String name = tag.getString(KEY_NAME);
        if (name == null || name.trim().isEmpty()) {
            name = "Фракция";
        }
        String subtitle = tag.getString(KEY_SUBTITLE);
        String races = tag.getString(KEY_RACES);
        String description = tag.getString(KEY_DESCRIPTION);
        String residence = tag.getString(KEY_RESIDENCE);
        String residenceAddress = tag.getString(KEY_RESIDENCE_ADDRESS);
        int colorRgb = tag.contains(KEY_COLOR_RGB, Tag.TAG_ANY_NUMERIC) ? (tag.getInt(KEY_COLOR_RGB) & 0xFFFFFF) : 0x3A86FF;
        boolean open = !tag.contains(KEY_OPEN_FOR_JOINING, Tag.TAG_BYTE) || tag.getBoolean(KEY_OPEN_FOR_JOINING);
        String logoHash = tag.getString(KEY_LOGO_HASH);
        FactionBannerData banner = tag.contains(KEY_BANNER, Tag.TAG_COMPOUND)
                ? FactionBannerData.fromNBT(tag.getCompound(KEY_BANNER))
                : FactionBannerData.empty();
        int recruited = tag.contains(KEY_RECRUITED_NPC_COUNT, Tag.TAG_ANY_NUMERIC) ? tag.getInt(KEY_RECRUITED_NPC_COUNT) : 0;
        long createdAt = tag.contains(KEY_CREATED_AT, Tag.TAG_ANY_NUMERIC) ? tag.getLong(KEY_CREATED_AT) : System.currentTimeMillis();

        FactionData fd = new FactionData(id, name, subtitle, races, description, residence, residenceAddress, colorRgb, open, logoHash, banner, recruited, createdAt);
        if (tag.contains(KEY_FOUNDED_DAY, Tag.TAG_ANY_NUMERIC)) {
            fd.setFoundedDay(tag.getInt(KEY_FOUNDED_DAY));
        }
        if (tag.contains(KEY_LAST_SNAPSHOT_TICK, Tag.TAG_ANY_NUMERIC)) {
            fd.lastPublicSnapshotTick = Math.max(0L, tag.getLong(KEY_LAST_SNAPSHOT_TICK));
        }
        if (tag.contains(KEY_LIVE_HISTORY, Tag.TAG_LIST)) {
            ListTag liveList = tag.getList(KEY_LIVE_HISTORY, Tag.TAG_COMPOUND);
            for (int i = 0; i < liveList.size(); i++) {
                fd.liveHistory.add(FactionHistoryEntry.fromNBT(liveList.getCompound(i)));
            }
        }
        if (tag.contains(KEY_PUBLIC_HISTORY, Tag.TAG_LIST)) {
            ListTag pubList = tag.getList(KEY_PUBLIC_HISTORY, Tag.TAG_COMPOUND);
            for (int i = 0; i < pubList.size(); i++) {
                fd.publicHistorySnapshot.add(FactionHistoryEntry.fromNBT(pubList.getCompound(i)));
            }
        }
        return fd;
    }
}
