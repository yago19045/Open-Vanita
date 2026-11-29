/**
 * Vanita — Fabric client mod for Minecraft 1.21.11.
 *
 * <p>Project map for a quick start:
 *
 * @see vanita.client.EntryPoint                             Fabric ClientModInitializer, the very first entry point
 * @see vanita.client.impl.management.Manager                central manager registry + initialization order
 * @see vanita.client.impl.management.managers.ModuleManager module registration and storage
 * @see vanita.client.impl.management.managers.CommandManager chat commands and their dispatcher (prefix ".")
 * @see vanita.client.impl.management.managers.ConfigManager  saving/loading configs
 * @see vanita.client.impl.management.managers.KeybindManager module binds (keys or mouse buttons, Toggle/Hold) from input events
 * @see vanita.client.impl.modules.Module                     base module class (enable/disable, settings)
 * @see vanita.client.impl.setting.Setting                    base setting class
 * @see vanita.client.impl.event.Events                       event bus (TickEvent, RenderEvent, etc.)
 * @see vanita.client.impl.event.Subscriptions               listeners active only while a module is enabled (Module.listen)
 * @see vanita.client.impl.event.events.KeyInputEvent        raw keyboard input, cancellable
 * @see vanita.client.impl.event.events.MouseInputEvent      raw mouse button input, cancellable
 * @see vanita.client.impl.util.keyboard.Keybinding          immutable bind: -1 none, >= 0 key, <= -2 mouse button
 * @see vanita.client.impl.commands.Command                   base command class
 * @see vanita.client.impl.util.wrapper.Wrapper               quick access to Minecraft (MC) and wrappers
 * @see vanita.client.impl.util.log.Log                       logging
 * @see vanita.client.impl.util.identifier.Identifiers        Identifier factory
 */
package vanita.client;