package yibo.multilinecb.mixin;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.ServerFunctionLibrary;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

//? if >=26.4 {
import net.minecraft.commands.functions.CommandParser;
//?}

/** Exposes the parser provider the server compiles functions with. */
@Mixin(ServerFunctionLibrary.class)
public interface ServerFunctionLibraryAccessor {
    //? if >=26.4 {
    @Accessor("parserProvider")
    CommandParser.Provider<CommandSourceStack> multilinecb$parserProvider();
    //?}
}
