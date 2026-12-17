package com.onemanager;

import com.onemanager.api.OneManagerNpcBridge;
import com.onemanager.client.gui.components.SpotlightHoverEffect;
import com.onemanager.client.gui.faction.FactionColorTheme;
import com.onemanager.data.ActiveCharacter;
import com.onemanager.data.CharacterWorldData;
import com.onemanager.data.DeadCharacter;
import com.onemanager.data.MailEntry;
import com.onemanager.data.PlayerCharacterData;
import com.onemanager.faction.FactionBannerData;
import com.onemanager.faction.FactionData;
import com.onemanager.faction.FactionHistoryEntry;
import com.onemanager.faction.FactionManager;
import com.onemanager.faction.NpcVillagerEntry;
import com.onemanager.reputation.ReputationManager;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

public class FactionDataTest {

    @Test
    public void testFactionAndBannerNbtRoundtrip() {
        FactionBannerData banner = new FactionBannerData(
                true,
                14,
                List.of(
                        new FactionBannerData.BannerLayerEntry("minecraft:skull", 0),
                        new FactionBannerData.BannerLayerEntry("minecraft:border", 4)
                )
        );
        UUID id = UUID.randomUUID();
        FactionData original = new FactionData(
                id,
                "Племя Бургов",
                "Клыки Леса",
                "Орки, Люди",
                "Северные воины и охотники",
                "Крепость Каменный Клык",
                "Северный тракт, 12",
                0xC93030,
                false,
                "abcd1234",
                banner,
                7,
                1700000123456L
        );

        CompoundTag tag = original.toNBT();
        FactionData loaded = FactionData.fromNBT(tag);

        assertEquals(id, loaded.getId());
        assertEquals("Племя Бургов", loaded.getName());
        assertEquals("Клыки Леса", loaded.getSubtitle());
        assertEquals("Орки, Люди", loaded.getRaces());
        assertEquals("Северные воины и охотники", loaded.getDescription());
        assertEquals("Крепость Каменный Клык", loaded.getResidence());
        assertEquals("Северный тракт, 12", loaded.getResidenceAddress());
        assertEquals(0xC93030, loaded.getColorRgb());
        assertFalse(loaded.isOpenForJoining());
        assertEquals("abcd1234", loaded.getLogoHash());
        assertEquals(7, loaded.getRecruitedNpcCount());
        assertEquals(banner, loaded.getBanner());
    }

    @Test
    public void testSeededTestFactionsAndInfluenceMath() {
        CharacterWorldData worldData = new CharacterWorldData();
        // Production defaults start clean with 0 stub villagers
        worldData.ensureTestFactionsSeeded();
        assertEquals(0, worldData.getTotalNpcPopulation());
        assertEquals(0, worldData.getNeutralNpcCount());
        assertTrue(worldData.getNpcVillagers().isEmpty());

        // Explicit test fixture seeding verifies influence percentage math
        FactionManager.seedInitialTestFactions(worldData);

        assertEquals(20, worldData.getTotalNpcPopulation());
        assertEquals(2, worldData.getNeutralNpcCount());
        assertEquals(4, worldData.getAllFactions().size());
        assertEquals(20, FactionManager.getEffectiveTotalNpcPopulation(worldData));
        assertEquals(10, FactionManager.getNeutralPercent(worldData));

        List<FactionData> sorted = FactionManager.getFactionsSortedByInfluence(worldData);
        assertEquals(4, sorted.size());
        assertEquals("Гильдия Магов", sorted.get(0).getName());
        assertEquals(10, sorted.get(0).getRecruitedNpcCount());
        assertEquals(50, FactionManager.getInfluencePercent(worldData, sorted.get(0)));

        assertEquals("Орден Рыцарей", sorted.get(1).getName());
        assertEquals(5, sorted.get(1).getRecruitedNpcCount());
        assertEquals(25, FactionManager.getInfluencePercent(worldData, sorted.get(1)));

        assertEquals("Союз Торговцев", sorted.get(2).getName());
        assertEquals(2, sorted.get(2).getRecruitedNpcCount());
        assertEquals(10, FactionManager.getInfluencePercent(worldData, sorted.get(2)));

        assertEquals("Лесной Клан", sorted.get(3).getName());
        assertEquals(1, sorted.get(3).getRecruitedNpcCount());
        assertEquals(5, FactionManager.getInfluencePercent(worldData, sorted.get(3)));

        Set<UUID> dominant = FactionManager.getDominantFactionIds(worldData);
        assertEquals(1, dominant.size());
        assertTrue(dominant.contains(sorted.get(0).getId()));
    }

    @Test
    public void testEmptyFactionAutoDeletionConservesPopulation() {
        CharacterWorldData worldData = new CharacterWorldData();
        FactionManager.seedInitialTestFactions(worldData);

        FactionData custom = worldData.createFaction("Временная", "Тест", "", "Тестовая", 0x112233);
        assertNotNull(custom);
        custom.setRecruitedNpcCount(4);
        worldData.setTotalNpcPopulation(24); // 10 + 5 + 2 + 1 + 4 + 2 = 24

        UUID playerUuid = UUID.randomUUID();
        assertTrue(worldData.assignPlayerToFaction(playerUuid, custom.getId(), null));
        assertEquals(1, FactionManager.getPlayerMemberCount(worldData, custom.getId()));

        FactionData target = worldData.getFactionByName("Гильдия Магов");
        assertNotNull(target);

        // Switching player away from 'custom' leaves 0 players -> auto-deletes 'custom' and returns 4 NPCs to neutral
        assertTrue(worldData.assignPlayerToFaction(playerUuid, target.getId(), null));
        assertNull(worldData.getFactionById(custom.getId()));
        assertEquals(6, worldData.getNeutralNpcCount());
        assertEquals(24, FactionManager.getEffectiveTotalNpcPopulation(worldData));
    }

    @Test
    public void testPlayerResetForNewDestiny() {
        UUID uuid = UUID.randomUUID();
        PlayerCharacterData pd = new PlayerCharacterData(uuid);
        pd.setActiveCharacter(new ActiveCharacter("Герой", 25, "Эльф", "Высокий", "История", 1000L, true, 500L));
        pd.addDeadCharacter(new DeadCharacter("Предок", 60, List.of("Шахтер"), "Гильдия Магов", 900L, "Старость"));
        pd.addProfession("Шахтер", "01.01.00");
        pd.setProfessionProgress("Шахтер", 80);
        pd.addLicense("Лицензия");
        pd.setStateBrands(12);
        pd.setTaxStatus(-50L);
        pd.setMainProfessionSlots(3);
        pd.setSecondaryProfessionSlots(4);
        pd.addMail(new MailEntry(UUID.randomUUID(), "Заголовок", List.of("Текст письма"), "01.01.2026", false));
        pd.markReputationActionUsed(1, 5000L);
        pd.setFaction(UUID.randomUUID(), "Гильдия Магов");

        pd.resetForNewDestiny();

        assertFalse(pd.hasActiveCharacter());
        assertTrue(pd.getCharacterHistory().isEmpty());
        assertTrue(pd.getProfessions().isEmpty());
        assertTrue(pd.getLicenses().isEmpty());
        assertTrue(pd.getMailbox().isEmpty());
        assertEquals(0, pd.getStateBrands());
        assertEquals(0L, pd.getTaxStatus());
        assertEquals(1, pd.getMainProfessionSlots());
        assertEquals(2, pd.getSecondaryProfessionSlots());
        assertEquals(-1L, pd.getReputationActionLastUsed(1));
        assertEquals("", pd.getFactionId());
        assertEquals("", pd.getFaction());
        assertTrue(pd.hasReceivedStarterDestiny());
    }

    @Test
    public void testReputationFactionInfluenceIntegration() {
        CharacterWorldData worldData = new CharacterWorldData();
        FactionManager.seedInitialTestFactions(worldData);

        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        UUID p3 = UUID.randomUUID();

        FactionData mages = worldData.getFactionByName("Гильдия Магов");
        FactionData knights = worldData.getFactionByName("Орден Рыцарей");
        assertNotNull(mages);
        assertNotNull(knights);

        worldData.assignPlayerToFaction(p1, mages.getId(), null);
        worldData.assignPlayerToFaction(p2, knights.getId(), null);

        assertEquals(50, ReputationManager.getFactionInfluencePercent(worldData, p1));
        assertEquals(25, ReputationManager.getFactionInfluencePercent(worldData, p2));
        assertEquals(0, ReputationManager.getFactionInfluencePercent(worldData, p3));
    }

    @Test
    public void testFactionHistoryWindowAndPublicSnapshot() {
        FactionData fd = new FactionData(UUID.randomUUID(), "Тест", "", "", "", 0x336699);
        fd.setFoundedDay(12);

        // Old entry outside 1-day (72 min = 86,400 ticks) window
        fd.addHistoryEntry(new FactionHistoryEntry(FactionHistoryEntry.Type.MONEY_INCOME, 999, "Старый доход", "День 1", 1_000L));
        // Fresh entries inside window at tick 200,000
        fd.addHistoryEntry(new FactionHistoryEntry(FactionHistoryEntry.Type.MONEY_INCOME, 300, "Доход с жителей", "День 2", 180_000L));
        fd.addHistoryEntry(new FactionHistoryEntry(FactionHistoryEntry.Type.NPC_RECRUIT, 3, "Вербовка", "День 2", 190_000L));
        fd.addHistoryEntry(new FactionHistoryEntry(FactionHistoryEntry.Type.NPC_LOSS, -1, "Потеря", "День 2", 195_000L));

        List<FactionHistoryEntry> recent = fd.getRecentLiveHistory(200_000L);
        assertEquals(3, recent.size());
        FactionHistoryEntry.HistorySummary summary = FactionHistoryEntry.computeSummary(recent);
        assertEquals(300, summary.totalMoneyDelta());
        assertEquals(2, summary.totalNpcDelta());

        // Public snapshot remains empty until refreshPublicHistorySnapshot is called
        assertTrue(fd.getPublicHistorySnapshot().isEmpty());

        fd.refreshPublicHistorySnapshot(200_000L);
        assertEquals(3, fd.getPublicHistorySnapshot().size());

        // New live entry after snapshot does NOT appear in public snapshot until next 72m daily refresh
        fd.addHistoryEntry(new FactionHistoryEntry(FactionHistoryEntry.Type.MONEY_INCOME, 150, "Свежий доход", "День 2", 205_000L));
        assertEquals(4, fd.getRecentLiveHistory(205_000L).size());
        assertEquals(3, fd.getPublicHistorySnapshot().size());

        CompoundTag tag = fd.toNBT();
        FactionData loaded = FactionData.fromNBT(tag);
        assertEquals(12, loaded.getFoundedDay());
        assertEquals(5, loaded.getLiveHistory().size());
        assertEquals(3, loaded.getPublicHistorySnapshot().size());
    }

    @Test
    public void testAntiqueAtlasJarAndMetadataPresent() throws Exception {
        java.nio.file.Path jarPath = java.nio.file.Paths.get("mods", "Antique Atlas-1.21.1-8.0.1-NeoForge.jar");
        assertTrue(java.nio.file.Files.isRegularFile(jarPath), "Antique Atlas jar must exist in mods/");

        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(jarPath.toFile())) {
            java.util.zip.ZipEntry tomlEntry = zip.getEntry("META-INF/neoforge.mods.toml");
            assertNotNull(tomlEntry, "Antique Atlas neoforge.mods.toml must exist");
            String toml = new String(zip.getInputStream(tomlEntry).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            assertTrue(toml.contains("modId=\"antiqueatlas\""), "Expected antiqueatlas modId");
            assertTrue(toml.contains("version=\"8.0.1\""), "Expected version 8.0.1");
        }
    }

    @Test
    public void testNpcVillagerNbtRoundtripAndRankFormatting() {
        assertEquals("Новичок (1)", NpcVillagerEntry.formatRank(0));
        assertEquals("Новичок (1)", NpcVillagerEntry.formatRank(1));
        assertEquals("Подмастерье (2)", NpcVillagerEntry.formatRank(2));
        assertEquals("Ремесленник (3)", NpcVillagerEntry.formatRank(3));
        assertEquals("Эксперт (4)", NpcVillagerEntry.formatRank(4));
        assertEquals("Мастер (5)", NpcVillagerEntry.formatRank(5));
        assertEquals("Мастер (5)", NpcVillagerEntry.formatRank(9));

        UUID villagerId = UUID.randomUUID();
        UUID factionId = UUID.randomUUID();
        NpcVillagerEntry recruited = new NpcVillagerEntry(
                villagerId, "Алрик Ворн", "Алхимик", 4, "Башня Арканов", factionId, "День 3", 3,
                75, NpcVillagerEntry.IncomeType.STATE_BRAND, "", 2, 72, true
        );
        CompoundTag recruitedNbt = recruited.toNBT();
        NpcVillagerEntry loadedRecruited = NpcVillagerEntry.fromNBT(recruitedNbt);
        assertEquals(villagerId, loadedRecruited.getId());
        assertEquals("Алрик Ворн", loadedRecruited.getName());
        assertEquals("Алхимик", loadedRecruited.getProfession());
        assertEquals("Эксперт (4)", loadedRecruited.formatRank());
        assertEquals("Башня Арканов", loadedRecruited.getLocation());
        assertEquals(factionId, loadedRecruited.getFactionId());
        assertEquals("День 3", loadedRecruited.getRecruitedDate());
        assertEquals(3, loadedRecruited.getRecruitedDay());
        assertEquals(7, loadedRecruited.getDaysRecruited(10));
        assertEquals(75, loadedRecruited.getWeeklyIncome());
        assertEquals(NpcVillagerEntry.IncomeType.STATE_BRAND, loadedRecruited.getIncomeType());
        assertEquals(2, loadedRecruited.getIncomeAmount());
        assertEquals(72, loadedRecruited.getIncomeCooldownMinutes());
        assertEquals("1 дн.", loadedRecruited.formatCooldownLabel());
        assertEquals("+2 мар. / 1 дн.", loadedRecruited.formatIncomeMarkerText());
        assertTrue(loadedRecruited.isCustomVillager());
        assertTrue(loadedRecruited.isRecruited());

        // Legacy NBT without weekly_income / income_type falls back safely
        recruitedNbt.remove("weekly_income");
        recruitedNbt.remove("income_type");
        recruitedNbt.remove("income_cooldown_min");
        NpcVillagerEntry migrated = NpcVillagerEntry.fromNBT(recruitedNbt);
        assertEquals(NpcVillagerEntry.defaultWeeklyIncomeForRank(4), migrated.getWeeklyIncome());
        assertEquals(NpcVillagerEntry.IncomeType.SPROTA, migrated.getIncomeType());
        assertEquals(24, migrated.getIncomeCooldownMinutes());
        assertEquals("24 мин", migrated.formatCooldownLabel());

        NpcVillagerEntry neutral = new NpcVillagerEntry(
                UUID.randomUUID(), "Нейтан Лоу", "Писарь", 2, "Окраина поселения", null, "День 5", 5
        );
        NpcVillagerEntry loadedNeutral = NpcVillagerEntry.fromNBT(neutral.toNBT());
        assertFalse(loadedNeutral.isRecruited());
        assertNull(loadedNeutral.getFactionId());
        assertEquals("", loadedNeutral.getRecruitedDate());
        assertEquals(0, loadedNeutral.getRecruitedDay());
        assertEquals(0, loadedNeutral.getDaysRecruited(10));
        assertEquals(NpcVillagerEntry.defaultWeeklyIncomeForRank(2), loadedNeutral.getWeeklyIncome());
        assertEquals("Подмастерье (2)", loadedNeutral.formatRank());
    }

    @Test
    public void testSeededNpcVillagersAndRemoveFactionReturnsToNeutral() {
        CharacterWorldData worldData = new CharacterWorldData();
        FactionManager.seedInitialTestFactions(worldData);

        List<NpcVillagerEntry> villagers = worldData.getNpcVillagers();
        assertEquals(20, villagers.size());

        FactionData mages = worldData.getFactionByName("Гильдия Магов");
        FactionData knights = worldData.getFactionByName("Орден Рыцарей");
        FactionData merchants = worldData.getFactionByName("Союз Торговцев");
        FactionData forest = worldData.getFactionByName("Лесной Клан");
        assertNotNull(mages);
        assertNotNull(knights);
        assertNotNull(merchants);
        assertNotNull(forest);

        long magesNpc = villagers.stream().filter(v -> mages.getId().equals(v.getFactionId())).count();
        long knightsNpc = villagers.stream().filter(v -> knights.getId().equals(v.getFactionId())).count();
        long merchantsNpc = villagers.stream().filter(v -> merchants.getId().equals(v.getFactionId())).count();
        long forestNpc = villagers.stream().filter(v -> forest.getId().equals(v.getFactionId())).count();
        long neutralNpc = villagers.stream().filter(v -> v.getFactionId() == null).count();

        assertEquals(10, magesNpc);
        assertEquals(5, knightsNpc);
        assertEquals(2, merchantsNpc);
        assertEquals(1, forestNpc);
        assertEquals(2, neutralNpc);

        // Removing a faction turns its villagers into neutral residents
        assertTrue(worldData.removeFaction(merchants.getId(), null));
        long neutralAfterRemove = worldData.getNpcVillagers().stream().filter(v -> v.getFactionId() == null).count();
        assertEquals(4, neutralAfterRemove);

        // NBT save/load preserves villagers
        CompoundTag saved = worldData.save(new CompoundTag());
        CharacterWorldData reloaded = CharacterWorldData.load(saved);
        assertEquals(20, reloaded.getNpcVillagers().size());
    }

    @Test
    public void testVillagerGridLayoutCappedAtThreeRowsAndFitsWidth() {
        FactionManager.VillagerGridLayout empty = FactionManager.computeVillagerGridLayout(0, 580);
        assertEquals(0, empty.rows());

        int[] counts = {1, 10, 20, 30, 60, 120};
        for (int count : counts) {
            FactionManager.VillagerGridLayout layout = FactionManager.computeVillagerGridLayout(count, 580);
            assertTrue(layout.rows() >= 1 && layout.rows() <= 3, "Rows must be 1..3 for count=" + count);
            assertTrue(layout.rows() * layout.cols() >= count, "Capacity must cover count=" + count);
            int totalWidth = layout.cols() * layout.cellSize() + Math.max(0, layout.cols() - 1) * layout.gap();
            if (layout.cellSize() > 8) {
                assertTrue(totalWidth <= 580, "Width " + totalWidth + " exceeded 580 for count=" + count);
            }
        }
    }

    @Test
    public void testSpotlightHoverTintedScrimArgb() {
        int argb = SpotlightHoverEffect.computeTintedScrimArgb(0xC93030, 1.0f);
        int alpha = (argb >>> 24) & 0xFF;
        int r = (argb >> 16) & 0xFF;
        int g = (argb >> 8) & 0xFF;
        int b = argb & 0xFF;

        assertEquals(SpotlightHoverEffect.DEFAULT_MAX_SCRIM_ALPHA, alpha);
        assertTrue(r > g && r > b, "Red faction tint must raise R component above G and B");
        assertTrue(r < 45, "Tint should remain subtle and barely noticeable on dark scrim");

        int halfAlpha = (SpotlightHoverEffect.computeTintedScrimArgb(0x2B7EC1, 0.5f) >>> 24) & 0xFF;
        assertEquals(Math.round(SpotlightHoverEffect.DEFAULT_MAX_SCRIM_ALPHA * 0.5f), halfAlpha);
        assertEquals(0, (SpotlightHoverEffect.computeTintedScrimArgb(0x2B7EC1, 0.0f) >>> 24) & 0xFF);
    }

    @Test
    public void testHighContrastFactionColorTheme() {
        FactionColorTheme blueTheme = FactionColorTheme.fromRgb(0x2B7EC1);
        int bgBlue = blueTheme.cardBgArgb() & 0xFF;
        int hoverBlue = blueTheme.cardHoverArgb() & 0xFF;
        int borderBlue = blueTheme.borderSubtleArgb() & 0xFF;
        int accentBlue = blueTheme.accentArgb() & 0xFF;

        assertTrue(hoverBlue > bgBlue, "Hover card blue channel must stand out over idle card");
        assertTrue(borderBlue > bgBlue, "Subtle border must remain brighter than card background");
        assertTrue(accentBlue >= 0xC0, "Accent outline should be bright enough against dark surfaces");
    }

    @Test
    public void testOneManagerNpcBridgePricingMilestonesAndStubPurge() {
        // 1. Progressive pricing: 1-10 -> 1+150, 11-20 -> 2+300, 21+ scaling
        var tier1 = OneManagerNpcBridge.computeVillagerSpawnCost(0, true);
        assertEquals(1, tier1.stateBrands());
        assertEquals(150L, tier1.sprCost());

        var tier1Edge = OneManagerNpcBridge.computeVillagerSpawnCost(9, true);
        assertEquals(1, tier1Edge.stateBrands());
        assertEquals(150L, tier1Edge.sprCost());

        var tier2 = OneManagerNpcBridge.computeVillagerSpawnCost(10, true);
        assertEquals(2, tier2.stateBrands());
        assertEquals(300L, tier2.sprCost());

        var tier3 = OneManagerNpcBridge.computeVillagerSpawnCost(20, true);
        assertEquals(3, tier3.stateBrands());
        assertEquals(500L, tier3.sprCost());

        var tier4 = OneManagerNpcBridge.computeVillagerSpawnCost(30, true);
        assertEquals(4, tier4.stateBrands());
        assertEquals(750L, tier4.sprCost());

        var dep = OneManagerNpcBridge.computeVillagerSpawnCost(10, false);
        assertEquals(1, dep.stateBrands());
        assertEquals(150L, dep.sprCost());

        // 2. Stub purge preserves only real custom villagers from OneTrade
        CharacterWorldData wd = new CharacterWorldData();
        FactionManager.seedInitialTestFactions(wd);
        assertEquals(20, wd.getNpcVillagers().size());

        FactionData playerFaction = wd.createFaction("Настоящая", "", "", "", 0x2B7EC1);
        assertNotNull(playerFaction);
        NpcVillagerEntry customNpc = new NpcVillagerEntry(
                UUID.randomUUID(), "Борис Ткач", "Ткач", 3, "Мастерская", playerFaction.getId(), "День 1", 1
        );
        customNpc.setCustomVillager(true);
        wd.addNpcVillager(customNpc);

        wd.purgeStubNpcVillagers();
        assertEquals(1, wd.getNpcVillagers().size());
        assertEquals("Борис Ткач", wd.getNpcVillagers().get(0).getName());
        assertEquals(1, playerFaction.getRecruitedNpcCount());
        assertEquals(0, wd.getNeutralNpcCount());
        assertEquals(1, wd.getTotalNpcPopulation());

        // 3. Population progression unlocks additional profession slots
        PlayerCharacterData pd = wd.getOrCreatePlayerData(UUID.randomUUID());
        assertEquals(1, pd.getMainProfessionSlots());
        assertEquals(2, pd.getSecondaryProfessionSlots());

        for (int i = 0; i < 20; i++) {
            NpcVillagerEntry extra = new NpcVillagerEntry(
                    UUID.randomUUID(), "Жит " + i, "Фермер", 1, "Поле", null, "", 0
            );
            extra.setCustomVillager(true);
            wd.addNpcVillager(extra);
        }
        OneManagerNpcBridge.syncPopulationProgression(wd);
        assertEquals(2, pd.getMainProfessionSlots());
        assertEquals(3, pd.getSecondaryProfessionSlots());

        // 4. Mod loaded override toggle and null-safe bridge helpers
        try {
            OneManagerNpcBridge.setTestOneTradeLoadedOverride(Boolean.FALSE);
            assertFalse(OneManagerNpcBridge.isOneTradeLoaded());
            OneManagerNpcBridge.setTestOneTradeLoadedOverride(Boolean.TRUE);
            assertTrue(OneManagerNpcBridge.isOneTradeLoaded());
        } finally {
            OneManagerNpcBridge.setTestOneTradeLoadedOverride(null);
        }

        assertEquals(0, OneManagerNpcBridge.getLiveVillagerCount(null));
        assertEquals(1, OneManagerNpcBridge.getCurrentTotalDays(null));
        assertNull(OneManagerNpcBridge.getVillager(null, UUID.randomUUID()));
        assertNull(OneManagerNpcBridge.getVillagerFaction(null, UUID.randomUUID()));
        assertEquals(new OneManagerNpcBridge.PlayerFunds(0, 0L), OneManagerNpcBridge.getPlayerFunds(null));
        assertFalse(OneManagerNpcBridge.tryChargeSpr(null, 200L, ""));

        // 5. Villager kill reputation 10-minute cooldown math and NBT persistence
        assertEquals(12_000L, OneManagerNpcBridge.VILLAGER_KILL_REP_COOLDOWN_TICKS);
        CharacterWorldData cooldownData = new CharacterWorldData();
        assertEquals(0L, cooldownData.getRemainingVillagerKillRepCooldownTicks(5_000L));
        cooldownData.startVillagerKillRepCooldown(5_000L, OneManagerNpcBridge.VILLAGER_KILL_REP_COOLDOWN_TICKS);
        assertEquals(12_000L, cooldownData.getRemainingVillagerKillRepCooldownTicks(5_000L));
        assertEquals(6_000L, cooldownData.getRemainingVillagerKillRepCooldownTicks(11_000L));
        assertEquals(0L, cooldownData.getRemainingVillagerKillRepCooldownTicks(17_000L));

        CharacterWorldData reloadedCooldown = CharacterWorldData.load(cooldownData.save(new CompoundTag()));
        assertEquals(6_000L, reloadedCooldown.getRemainingVillagerKillRepCooldownTicks(11_000L));
        reloadedCooldown.clearVillagerKillRepCooldown();
        assertEquals(0L, reloadedCooldown.getRemainingVillagerKillRepCooldownTicks(11_000L));
    }
}
