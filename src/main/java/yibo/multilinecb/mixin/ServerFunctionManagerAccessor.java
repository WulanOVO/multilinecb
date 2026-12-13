package yibo.multilinecb.mixin;

import net.minecraft.server.ServerFunctionLibrary;
import net.minecraft.server.ServerFunctionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Exposes the function library currently backing the manager. */
@Mixin(ServerFunctionManager.class)
public interface ServerFunctionManagerAccessor {
    //? if >=26.4 {
    @Accessor("library")
    ServerFunctionLibrary multilinecb$library();
    //?}
}
