package yibo.multilinecb;

import net.fabricmc.api.ModInitializer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import yibo.multilinecb.network.MultilineServerNetworking;

public class MultilineCommandBlock implements ModInitializer {
	public static final String MOD_ID = "multilinecb";

	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		MultilineServerNetworking.register();
	}
}
