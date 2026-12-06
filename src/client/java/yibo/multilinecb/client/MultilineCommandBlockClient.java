package yibo.multilinecb.client;

import net.fabricmc.api.ClientModInitializer;
import yibo.multilinecb.client.network.MultilineClientNetworking;

public class MultilineCommandBlockClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		MultilineClientNetworking.register();
	}
}