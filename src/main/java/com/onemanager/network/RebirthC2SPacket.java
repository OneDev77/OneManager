package com.onemanager.network;

import com.onemanager.OneManager;
import com.onemanager.api.OneManagerNpcBridge;
import com.onemanager.data.ActiveCharacter;
import com.onemanager.data.CharacterWorldData;
import com.onemanager.data.DeadCharacter;
import com.onemanager.data.KnyazSavedData;
import com.onemanager.data.PlayerCharacterData;
import com.onemanager.data.RebirthMode;
import com.onemanager.economy.EconomyManager;
import com.onemanager.effect.ModEffects;
import com.onemanager.event.BurdenEventHandler;
import com.onemanager.event.CrownEvents;
import com.onemanager.faction.FactionData;
import com.onemanager.faction.FactionManager;
import com.onemanager.item.ModItems;
import com.onemanager.item.RemainsItem;
import io.netty.buffer.ByteBuf;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

public record RebirthC2SPacket(
        String name,
        int age,
        String race,
        String appearance,
        String description,
        String deathCause,
        RebirthMode mode,
        boolean createNewFaction,
        String selectedFactionId,
        String newFactionName,
        String newFactionSubtitle,
        String newFactionRaces,
        String newFactionDescription
) implements CustomPacketPayload {
    public static final Type<RebirthC2SPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(OneManager.MOD_ID, "rebirth_c2s"));

    public static final StreamCodec<ByteBuf, RebirthC2SPacket> STREAM_CODEC = StreamCodec.of(
            (buf, msg) -> {
                ByteBufCodecs.STRING_UTF8.encode(buf, msg.name());
                ByteBufCodecs.VAR_INT.encode(buf, msg.age());
                ByteBufCodecs.STRING_UTF8.encode(buf, msg.race());
                ByteBufCodecs.STRING_UTF8.encode(buf, msg.appearance());
                ByteBufCodecs.STRING_UTF8.encode(buf, msg.description());
                ByteBufCodecs.STRING_UTF8.encode(buf, msg.deathCause());
                ByteBufCodecs.VAR_INT.encode(buf, msg.mode().ordinal());
                ByteBufCodecs.BOOL.encode(buf, msg.createNewFaction());
                ByteBufCodecs.STRING_UTF8.encode(buf, msg.selectedFactionId());
                ByteBufCodecs.STRING_UTF8.encode(buf, msg.newFactionName());
                ByteBufCodecs.STRING_UTF8.encode(buf, msg.newFactionSubtitle());
                ByteBufCodecs.STRING_UTF8.encode(buf, msg.newFactionRaces());
                ByteBufCodecs.STRING_UTF8.encode(buf, msg.newFactionDescription());
            },
            buf -> new RebirthC2SPacket(
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    RebirthMode.byOrdinal(ByteBufCodecs.VAR_INT.decode(buf)),
                    ByteBufCodecs.BOOL.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf)
            )
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(RebirthC2SPacket msg, IPayloadContext context) {
        context.enqueueWork(() -> {
            Player p = context.player();
            if (!(p instanceof ServerPlayer player) || player.server == null) {
                return;
            }

            CharacterWorldData worldData = CharacterWorldData.get(player.server);
            worldData.updatePlayerName(player.getUUID(), player.getName().getString());
            PlayerCharacterData playerData = worldData.getOrCreatePlayerData(player.getUUID());

            String newName = msg.name().trim();
            if (newName.isEmpty()) {
                newName = "Безымянный";
            }
            int newAge = Math.max(1, msg.age());
            String newRace = msg.race().trim();
            String newAppearance = msg.appearance().trim();
            String newDescription = msg.description().trim();

            if (msg.mode() == RebirthMode.LIFE_STRUCTURE) {
                handleLifeStructure(player, worldData, playerData, msg, newName, newAge, newRace, newAppearance, newDescription);
                return;
            }

            if (msg.mode() == RebirthMode.NEW_DESTINY) {
                handleNewDestiny(player, worldData, playerData, msg, newName, newAge, newRace, newAppearance, newDescription);
                return;
            }

            // Normal death rebirth (DEATH_REBIRTH) — faction is preserved and untouched
            String cause = msg.deathCause().trim();
            if (cause.isEmpty()) {
                cause = "Неизвестная причина";
            }

            boolean wasKnyaz = worldData.isKnyaz(player.getUUID())
                    || player.getPersistentData().getBoolean("was_knyaz_at_death");
            int knyazRep = player.getPersistentData().contains("knyaz_rep_at_death")
                    ? player.getPersistentData().getInt("knyaz_rep_at_death")
                    : worldData.getKnyazReputation();
            player.getPersistentData().remove("was_knyaz_at_death");
            player.getPersistentData().remove("knyaz_rep_at_death");

            DeadCharacter dead;
            if (playerData.hasActiveCharacter()) {
                dead = playerData.killActiveCharacter(cause, System.currentTimeMillis(), player.serverLevel().getGameTime());
            } else {
                dead = new DeadCharacter(
                        "Предок",
                        Math.max(1, msg.age()),
                        playerData.getProfessions(),
                        worldData.getFactionDisplayName(playerData),
                        System.currentTimeMillis(),
                        cause,
                        false,
                        -1L,
                        newRace,
                        newAppearance,
                        newDescription,
                        wasKnyaz,
                        wasKnyaz ? knyazRep : null
                );
                playerData.addDeadCharacter(dead);
            }
            if (dead != null && wasKnyaz) {
                dead.setKnyaz(true);
                dead.setReputationAtDeath(knyazRep);
            }

            long currentGameTime = player.serverLevel().getGameTime();
            ActiveCharacter newChar = new ActiveCharacter(newName, newAge, newRace, newAppearance, newDescription, System.currentTimeMillis(), true, currentGameTime);
            playerData.setActiveCharacter(newChar);
            worldData.setDirty();

            NetworkHandler.broadcastToAll(new SyncAllCharactersPacket(worldData.save(new CompoundTag()), false));

            OneManager.LOGGER.info("Player {} ({}) completed Rebirth: new character '{}', age {}, race '{}'",
                    player.getName().getString(), player.getUUID(), newName, newAge, newRace);

            ServerPlayer targetPlayer = player;
            if (player.isDeadOrDying() || player.getHealth() <= 0.0F) {
                ServerPlayer newPlayer = player.server.getPlayerList().respawn(player, false, Entity.RemovalReason.KILLED);
                if (player.connection != null) {
                    player.connection.player = newPlayer;
                }
                targetPlayer = newPlayer;
            }

            ItemStack remains = RemainsItem.createRemains(dead, player.getUUID());
            BurdenEventHandler.forceAddToInventory(targetPlayer, remains);
            targetPlayer.inventoryMenu.broadcastChanges();

            targetPlayer.addEffect(new MobEffectInstance(ModEffects.ANCESTOR_BURDEN, -1, 0, false, false, true));
        });
    }

    private static void handleLifeStructure(
            ServerPlayer player,
            CharacterWorldData worldData,
            PlayerCharacterData playerData,
            RebirthC2SPacket msg,
            String newName, int newAge, String newRace, String newAppearance, String newDescription
    ) {
        if (!player.isCreative() && !hasItem(player, ModItems.NEW_LIFE_STRUCTURE.get())) {
            player.sendSystemMessage(Component.literal("Требуется предмет Конструкция Жизни!").withStyle(ChatFormatting.RED));
            return;
        }

        boolean requireFaction = OneManagerNpcBridge.isOneTradeLoaded();
        UUID currentFactionId = playerData.getFactionUuid();
        FactionData targetFaction = requireFaction ? validateAndResolveFaction(player, worldData, msg, currentFactionId, true) : null;
        if (requireFaction && targetFaction == null) {
            return;
        }

        if (!player.isCreative()) {
            consumeOneItem(player, ModItems.NEW_LIFE_STRUCTURE.get());
        }

        long currentGameTime = player.serverLevel().getGameTime();
        boolean preserveBurden = playerData.hasActiveCharacter() && playerData.getActiveCharacter().isStatusBurden();
        ActiveCharacter newChar = new ActiveCharacter(newName, newAge, newRace, newAppearance, newDescription, System.currentTimeMillis(), preserveBurden, currentGameTime);
        playerData.setActiveCharacter(newChar);
        if (targetFaction != null) {
            worldData.assignPlayerToFaction(player.getUUID(), targetFaction.getId(), player.server);
        }
        worldData.setDirty();

        NetworkHandler.broadcastToAll(new SyncAllCharactersPacket(worldData.save(new CompoundTag()), false));

        if (targetFaction != null) {
            player.sendSystemMessage(Component.literal("Данные персонажа и фракция («" + targetFaction.getName() + "») успешно сохранены!")
                    .withStyle(ChatFormatting.GREEN));
        } else {
            player.sendSystemMessage(Component.literal("Данные персонажа успешно обновлены!")
                    .withStyle(ChatFormatting.GREEN));
        }
        OneManager.LOGGER.info("Player {} ({}) rewrote character via Life Structure: name='{}', faction='{}'",
                player.getName().getString(), player.getUUID(), newName, targetFaction != null ? targetFaction.getName() : "none");
    }

    private static void handleNewDestiny(
            ServerPlayer player,
            CharacterWorldData worldData,
            PlayerCharacterData playerData,
            RebirthC2SPacket msg,
            String newName, int newAge, String newRace, String newAppearance, String newDescription
    ) {
        if (!player.isCreative() && !hasItem(player, ModItems.NEW_DESTINY.get())) {
            player.sendSystemMessage(Component.literal("Требуется предмет Новая Судьба!").withStyle(ChatFormatting.RED));
            return;
        }

        boolean requireFaction = OneManagerNpcBridge.isOneTradeLoaded();
        // Validate faction choice BEFORE wiping any player data
        FactionData targetFaction = requireFaction ? validateAndResolveFaction(player, worldData, msg, null, false) : null;
        if (requireFaction && targetFaction == null) {
            return;
        }

        // Remember old faction before wipe so we can auto-delete it if it becomes empty
        UUID oldFactionId = playerData.getFactionUuid();

        // 1. Clear Knyaz status & crown buffs before clearing inventory
        if (worldData.isKnyaz(player.getUUID())) {
            KnyazSavedData.get(player.server).clearKnyaz();
            worldData.clearKnyaz();
            CrownEvents.removeCrownBuffs(player);
            player.getPersistentData().remove(CrownEvents.WEARING_MONARCH_CROWN_TAG);
        }

        // 2. Wipe all OneManager data
        playerData.resetForNewDestiny();

        // 3. Wipe economy balance
        EconomyManager.setBalance(player, 0.0);

        // 4. Wipe inventory, ender chest, XP, and Ancestor Burden
        player.getInventory().clearContent();
        player.getEnderChestInventory().clearContent();
        player.inventoryMenu.broadcastChanges();
        player.setExperienceLevels(0);
        player.setExperiencePoints(0);
        player.totalExperience = 0;
        player.removeEffect(ModEffects.ANCESTOR_BURDEN);

        // 5. Assign new character & target faction, then clean up old empty faction if needed
        long currentGameTime = player.serverLevel().getGameTime();
        ActiveCharacter newChar = new ActiveCharacter(newName, newAge, newRace, newAppearance, newDescription, System.currentTimeMillis(), false, currentGameTime);
        playerData.setActiveCharacter(newChar);
        if (targetFaction != null) {
            playerData.setFaction(targetFaction.getId(), targetFaction.getName());
            worldData.cleanupFactionIfEmpty(oldFactionId, targetFaction.getId(), player.server);
        } else {
            worldData.cleanupFactionIfEmpty(oldFactionId, null, player.server);
        }
        worldData.setDirty();

        NetworkHandler.broadcastToAll(new SyncAllCharactersPacket(worldData.save(new CompoundTag()), false));

        if (targetFaction != null) {
            player.sendSystemMessage(Component.literal("Новая Судьба началась! Персонаж «" + newName + "» вступил во фракцию «" + targetFaction.getName() + "».")
                    .withStyle(ChatFormatting.GREEN));
        } else {
            player.sendSystemMessage(Component.literal("Новая Судьба началась! Создан персонаж «" + newName + "».")
                    .withStyle(ChatFormatting.GREEN));
        }
        OneManager.LOGGER.info("Player {} ({}) started New Destiny: name='{}', faction='{}'",
                player.getName().getString(), player.getUUID(), newName, targetFaction != null ? targetFaction.getName() : "none");
    }

    private static FactionData validateAndResolveFaction(
            ServerPlayer player,
            CharacterWorldData worldData,
            RebirthC2SPacket msg,
            UUID allowOwnClosedId,
            boolean allowStayInOwnClosed
    ) {
        if (msg.createNewFaction()) {
            String fName = msg.newFactionName().trim();
            if (fName.isEmpty()) {
                player.sendSystemMessage(Component.literal("Укажите название новой фракции!").withStyle(ChatFormatting.RED));
                return null;
            }
            if (worldData.getFactionByName(fName) != null) {
                player.sendSystemMessage(Component.literal("Фракция с названием «" + fName + "» уже существует!").withStyle(ChatFormatting.RED));
                return null;
            }
            int paletteColor = FactionManager.pickPaletteColor(worldData.getAllFactions().size());
            FactionData created = worldData.createFaction(
                    fName,
                    msg.newFactionSubtitle(),
                    msg.newFactionRaces(),
                    msg.newFactionDescription(),
                    paletteColor
            );
            if (created == null) {
                player.sendSystemMessage(Component.literal("Не удалось создать фракцию.").withStyle(ChatFormatting.RED));
            }
            return created;
        }

        if (msg.selectedFactionId() == null || msg.selectedFactionId().trim().isEmpty()) {
            player.sendSystemMessage(Component.literal("Необходимо выбрать фракцию или создать новую!").withStyle(ChatFormatting.RED));
            return null;
        }

        UUID selectedUuid;
        try {
            selectedUuid = UUID.fromString(msg.selectedFactionId().trim());
        } catch (IllegalArgumentException e) {
            player.sendSystemMessage(Component.literal("Выбрана некорректная фракция.").withStyle(ChatFormatting.RED));
            return null;
        }

        FactionData target = worldData.getFactionById(selectedUuid);
        if (target == null) {
            player.sendSystemMessage(Component.literal("Выбранная фракция больше не существует.").withStyle(ChatFormatting.RED));
            return null;
        }

        boolean isOwnClosed = allowStayInOwnClosed && target.getId().equals(allowOwnClosedId);
        if (!target.isOpenForJoining() && !isOwnClosed) {
            player.sendSystemMessage(Component.literal("Фракция «" + target.getName() + "» закрыта для вступления.").withStyle(ChatFormatting.RED));
            return null;
        }

        return target;
    }

    private static boolean hasItem(ServerPlayer player, Item item) {
        if (player.getMainHandItem().is(item) || player.getOffhandItem().is(item)) {
            return true;
        }
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            if (player.getInventory().getItem(i).is(item)) {
                return true;
            }
        }
        return false;
    }

    private static void consumeOneItem(ServerPlayer player, Item item) {
        if (player.getMainHandItem().is(item)) {
            player.getMainHandItem().shrink(1);
            return;
        }
        if (player.getOffhandItem().is(item)) {
            player.getOffhandItem().shrink(1);
            return;
        }
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack st = player.getInventory().getItem(i);
            if (st.is(item)) {
                st.shrink(1);
                return;
            }
        }
    }
}
