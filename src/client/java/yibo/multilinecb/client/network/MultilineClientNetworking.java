package yibo.multilinecb.client.network;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import yibo.multilinecb.client.access.CommandBlockScreenAccess;
import yibo.multilinecb.registry.MultilineCommandRegistry;
import yibo.multilinecb.network.MultilinePayloads.ContentPayload;
import yibo.multilinecb.network.MultilinePayloads.HashMatchPayload;
import yibo.multilinecb.network.MultilinePayloads.RequestPayload;
import yibo.multilinecb.network.MultilinePayloads.SavePayload;

/** Sends editor contents to the server and applies fetched contents to the open screen. */
public final class MultilineClientNetworking {
    private MultilineClientNetworking() {
    }

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(HashMatchPayload.TYPE, (payload, context) -> {
        });
        ClientPlayNetworking.registerGlobalReceiver(ContentPayload.TYPE, (payload, context) -> context.client().execute(() -> {
            boolean found = !payload.content().isEmpty();
            if (found) {
                MultilineCommandRegistry.register(payload.kind(), payload.targetId(), payload.content());
                MultilineCommandRegistry.setOutputPassthrough(payload.kind(), payload.targetId(), payload.passthrough());
            } else if (MultilineCommandRegistry.contains(payload.kind(), payload.targetId())) {
                MultilineCommandRegistry.unregister(payload.kind(), payload.targetId());
            }

            //? if >=26.2 {
            Screen screen = Minecraft.getInstance().gui.screen();
            //?} else {
            /*Screen screen = Minecraft.getInstance().screen;
            *///?}
            if (screen instanceof CommandBlockScreenAccess access && screen instanceof MultilineContentTarget target
                && payload.kind().equals(access.multilinecb$getKind())
                && payload.targetId().equals(access.multilinecb$getTargetId())) {
                target.multilinecb$applyRemoteContent(payload.content(), payload.passthrough());
            }
        }));
    }

    /** Sends a full save. An empty content string clears the generated function. */
    public static void save(String kind, String targetId, String content, boolean passthrough) {
        if (ClientPlayNetworking.canSend(SavePayload.TYPE)) {
            ClientPlayNetworking.send(new SavePayload(kind, targetId, content, passthrough));
        }
    }

    /** Asks the server to check the local hash, receiving contents only when it differs. */
    public static void request(String kind, String targetId) {
        if (ClientPlayNetworking.canSend(RequestPayload.TYPE)) {
            long hash = MultilineCommandRegistry.stateHash(kind, targetId);
            ClientPlayNetworking.send(new RequestPayload(kind, targetId, hash));
        }
    }
}
