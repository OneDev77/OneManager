package com.onemanager.data;

import com.onemanager.OneManager;
import com.onemanager.block.entity.TreasuryChestBlockEntity;
import com.onemanager.faction.FactionBannerData;
import com.onemanager.faction.FactionData;
import com.onemanager.faction.FactionHistoryEntry;
import com.onemanager.faction.FactionLogoStorage;
import com.onemanager.faction.FactionManager;
import com.onemanager.faction.NpcVillagerEntry;
import com.onemanager.heist.HeistSession;
import com.onemanager.reputation.ReputationChange;
import com.onemanager.reputation.ReputationManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Unified world data storage for character professions, lineage, and character history.
 * Always stored in the Overworld's DimensionDataStorage to maintain consistent state
 * across all dimensions (Overworld, Nether, The End, and custom dimensions).
 */
public class CharacterWorldData extends SavedData {
    public static final String DATA_NAME = "onemanager_character_data";
    private static final String KEY_PLAYERS = "players";
    public static final String KEY_KNYAZ_NAME = "knyaz_name";
    public static final String KEY_KNYAZ_UUID = "knyaz_uuid";
    public static final String KEY_WORLD_LEVEL = "world_level";
    public static final String KEY_COMPLETED_ADVANCEMENTS = "completed_advancements";
    public static final String KEY_TREASURY = "treasury";
    public static final String KEY_TAX_RATE = "tax_rate";
    public static final String KEY_TAX_TICKS = "tax_ticks";
    public static final String KEY_DAY_TICKS = "day_ticks";
    public static final String KEY_CURRENT_WEEK = "current_week";
    public static final String KEY_CURRENT_DAY = "current_day";
    public static final String KEY_TOTAL_DAYS = "total_days";
    public static final String KEY_WEEK_TICKS = "week_ticks";
    public static final String KEY_TREASURY_LOG = "treasury_log";
    public static final String KEY_LAWS = "laws";
    public static final String KEY_TREASURY_CHESTS = "treasury_chests";
    public static final String KEY_HEIST_SESSIONS = "heist_sessions";
    public static final String KEY_KNYAZ_REPUTATION = "knyaz_reputation";
    public static final String KEY_REPUTATION_HISTORY = "reputation_history";
    public static final String KEY_KNYAZ_COUNT = "knyaz_count";
    public static final String KEY_TOTAL_DEPOSITED = "total_treasury_deposited";
    public static final String KEY_FOUNDATION_DATE = "foundation_date";
    public static final String KEY_FACTIONS = "factions";
    public static final String KEY_TOTAL_NPC_POPULATION = "faction_total_npc_population";
    public static final String KEY_NEUTRAL_NPC_COUNT = "faction_neutral_npc_count";
    public static final String KEY_FACTIONS_SEEDED = "factions_seeded";
    public static final String KEY_NPC_VILLAGERS = "faction_npc_villagers";
    public static final String KEY_VILLAGER_KILL_REP_COOLDOWN_UNTIL = "villager_kill_rep_cooldown_until_tick";
    public static final String KEY_SETTLEMENT_COOLDOWN_UNTIL = "SettlementCooldownUntilTick";

    public static final int DEFAULT_TAX_RATE = 10;
    public static final int TAX_CYCLE_TICKS = 28_800; // 24 minutes (24 * 60 * 20) = 1/3 in-game day (3x per day)
    public static final int DAY_CYCLE_TICKS = 86_400; // 72 minutes (72 * 60 * 20) = 1 full in-game day (48m day + 24m night)
    public static final int TWO_DAY_CYCLE_TICKS = 172_800; // 144 minutes (2 * DAY_CYCLE_TICKS) = 2 in-game days (2h 24m)
    public static final int WEEK_CYCLE_TICKS = 604_800; // 504 minutes (7 * DAY_CYCLE_TICKS) = 1 in-game week (8h 24m)
    public static final int MONTH_DAYS = 30; // 30 in-game days = 2160 minutes = 36 hours
    public static final long MONTH_CYCLE_TICKS = (long) MONTH_DAYS * DAY_CYCLE_TICKS; // 2,592,000 ticks

    public record PendingTreasuryReason(int amount, boolean demolition, String coords, String chestType) {}

    private final Map<UUID, PlayerCharacterData> players = new ConcurrentHashMap<>();
    private String knyazName = "";
    private UUID knyazUuid = null;
    private int worldLevel = 0;
    private long treasury = 0;
    private int taxRate = DEFAULT_TAX_RATE;
    private int taxTicksRemaining = TAX_CYCLE_TICKS;
    private int dayTicksRemaining = DAY_CYCLE_TICKS;
    private int currentWeek = 1;
    private int currentDay = 1;
    private int totalDays = 1;
    private int weekTicksRemaining = WEEK_CYCLE_TICKS;
    private boolean dayCompletedThisTick = false;
    private boolean twoDayCycleCompletedThisTick = false;
    private boolean weekCompletedThisTick = false;
    private final Set<String> completedAdvancements = ConcurrentHashMap.newKeySet();
    private final List<TreasuryLogEntry> treasuryLog = new CopyOnWriteArrayList<>();
    private final List<LawEntry> laws = new CopyOnWriteArrayList<>();
    private final List<TreasuryChestEntry> treasuryChests = new CopyOnWriteArrayList<>();
    private final Map<UUID, PendingTreasuryReason> pendingReasons = new ConcurrentHashMap<>();
    private final Map<UUID, HeistSession> heistSessions = new ConcurrentHashMap<>();
    private int knyazReputation = 0;
    private final List<ReputationChange> reputationHistory = new CopyOnWriteArrayList<>();
    private int knyazCount = 0;
    private long totalTreasuryDeposited = 0L;
    private String foundationDate = "";
    private final Map<UUID, FactionData> factions = new ConcurrentHashMap<>();
    private final List<NpcVillagerEntry> npcVillagers = new CopyOnWriteArrayList<>();
    private int totalNpcPopulation = FactionManager.DEFAULT_TEST_TOTAL_NPC;
    private int neutralNpcCount = FactionManager.DEFAULT_TEST_NEUTRAL_NPC;
    private boolean factionsSeeded = false;
    private long villagerKillRepCooldownUntilTick = 0L;
    private long settlementCooldownUntilTick = 0L;

    public static final SavedData.Factory<CharacterWorldData> FACTORY = new SavedData.Factory<>(
            CharacterWorldData::new,
            CharacterWorldData::load,
            DataFixTypes.LEVEL
    );

    public CharacterWorldData() {
    }

    /**
     * Retrieves the CharacterWorldData instance for the given ServerLevel.
     * Always resolves to the Overworld storage.
     */
    public static CharacterWorldData get(ServerLevel level) {
        MinecraftServer server = level.getServer();
        return get(server);
    }

    /**
     * Retrieves the CharacterWorldData instance from the MinecraftServer.
     * Always uses the Overworld's DimensionDataStorage.
     */
    public static CharacterWorldData get(MinecraftServer server) {
        ServerLevel overworld = server.getLevel(Level.OVERWORLD);
        if (overworld == null) {
            throw new IllegalStateException("Overworld level is not loaded, unable to access CharacterWorldData.");
        }
        DimensionDataStorage storage = overworld.getDataStorage();
        CharacterWorldData worldData = storage.computeIfAbsent(FACTORY, DATA_NAME);
        if (worldData.getAllPlayerData().isEmpty()) {
            CharacterWorldData legacyData = storage.get(FACTORY, "pcmanager_character_data");
            if (legacyData != null && !legacyData.getAllPlayerData().isEmpty()) {
                worldData = legacyData;
                worldData.setDirty();
            }
        }
        try {
            KnyazSavedData knyazData = KnyazSavedData.get(server);
            if (knyazData != null) {
                worldData.setKnyaz(knyazData.getKnyazName(), knyazData.getKnyazUUID());
            }
        } catch (Exception ignored) {
        }
        worldData.purgeStubNpcVillagers();
        return worldData;
    }

    // --- Player Data Accessors ---

    public PlayerCharacterData getPlayerData(UUID uuid) {
        if (uuid == null) return null;
        return players.get(uuid);
    }

    public PlayerCharacterData getOrCreatePlayerData(UUID uuid) {
        Objects.requireNonNull(uuid, "Player UUID cannot be null");
        return players.computeIfAbsent(uuid, id -> {
            setDirty();
            return new PlayerCharacterData(id);
        });
    }

    public void setPlayerData(PlayerCharacterData data) {
        if (data != null && data.getPlayerUuid() != null) {
            players.put(data.getPlayerUuid(), data);
            setDirty();
        }
    }

    public void updatePlayerName(UUID uuid, String name) {
        if (uuid == null || name == null || name.isEmpty()) return;
        PlayerCharacterData data = getOrCreatePlayerData(uuid);
        if (!name.equals(data.getLastKnownPlayerName())) {
            data.setLastKnownPlayerName(name);
            setDirty();
        }
    }

    public Map<UUID, PlayerCharacterData> getAllPlayerData() {
        return Collections.unmodifiableMap(players);
    }

    // --- Active Character Operations ---

    public ActiveCharacter getActiveCharacter(UUID uuid) {
        PlayerCharacterData data = getPlayerData(uuid);
        return data != null ? data.getActiveCharacter() : null;
    }

    public void setActiveCharacter(UUID uuid, ActiveCharacter character) {
        PlayerCharacterData data = getOrCreatePlayerData(uuid);
        data.setActiveCharacter(character);
        setDirty();
    }

    public CompoundTag getActiveCharacterNBT(UUID uuid) {
        PlayerCharacterData data = getPlayerData(uuid);
        return data != null ? data.getActiveCharacterNBT() : new CompoundTag();
    }

    public void setActiveCharacterNBT(UUID uuid, CompoundTag tag) {
        PlayerCharacterData data = getOrCreatePlayerData(uuid);
        data.setActiveCharacterNBT(tag);
        setDirty();
    }

    // --- Lineage Operations ---

    public String getLineage(UUID uuid) {
        PlayerCharacterData data = getPlayerData(uuid);
        return data != null ? data.getLineage() : "";
    }

    public void setLineage(UUID uuid, String lineage) {
        PlayerCharacterData data = getOrCreatePlayerData(uuid);
        data.setLineage(lineage);
        setDirty();
    }

    // --- Faction Operations ---

    public String getFaction(UUID uuid) {
        PlayerCharacterData data = getPlayerData(uuid);
        if (data == null) return "";
        return getFactionDisplayName(data);
    }

    public void setFaction(UUID uuid, String faction) {
        PlayerCharacterData data = getOrCreatePlayerData(uuid);
        if (faction == null || faction.trim().isEmpty()) {
            UUID oldId = data.getFactionUuid();
            data.clearFaction();
            cleanupFactionIfEmpty(oldId, null, null);
            setDirty();
            return;
        }
        FactionData matched = getFactionByName(faction);
        if (matched != null) {
            assignPlayerToFaction(uuid, matched.getId(), null);
        } else {
            data.setFaction(faction);
            setDirty();
        }
    }

    /**
     * Stub villager seeding is disabled: only custom villagers registered by OneTrade are kept.
     */
    public void ensureTestFactionsSeeded() {
        purgeStubNpcVillagers();
    }

    /**
     * Removes legacy dummy/stub NPC villagers (customVillager == false) and unpopulated legacy test factions,
     * and recalculates all faction and settlement NPC counters solely from live custom villagers.
     */
    public void purgeStubNpcVillagers() {
        boolean removedAny = npcVillagers.removeIf(v -> v == null || !v.isCustomVillager());
        // Remove unpopulated legacy seeded test factions (11111111-1111-4111-8111-111111111101..104)
        boolean removedFactions = false;
        for (UUID fid : new java.util.ArrayList<>(factions.keySet())) {
            String s = fid.toString();
            if (s.startsWith("11111111-1111-4111-8111-11111111110")
                    && FactionManager.getPlayerMemberCount(this, fid) == 0) {
                factions.remove(fid);
                removedFactions = true;
            }
        }
        if (removedAny || removedFactions
                || (npcVillagers.isEmpty() && (totalNpcPopulation > 0 || neutralNpcCount > 0 || hasAnyNonZeroRecruitedCount()))) {
            recalculateNpcCountsFromEntries();
            setDirty();
        }
    }

    private boolean hasAnyNonZeroRecruitedCount() {
        for (FactionData f : factions.values()) {
            if (f.getRecruitedNpcCount() > 0) return true;
        }
        return false;
    }

    public void recalculateNpcCountsFromEntries() {
        Map<UUID, Integer> counts = new java.util.HashMap<>();
        int neutral = 0;
        for (NpcVillagerEntry v : npcVillagers) {
            if (v.getFactionId() != null && factions.containsKey(v.getFactionId())) {
                counts.merge(v.getFactionId(), 1, Integer::sum);
            } else {
                neutral++;
            }
        }
        for (FactionData f : factions.values()) {
            f.setRecruitedNpcCount(counts.getOrDefault(f.getId(), 0));
        }
        this.neutralNpcCount = neutral;
        this.totalNpcPopulation = npcVillagers.size();
    }

    public void reseedTestFactions(@Nullable MinecraftServer server) {
        for (UUID oldId : new java.util.ArrayList<>(factions.keySet())) {
            if (server != null) {
                FactionLogoStorage.deleteLogo(server, oldId);
            }
        }
        factions.clear();
        npcVillagers.clear();
        for (PlayerCharacterData pd : players.values()) {
            pd.clearFaction();
        }
        recalculateNpcCountsFromEntries();
        setDirty();
    }

    public void putSeededFaction(FactionData faction) {
        if (faction != null) {
            factions.put(faction.getId(), faction);
        }
    }

    public Collection<FactionData> getAllFactions() {
        return Collections.unmodifiableCollection(factions.values());
    }

    @Nullable
    public FactionData getFactionById(@Nullable UUID factionId) {
        return factionId != null ? factions.get(factionId) : null;
    }

    @Nullable
    public FactionData getFactionByName(@Nullable String name) {
        if (name == null || name.trim().isEmpty()) return null;
        String target = name.trim();
        for (FactionData f : factions.values()) {
            if (f.getName().equalsIgnoreCase(target)) {
                return f;
            }
        }
        return null;
    }

    @Nullable
    public FactionData getPlayerFaction(@Nullable UUID playerUuid) {
        PlayerCharacterData pd = getPlayerData(playerUuid);
        if (pd == null) return null;
        UUID fId = pd.getFactionUuid();
        if (fId != null) {
            FactionData byId = factions.get(fId);
            if (byId != null) return byId;
        }
        if (!pd.getFaction().isEmpty()) {
            return getFactionByName(pd.getFaction());
        }
        return null;
    }

    public String getFactionDisplayName(@Nullable PlayerCharacterData pd) {
        if (pd == null) return "";
        UUID fId = pd.getFactionUuid();
        if (fId != null) {
            FactionData byId = factions.get(fId);
            if (byId != null) {
                return byId.getName();
            }
        }
        return pd.getFaction();
    }

    @Nullable
    public FactionData createFaction(String name, String subtitle, String races, String description, int colorRgb) {
        String cleanName = name != null ? name.trim() : "";
        if (cleanName.isEmpty() || getFactionByName(cleanName) != null) {
            return null;
        }
        UUID id = UUID.randomUUID();
        FactionData faction = new FactionData(id, cleanName, subtitle, races, description, colorRgb);
        faction.setFoundedDay(Math.max(1, this.totalDays));
        factions.put(id, faction);
        setDirty();
        return faction;
    }

    public void recordFactionHistory(UUID factionId, FactionHistoryEntry.Type type, int delta, String description) {
        FactionData faction = getFactionById(factionId);
        if (faction == null) return;
        String timeStr = "День " + Math.max(1, this.totalDays) + " • "
                + LocalDateTime.now().format(DateTimeFormatter.ofPattern("HH:mm"));
        faction.addHistoryEntry(new FactionHistoryEntry(type, delta, description, timeStr, getTotalElapsedTicks()));
        setDirty();
    }

    public void refreshAllFactionHistorySnapshots() {
        long nowTick = getTotalElapsedTicks();
        for (FactionData f : factions.values()) {
            f.refreshPublicHistorySnapshot(nowTick);
        }
        setDirty();
    }

    public boolean updateFaction(
            UUID factionId,
            String name,
            String subtitle,
            String races,
            String description,
            String residence,
            String residenceAddress,
            int colorRgb,
            boolean openForJoining,
            FactionBannerData banner
    ) {
        FactionData faction = getFactionById(factionId);
        if (faction == null) return false;

        String cleanName = name != null ? name.trim() : "";
        if (cleanName.isEmpty()) return false;

        FactionData existing = getFactionByName(cleanName);
        if (existing != null && !existing.getId().equals(factionId)) {
            return false;
        }

        faction.setName(cleanName);
        faction.setSubtitle(subtitle);
        faction.setRaces(races);
        faction.setDescription(description);
        faction.setResidence(residence);
        faction.setResidenceAddress(residenceAddress);
        faction.setColorRgb(colorRgb);
        faction.setOpenForJoining(openForJoining);
        if (banner != null) {
            faction.setBanner(banner);
        }

        String idStr = factionId.toString();
        for (PlayerCharacterData pd : players.values()) {
            if (idStr.equals(pd.getFactionId())) {
                pd.setFaction(factionId, faction.getName());
            }
        }
        setDirty();
        return true;
    }

    public boolean assignPlayerToFaction(UUID playerUuid, UUID newFactionId, @Nullable MinecraftServer server) {
        FactionData target = getFactionById(newFactionId);
        if (playerUuid == null || target == null) {
            return false;
        }
        PlayerCharacterData pd = getOrCreatePlayerData(playerUuid);
        UUID oldFactionId = pd.getFactionUuid();
        pd.setFaction(target.getId(), target.getName());
        cleanupFactionIfEmpty(oldFactionId, newFactionId, server);
        setDirty();
        return true;
    }

    public void cleanupFactionIfEmpty(@Nullable UUID oldFactionId, @Nullable UUID newFactionId, @Nullable MinecraftServer server) {
        if (oldFactionId == null || oldFactionId.equals(newFactionId)) {
            return;
        }
        if (FactionManager.getPlayerMemberCount(this, oldFactionId) == 0) {
            removeFaction(oldFactionId, server);
        }
    }

    public boolean removeFaction(@Nullable UUID factionId, @Nullable MinecraftServer server) {
        if (factionId == null) return false;
        FactionData removed = factions.remove(factionId);
        if (removed == null) return false;

        if (removed.getRecruitedNpcCount() > 0) {
            this.neutralNpcCount += removed.getRecruitedNpcCount();
            int minTotal = 0;
            for (FactionData f : factions.values()) {
                minTotal += f.getRecruitedNpcCount();
            }
            minTotal += this.neutralNpcCount;
            if (this.totalNpcPopulation < minTotal) {
                this.totalNpcPopulation = minTotal;
            }
        }

        String idStr = factionId.toString();
        for (PlayerCharacterData pd : players.values()) {
            if (idStr.equals(pd.getFactionId())) {
                pd.clearFaction();
            }
        }
        for (NpcVillagerEntry villager : npcVillagers) {
            if (factionId.equals(villager.getFactionId())) {
                villager.setFactionId(null);
            }
        }

        if (server != null) {
            FactionLogoStorage.deleteLogo(server, factionId);
        }
        setDirty();
        return true;
    }

    public List<NpcVillagerEntry> getNpcVillagers() {
        return Collections.unmodifiableList(npcVillagers);
    }

    public void setNpcVillagers(List<NpcVillagerEntry> entries) {
        npcVillagers.clear();
        if (entries != null) {
            npcVillagers.addAll(entries);
        }
        setDirty();
    }

    public void addNpcVillager(NpcVillagerEntry entry) {
        if (entry != null) {
            npcVillagers.add(entry);
            setDirty();
        }
    }

    public void clearNpcVillagers() {
        if (!npcVillagers.isEmpty()) {
            npcVillagers.clear();
            setDirty();
        }
    }

    public int getTotalNpcPopulation() {
        return totalNpcPopulation;
    }

    public void setTotalNpcPopulation(int totalNpcPopulation) {
        this.totalNpcPopulation = Math.max(0, totalNpcPopulation);
        setDirty();
    }

    public int getNeutralNpcCount() {
        return neutralNpcCount;
    }

    public void setNeutralNpcCount(int neutralNpcCount) {
        this.neutralNpcCount = Math.max(0, neutralNpcCount);
        setDirty();
    }

    public boolean isFactionsSeeded() {
        return factionsSeeded;
    }

    public void setFactionsSeeded(boolean factionsSeeded) {
        this.factionsSeeded = factionsSeeded;
        setDirty();
    }

    // --- License Operations ---

    public Set<String> getLicenses(UUID uuid) {
        PlayerCharacterData data = getPlayerData(uuid);
        return data != null ? data.getLicenses() : Collections.emptySet();
    }

    public boolean addLicense(UUID uuid, String license) {
        PlayerCharacterData data = getOrCreatePlayerData(uuid);
        boolean added = data.addLicense(license);
        if (added) setDirty();
        return added;
    }

    public boolean removeLicense(UUID uuid, String license) {
        PlayerCharacterData data = getPlayerData(uuid);
        if (data != null) {
            boolean removed = data.removeLicense(license);
            if (removed) setDirty();
            return removed;
        }
        return false;
    }

    // --- Profession Operations ---

    public Set<String> getProfessions(UUID uuid) {
        PlayerCharacterData data = getPlayerData(uuid);
        return data != null ? data.getProfessions() : Collections.emptySet();
    }

    public boolean addProfession(UUID uuid, String profession) {
        PlayerCharacterData data = getOrCreatePlayerData(uuid);
        boolean added = data.addProfession(profession);
        if (added) setDirty();
        return added;
    }

    public boolean removeProfession(UUID uuid, String profession) {
        PlayerCharacterData data = getPlayerData(uuid);
        if (data != null) {
            boolean removed = data.removeProfession(profession);
            if (removed) setDirty();
            return removed;
        }
        return false;
    }

    public boolean hasProfession(UUID uuid, String profession) {
        PlayerCharacterData data = getPlayerData(uuid);
        return data != null && data.hasProfession(profession);
    }

    public void setProfessions(UUID uuid, Collection<String> professions) {
        PlayerCharacterData data = getOrCreatePlayerData(uuid);
        data.setProfessions(professions);
        setDirty();
    }

    // --- Character History Operations ---

    public List<DeadCharacter> getCharacterHistory(UUID uuid) {
        PlayerCharacterData data = getPlayerData(uuid);
        return data != null ? data.getCharacterHistory() : Collections.emptyList();
    }

    public void addDeadCharacter(UUID uuid, DeadCharacter deadCharacter) {
        PlayerCharacterData data = getOrCreatePlayerData(uuid);
        data.addDeadCharacter(deadCharacter);
        setDirty();
    }

    public DeadCharacter killCharacter(UUID uuid, String deathCause) {
        PlayerCharacterData data = getPlayerData(uuid);
        if (data != null && data.hasActiveCharacter()) {
            boolean wasKnyaz = isKnyaz(uuid);
            DeadCharacter dead = data.killActiveCharacter(deathCause);
            if (dead != null && wasKnyaz) {
                dead.setKnyaz(true);
                dead.setReputationAtDeath(getKnyazReputation());
            }
            setDirty();
            return dead;
        }
        return null;
    }

    // --- State Brands (Гос. Марки) Operations ---

    public int getStateBrands(UUID uuid) {
        PlayerCharacterData data = getPlayerData(uuid);
        return data != null ? data.getStateBrands() : 0;
    }

    public void setStateBrands(UUID uuid, int amount) {
        PlayerCharacterData data = getOrCreatePlayerData(uuid);
        data.setStateBrands(amount);
        setDirty();
    }

    public void addStateBrands(UUID uuid, int amount) {
        PlayerCharacterData data = getOrCreatePlayerData(uuid);
        data.addStateBrands(amount);
        setDirty();
    }

    public int removeStateBrands(UUID uuid, int amount) {
        PlayerCharacterData data = getOrCreatePlayerData(uuid);
        int removed = data.removeStateBrands(amount);
        if (removed > 0) {
            setDirty();
        }
        return removed;
    }

    // --- Profession Slots Operations ---

    public int getMainProfessionSlots(UUID uuid) {
        PlayerCharacterData data = getPlayerData(uuid);
        return data != null ? data.getMainProfessionSlots() : 1;
    }

    public void setMainProfessionSlots(UUID uuid, int slots) {
        PlayerCharacterData data = getOrCreatePlayerData(uuid);
        data.setMainProfessionSlots(slots);
        setDirty();
    }

    public void addMainProfessionSlots(UUID uuid, int amount) {
        PlayerCharacterData data = getOrCreatePlayerData(uuid);
        data.addMainProfessionSlots(amount);
        setDirty();
    }

    public int getSecondaryProfessionSlots(UUID uuid) {
        PlayerCharacterData data = getPlayerData(uuid);
        return data != null ? data.getSecondaryProfessionSlots() : 2;
    }

    public void setSecondaryProfessionSlots(UUID uuid, int slots) {
        PlayerCharacterData data = getOrCreatePlayerData(uuid);
        data.setSecondaryProfessionSlots(slots);
        setDirty();
    }

    public void addSecondaryProfessionSlots(UUID uuid, int amount) {
        PlayerCharacterData data = getOrCreatePlayerData(uuid);
        data.addSecondaryProfessionSlots(amount);
        setDirty();
    }

    // --- Knyaz Operations ---

    public String getKnyazName() {
        return knyazName != null ? knyazName : "";
    }

    public UUID getKnyazUuid() {
        return knyazUuid;
    }

    public void setKnyaz(String name, UUID uuid) {
        UUID previous = this.knyazUuid;
        this.knyazName = name != null ? name : "";
        this.knyazUuid = uuid;
        if (!Objects.equals(previous, uuid)) {
            // A new Knyaz always starts with neutral reputation
            resetReputation();
            if (uuid != null) {
                this.knyazCount++;
            }
        }
        setDirty();
    }

    public boolean isKnyaz(UUID uuid) {
        return uuid != null && knyazUuid != null && knyazUuid.equals(uuid);
    }

    public boolean hasKnyaz() {
        return knyazName != null && !knyazName.isEmpty();
    }

    public void clearKnyaz() {
        setKnyaz("", null);
    }

    // --- Knyaz Reputation (Репутация Князя) ---

    public int getKnyazReputation() {
        return knyazReputation;
    }

    public int getKnyazCount() {
        if (knyazCount <= 0 && hasKnyaz()) {
            return 1;
        }
        return Math.max(knyazCount, hasKnyaz() ? 1 : 0);
    }

    public void incrementKnyazCount() {
        this.knyazCount++;
        setDirty();
    }

    public long getTotalTreasuryDeposited() {
        if (totalTreasuryDeposited <= 0) {
            long sum = this.treasury;
            for (TreasuryLogEntry entry : treasuryLog) {
                if (entry.action() != null && entry.action().startsWith("+")) {
                    try {
                        String s = entry.action().substring(1).split(" ")[0].replace(" ", "").replace("\u00a0", "").replace(",", "");
                        sum += Long.parseLong(s);
                    } catch (Exception ignored) {}
                }
            }
            return Math.max(this.treasury, sum);
        }
        return totalTreasuryDeposited;
    }

    public void addTotalTreasuryDeposited(long amount) {
        if (amount > 0) {
            this.totalTreasuryDeposited += amount;
            setDirty();
        }
    }

    public String getFoundationDate() {
        if (foundationDate == null || foundationDate.isEmpty()) {
            if (!treasuryLog.isEmpty()) {
                TreasuryLogEntry oldest = treasuryLog.get(treasuryLog.size() - 1);
                if (oldest.timestamp() != null && !oldest.timestamp().isEmpty()) {
                    foundationDate = oldest.timestamp().split(" ")[0];
                }
            }
            if (foundationDate == null || foundationDate.isEmpty()) {
                foundationDate = "01.04.2024";
            }
        }
        return foundationDate;
    }

    public List<ReputationChange> getReputationHistory() {
        return Collections.unmodifiableList(reputationHistory);
    }

    /**
     * Applies a signed reputation change (clamped to -100..100), records it for trend calculation.
     *
     * @return the delta actually applied after clamping
     */
    public int applyReputationChange(int delta, String source) {
        int before = knyazReputation;
        knyazReputation = ReputationManager.clamp(before + delta);
        int applied = knyazReputation - before;
        long now = getTotalElapsedTicks();
        if (applied != 0) {
            reputationHistory.add(new ReputationChange(now, applied, source));
        }
        pruneReputationHistory(now);
        setDirty();
        return applied;
    }

    /** Sets reputation to an exact value (admin). The difference is recorded as a change. */
    public void setKnyazReputation(int value, String source) {
        applyReputationChange(ReputationManager.clamp(value) - knyazReputation, source);
    }

    /** Daily drift: reputation slowly returns towards 0. */
    public void applyDailyReputationDrift() {
        if (knyazReputation == 0) {
            pruneReputationHistory(getTotalElapsedTicks());
            return;
        }
        int step = Math.min(ReputationManager.DRIFT_PER_DAY, Math.abs(knyazReputation));
        applyReputationChange(knyazReputation > 0 ? -step : step, "drift");
    }

    public void resetReputation() {
        knyazReputation = 0;
        reputationHistory.clear();
        setDirty();
    }

    public int getReputationTrend() {
        return ReputationManager.computeTrendLevel(reputationHistory, getTotalElapsedTicks());
    }

    private void pruneReputationHistory(long now) {
        reputationHistory.removeIf(c -> now >= c.tick() && now - c.tick() >= ReputationManager.TREND_WINDOW_TICKS);
        while (reputationHistory.size() > 1000) {
            reputationHistory.remove(0);
        }
    }

    // --- Laws (Государственные законы) Operations ---

    public List<LawEntry> getLaws() {
        return Collections.unmodifiableList(laws);
    }

    public LawEntry getLaw(UUID id) {
        if (id == null) return null;
        for (LawEntry law : laws) {
            if (law.getId().equals(id)) {
                return law;
            }
        }
        return null;
    }

    public void addLaw(LawEntry law) {
        if (law != null) {
            laws.add(law);
            setDirty();
        }
    }

    public boolean updateLaw(UUID id, List<String> pages, String editorName, String modifiedDate) {
        LawEntry law = getLaw(id);
        if (law != null) {
            law.updatePages(pages, editorName, modifiedDate);
            setDirty();
            return true;
        }
        return false;
    }

    public boolean removeLaw(UUID id) {
        if (id == null) return false;
        boolean removed = laws.removeIf(l -> l.getId().equals(id));
        if (removed) {
            setDirty();
        }
        return removed;
    }

    // --- World Level & Progression Operations ---

    public int getWorldLevel() {
        return worldLevel;
    }

    public void setWorldLevel(int level) {
        this.worldLevel = Math.max(0, level);
        setDirty();
    }

    public void addWorldLevel(int amount) {
        setWorldLevel(this.worldLevel + amount);
    }

    public boolean recordAdvancement(String advancementId) {
        if (advancementId != null && !advancementId.isEmpty() && completedAdvancements.add(advancementId)) {
            this.worldLevel++;
            setDirty();
            return true;
        }
        return false;
    }

    public Set<String> getCompletedAdvancements() {
        return Collections.unmodifiableSet(completedAdvancements);
    }

    // --- Treasury (Казна) Operations ---

    public long getTreasury() {
        return treasury;
    }

    public void setTreasury(long amount) {
        this.treasury = Math.max(0, amount);
        setDirty();
    }

    public void addTreasury(long amount) {
        setTreasury(this.treasury + amount);
    }

    public long removeTreasury(long amount) {
        long actual = Math.min(this.treasury, Math.max(0, amount));
        setTreasury(this.treasury - actual);
        return actual;
    }

    // --- Taxes & Economy ---

    public int getTaxRate() {
        return taxRate;
    }

    public void setTaxRate(int taxRate) {
        this.taxRate = Math.max(0, taxRate);
        setDirty();
    }

    public int getTaxTicksRemaining() {
        return taxTicksRemaining;
    }

    public void setTaxTicksRemaining(int ticks) {
        this.taxTicksRemaining = Math.max(0, ticks);
        setDirty();
    }

    public int getDayTicksRemaining() {
        return dayTicksRemaining;
    }

    public void setDayTicksRemaining(int ticks) {
        this.dayTicksRemaining = Math.max(0, ticks);
        setDirty();
    }

    public int getWeekTicksRemaining() {
        return weekTicksRemaining;
    }

    public void setWeekTicksRemaining(int ticks) {
        this.weekTicksRemaining = Math.max(0, ticks);
        setDirty();
    }

    public int getCurrentWeek() {
        return currentWeek;
    }

    public void setCurrentWeek(int currentWeek) {
        this.currentWeek = Math.max(1, currentWeek);
        setDirty();
    }

    public int getCurrentDay() {
        return currentDay;
    }

    public void setCurrentDay(int currentDay) {
        this.currentDay = Math.max(1, Math.min(7, currentDay));
        setDirty();
    }

    public int getTotalDays() {
        return totalDays;
    }

    public void setTotalDays(int totalDays) {
        this.totalDays = Math.max(1, totalDays);
        setDirty();
    }

    public long getVillagerKillRepCooldownUntilTick() {
        return villagerKillRepCooldownUntilTick;
    }

    public long getRemainingVillagerKillRepCooldownTicks(long currentGameTime) {
        return Math.max(0L, villagerKillRepCooldownUntilTick - currentGameTime);
    }

    public void startVillagerKillRepCooldown(long currentGameTime, long durationTicks) {
        this.villagerKillRepCooldownUntilTick = Math.max(0L, currentGameTime) + Math.max(0L, durationTicks);
        setDirty();
    }

    public void clearVillagerKillRepCooldown() {
        this.villagerKillRepCooldownUntilTick = 0L;
        setDirty();
    }

    public long getSettlementCooldownUntilTick() {
        return settlementCooldownUntilTick;
    }

    public long getRemainingSettlementCooldownTicks(long currentGameTime) {
        return Math.max(0L, settlementCooldownUntilTick - currentGameTime);
    }

    public void startSettlementCooldown(long currentGameTime, long durationTicks) {
        this.settlementCooldownUntilTick = Math.max(0L, currentGameTime) + Math.max(0L, durationTicks);
        setDirty();
    }

    public void clearSettlementCooldown() {
        this.settlementCooldownUntilTick = 0L;
        setDirty();
    }

    /**
     * Ticks the tax (24m), day (72m), and week (504m) cycle timers.
     * Returns true when a 24-minute tax cycle completes (3 times per day).
     */
    public boolean tickTax() {
        dayCompletedThisTick = false;
        twoDayCycleCompletedThisTick = false;
        weekCompletedThisTick = false;

        if (taxTicksRemaining > 0) {
            taxTicksRemaining--;
        }
        if (dayTicksRemaining > 0) {
            dayTicksRemaining--;
        }
        if (weekTicksRemaining > 0) {
            weekTicksRemaining--;
        }

        boolean taxCompleted = false;
        if (taxTicksRemaining <= 0) {
            taxTicksRemaining = TAX_CYCLE_TICKS;
            taxCompleted = true;
            setDirty();
        }

        if (dayTicksRemaining <= 0) {
            dayTicksRemaining = DAY_CYCLE_TICKS;
            totalDays++;
            if (currentDay < 7) {
                currentDay++;
            } else {
                currentDay = 1;
            }
            dayCompletedThisTick = true;
            if ((totalDays - 1) % 2 == 0) {
                twoDayCycleCompletedThisTick = true;
            }
            setDirty();
        }

        if (weekTicksRemaining <= 0) {
            weekTicksRemaining = WEEK_CYCLE_TICKS;
            currentWeek++;
            currentDay = 1;
            weekCompletedThisTick = true;
            setDirty();
        }

        return taxCompleted;
    }

    public boolean isDayCompletedThisTick() {
        return dayCompletedThisTick;
    }

    public boolean isTwoDayCycleCompletedThisTick() {
        return twoDayCycleCompletedThisTick;
    }

    public boolean isWeekCompletedThisTick() {
        return weekCompletedThisTick;
    }

    public boolean canManageTaxes(UUID uuid) {
        return isKnyaz(uuid);
    }

    public boolean canAccessTreasury(UUID uuid) {
        return isKnyaz(uuid);
    }

    // --- Treasury Chests (Физические Хранилища Казны) ---

    public List<TreasuryChestEntry> getTreasuryChests() {
        return Collections.unmodifiableList(treasuryChests);
    }

    public long getTreasuryCapacity() {
        long cap = 0L;
        for (TreasuryChestEntry entry : treasuryChests) {
            if (!entry.isSealBroken()) {
                cap += entry.getCapacity();
            }
        }
        return cap;
    }

    public long getTreasuryFreeSpace() {
        long space = 0L;
        for (TreasuryChestEntry entry : treasuryChests) {
            space += entry.getFreeSpace();
        }
        return space;
    }

    @Nullable
    public TreasuryChestEntry getTreasuryChestAt(String dim, BlockPos pos) {
        if (pos == null) return null;
        for (TreasuryChestEntry entry : treasuryChests) {
            if (entry.matchesLocation(dim, pos)) {
                return entry;
            }
        }
        return null;
    }

    public void recalculateTreasuryFromChests() {
        long sum = 0L;
        for (TreasuryChestEntry entry : treasuryChests) {
            sum += entry.getAmount();
        }
        this.treasury = sum;
        setDirty();
    }

    public TreasuryChestEntry registerTreasuryChest(String dim, BlockPos pos, boolean large, String placedBy) {
        TreasuryChestEntry existing = getTreasuryChestAt(dim, pos);
        if (existing != null) {
            return existing;
        }
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm"));
        TreasuryChestEntry entry = new TreasuryChestEntry(UUID.randomUUID(), dim, pos, large, 0L, timestamp, placedBy);
        treasuryChests.add(entry);
        recalculateTreasuryFromChests();
        writeChestsToFile();
        return entry;
    }

    public void updateTreasuryChestAmount(String dim, BlockPos pos, int amount) {
        TreasuryChestEntry entry = getTreasuryChestAt(dim, pos);
        if (entry != null) {
            entry.setAmount(amount);
            recalculateTreasuryFromChests();
            writeChestsToFile();
        }
    }

    public boolean removeTreasuryChestAt(String dim, BlockPos pos) {
        boolean removed = treasuryChests.removeIf(entry -> entry.matchesLocation(dim, pos));
        if (removed) {
            recalculateTreasuryFromChests();
            writeChestsToFile();
        }
        return removed;
    }

    /**
     * Deposits money into placed Treasury Chests in order from oldest (#1) to newest.
     * Updates loaded TreasuryChestBlockEntity instances and recalculates total treasury.
     * Returns actual amount deposited.
     */
    public long depositToChests(@Nullable MinecraftServer server, long amount) {
        if (amount <= 0) return 0L;
        long remaining = amount;
        long totalAdded = 0L;

        for (TreasuryChestEntry entry : treasuryChests) {
            if (entry.isLooted()) continue;
            if (remaining <= 0) break;
            long space = entry.getFreeSpace();
            if (space > 0) {
                long add = Math.min(space, remaining);
                entry.setAmount(entry.getAmount() + add);
                remaining -= add;
                totalAdded += add;
                syncLoadedChestBlockEntity(server, entry);
            }
        }

        recalculateTreasuryFromChests();
        writeChestsToFile();
        return totalAdded;
    }

    /**
     * Withdraws money from placed Treasury Chests (used when buying new treasury chests from treasury).
     * Updates loaded TreasuryChestBlockEntity instances and recalculates total treasury.
     * Returns actual amount withdrawn.
     */
    public long withdrawFromChests(@Nullable MinecraftServer server, long amount) {
        if (amount <= 0) return 0L;
        long remaining = amount;
        long totalWithdrawn = 0L;

        for (int i = treasuryChests.size() - 1; i >= 0; i--) {
            if (remaining <= 0) break;
            TreasuryChestEntry entry = treasuryChests.get(i);
            if (entry.isLooted()) continue;
            long stored = entry.getAmount();
            if (stored > 0) {
                long take = Math.min(stored, remaining);
                entry.setAmount(stored - take);
                remaining -= take;
                totalWithdrawn += take;
                syncLoadedChestBlockEntity(server, entry);
            }
        }

        recalculateTreasuryFromChests();
        writeChestsToFile();
        return totalWithdrawn;
    }

    private void syncLoadedChestBlockEntity(@Nullable MinecraftServer server, TreasuryChestEntry entry) {
        if (server == null || entry == null) return;
        try {
            ResourceLocation dimLoc = ResourceLocation.tryParse(entry.getDimension());
            ServerLevel targetLevel = null;
            if (dimLoc != null) {
                ResourceKey<Level> key = ResourceKey.create(Registries.DIMENSION, dimLoc);
                targetLevel = server.getLevel(key);
            }
            if (targetLevel == null) {
                targetLevel = server.overworld();
            }
            if (targetLevel != null && targetLevel.isLoaded(entry.getPos())) {
                BlockEntity be = targetLevel.getBlockEntity(entry.getPos());
                if (be instanceof TreasuryChestBlockEntity chestBe) {
                    chestBe.setStoredAmountFromWorldData((int) entry.getAmount());
                }
            }
        } catch (Exception ignored) {
        }
    }

    public Map<UUID, HeistSession> getHeistSessions() {
        return Collections.unmodifiableMap(heistSessions);
    }

    public HeistSession getHeistSession(UUID uuid) {
        return uuid != null ? heistSessions.get(uuid) : null;
    }

    public void putHeistSession(HeistSession session) {
        if (session != null) {
            heistSessions.put(session.getThiefUuid(), session);
            setDirty();
        }
    }

    public HeistSession removeHeistSession(UUID uuid) {
        if (uuid == null) return null;
        HeistSession s = heistSessions.remove(uuid);
        if (s != null) {
            setDirty();
        }
        return s;
    }

    public HeistSession getHeistSessionForChest(UUID chestId) {
        if (chestId == null) return null;
        for (HeistSession s : heistSessions.values()) {
            if (s.getLootedChestIds().contains(chestId)) {
                return s;
            }
        }
        return null;
    }

    public void applyTheftDiscovery(@Nullable MinecraftServer server, HeistSession session) {
        if (session == null) return;
        long totalDeducted = 0L;
        for (UUID chestId : session.getLootedChestIds()) {
            for (TreasuryChestEntry entry : treasuryChests) {
                if (entry.getId().equals(chestId)) {
                    long stolen = entry.getPendingStolen();
                    entry.setPendingStolen(0L);
                    entry.setAmount(Math.max(0L, entry.getAmount() - stolen));
                    entry.setSealBroken(true);
                    totalDeducted += stolen;
                    syncLoadedChestBlockEntity(server, entry);
                }
            }
        }
        recalculateTreasuryFromChests();
        writeChestsToFile();
        if (totalDeducted > 0) {
            String formatted = String.format("%,d", totalDeducted).replace(',', ' ');
            logTransaction("Неизвестно", "—", "-" + formatted + " $PR (Неучтенный ущерб / Хищение)", this.treasury);
        }
        setDirty();
    }

    public static CompoundTag stripServerSecrets(CompoundTag tag) {
        if (tag == null) return null;
        CompoundTag copy = tag.copy();
        copy.remove(KEY_HEIST_SESSIONS);
        if (copy.contains(KEY_TREASURY_CHESTS, Tag.TAG_LIST)) {
            ListTag list = copy.getList(KEY_TREASURY_CHESTS, Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag chestTag = list.getCompound(i);
                chestTag.remove("pendingStolen");
            }
        }
        return copy;
    }

    private void writeChestsToFile() {
        try {
            Path logDir = Path.of("logs");
            if (!Files.exists(logDir)) {
                Files.createDirectories(logDir);
            }
            Path chestsFile = logDir.resolve("treasury_chests.txt");
            StringBuilder sb = new StringBuilder();
            sb.append("=== СПИСОК ХРАНИЛИЩ КАЗНЫ ===").append(System.lineSeparator());
            sb.append("Всего в казне: ").append(this.treasury).append(" / ").append(getTreasuryCapacity()).append(" $PR").append(System.lineSeparator());
            sb.append("Количество хранилищ: ").append(treasuryChests.size()).append(System.lineSeparator());
            sb.append("--------------------------------------------------").append(System.lineSeparator());
            for (int i = 0; i < treasuryChests.size(); i++) {
                sb.append(treasuryChests.get(i).toFileLine(i + 1)).append(System.lineSeparator());
            }
            Files.writeString(
                    chestsFile,
                    sb.toString(),
                    StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.TRUNCATE_EXISTING
            );
        } catch (Exception e) {
            OneManager.LOGGER.error("Failed to write treasury chests file: logs/treasury_chests.txt", e);
        }
    }

    public void setPendingTreasuryReason(UUID playerUuid, PendingTreasuryReason pending) {
        if (playerUuid != null && pending != null) {
            pendingReasons.put(playerUuid, pending);
        }
    }

    public boolean completePendingTreasuryReason(ServerPlayer player, String reason) {
        if (player == null) return false;
        PendingTreasuryReason pending = pendingReasons.remove(player.getUUID());
        if (pending == null) return false;

        String cleanReason = (reason != null && !reason.trim().isEmpty()) ? reason.trim() : "Не указана";
        PlayerCharacterData pd = getPlayerData(player.getUUID());
        String charName = (pd != null && pd.hasActiveCharacter()) ? pd.getActiveCharacter().getName() : player.getScoreboardName();
        String pName = player.getScoreboardName();
        String formattedAmt = String.format("%,d", pending.amount()).replace(',', ' ');

        String actionDesc;
        if (pending.demolition()) {
            actionDesc = "Снос хранилища (" + pending.chestType() + " [" + pending.coords() + "], выпало " + formattedAmt + " $PR) | Причина: " + cleanReason;
        } else {
            actionDesc = "-" + formattedAmt + " $PR (Списание из сундука казны [" + pending.coords() + "]) | Причина: " + cleanReason;
        }
        logTransaction(charName, pName, actionDesc, this.treasury);
        return true;
    }

    public List<TreasuryLogEntry> getTreasuryLog() {
        return Collections.unmodifiableList(treasuryLog);
    }

    public long getTotalElapsedTicks() {
        int clampedRemaining = Math.max(0, Math.min(DAY_CYCLE_TICKS, dayTicksRemaining));
        return (long) Math.max(0, totalDays - 1) * DAY_CYCLE_TICKS + (DAY_CYCLE_TICKS - clampedRemaining);
    }

    /**
     * Returns treasury log entries for the last in-game month (30 in-game days = 2160 minutes = 36 hours),
     * ordered chronologically from oldest (left) to newest (right).
     */
    public List<TreasuryLogEntry> getMonthlyTreasuryLog() {
        java.util.ArrayList<TreasuryLogEntry> result = new java.util.ArrayList<>();
        long currentTick = getTotalElapsedTicks();
        LocalDateTime now = LocalDateTime.now();
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss");

        for (TreasuryLogEntry entry : treasuryLog) {
            boolean inMonth = false;
            if (entry.gameTick() >= 0 && currentTick >= entry.gameTick()) {
                inMonth = (currentTick - entry.gameTick()) <= MONTH_CYCLE_TICKS;
            } else if (entry.timestamp() != null && !entry.timestamp().isEmpty()) {
                try {
                    LocalDateTime entryTime = LocalDateTime.parse(entry.timestamp(), fmt);
                    long mins = java.time.Duration.between(entryTime, now).toMinutes();
                    inMonth = mins >= -5 && mins <= (MONTH_DAYS * 72L);
                } catch (Exception ignored) {
                    inMonth = true;
                }
            } else {
                inMonth = true;
            }
            if (inMonth) {
                result.add(entry);
            }
        }
        Collections.reverse(result);
        return result;
    }

    public void logTransaction(String characterName, String playerName, String action, long treasuryAfter) {
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss"));
        TreasuryLogEntry entry = new TreasuryLogEntry(characterName, playerName, action, timestamp, treasuryAfter, getTotalElapsedTicks());
        treasuryLog.add(0, entry);
        while (treasuryLog.size() > 500) {
            treasuryLog.remove(treasuryLog.size() - 1);
        }
        setDirty();
        writeToLogFile(entry);
    }

    private static void writeToLogFile(TreasuryLogEntry entry) {
        try {
            Path logDir = Path.of("logs");
            if (!Files.exists(logDir)) {
                Files.createDirectories(logDir);
            }
            Path logFile = logDir.resolve("treasury.log");
            Files.writeString(
                    logFile,
                    entry.toLogFileLine() + System.lineSeparator(),
                    StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND
            );
        } catch (Exception e) {
            OneManager.LOGGER.error("Failed to write to treasury log file: logs/treasury.log", e);
        }
    }

    // --- Persistence (SavedData 1.21.1) ---

    @Override
    public CompoundTag save(CompoundTag compoundTag, HolderLookup.Provider registries) {
        return save(compoundTag);
    }

    public CompoundTag save(CompoundTag compoundTag) {
        ListTag playersList = new ListTag();
        for (PlayerCharacterData playerData : players.values()) {
            playersList.add(playerData.toNBT());
        }
        compoundTag.put(KEY_PLAYERS, playersList);
        if (knyazName != null && !knyazName.isEmpty()) {
            compoundTag.putString(KEY_KNYAZ_NAME, knyazName);
        }
        if (knyazUuid != null) {
            compoundTag.putUUID(KEY_KNYAZ_UUID, knyazUuid);
        }
        compoundTag.putInt(KEY_WORLD_LEVEL, worldLevel);
        compoundTag.putLong(KEY_TREASURY, treasury);
        compoundTag.putInt(KEY_TAX_RATE, taxRate);
        compoundTag.putInt(KEY_TAX_TICKS, taxTicksRemaining);
        compoundTag.putInt(KEY_DAY_TICKS, dayTicksRemaining);
        compoundTag.putInt(KEY_CURRENT_WEEK, currentWeek);
        compoundTag.putInt(KEY_CURRENT_DAY, currentDay);
        compoundTag.putInt(KEY_TOTAL_DAYS, totalDays);
        compoundTag.putInt(KEY_WEEK_TICKS, weekTicksRemaining);
        ListTag advList = new ListTag();
        for (String adv : completedAdvancements) {
            advList.add(StringTag.valueOf(adv));
        }
        compoundTag.put(KEY_COMPLETED_ADVANCEMENTS, advList);

        ListTag logList = new ListTag();
        for (TreasuryLogEntry entry : treasuryLog) {
            logList.add(entry.toNBT());
        }
        compoundTag.put(KEY_TREASURY_LOG, logList);

        ListTag lawsList = new ListTag();
        for (LawEntry law : laws) {
            lawsList.add(law.toNBT());
        }
        compoundTag.put(KEY_LAWS, lawsList);

        ListTag chestsList = new ListTag();
        for (TreasuryChestEntry chest : treasuryChests) {
            chestsList.add(chest.toNBT());
        }
        compoundTag.put(KEY_TREASURY_CHESTS, chestsList);

        ListTag sessionsList = new ListTag();
        for (HeistSession session : heistSessions.values()) {
            sessionsList.add(session.toNBT());
        }
        compoundTag.put(KEY_HEIST_SESSIONS, sessionsList);

        compoundTag.putInt(KEY_KNYAZ_REPUTATION, knyazReputation);
        ListTag repList = new ListTag();
        for (ReputationChange change : reputationHistory) {
            repList.add(change.toNBT());
        }
        compoundTag.put(KEY_REPUTATION_HISTORY, repList);

        compoundTag.putInt(KEY_KNYAZ_COUNT, knyazCount);
        compoundTag.putLong(KEY_TOTAL_DEPOSITED, totalTreasuryDeposited);
        if (foundationDate != null && !foundationDate.isEmpty()) {
            compoundTag.putString(KEY_FOUNDATION_DATE, foundationDate);
        }

        ListTag factionsList = new ListTag();
        for (FactionData faction : factions.values()) {
            factionsList.add(faction.toNBT());
        }
        compoundTag.put(KEY_FACTIONS, factionsList);
        compoundTag.putInt(KEY_TOTAL_NPC_POPULATION, totalNpcPopulation);
        compoundTag.putInt(KEY_NEUTRAL_NPC_COUNT, neutralNpcCount);
        compoundTag.putBoolean(KEY_FACTIONS_SEEDED, factionsSeeded);
        ListTag npcList = new ListTag();
        for (NpcVillagerEntry v : npcVillagers) {
            npcList.add(v.toNBT());
        }
        compoundTag.put(KEY_NPC_VILLAGERS, npcList);
        compoundTag.putLong(KEY_VILLAGER_KILL_REP_COOLDOWN_UNTIL, villagerKillRepCooldownUntilTick);
        compoundTag.putLong(KEY_SETTLEMENT_COOLDOWN_UNTIL, settlementCooldownUntilTick);

        return compoundTag;
    }

    public static CharacterWorldData load(CompoundTag compoundTag, HolderLookup.Provider registries) {
        return load(compoundTag);
    }

    public static CharacterWorldData load(CompoundTag compoundTag) {
        CharacterWorldData worldData = new CharacterWorldData();

        if (compoundTag != null) {
            if (compoundTag.contains(KEY_KNYAZ_NAME, Tag.TAG_STRING)) {
                worldData.knyazName = compoundTag.getString(KEY_KNYAZ_NAME);
            }
            if (compoundTag.hasUUID(KEY_KNYAZ_UUID)) {
                worldData.knyazUuid = compoundTag.getUUID(KEY_KNYAZ_UUID);
            }
            if (compoundTag.contains(KEY_WORLD_LEVEL, Tag.TAG_INT)) {
                worldData.worldLevel = compoundTag.getInt(KEY_WORLD_LEVEL);
            }
            if (compoundTag.contains(KEY_TREASURY, Tag.TAG_ANY_NUMERIC)) {
                worldData.treasury = compoundTag.getLong(KEY_TREASURY);
            }
            if (compoundTag.contains(KEY_TAX_RATE, Tag.TAG_ANY_NUMERIC)) {
                worldData.taxRate = compoundTag.getInt(KEY_TAX_RATE);
            }
            if (compoundTag.contains(KEY_TAX_TICKS, Tag.TAG_ANY_NUMERIC)) {
                worldData.taxTicksRemaining = Math.max(0, Math.min(TAX_CYCLE_TICKS, compoundTag.getInt(KEY_TAX_TICKS)));
            }
            if (compoundTag.contains(KEY_CURRENT_WEEK, Tag.TAG_ANY_NUMERIC)) {
                worldData.currentWeek = Math.max(1, compoundTag.getInt(KEY_CURRENT_WEEK));
            }
            if (compoundTag.contains(KEY_CURRENT_DAY, Tag.TAG_ANY_NUMERIC)) {
                worldData.currentDay = Math.max(1, Math.min(7, compoundTag.getInt(KEY_CURRENT_DAY)));
            }
            if (compoundTag.contains(KEY_TOTAL_DAYS, Tag.TAG_ANY_NUMERIC)) {
                worldData.totalDays = Math.max(1, compoundTag.getInt(KEY_TOTAL_DAYS));
            }
            if (compoundTag.contains(KEY_VILLAGER_KILL_REP_COOLDOWN_UNTIL, Tag.TAG_ANY_NUMERIC)) {
                worldData.villagerKillRepCooldownUntilTick = Math.max(0L, compoundTag.getLong(KEY_VILLAGER_KILL_REP_COOLDOWN_UNTIL));
            }
            if (compoundTag.contains(KEY_SETTLEMENT_COOLDOWN_UNTIL, Tag.TAG_ANY_NUMERIC)) {
                worldData.settlementCooldownUntilTick = Math.max(0L, compoundTag.getLong(KEY_SETTLEMENT_COOLDOWN_UNTIL));
            }
            boolean hasDayTicks = compoundTag.contains(KEY_DAY_TICKS, Tag.TAG_ANY_NUMERIC);
            if (hasDayTicks) {
                worldData.dayTicksRemaining = Math.max(0, Math.min(DAY_CYCLE_TICKS, compoundTag.getInt(KEY_DAY_TICKS)));
            } else {
                worldData.dayTicksRemaining = DAY_CYCLE_TICKS;
            }
            if (hasDayTicks && compoundTag.contains(KEY_WEEK_TICKS, Tag.TAG_ANY_NUMERIC)) {
                worldData.weekTicksRemaining = Math.max(0, Math.min(WEEK_CYCLE_TICKS, compoundTag.getInt(KEY_WEEK_TICKS)));
            } else {
                worldData.weekTicksRemaining = (7 - worldData.currentDay) * DAY_CYCLE_TICKS + worldData.dayTicksRemaining;
            }
            if (compoundTag.contains(KEY_COMPLETED_ADVANCEMENTS, Tag.TAG_LIST)) {
                ListTag advList = compoundTag.getList(KEY_COMPLETED_ADVANCEMENTS, Tag.TAG_STRING);
                for (int i = 0; i < advList.size(); i++) {
                    worldData.completedAdvancements.add(advList.getString(i));
                }
            }
            if (compoundTag.contains(KEY_TREASURY_LOG, Tag.TAG_LIST)) {
                ListTag logList = compoundTag.getList(KEY_TREASURY_LOG, Tag.TAG_COMPOUND);
                for (int i = 0; i < logList.size(); i++) {
                    worldData.treasuryLog.add(TreasuryLogEntry.fromNBT(logList.getCompound(i)));
                }
            }
            if (compoundTag.contains(KEY_LAWS, Tag.TAG_LIST)) {
                ListTag lawsList = compoundTag.getList(KEY_LAWS, Tag.TAG_COMPOUND);
                for (int i = 0; i < lawsList.size(); i++) {
                    try {
                        worldData.laws.add(LawEntry.fromNBT(lawsList.getCompound(i)));
                    } catch (Exception e) {
                        OneManager.LOGGER.error("Failed to load law entry from tag", e);
                    }
                }
            }
            if (compoundTag.contains(KEY_TREASURY_CHESTS, Tag.TAG_LIST)) {
                ListTag chestsList = compoundTag.getList(KEY_TREASURY_CHESTS, Tag.TAG_COMPOUND);
                for (int i = 0; i < chestsList.size(); i++) {
                    try {
                        worldData.treasuryChests.add(TreasuryChestEntry.fromNBT(chestsList.getCompound(i)));
                    } catch (Exception e) {
                        OneManager.LOGGER.error("Failed to load treasury chest entry from tag", e);
                    }
                }
                if (!worldData.treasuryChests.isEmpty()) {
                    long sum = 0L;
                    for (TreasuryChestEntry c : worldData.treasuryChests) {
                        sum += c.getAmount();
                    }
                    worldData.treasury = sum;
                }
            }

            if (compoundTag.contains(KEY_HEIST_SESSIONS, Tag.TAG_LIST)) {
                ListTag sessionsList = compoundTag.getList(KEY_HEIST_SESSIONS, Tag.TAG_COMPOUND);
                for (int i = 0; i < sessionsList.size(); i++) {
                    try {
                        HeistSession s = HeistSession.fromNBT(sessionsList.getCompound(i));
                        worldData.heistSessions.put(s.getThiefUuid(), s);
                    } catch (Exception e) {
                        OneManager.LOGGER.error("Failed to load heist session from tag", e);
                    }
                }
            }

            if (compoundTag.contains(KEY_KNYAZ_REPUTATION, Tag.TAG_ANY_NUMERIC)) {
                worldData.knyazReputation = ReputationManager.clamp(compoundTag.getInt(KEY_KNYAZ_REPUTATION));
            }
            if (compoundTag.contains(KEY_REPUTATION_HISTORY, Tag.TAG_LIST)) {
                ListTag repList = compoundTag.getList(KEY_REPUTATION_HISTORY, Tag.TAG_COMPOUND);
                for (int i = 0; i < repList.size(); i++) {
                    try {
                        worldData.reputationHistory.add(ReputationChange.fromNBT(repList.getCompound(i)));
                    } catch (Exception e) {
                        OneManager.LOGGER.error("Failed to load reputation change from tag", e);
                    }
                }
            }
            if (compoundTag.contains(KEY_KNYAZ_COUNT, Tag.TAG_ANY_NUMERIC)) {
                worldData.knyazCount = compoundTag.getInt(KEY_KNYAZ_COUNT);
            }
            if (compoundTag.contains(KEY_TOTAL_DEPOSITED, Tag.TAG_ANY_NUMERIC)) {
                worldData.totalTreasuryDeposited = compoundTag.getLong(KEY_TOTAL_DEPOSITED);
            }
            if (compoundTag.contains(KEY_FOUNDATION_DATE, Tag.TAG_STRING)) {
                worldData.foundationDate = compoundTag.getString(KEY_FOUNDATION_DATE);
            }

            if (compoundTag.contains(KEY_TOTAL_NPC_POPULATION, Tag.TAG_ANY_NUMERIC)) {
                worldData.totalNpcPopulation = Math.max(0, compoundTag.getInt(KEY_TOTAL_NPC_POPULATION));
            }
            if (compoundTag.contains(KEY_NEUTRAL_NPC_COUNT, Tag.TAG_ANY_NUMERIC)) {
                worldData.neutralNpcCount = Math.max(0, compoundTag.getInt(KEY_NEUTRAL_NPC_COUNT));
            }
            if (compoundTag.contains(KEY_FACTIONS_SEEDED, Tag.TAG_BYTE)) {
                worldData.factionsSeeded = compoundTag.getBoolean(KEY_FACTIONS_SEEDED);
            }
            if (compoundTag.contains(KEY_FACTIONS, Tag.TAG_LIST)) {
                ListTag factionsList = compoundTag.getList(KEY_FACTIONS, Tag.TAG_COMPOUND);
                for (int i = 0; i < factionsList.size(); i++) {
                    try {
                        FactionData fd = FactionData.fromNBT(factionsList.getCompound(i));
                        worldData.factions.put(fd.getId(), fd);
                    } catch (Exception e) {
                        OneManager.LOGGER.error("Failed to load faction from tag", e);
                    }
                }
            }
            if (compoundTag.contains(KEY_NPC_VILLAGERS, Tag.TAG_LIST)) {
                ListTag npcList = compoundTag.getList(KEY_NPC_VILLAGERS, Tag.TAG_COMPOUND);
                for (int i = 0; i < npcList.size(); i++) {
                    try {
                        worldData.npcVillagers.add(NpcVillagerEntry.fromNBT(npcList.getCompound(i)));
                    } catch (Exception e) {
                        OneManager.LOGGER.error("Failed to load npc villager from tag", e);
                    }
                }
            }

            if (compoundTag.contains(KEY_PLAYERS, Tag.TAG_LIST)) {
                ListTag playersList = compoundTag.getList(KEY_PLAYERS, Tag.TAG_COMPOUND);
                for (int i = 0; i < playersList.size(); i++) {
                    CompoundTag playerTag = playersList.getCompound(i);
                    try {
                        PlayerCharacterData playerData = PlayerCharacterData.fromNBT(playerTag);
                        worldData.players.put(playerData.getPlayerUuid(), playerData);
                    } catch (Exception e) {
                        OneManager.LOGGER.error("Failed to load player character data from tag: {}", playerTag, e);
                    }
                }
            }
        }

        return worldData;
    }
}
