package com.onemanager.network;

import com.onemanager.OneManager;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public class NetworkHandler {
    public static final String PROTOCOL_VERSION = "1";

    public static void registerPayloadHandlers(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(PROTOCOL_VERSION);

        registrar.playToServer(
                RebirthC2SPacket.TYPE,
                RebirthC2SPacket.STREAM_CODEC,
                RebirthC2SPacket::handle
        );

        registrar.playToServer(
                RequestCharHistoryC2SPacket.TYPE,
                RequestCharHistoryC2SPacket.STREAM_CODEC,
                RequestCharHistoryC2SPacket::handle
        );

        registrar.playToServer(
                DepositWithdrawStateBrandPacket.TYPE,
                DepositWithdrawStateBrandPacket.STREAM_CODEC,
                DepositWithdrawStateBrandPacket::handle
        );

        registrar.playToServer(
                SelectProfessionPacket.TYPE,
                SelectProfessionPacket.STREAM_CODEC,
                SelectProfessionPacket::handle
        );

        registrar.playToServer(
                ExpandWorldBorderPacket.TYPE,
                ExpandWorldBorderPacket.STREAM_CODEC,
                ExpandWorldBorderPacket::handle
        );

        registrar.playToServer(
                DepositTreasuryPacket.TYPE,
                DepositTreasuryPacket.STREAM_CODEC,
                DepositTreasuryPacket::handle
        );

        registrar.playToServer(
                PayTaxPacket.TYPE,
                PayTaxPacket.STREAM_CODEC,
                PayTaxPacket::handle
        );

        registrar.playToServer(
                SetTaxRatePacket.TYPE,
                SetTaxRatePacket.STREAM_CODEC,
                SetTaxRatePacket::handle
        );

        registrar.playToServer(
                WithdrawTreasuryPacket.TYPE,
                WithdrawTreasuryPacket.STREAM_CODEC,
                WithdrawTreasuryPacket::handle
        );

        registrar.playToServer(
                LeaveProfessionPacket.TYPE,
                LeaveProfessionPacket.STREAM_CODEC,
                LeaveProfessionPacket::handle
        );

        registrar.playToServer(
                SaveNotePacket.TYPE,
                SaveNotePacket.STREAM_CODEC,
                SaveNotePacket::handle
        );

        registrar.playToServer(
                SendNotePacket.TYPE,
                SendNotePacket.STREAM_CODEC,
                SendNotePacket::handle
        );

        registrar.playToServer(
                ClaimLetterPacket.TYPE,
                ClaimLetterPacket.STREAM_CODEC,
                ClaimLetterPacket::handle
        );

        registrar.playToServer(
                EnactLawPacket.TYPE,
                EnactLawPacket.STREAM_CODEC,
                EnactLawPacket::handle
        );

        registrar.playToServer(
                EditLawPacket.TYPE,
                EditLawPacket.STREAM_CODEC,
                EditLawPacket::handle
        );

        registrar.playToServer(
                RepealLawPacket.TYPE,
                RepealLawPacket.STREAM_CODEC,
                RepealLawPacket::handle
        );

        registrar.playToServer(
                BuyTreasuryChestC2SPacket.TYPE,
                BuyTreasuryChestC2SPacket.STREAM_CODEC,
                BuyTreasuryChestC2SPacket::handle
        );

        registrar.playToServer(
                SubmitTreasuryReasonC2SPacket.TYPE,
                SubmitTreasuryReasonC2SPacket.STREAM_CODEC,
                SubmitTreasuryReasonC2SPacket::handle
        );

        registrar.playToServer(
                ReputationActionC2SPacket.TYPE,
                ReputationActionC2SPacket.STREAM_CODEC,
                ReputationActionC2SPacket::handle
        );

        registrar.playToClient(
                SyncAllCharactersPacket.TYPE,
                SyncAllCharactersPacket.STREAM_CODEC,
                SyncAllCharactersPacket::handle
        );

        registrar.playToClient(
                OpenCharHistoryPacket.TYPE,
                OpenCharHistoryPacket.STREAM_CODEC,
                OpenCharHistoryPacket::handle
        );

        registrar.playToClient(
                OpenRebirthScreenS2CPacket.TYPE,
                OpenRebirthScreenS2CPacket.STREAM_CODEC,
                OpenRebirthScreenS2CPacket::handle
        );

        registrar.playToClient(
                OpenTreasuryReasonScreenS2CPacket.TYPE,
                OpenTreasuryReasonScreenS2CPacket.STREAM_CODEC,
                OpenTreasuryReasonScreenS2CPacket::handle
        );

        registrar.playToServer(
                LockpickQteAnswerC2SPacket.TYPE,
                LockpickQteAnswerC2SPacket.STREAM_CODEC,
                LockpickQteAnswerC2SPacket::handle
        );

        registrar.playToServer(
                LockpickCancelC2SPacket.TYPE,
                LockpickCancelC2SPacket.STREAM_CODEC,
                LockpickCancelC2SPacket::handle
        );

        registrar.playToClient(
                OpenLockpickScreenS2CPacket.TYPE,
                OpenLockpickScreenS2CPacket.STREAM_CODEC,
                OpenLockpickScreenS2CPacket::handle
        );

        registrar.playToClient(
                LockpickQteS2CPacket.TYPE,
                LockpickQteS2CPacket.STREAM_CODEC,
                LockpickQteS2CPacket::handle
        );

        registrar.playToClient(
                LockpickEndS2CPacket.TYPE,
                LockpickEndS2CPacket.STREAM_CODEC,
                LockpickEndS2CPacket::handle
        );

        registrar.playToClient(
                LockpickSyncS2CPacket.TYPE,
                LockpickSyncS2CPacket.STREAM_CODEC,
                LockpickSyncS2CPacket::handle
        );

        registrar.playToServer(
                UpdateFactionC2SPacket.TYPE,
                UpdateFactionC2SPacket.STREAM_CODEC,
                UpdateFactionC2SPacket::handle
        );

        registrar.playToServer(
                UploadFactionLogoC2SPacket.TYPE,
                UploadFactionLogoC2SPacket.STREAM_CODEC,
                UploadFactionLogoC2SPacket::handle
        );

        registrar.playToClient(
                SyncFactionLogoS2CPacket.TYPE,
                SyncFactionLogoS2CPacket.STREAM_CODEC,
                SyncFactionLogoS2CPacket::handle
        );

        registrar.playToServer(
                ExchangeVillagerDeedC2SPacket.TYPE,
                ExchangeVillagerDeedC2SPacket.STREAM_CODEC,
                ExchangeVillagerDeedC2SPacket::handle
        );

        OneManager.LOGGER.info("Registered network payloads for OneManager.");
    }

    public static void sendToPlayer(ServerPlayer player, CustomPacketPayload packet) {
        PacketDistributor.sendToPlayer(player, packet);
    }

    public static void broadcastToAll(CustomPacketPayload packet) {
        PacketDistributor.sendToAllPlayers(packet);
    }

    public static void sendToServer(CustomPacketPayload packet) {
        PacketDistributor.sendToServer(packet);
    }
}
