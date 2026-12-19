package com.onemanager.network;

import com.onemanager.OneManager;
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
 * Exchanges 3 vanilla Paper for 1 OneTrade settlement deed (onetrade:state_villager_deed).
 * Triggered from Population -> "Жители" -> "Принять нового жителя".
 */
public record ExchangeVillagerDeedC2SPacket() implements CustomPacketPayload {

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(OneManager.MOD_ID, "exchange_villager_deed");
    public static final CustomPacketPayload.Type<ExchangeVillagerDeedC2SPacket> TYPE = new CustomPacketPayload.Type<>(ID);
    public static final StreamCodec<ByteBuf, ExchangeVillagerDeedC2SPacket> STREAM_CODEC =
            StreamCodec.unit(new ExchangeVillagerDeedC2SPacket());

    public static final int PAPER_COST = 3;
    public static final ResourceLocation STATE_VILLAGER_DEED_ID =
            ResourceLocation.fromNamespaceAndPath("onetrade", "state_villager_deed");

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ExchangeVillagerDeedC2SPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player) || player.server == null) {
                return;
            }
            Item deedItem = BuiltInRegistries.ITEM.get(STATE_VILLAGER_DEED_ID);
            if (deedItem == Items.AIR) {
                player.sendSystemMessage(
                        Component.literal("Предмет onetrade:state_villager_deed недоступен (проверьте установку OneTrade).")
                                .withStyle(ChatFormatting.RED)
                );
                return;
            }

            if (!player.isCreative()) {
                int paperCount = 0;
                for (ItemStack stack : player.getInventory().items) {
                    if (stack.is(Items.PAPER)) {
                        paperCount += stack.getCount();
                    }
                }
                for (ItemStack stack : player.getInventory().offhand) {
                    if (stack.is(Items.PAPER)) {
                        paperCount += stack.getCount();
                    }
                }
                if (paperCount < PAPER_COST) {
                    player.sendSystemMessage(
                            Component.literal("Недостаточно бумаги для обмена (требуется " + PAPER_COST + " шт., у вас: " + paperCount + " шт.).")
                                    .withStyle(ChatFormatting.RED)
                    );
                    return;
                }

                int remaining = PAPER_COST;
                for (ItemStack stack : player.getInventory().items) {
                    if (stack.is(Items.PAPER)) {
                        int take = Math.min(remaining, stack.getCount());
                        stack.shrink(take);
                        remaining -= take;
                        if (remaining <= 0) break;
                    }
                }
                if (remaining > 0) {
                    for (ItemStack stack : player.getInventory().offhand) {
                        if (stack.is(Items.PAPER)) {
                            int take = Math.min(remaining, stack.getCount());
                            stack.shrink(take);
                            remaining -= take;
                            if (remaining <= 0) break;
                        }
                    }
                }
            }

            ItemStack deed = new ItemStack(deedItem);
            if (!player.getInventory().add(deed)) {
                player.drop(deed, false);
            }
            player.inventoryMenu.broadcastChanges();
            player.level().playSound(null, player.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.7F, 1.0F);
            player.sendSystemMessage(
                    Component.literal("Обмен выполнен: 3 Бумага → 1 Бумаги для заселения («Житель Государства»).")
                            .withStyle(ChatFormatting.GREEN)
            );
        });
    }
}
