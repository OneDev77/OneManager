package com.onemanager.api;

import com.onemanager.OneManager;
import com.onemanager.data.CharacterWorldData;
import com.onemanager.data.PlayerCharacterData;
import com.onemanager.economy.EconomyManager;
import com.onemanager.faction.FactionData;
import com.onemanager.faction.FactionHistoryEntry;
import com.onemanager.faction.NpcVillagerEntry;
import com.onemanager.item.ModItems;
import com.onemanager.network.NetworkHandler;
import com.onemanager.network.SyncAllCharactersPacket;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Public cross-mod bridge exposed by OneManager for optional integration with OneTrade.
 * OneManager has zero compile-time dependency on OneTrade; OneTrade invokes this API
 * to sync live custom State Villagers, apply progressive spawn pricing, deduct Knyaz reputation
 * on villager death (-level * 3), and advance settlement population milestones.
 */
public final class OneManagerNpcBridge {

    public static final String ONETRADE_MOD_ID = "onetrade";
    public static final long VILLAGER_KILL_REP_COOLDOWN_TICKS = 28_800L; // 24 minutes (1440s * 20 ticks)
    public static final long SETTLEMENT_COOLDOWN_TICKS = 28_800L; // 24 minutes (1440s * 20 ticks)

    @Nullable
    private static Boolean testOneTradeLoadedOverride = null;

    private OneManagerNpcBridge() {}

    public record VillagerSpawnCost(int stateBrands, long sprCost) {}

    public record PopulationBonus(int tierIndex, String milestoneTitle, int bonusMainSlots, int bonusSecondarySlots) {}

    public record PlayerFunds(int stateBrands, long sprBalance) {}

    public record FactionSummary(UUID factionId, String name, int colorRgb) {}

    public static void setTestOneTradeLoadedOverride(@Nullable Boolean override) {
        testOneTradeLoadedOverride = override;
    }

    public static boolean isOneTradeLoaded() {
        if (testOneTradeLoadedOverride != null) {
            return testOneTradeLoadedOverride;
        }
        try {
            return ModList.get() != null && ModList.get().isLoaded(ONETRADE_MOD_ID);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Progressive villager spawn pricing based on current live villager count:
     * - 1-10 villagers (existing 0..9): 1 Brand + 150 $PR (non-working: 0 Brands + 100 $PR)
     * - 11-20 villagers (existing 10..19): 2 Brands + 300 $PR (non-working: 1 Brand + 150 $PR)
     * - 21+ villagers (existing 20+): 3 + floor((N-20)/10) Brands + 500 + floor((N-20)/10)*250 $PR
     */
    public static VillagerSpawnCost computeVillagerSpawnCost(int existingVillagerCount, boolean workingRole) {
        int count = Math.max(0, existingVillagerCount);
        int brands;
        long spr;
        if (count < 10) {
            brands = 1;
            spr = 150L;
        } else if (count < 20) {
            brands = 2;
            spr = 300L;
        } else {
            int scaleTier = (count - 20) / 10;
            brands = 3 + scaleTier;
            spr = 500L + scaleTier * 250L;
        }

        if (!workingRole) {
            int depBrands = count < 10 ? 0 : Math.max(1, brands / 2);
            long depSpr = count < 10 ? 100L : Math.max(150L, spr / 2L);
            return new VillagerSpawnCost(depBrands, depSpr);
        }
        return new VillagerSpawnCost(brands, spr);
    }

    public static VillagerSpawnCost getNextVillagerSpawnCost(@Nullable MinecraftServer server, boolean workingRole) {
        if (server == null) {
            return computeVillagerSpawnCost(0, workingRole);
        }
        CharacterWorldData worldData = CharacterWorldData.get(server);
        return computeVillagerSpawnCost(worldData.getNpcVillagers().size(), workingRole);
    }

    public static PlayerFunds getPlayerFunds(@Nullable ServerPlayer player) {
        if (player == null || player.server == null) {
            return new PlayerFunds(0, 0L);
        }
        CharacterWorldData worldData = CharacterWorldData.get(player.server);
        int accountBrands = worldData.getStateBrands(player.getUUID());
        int invBrands = 0;
        for (ItemStack stack : player.getInventory().items) {
            if (stack.is(ModItems.STATE_BRAND.get())) {
                invBrands += stack.getCount();
            }
        }
        long sprBalance = (long) Math.floor(Math.max(0.0, EconomyManager.getBalance(player)));
        return new PlayerFunds(accountBrands + invBrands, sprBalance);
    }

    public static int getLiveVillagerCount(@Nullable MinecraftServer server) {
        if (server == null) return 0;
        return CharacterWorldData.get(server).getNpcVillagers().size();
    }

    public static int getCurrentTotalDays(@Nullable MinecraftServer server) {
        if (server == null) return 1;
        return Math.max(1, CharacterWorldData.get(server).getTotalDays());
    }

    @Nullable
    public static NpcVillagerEntry getVillager(@Nullable MinecraftServer server, @Nullable UUID villagerId) {
        if (server == null || villagerId == null) return null;
        for (NpcVillagerEntry v : CharacterWorldData.get(server).getNpcVillagers()) {
            if (villagerId.equals(v.getId())) {
                return v;
            }
        }
        return null;
    }

    @Nullable
    public static FactionSummary getVillagerFaction(@Nullable MinecraftServer server, @Nullable UUID villagerId) {
        if (server == null || villagerId == null) return null;
        CharacterWorldData worldData = CharacterWorldData.get(server);
        for (NpcVillagerEntry v : worldData.getNpcVillagers()) {
            if (villagerId.equals(v.getId()) && v.getFactionId() != null) {
                FactionData faction = worldData.getFactionById(v.getFactionId());
                if (faction != null) {
                    return new FactionSummary(faction.getId(), faction.getName(), faction.getColorRgb());
                }
                return null;
            }
        }
        return null;
    }

    /**
     * Atomically verifies and deducts State Brands (account + inventory) and $PR balance
     * when a player settles a new State Villager.
     */
    public static boolean tryChargePlayerForVillager(ServerPlayer player, boolean workingRole) {
        if (player == null || player.server == null) return false;
        if (player.isCreative()) return true;

        CharacterWorldData worldData = CharacterWorldData.get(player.server);
        VillagerSpawnCost cost = computeVillagerSpawnCost(worldData.getNpcVillagers().size(), workingRole);

        int balanceBrands = worldData.getStateBrands(player.getUUID());
        int invBrands = 0;
        for (ItemStack stack : player.getInventory().items) {
            if (stack.is(ModItems.STATE_BRAND.get())) {
                invBrands += stack.getCount();
            }
        }
        if (balanceBrands + invBrands < cost.stateBrands()) {
            player.sendSystemMessage(Component.literal(
                    "Недостаточно Гос. Марок для заселения жителя (требуется " + cost.stateBrands() + " марок)."
            ).withStyle(ChatFormatting.RED));
            return false;
        }

        double money = EconomyManager.getBalance(player);
        if (money < cost.sprCost()) {
            player.sendSystemMessage(Component.literal(
                    "Недостаточно средств для заселения жителя (требуется " + cost.sprCost() + " $PR)."
            ).withStyle(ChatFormatting.RED));
            return false;
        }

        if (cost.sprCost() > 0 && !EconomyManager.deductBalance(player, cost.sprCost())) {
            player.sendSystemMessage(Component.literal("Ошибка списания $PR со счёта!").withStyle(ChatFormatting.RED));
            return false;
        }

        if (cost.stateBrands() > 0) {
            int fromBalance = Math.min(cost.stateBrands(), balanceBrands);
            int fromInv = cost.stateBrands() - fromBalance;
            if (fromBalance > 0) {
                worldData.removeStateBrands(player.getUUID(), fromBalance);
            }
            if (fromInv > 0) {
                int left = fromInv;
                for (ItemStack stack : player.getInventory().items) {
                    if (stack.is(ModItems.STATE_BRAND.get())) {
                        int take = Math.min(left, stack.getCount());
                        stack.shrink(take);
                        left -= take;
                        if (left <= 0) break;
                    }
                }
                player.inventoryMenu.broadcastChanges();
            }
        }

        worldData.setDirty();
        NetworkHandler.broadcastToAll(new SyncAllCharactersPacket(worldData.save(new CompoundTag()), false));
        return true;
    }

    /**
     * Inserts or updates a real custom State Villager in CharacterWorldData, refreshes faction/population counts,
     * unlocks any reached demographic profession slot milestones, and syncs to all clients.
     */
    public static void upsertVillager(MinecraftServer server, NpcVillagerEntry entry) {
        if (server == null || entry == null) return;
        entry.setCustomVillager(true);

        CharacterWorldData worldData = CharacterWorldData.get(server);
        List<NpcVillagerEntry> updated = new ArrayList<>(worldData.getNpcVillagers());
        boolean isNewVillager = updated.stream().noneMatch(v -> entry.getId().equals(v.getId()));
        for (NpcVillagerEntry existing : updated) {
            if (existing.getId().equals(entry.getId())) {
                if (entry.getFactionId() == null && existing.getFactionId() != null) {
                    entry.setFactionId(existing.getFactionId());
                    entry.setRecruitedDate(existing.getRecruitedDate());
                    entry.setRecruitedDay(existing.getRecruitedDay());
                }
                break;
            }
        }
        updated.removeIf(v -> v.getId().equals(entry.getId()));
        updated.add(entry);

        if (isNewVillager && server.overworld() != null) {
            worldData.startSettlementCooldown(server.overworld().getGameTime(), SETTLEMENT_COOLDOWN_TICKS);
        }

        worldData.setNpcVillagers(updated);
        worldData.recalculateNpcCountsFromEntries();
        syncPopulationProgression(worldData);
        worldData.setDirty();
        NetworkHandler.broadcastToAll(new SyncAllCharactersPacket(worldData.save(new CompoundTag()), false));
    }

    /**
     * Removes a dead or dismissed State Villager from OneManager, updates faction NPC counts, and syncs to clients.
     */
    public static void removeVillager(MinecraftServer server, UUID villagerId) {
        if (server == null || villagerId == null) return;
        CharacterWorldData worldData = CharacterWorldData.get(server);
        List<NpcVillagerEntry> updated = new ArrayList<>(worldData.getNpcVillagers());

        NpcVillagerEntry removedEntry = null;
        for (NpcVillagerEntry v : updated) {
            if (villagerId.equals(v.getId())) {
                removedEntry = v;
                break;
            }
        }
        if (removedEntry == null) return;

        updated.removeIf(v -> villagerId.equals(v.getId()));
        if (removedEntry.getFactionId() != null) {
            FactionData f = worldData.getFactionById(removedEntry.getFactionId());
            if (f != null) {
                worldData.recordFactionHistory(
                        f.getId(),
                        FactionHistoryEntry.Type.NPC_LOSS,
                        -1,
                        "Потерян житель: " + removedEntry.getName() + " (-1 чел.)"
                );
            }
        }

        worldData.setNpcVillagers(updated);
        worldData.recalculateNpcCountsFromEntries();
        worldData.setDirty();
        NetworkHandler.broadcastToAll(new SyncAllCharactersPacket(worldData.save(new CompoundTag()), false));
    }

    /**
     * Applies Knyaz reputation penalty upon killing a custom State Villager:
     * penalty = clampRank(villagerLevel) * 3, subject to a global 24-minute ("Террор") cooldown.
     */
    public static int onStateVillagerKilled(ServerLevel level, int villagerLevel, @Nullable Entity killer) {
        if (level == null || level.getServer() == null) return 0;
        int clampedLevel = NpcVillagerEntry.clampRank(villagerLevel);
        int penalty = clampedLevel * 3;

        CharacterWorldData worldData = CharacterWorldData.get(level.getServer());
        long now = level.getGameTime();
        if (worldData.getRemainingVillagerKillRepCooldownTicks(now) > 0L) {
            return 0;
        }

        // Always activate the 24-minute "Террор" cooldown on villager kill even if no Knyaz exists yet
        worldData.startVillagerKillRepCooldown(now, VILLAGER_KILL_REP_COOLDOWN_TICKS);

        int appliedDelta = 0;
        if (worldData.hasKnyaz()) {
            String killerName = killer != null ? killer.getName().getString() : "Неизвестно";
            appliedDelta = worldData.applyReputationChange(
                    -penalty,
                    killerName + " (Гибель жителя ур. " + clampedLevel + ")"
            );
            if (appliedDelta != 0) {
                ServerPlayer knyazPlayer = worldData.getKnyazUuid() != null
                        ? level.getServer().getPlayerList().getPlayer(worldData.getKnyazUuid())
                        : null;
                if (knyazPlayer != null) {
                    knyazPlayer.sendSystemMessage(
                            Component.literal("⚖ Репутация Князя снижена на " + appliedDelta
                                    + " (погиб житель ур. " + clampedLevel + "). Кд штрафа: 24 мин.")
                                    .withStyle(ChatFormatting.RED)
                    );
                }
            }
        }
        worldData.setDirty();
        NetworkHandler.broadcastToAll(new SyncAllCharactersPacket(worldData.save(new CompoundTag()), false));
        return -appliedDelta;
    }

    public static void clearVillagerKillRepCooldown(@Nullable MinecraftServer server) {
        if (server == null) return;
        CharacterWorldData worldData = CharacterWorldData.get(server);
        worldData.clearVillagerKillRepCooldown();
        worldData.clearSettlementCooldown();
        NetworkHandler.broadcastToAll(new SyncAllCharactersPacket(worldData.save(new CompoundTag()), false));
    }

    public static void startSettlementCooldown(@Nullable MinecraftServer server) {
        if (server == null || server.overworld() == null) return;
        CharacterWorldData worldData = CharacterWorldData.get(server);
        worldData.startSettlementCooldown(server.overworld().getGameTime(), SETTLEMENT_COOLDOWN_TICKS);
        NetworkHandler.broadcastToAll(new SyncAllCharactersPacket(worldData.save(new CompoundTag()), false));
    }

    public static void clearSettlementCooldown(@Nullable MinecraftServer server) {
        if (server == null) return;
        CharacterWorldData worldData = CharacterWorldData.get(server);
        worldData.clearSettlementCooldown();
        NetworkHandler.broadcastToAll(new SyncAllCharactersPacket(worldData.save(new CompoundTag()), false));
    }

    public static long getRemainingSettlementCooldownTicks(@Nullable MinecraftServer server) {
        if (server == null || server.overworld() == null) return 0L;
        return CharacterWorldData.get(server).getRemainingSettlementCooldownTicks(server.overworld().getGameTime());
    }

    public static boolean tryChargeSpr(@Nullable ServerPlayer player, long amount, String failureMessage) {
        if (player == null || player.server == null) return false;
        if (amount <= 0L || player.isCreative()) return true;

        double money = EconomyManager.getBalance(player);
        if (money < amount) {
            String msg = (failureMessage != null && !failureMessage.isBlank())
                    ? failureMessage
                    : "Недостаточно средств (требуется " + amount + " $PR).";
            player.sendSystemMessage(Component.literal(msg).withStyle(ChatFormatting.RED));
            return false;
        }
        if (!EconomyManager.deductBalance(player, amount)) {
            player.sendSystemMessage(Component.literal("Ошибка списания $PR со счёта!").withStyle(ChatFormatting.RED));
            return false;
        }
        return true;
    }

    public static int getTotalSettlementPopulation(@Nullable CharacterWorldData worldData) {
        if (worldData == null) return 0;
        int playerCitizens = 0;
        for (PlayerCharacterData pd : worldData.getAllPlayerData().values()) {
            if (pd.hasActiveCharacter()) {
                playerCitizens++;
            }
        }
        return playerCitizens + worldData.getNpcVillagers().size();
    }

    public static PopulationBonus computePopulationBonus(int totalPopulation) {
        if (totalPopulation >= 50) {
            return new PopulationBonus(4, "Столица княжества (50+)", 2, 2);
        }
        if (totalPopulation >= 35) {
            return new PopulationBonus(3, "Вольный город (35+)", 1, 2);
        }
        if (totalPopulation >= 20) {
            return new PopulationBonus(2, "Торговый посад (20+)", 1, 1);
        }
        if (totalPopulation >= 10) {
            return new PopulationBonus(1, "Укреплённое поселение (10+)", 0, 1);
        }
        return new PopulationBonus(0, "Малая община", 0, 0);
    }

    /**
     * Unlocks additional profession slots for settlement citizens as total population (Players + NPCs) grows.
     */
    public static void syncPopulationProgression(CharacterWorldData worldData) {
        if (worldData == null) return;
        int totalPop = getTotalSettlementPopulation(worldData);
        PopulationBonus bonus = computePopulationBonus(totalPop);
        int targetMain = 1 + bonus.bonusMainSlots();
        int targetSec = 2 + bonus.bonusSecondarySlots();

        boolean changed = false;
        for (PlayerCharacterData pd : worldData.getAllPlayerData().values()) {
            if (pd.getMainProfessionSlots() < targetMain) {
                pd.setMainProfessionSlots(targetMain);
                changed = true;
            }
            if (pd.getSecondaryProfessionSlots() < targetSec) {
                pd.setSecondaryProfessionSlots(targetSec);
                changed = true;
            }
        }
        if (changed) {
            worldData.setDirty();
            OneManager.LOGGER.info("Settlement population {} reached milestone '{}': slots {}/{}",
                    totalPop, bonus.milestoneTitle(), targetMain, targetSec);
        }
    }
}
