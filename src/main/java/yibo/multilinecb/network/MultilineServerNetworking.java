package yibo.multilinecb.network;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import yibo.multilinecb.registry.MultilineCommandRegistry;
import yibo.multilinecb.network.MultilinePayloads.ContentPayload;
import yibo.multilinecb.network.MultilinePayloads.HashMatchPayload;
import yibo.multilinecb.network.MultilinePayloads.RequestPayload;
import yibo.multilinecb.network.MultilinePayloads.SavePayload;

/** Registers payload types on both sides and handles serverbound requests. */
public final class MultilineServerNetworking {
    private MultilineServerNetworking() {
    }

    public static void register() {
        //? if >=26.3 {
        PayloadTypeRegistry.serverboundPlay().registerLarge(
            SavePayload.TYPE, SavePayload.CODEC, 1 << 20,
            PayloadTypeRegistry.Predicates.SERVERBOUND_CAN_USE_COMMAND_BLOCKS);
        //?} else {
        /*PayloadTypeRegistry.serverboundPlay().registerLarge(
            SavePayload.TYPE, SavePayload.CODEC, 1 << 20);
        *///?}
        //? if >=26.3 {
        PayloadTypeRegistry.serverboundPlay().registerLarge(
            RequestPayload.TYPE, RequestPayload.CODEC, 1 << 16,
            PayloadTypeRegistry.Predicates.SERVERBOUND_CAN_USE_COMMAND_BLOCKS);
        //?} else {
        /*PayloadTypeRegistry.serverboundPlay().registerLarge(
            RequestPayload.TYPE, RequestPayload.CODEC, 1 << 16);
        *///?}
        PayloadTypeRegistry.clientboundPlay().registerLarge(
            ContentPayload.TYPE, ContentPayload.CODEC, 1 << 20);
        PayloadTypeRegistry.clientboundPlay().register(
            HashMatchPayload.TYPE, HashMatchPayload.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(SavePayload.TYPE, (payload, context) -> {
            if (!context.player().canUseGameMasterBlocks()) {
                return;
            }
            context.server().execute(() -> {
                if (payload.content().isEmpty()) {
                    MultilineCommandRegistry.unregister(payload.kind(), payload.targetId());
                } else {
                    MultilineCommandRegistry.register(payload.kind(), payload.targetId(), payload.content());
                    MultilineCommandRegistry.setOutputPassthrough(
                        payload.kind(), payload.targetId(), payload.passthrough());
                }
            });
        });

        ServerPlayNetworking.registerGlobalReceiver(RequestPayload.TYPE, (payload, context) -> {
            if (!context.player().canUseGameMasterBlocks()) {
                return;
            }
            context.server().execute(() -> {
                String kind = payload.kind();
                String targetId = payload.targetId();
                String content = MultilineCommandRegistry.content(kind, targetId);
                if (content == null) {
                    ServerPlayNetworking.send(context.player(), new ContentPayload(kind, targetId, "", false));
                } else if (payload.hash() == MultilineCommandRegistry.stateHash(kind, targetId)) {
                    ServerPlayNetworking.send(context.player(), new HashMatchPayload(kind, targetId));
                } else {
                    ServerPlayNetworking.send(context.player(), new ContentPayload(
                        kind, targetId, content, MultilineCommandRegistry.isOutputPassthrough(kind, targetId)));
                }
            });
        });
    }
}
