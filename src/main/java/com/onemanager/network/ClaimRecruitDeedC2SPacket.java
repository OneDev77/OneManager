package com.onemanager.network;

import com.onemanager.OneManager;
import com.onemanager.data.CharacterWorldData;
import io.netty.buffer.ByteBuf;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Issues the OneTrade recruitment deed item (onetrade:state_villager_deed) to a faction member.
 * Progressive State Brand and $PR costs are charged by OneTrade upon actual villager settlement.
 */
public record ClaimRecruitDeedC2SPacket() implements CustomPacketPayload {

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(OneManager.MOD_ID, "claim_recruit_deed");
    public static final CustomPacketPayload.Type<ClaimRecruitDeedC2SPacket> TYPE = new CustomPacketPayload.Type<>(ID);
    public static final StreamCodec<ByteBuf, ClaimRecruitDeedC2SPacket> STREAM_CODEC =
            StreamCodec.unit(new ClaimRecruitDeedC2SPacket());

    private static final ResourceLocation RECRUIT_DEED_ID =
            ResourceLocation.fromNamespaceAndPath("onetrade", "state_villager_deed");

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ClaimRecruitDeedC2SPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player) || player.server == null) {
                return;
            }
            CharacterWorldData worldData = CharacterWorldData.get(player.server);
            if (worldData.getPlayerFaction(player.getUUID()) == null) {
                player.sendSystemMessage(
                        Component.literal("Вы должны состоять во фракции, чтобы получить предмет вербовки.")
                                .withStyle(ChatFormatting.RED)
                );
                return;
            }
            Item deedItem = BuiltInRegistries.ITEM.get(RECRUIT_DEED_ID);
            if (deedItem == Items.AIR) {
                player.sendSystemMessage(
                        Component.literal("Предмет onetrade:state_villager_deed недоступен (проверьте установку OneTrade).")
                                .withStyle(ChatFormatting.RED)
                );
                return;
            }
            ItemStack deed = new ItemStack(deedItem);
            if (!player.getInventory().add(deed)) {
                player.drop(deed, false);
            }
            player.inventoryMenu.broadcastChanges();
            player.level().playSound(null, player.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.7F, 1.0F);
            player.sendSystemMessage(
                    Component.literal("Выдан предмет «Житель Государства».")
                            .withStyle(ChatFormatting.GREEN)
            );
        });
    }
}
