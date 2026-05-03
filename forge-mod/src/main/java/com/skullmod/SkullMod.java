package com.skullmod;

import com.skullmod.command.EconomyCommand;
import com.skullmod.command.HelpCommand;
import com.skullmod.command.LeaderboardCommand;
import com.skullmod.command.LivesCommand;
import com.skullmod.command.ShopCommand;
import com.skullmod.command.SkullCommand;
import com.skullmod.config.Config;
import com.skullmod.event.PlayerDeathHandler;
import com.skullmod.event.PlayerJoinHandler;
import com.skullmod.event.SignEventHandler;
import com.skullmod.manager.LifeBottleManager;
import com.skullmod.manager.SkullManager;
import com.skullmod.storage.ModStorage;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.CommandEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(SkullMod.MOD_ID)
public class SkullMod {

    public static final String MOD_ID = "skullmod";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static SkullManager skullManager;
    private static ModStorage storage;
    private static SignEventHandler signEventHandler;

    public SkullMod(IEventBus modEventBus, ModContainer container) {
        // Each topic gets its own toml file under config/skullmod/ so the
        // settings stay short and easy to find. See Config.java for details.
        container.registerConfig(ModConfig.Type.COMMON, Config.SPEC_GENERAL,  "skullmod/general.toml");
        container.registerConfig(ModConfig.Type.COMMON, Config.SPEC_ECONOMY,  "skullmod/economy.toml");
        container.registerConfig(ModConfig.Type.COMMON, Config.SPEC_TAB,      "skullmod/tab.toml");
        container.registerConfig(ModConfig.Type.COMMON, Config.SPEC_SIGNS,    "skullmod/signs.toml");
        container.registerConfig(ModConfig.Type.COMMON, Config.SPEC_MESSAGES, "skullmod/messages.toml");
        container.registerConfig(ModConfig.Type.COMMON, Config.SPEC_LIVES,    "skullmod/lives.toml");
        container.registerConfig(ModConfig.Type.COMMON, Config.SPEC_FEEDBACK, "skullmod/feedback.toml");

        signEventHandler = new SignEventHandler();

        NeoForge.EVENT_BUS.register(new PlayerDeathHandler());
        NeoForge.EVENT_BUS.register(new PlayerJoinHandler());
        NeoForge.EVENT_BUS.register(new LifeBottleManager());
        NeoForge.EVENT_BUS.register(signEventHandler);
        NeoForge.EVENT_BUS.register(new ServerLifecycleHandler());
        NeoForge.EVENT_BUS.register(new CommandRegistration());
        NeoForge.EVENT_BUS.register(new HelpCommandHook());
        NeoForge.EVENT_BUS.register(new TickHandler());

        LOGGER.info("SkullMod loaded — waiting for server start.");
    }

    public static SkullManager getSkullManager() { return skullManager; }
    public static ModStorage getStorage() { return storage; }
    public static SignEventHandler getSignEventHandler() { return signEventHandler; }

    public static class ServerLifecycleHandler {
        @SubscribeEvent
        public void onServerStarted(ServerStartedEvent event) {
            storage = new ModStorage(event.getServer());
            storage.load();
            skullManager = new SkullManager(event.getServer(), storage);
            skullManager.startExpiryTask();
            LOGGER.info("SkullMod ready (loaded {} skulls, {} balances, {} signs).",
                    storage.getSkullCount(), storage.getBalanceCount(), storage.getSignCount());
            LOGGER.info("Lives system active — starting lives: {}, max: {}, ban duration: {}h.",
                    Config.LIVES_STARTING.get(),
                    Config.LIVES_MAX.get(),
                    Config.LIVES_BAN_DURATION_HOURS.get());
        }

        @SubscribeEvent
        public void onServerStopping(ServerStoppingEvent event) {
            if (skullManager != null) {
                skullManager.stopExpiryTask();
                skullManager.removeAllTabSuffixes();
            }
            if (storage != null) {
                storage.save();
            }
            LOGGER.info("SkullMod data saved on server stop.");
        }
    }

    public static class CommandRegistration {
        @SubscribeEvent
        public void onRegisterCommands(RegisterCommandsEvent event) {
            SkullCommand.register(event.getDispatcher());
            EconomyCommand.register(event.getDispatcher());
            ShopCommand.register(event.getDispatcher());
            LeaderboardCommand.register(event.getDispatcher());
            LivesCommand.register(event.getDispatcher());
            HelpCommand.register(event.getDispatcher());
        }
    }

    /**
     * Piggy-back the SkullMod menu onto whatever "/help" command is already
     * registered (vanilla's, or another mod's). We listen on CommandEvent
     * but never cancel — the original /help still runs, and we just send
     * the SkullMod menu to the same player afterwards. This keeps other
     * mods' /help fully intact while still letting "/help" surface our
     * menu without players needing to remember "/skullhelp".
     */
    public static class HelpCommandHook {
        @SubscribeEvent
        public void onCommand(CommandEvent event) {
            String raw = event.getParseResults().getReader().getString();
            if (raw == null || raw.isEmpty()) return;
            // Strip a leading slash if Brigadier kept it, then read the first token.
            int start = (raw.charAt(0) == '/') ? 1 : 0;
            int end = start;
            while (end < raw.length() && !Character.isWhitespace(raw.charAt(end))) end++;
            String first = raw.substring(start, end);
            if (first.equalsIgnoreCase("help") || first.equals("?")) {
                CommandSourceStack src = event.getParseResults().getContext().getSource();
                // Run after the current command tick so our menu lands beneath
                // the vanilla / other-mod help output rather than above it.
                src.getServer().execute(() -> HelpCommand.sendRoot(src));
            }
        }
    }

    public static class TickHandler {
        private int tickCount = 0;

        @SubscribeEvent
        public void onServerTick(ServerTickEvent.Post event) {
            if (skullManager == null) return;
            skullManager.getTabManager().onServerTick();
            skullManager.getSignManager().tick(event.getServer());
            skullManager.getActivityRewards().onServerTick();
            tickCount++;
            if (tickCount >= 20) { // ~once per second
                tickCount = 0;
                if (signEventHandler != null) {
                    signEventHandler.tick();
                    for (ServerLevel lvl : event.getServer().getAllLevels()) {
                        signEventHandler.scanPendingForRegistration(lvl);
                    }
                }
            }
        }
    }
}
