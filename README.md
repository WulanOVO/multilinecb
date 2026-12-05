# Multiline Command Block

**Multiline Command Block** is a Minecraft mod that lets command blocks (and command block minecarts) *truly* support multiple lines of commands (instead of just wrapping a single command), and *works fine even without the mod installed*.

## How It Works

This mod changes the command block UI so you can type multiple lines of commands in the input box.

To make multiline commands work without the mod, the mod automatically creates a data pack (`__multilinecb__`). If a command has multiple lines, a function is created for the command block (`__multilinecb__:block/<dimension>_<pos>` or `__multilinecb__:minecart/<uuid>`). The data pack fully follows the vanilla format, so it works without the mod.

The actual command stored in the command block is `function __multilinecb__:...`, but the mod maps it back to the function's contents so you can view or edit your commands at any time.

When a command block is cleared, its function is cleared as well.

## More Features

- Since multiline commands are data pack functions, you can use `#` for comments and `\` to split one command into multiple lines.
- The mod adds an "Optimize Multiline Command Output" option. When enabled, it shows the output of each command inside the function and hides function call messages, giving you an experience closer to a vanilla command block chain. *However, this feature only works with the mod installed.*
- You can now use `Ctrl+Z` and `Ctrl+Y` to undo and redo in the command block input box.
- This mod works great with NBT Autocomplete, which is pretty awesome!

## License

MIT License
