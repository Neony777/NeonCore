package com.skullmod.config;

import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.List;

/**
 * Mod configuration. Split into multiple files under config/skullmod/:
 *   - general.toml   skull death/expiry/title behavior + lightning effect
 *   - economy.toml   currency settings + item-currency for /withdraw,/deposit
 *   - tab.toml       custom tab list (header, footer, custom side slots,
 *                    player-name format, placeholders)
 *   - signs.toml     PaySigns + ChestShops (incl. redstone & floating item)
 *   - messages.toml  customizable in-game messages and broadcasts
 *   - lives.toml     limited lives, temp-ban, and life-bottle item
 *   - feedback.toml  particle + sound feedback for shop transactions and skull events
 */
public final class Config {

    public static final ModConfigSpec SPEC_GENERAL;
    public static final ModConfigSpec SPEC_ECONOMY;
    public static final ModConfigSpec SPEC_TAB;
    public static final ModConfigSpec SPEC_SIGNS;
    public static final ModConfigSpec SPEC_MESSAGES;
    public static final ModConfigSpec SPEC_LIVES;
    public static final ModConfigSpec SPEC_FEEDBACK;

    // ===== general.toml =====
    public static ModConfigSpec.BooleanValue REMOVE_ON_DEATH;
    public static ModConfigSpec.BooleanValue LIGHTNING_ON_DEATH;
    public static ModConfigSpec.IntValue STANDARD_DURATION_SECONDS;
    public static ModConfigSpec.DoubleValue STANDARD_REWARD_VALUE;
    public static ModConfigSpec.DoubleValue STANDARD_PUNISH_VALUE;
    public static ModConfigSpec.ConfigValue<String> SKULL_SYMBOL;
    public static ModConfigSpec.ConfigValue<String> SKULL_COLOR;
    public static ModConfigSpec.IntValue TITLE_STAY_TICKS;
    public static ModConfigSpec.IntValue TITLE_FADE_IN_TICKS;
    public static ModConfigSpec.IntValue TITLE_FADE_OUT_TICKS;
    public static ModConfigSpec.DoubleValue VHS_KHS;
    public static ModConfigSpec.DoubleValue VHS_KHNS;
    public static ModConfigSpec.DoubleValue VHS_NK;
    public static ModConfigSpec.DoubleValue VHNS_KHS;
    public static ModConfigSpec.DoubleValue VHNS_KHNS;
    public static ModConfigSpec.DoubleValue VHNS_NK;

    // ===== economy.toml =====
    public static ModConfigSpec.DoubleValue STARTING_BALANCE;
    public static ModConfigSpec.ConfigValue<String> CURRENCY_SYMBOL;
    public static ModConfigSpec.ConfigValue<String> CURRENCY_NAME;
    public static ModConfigSpec.BooleanValue USE_ITEM_CURRENCY;
    public static ModConfigSpec.BooleanValue CURRENCY_BANKNOTE_MODE;
    public static ModConfigSpec.ConfigValue<String> CURRENCY_ITEM_ID;
    public static ModConfigSpec.DoubleValue CURRENCY_ITEM_VALUE;
    public static ModConfigSpec.ConfigValue<String> CURRENCY_ITEM_NAME;
    // Shop pricing knobs (used by /shop create and ChestShop transactions)
    public static ModConfigSpec.DoubleValue SHOP_CREATION_COST;
    public static ModConfigSpec.DoubleValue SHOP_TAX_PERCENT;
    public static ModConfigSpec.ConfigValue<String> SHOP_TAX_SINK;
    // Activity reward — auto-pays players who stay online.
    public static ModConfigSpec.BooleanValue ACTIVITY_ENABLED;
    public static ModConfigSpec.DoubleValue ACTIVITY_INTERVAL_MINUTES;
    public static ModConfigSpec.DoubleValue ACTIVITY_REWARD_AMOUNT;
    public static ModConfigSpec.ConfigValue<String> ACTIVITY_MESSAGE;
    public static ModConfigSpec.DoubleValue ACTIVITY_DAILY_CAP;
    public static ModConfigSpec.ConfigValue<String> ACTIVITY_CAP_MESSAGE;
    // Combat economy — bounties for PvP kills, penalties on death.
    public static ModConfigSpec.DoubleValue COMBAT_KILL_REWARD;
    public static ModConfigSpec.DoubleValue COMBAT_DEATH_PENALTY;
    public static ModConfigSpec.DoubleValue COMBAT_DEATH_PENALTY_PERCENT;
    public static ModConfigSpec.BooleanValue COMBAT_PVP_ONLY_PENALTY;

    // ===== tab.toml =====
    public static ModConfigSpec.BooleanValue TAB_ENABLED;
    public static ModConfigSpec.IntValue TAB_REFRESH_TICKS;
    public static ModConfigSpec.ConfigValue<List<? extends String>> TAB_HEADER_LINES;
    public static ModConfigSpec.ConfigValue<List<? extends String>> TAB_FOOTER_LINES;
    public static ModConfigSpec.ConfigValue<String> TAB_HEADER_COLOR;
    public static ModConfigSpec.ConfigValue<String> TAB_FOOTER_COLOR;
    public static ModConfigSpec.BooleanValue TAB_HEADER_BOLD;
    public static ModConfigSpec.BooleanValue TAB_FOOTER_BOLD;
    public static ModConfigSpec.ConfigValue<String> TAB_PLAYER_FORMAT;
    public static ModConfigSpec.ConfigValue<String> TAB_PLAYER_COLOR;
    public static ModConfigSpec.BooleanValue TAB_CUSTOM_SLOTS_ENABLED;
    public static ModConfigSpec.ConfigValue<List<? extends String>> TAB_CUSTOM_SLOTS;
    // 3-column server-info layout (matches the popular TAB plugin style).
    // When TAB_COLUMNS_ENABLED is true, TabManager fills the tab grid with
    // 3 columns of headers + URLs + info rows, instead of using TAB_CUSTOM_SLOTS.
    public static ModConfigSpec.BooleanValue TAB_COLUMNS_ENABLED;
    public static ModConfigSpec.ConfigValue<List<? extends String>> TAB_COLUMN_HEADERS;
    public static ModConfigSpec.ConfigValue<List<? extends String>> TAB_COLUMN_URLS;
    public static ModConfigSpec.ConfigValue<List<? extends String>> TAB_INFO_ROWS;
    // Leaderboard columns shown inside the multi-column tab layout. When
    // enabled, column 2 = top deaths, column 3 = top money (rightmost).
    public static ModConfigSpec.BooleanValue TAB_LEADERBOARDS_ENABLED;
    public static ModConfigSpec.IntValue TAB_LEADERBOARD_SIZE;
    public static ModConfigSpec.IntValue TAB_LB_MONEY_COLUMNS;
    public static ModConfigSpec.ConfigValue<String> TAB_LB_MONEY_HEADER;
    public static ModConfigSpec.ConfigValue<String> TAB_LB_DEATHS_HEADER;
    public static ModConfigSpec.ConfigValue<String> TAB_LB_MONEY_FORMAT;
    public static ModConfigSpec.ConfigValue<String> TAB_LB_DEATHS_FORMAT;
    public static ModConfigSpec.IntValue TAB_ANIMATION_INTERVAL_TICKS;

    // ===== signs.toml =====
    public static ModConfigSpec.BooleanValue PAYSIGN_ENABLED;
    public static ModConfigSpec.ConfigValue<String> PAYSIGN_HEADER;
    public static ModConfigSpec.ConfigValue<String> PAYSIGN_HEADER_COLOR;
    public static ModConfigSpec.BooleanValue PAYSIGN_REDSTONE_ENABLED;
    public static ModConfigSpec.IntValue PAYSIGN_REDSTONE_TICKS;
    public static ModConfigSpec.ConfigValue<String> PAYSIGN_REDSTONE_OFFSET;
    public static ModConfigSpec.BooleanValue PAYSIGN_PRESS_ANIMATION_ENABLED;
    public static ModConfigSpec.IntValue PAYSIGN_PRESS_ANIMATION_TICKS;
    public static ModConfigSpec.BooleanValue CHESTSHOP_ENABLED;
    public static ModConfigSpec.ConfigValue<String> CHESTSHOP_HEADER;
    public static ModConfigSpec.ConfigValue<String> CHESTSHOP_HEADER_COLOR;
    public static ModConfigSpec.ConfigValue<String> CHESTSHOP_HOLOGRAM_BUY_COLOR;
    public static ModConfigSpec.ConfigValue<String> CHESTSHOP_HOLOGRAM_SELL_COLOR;
    public static ModConfigSpec.ConfigValue<String> CHESTSHOP_HOLOGRAM_PRICE_COLOR;
    public static ModConfigSpec.ConfigValue<String> CHESTSHOP_HOLOGRAM_SEPARATOR_COLOR;
    public static ModConfigSpec.BooleanValue CHESTSHOP_FLOAT_ITEM;
    public static ModConfigSpec.DoubleValue CHESTSHOP_FLOAT_HEIGHT;
    public static ModConfigSpec.BooleanValue CHESTSHOP_PROTECT_CHEST;
    public static ModConfigSpec.BooleanValue CHESTSHOP_SHOW_OWNER_HOLOGRAM;
    public static ModConfigSpec.BooleanValue CHESTSHOP_SHOW_PRICE_HOLOGRAM;
    public static ModConfigSpec.BooleanValue CHESTSHOP_SHOW_ITEMNAME_HOLOGRAM;
    public static ModConfigSpec.BooleanValue CHESTSHOP_ANIMATIONS_ENABLED;
    public static ModConfigSpec.DoubleValue CHESTSHOP_ITEM_ROT_RAD_PER_SEC;
    public static ModConfigSpec.DoubleValue CHESTSHOP_FLOAT_ITEM_BLOCK_SCALE;
    public static ModConfigSpec.DoubleValue CHESTSHOP_FLOAT_ITEM_SCALE;

    // ===== lives.toml =====
    public static ModConfigSpec.IntValue LIVES_STARTING;
    public static ModConfigSpec.IntValue LIVES_MAX;
    public static ModConfigSpec.IntValue LIVES_BAN_DURATION_HOURS;
    public static ModConfigSpec.IntValue LIVES_RESTORED_AFTER_BAN;
    public static ModConfigSpec.BooleanValue LIVES_LOSE_ON_NON_PVP;
    public static ModConfigSpec.IntValue LIVES_BOTTLE_GAIN;
    public static ModConfigSpec.ConfigValue<String> LIVES_BOTTLE_NAME;
    public static ModConfigSpec.ConfigValue<String> LIVES_BOTTLE_COLOR;
    public static ModConfigSpec.BooleanValue LIVES_HEARTS_IN_NAMETAG;

    // ===== messages.toml =====
    public static ModConfigSpec.BooleanValue BROADCAST_ON_GAIN;
    public static ModConfigSpec.BooleanValue BROADCAST_ON_LOSE;
    public static ModConfigSpec.ConfigValue<String> MSG_SKULL_GAINED;
    public static ModConfigSpec.ConfigValue<String> MSG_SKULL_REMOVED;
    public static ModConfigSpec.ConfigValue<String> MSG_SKULL_REWARD;
    public static ModConfigSpec.ConfigValue<String> MSG_KILLED_INNOCENT;
    public static ModConfigSpec.ConfigValue<String> MSG_BROADCAST_GAIN;
    public static ModConfigSpec.ConfigValue<String> MSG_BROADCAST_LOSE;

    // ===== feedback.toml =====
    public static ModConfigSpec.BooleanValue FEEDBACK_ENABLED;
    public static ModConfigSpec.DoubleValue  FEEDBACK_NEARBY_RADIUS;
    // shop buy
    public static ModConfigSpec.BooleanValue FEEDBACK_SHOP_BUY_ENABLED;
    public static ModConfigSpec.DoubleValue  FEEDBACK_SHOP_BUY_VOLUME;
    public static ModConfigSpec.IntValue     FEEDBACK_SHOP_BUY_PARTICLES;
    // shop sell
    public static ModConfigSpec.BooleanValue FEEDBACK_SHOP_SELL_ENABLED;
    public static ModConfigSpec.DoubleValue  FEEDBACK_SHOP_SELL_VOLUME;
    public static ModConfigSpec.IntValue     FEEDBACK_SHOP_SELL_PARTICLES;
    // failed transaction
    public static ModConfigSpec.BooleanValue FEEDBACK_SHOP_FAIL_ENABLED;
    public static ModConfigSpec.DoubleValue  FEEDBACK_SHOP_FAIL_VOLUME;
    // skull given to a player
    public static ModConfigSpec.BooleanValue FEEDBACK_SKULL_GIVEN_ENABLED;
    public static ModConfigSpec.DoubleValue  FEEDBACK_SKULL_GIVEN_VOLUME;
    public static ModConfigSpec.IntValue     FEEDBACK_SKULL_GIVEN_PARTICLES;
    // skull cleared / killer reward
    public static ModConfigSpec.BooleanValue FEEDBACK_SKULL_CLEARED_ENABLED;
    public static ModConfigSpec.DoubleValue  FEEDBACK_SKULL_CLEARED_VOLUME;
    public static ModConfigSpec.IntValue     FEEDBACK_SKULL_CLEARED_PARTICLES;
    // failed transaction (extended)
    public static ModConfigSpec.IntValue     FEEDBACK_SHOP_FAIL_SMOKE_PARTICLES;
    // shop creation
    public static ModConfigSpec.BooleanValue FEEDBACK_SHOP_CREATE_ENABLED;
    public static ModConfigSpec.DoubleValue  FEEDBACK_SHOP_CREATE_VOLUME;
    public static ModConfigSpec.IntValue     FEEDBACK_SHOP_CREATE_PARTICLES;
    // shop removal
    public static ModConfigSpec.BooleanValue FEEDBACK_SHOP_REMOVE_ENABLED;
    public static ModConfigSpec.DoubleValue  FEEDBACK_SHOP_REMOVE_VOLUME;
    public static ModConfigSpec.IntValue     FEEDBACK_SHOP_REMOVE_PARTICLES;
    // stock transitions (out-of-stock / restocked owner notifications)
    public static ModConfigSpec.BooleanValue FEEDBACK_SHOP_OOS_ENABLED;
    public static ModConfigSpec.DoubleValue  FEEDBACK_SHOP_OOS_VOLUME;
    public static ModConfigSpec.BooleanValue FEEDBACK_SHOP_RESTOCK_ENABLED;
    public static ModConfigSpec.DoubleValue  FEEDBACK_SHOP_RESTOCK_VOLUME;
    // buy / sell secondary coin-burst enhancements
    public static ModConfigSpec.DoubleValue  FEEDBACK_SHOP_BUY_SECONDARY_VOLUME;
    public static ModConfigSpec.IntValue     FEEDBACK_SHOP_BUY_COIN_PARTICLES;
    public static ModConfigSpec.IntValue     FEEDBACK_SHOP_SELL_COIN_PARTICLES;
    // ambient shop shimmer (opt-in, off by default)
    public static ModConfigSpec.BooleanValue FEEDBACK_SHOP_AMBIENT_ENABLED;
    public static ModConfigSpec.IntValue     FEEDBACK_SHOP_AMBIENT_PERIOD_TICKS;
    public static ModConfigSpec.IntValue     FEEDBACK_SHOP_AMBIENT_PARTICLES;
    // lightning tail sound (only fires when lightningOnDeath is also on)
    public static ModConfigSpec.BooleanValue FEEDBACK_LIGHTNING_ENABLED;
    public static ModConfigSpec.DoubleValue  FEEDBACK_LIGHTNING_VOLUME;

    static {
        SPEC_GENERAL  = buildGeneral();
        SPEC_ECONOMY  = buildEconomy();
        SPEC_TAB      = buildTab();
        SPEC_SIGNS    = buildSigns();
        SPEC_MESSAGES = buildMessages();
        SPEC_LIVES    = buildLives();
        SPEC_FEEDBACK = buildFeedback();
    }

    // ============================================================
    // general.toml — skull death rules, expiry, lightning, titles
    // ============================================================
    private static ModConfigSpec buildGeneral() {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();

        b.comment(
                "================================================================",
                " SKULLMOD :: GENERAL                                            ",
                "================================================================",
                " Controls when/how player skulls drop, the expiry timer, the   ",
                " optional lightning visual on death, and the on-screen title.  ",
                " Tip: run /skull help in-game to see every command grouped.    ",
                " Tip: run /skull features to see what's enabled/disabled.      ",
                "================================================================"
        ).push("death");
        REMOVE_ON_DEATH = b
                .comment(" Remove the skull from a player whenever they die (any cause).",
                        " false = only PvP kills can remove the skull.")
                .define("removeOnDeath", true);
        LIGHTNING_ON_DEATH = b
                .comment("",
                        " >>> COSMETIC LIGHTNING ON DEATH <<<",
                        " Spawns a visual-only lightning bolt at the death location.",
                        " No damage, no fire, no block damage, no entity conversion.",
                        " (Default: false. Set to true to enable.)")
                .define("lightningOnDeath", false);
        b.pop();

        b.comment(" Visual marker shown next to skull-bearers in the tab list.").push("marker");
        SKULL_SYMBOL = b.define("skullSymbol", "\u2620");
        SKULL_COLOR = b
                .comment(" Chat color name (white, red, dark_red, gold, ...).")
                .define("skullColor", "red");
        b.pop();

        b.comment(" Skull lifetime, rewards, and punishments.").push("standard");
        STANDARD_DURATION_SECONDS = b
                .comment(" Seconds before a skull auto-expires.",
                        " 0 = never expire. Default: 259200 (3 days).")
                .defineInRange("durationSeconds", 259200, 0, Integer.MAX_VALUE);
        STANDARD_REWARD_VALUE = b
                .comment(" Money awarded to a player who kills a skull-bearer.")
                .defineInRange("rewardValue", 100.0, 0.0, Double.MAX_VALUE);
        STANDARD_PUNISH_VALUE = b
                .comment(" Money deducted from a player when they receive a new skull.")
                .defineInRange("punishValue", 50.0, 0.0, Double.MAX_VALUE);
        b.pop();

        b.comment(" On-screen TITLE shown when a player gets a new skull.").push("title");
        TITLE_STAY_TICKS = b.defineInRange("stayTicks", 60, 0, 1200);
        TITLE_FADE_IN_TICKS = b.defineInRange("fadeInTicks", 10, 0, 200);
        TITLE_FADE_OUT_TICKS = b.defineInRange("fadeOutTicks", 20, 0, 200);
        b.pop();

        b.comment(" Probability (0.0-1.0) that a kill triggers a skull change.",
                  " VHS  = victim has skull, VHNS = victim has no skull,",
                  " KHS  = killer has skull, KHNS = killer has no skull,",
                  " NK   = no killer (fall, mob, void, ...)")
                .push("dropChances");
        VHS_KHS   = b.defineInRange("victimHasSkull_killerHasSkull", 1.0, 0.0, 1.0);
        VHS_KHNS  = b.defineInRange("victimHasSkull_killerHasNoSkull", 1.0, 0.0, 1.0);
        VHS_NK    = b.defineInRange("victimHasSkull_noKiller", 1.0, 0.0, 1.0);
        VHNS_KHS  = b.defineInRange("victimHasNoSkull_killerHasSkull", 0.1, 0.0, 1.0);
        VHNS_KHNS = b.defineInRange("victimHasNoSkull_killerHasNoSkull", 0.1, 0.0, 1.0);
        VHNS_NK   = b.defineInRange("victimHasNoSkull_noKiller", 0.1, 0.0, 1.0);
        b.pop();

        return b.build();
    }

    // ============================================================
    // economy.toml — money + optional physical-item currency
    // ============================================================
    private static ModConfigSpec buildEconomy() {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();

        b.comment(
                "================================================================",
                " SKULLMOD :: ECONOMY                                            ",
                "================================================================",
                " Built-in NBT-backed economy. No Vault required.               ",
                " Commands: /balance  /pay <player> <amount>                    ",
                "           /eco add|remove|set <player> <amount>  (op)         ",
                "================================================================"
        ).push("economy");
        STARTING_BALANCE = b
                .comment(" Initial balance given to a new player on first join.")
                .defineInRange("startingBalance", 100.0, 0.0, Double.MAX_VALUE);
        CURRENCY_SYMBOL = b
                .comment(" Short symbol shown after amounts (e.g. \"$\", \"\u00a4\", \"g\").")
                .define("currencySymbol", "$");
        CURRENCY_NAME = b
                .comment(" Long human-readable name (used in some messages).")
                .define("currencyName", "coins");
        b.pop();

        b.comment(
                "================================================================",
                " ITEM CURRENCY                                                  ",
                "================================================================",
                " If enabled, players may convert balance to/from a physical    ",
                " currency item using:                                           ",
                "   /withdraw <amount>      (balance -> items)                   ",
                "   /deposit <amount|all>   (items -> balance)                   ",
                "================================================================"
        ).push("itemCurrency");
        USE_ITEM_CURRENCY = b
                .comment(" Master switch for /withdraw and /deposit.")
                .define("enabled", true);
        CURRENCY_BANKNOTE_MODE = b
                .comment(" When true, /withdraw <amount> produces ONE value-encoded banknote",
                        " (enchanted paper carrying the exact dollar amount in its data).",
                        " Players deposit it by right-clicking with it in hand.",
                        " When false, the old multi-item model is used (N items × valuePerItem).",
                        " Default: true")
                .define("banknoteMode", true);
        CURRENCY_ITEM_ID = b
                .comment(" Registry id of the physical currency item.",
                        " In banknote mode this is always the base of the banknote (default: paper).",
                        " Examples: minecraft:paper, minecraft:emerald, minecraft:gold_nugget")
                .define("itemId", "minecraft:paper");
        CURRENCY_ITEM_VALUE = b
                .comment(" (banknoteMode = false only) How many currency units one item is worth.")
                .defineInRange("valuePerItem", 1.0, 0.0001, 1_000_000.0);
        CURRENCY_ITEM_NAME = b
                .comment(" Display name shown on the item. Use & color codes.",
                        " In banknote mode the amount is appended automatically (e.g. &f&lBanknote → \"Banknote $50\").",
                        " Default: \"&f&l$\"")
                .define("displayName", "&f&l$");
        b.pop();

        b.comment(
                "================================================================",
                " CHEST SHOPS — pricing & tax                                    ",
                "================================================================",
                " These knobs apply to shops created with /shop create or       ",
                " /shop admin create. See signs.toml for the cosmetic side      ",
                " (hologram, sign protection, sign header).                     ",
                "================================================================"
        ).push("shops");
        SHOP_CREATION_COST = b
                .comment(" Money charged when a player runs /shop create.",
                        " Set to 0 to make creating shops free.",
                        " Default: 0.0    Example: 100.0")
                .defineInRange("creationCost", 0.0, 0.0, Double.MAX_VALUE);
        SHOP_TAX_PERCENT = b
                .comment(" Tax rate (percent) taken off every shop transaction.",
                        " For example, 5.0 means a buyer pays 100, the seller gets 95.",
                        " Set to 0 to disable taxes.",
                        " Default: 0.0    Allowed: 0.0 - 100.0")
                .defineInRange("taxPercent", 0.0, 0.0, 100.0);
        SHOP_TAX_SINK = b
                .comment(" Where shop-transaction tax money goes.",
                        "   burn = removed from the economy (deflationary sink, default).",
                        "   none = no tax is taken; the buyer keeps it / seller earns full price.",
                        " Default: \"burn\"    Allowed: burn, none",
                        " Example: shopTaxSink = \"burn\"")
                .define("shopTaxSink", "burn",
                        v -> v instanceof String s
                                && (s.equalsIgnoreCase("burn") || s.equalsIgnoreCase("none")));
        b.pop();

        b.comment(
                "================================================================",
                " ACTIVITY REWARD                                                ",
                "================================================================",
                " Auto-pays players for time spent online. Only counts the time ",
                " a player is actually logged in (per-session timer).            ",
                " Disable to remove all auto-payouts.                            ",
                "================================================================"
        ).push("activity");
        ACTIVITY_ENABLED = b
                .comment(" Master switch.",
                        " Default: true")
                .define("enabled", true);
        ACTIVITY_INTERVAL_MINUTES = b
                .comment(" Minutes between automatic activity payouts.",
                        " Default: 30.0    Allowed: 0.5 - 1440.0")
                .defineInRange("intervalMinutes", 30.0, 0.5, 1440.0);
        ACTIVITY_REWARD_AMOUNT = b
                .comment(" Money paid out per interval.",
                        " Default: 10.0    Example: 25.0")
                .defineInRange("rewardAmount", 10.0, 0.0, Double.MAX_VALUE);
        ACTIVITY_MESSAGE = b
                .comment(" Message sent to the player on each payout. Placeholders:",
                        "   {amount}   reward amount",
                        "   {symbol}   currency symbol",
                        "   {minutes}  interval in minutes",
                        "   {balance}  new balance after payout",
                        " Use & color codes. Empty string = no message.",
                        " Default: \"&aActivity reward: &e+{amount}{symbol}&7 (after {minutes} min online)\"")
                .define("message",
                        "&aActivity reward: &e+{amount}{symbol}&7 (after {minutes} min online)");
        ACTIVITY_DAILY_CAP = b
                .comment(" Maximum activity earnings allowed per real-world calendar day (UTC).",
                        " Set to 0 to disable the cap entirely.",
                        " Default: 0.0    Example: 50.0")
                .defineInRange("dailyCap", 0.0, 0.0, Double.MAX_VALUE);
        ACTIVITY_CAP_MESSAGE = b
                .comment(" Message sent once when a player reaches the daily activity cap.",
                        " Placeholders: {cap} {symbol} {balance}",
                        " Use & color codes. Empty string = no message.",
                        " Default: \"&eYou've reached today's activity limit of {cap}{symbol}. See you tomorrow!\"")
                .define("capMessage",
                        "&eYou've reached today's activity limit of {cap}{symbol}. See you tomorrow!");
        b.pop();

        b.comment(
                "================================================================",
                " COMBAT ECONOMY                                                 ",
                "================================================================",
                " Bounties for PvP kills and money penalty on death. Inspired   ",
                " by hardcore PvP servers (e.g. Kwadratowa Masakra-style).      ",
                " Set everything to 0 to disable.                                ",
                "                                                                ",
                " Note: this is independent from the skull-bearer reward in     ",
                " general.toml [standard], which only triggers when the victim  ",
                " is wearing a skull. The kill reward here triggers on EVERY    ",
                " PvP kill.                                                      ",
                "================================================================"
        ).push("combat");
        COMBAT_KILL_REWARD = b
                .comment(" Flat money awarded to the killer on every PvP kill.",
                        " Default: 0.0    Example: 50.0")
                .defineInRange("killReward", 0.0, 0.0, Double.MAX_VALUE);
        COMBAT_DEATH_PENALTY = b
                .comment(" Flat money taken from the victim on death.",
                        " Default: 0.0    Example: 25.0")
                .defineInRange("deathPenalty", 0.0, 0.0, Double.MAX_VALUE);
        COMBAT_DEATH_PENALTY_PERCENT = b
                .comment(" Percent of the victim's balance taken on death (in addition",
                        " to the flat penalty).",
                        " Default: 0.0    Allowed: 0.0 - 100.0    Example: 5.0")
                .defineInRange("deathPenaltyPercent", 0.0, 0.0, 100.0);
        COMBAT_PVP_ONLY_PENALTY = b
                .comment(" If true, the death penalty only applies to PvP deaths.",
                        " If false, ANY death (mob, fall, void, ...) triggers it.",
                        " Default: true")
                .define("pvpOnlyPenalty", true);
        b.pop();

        return b.build();
    }

    // ============================================================
    // tab.toml — header, footer, custom side slots, name format
    // ============================================================
    private static ModConfigSpec buildTab() {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();

        b.comment(
                "================================================================",
                " SKULLMOD :: TAB LIST                                           ",
                "================================================================",
                " Big customizable tab list.                                     ",
                "                                                                ",
                " Placeholders (work everywhere):                                ",
                "   {player}    this player's name                               ",
                "   {online}    number of players online                         ",
                "   {max}       max player slots                                 ",
                "   {balance}   this player's money                              ",
                "   {symbol}    currency symbol from economy.toml                ",
                "   {currency}  currency long name                               ",
                "   {tps}       server TPS (1.0 - 20.0)                          ",
                "   {motd}      server MOTD                                      ",
                "   {kills}     this player's PvP kills                          ",
                "   {deaths}    this player's deaths                             ",
                "   {kdr}       kill/death ratio                                 ",
                "   {world}     dimension name (e.g. overworld)                  ",
                "   {time}      real-world server time HH:MM:SS                  ",
                "   {rank}      \"OP\" or \"player\"                               ",
                "   {ping}      this viewer's ping in ms                         ",
                "   {playtime}  this viewer's total playtime (e.g. \"3h 12m\")     ",
                "   {date}      server date YYYY-MM-DD                           ",
                "   {day}       day of week (Mon, Tue, ...)                      ",
                "   {balance_formatted}  balance with thousands separators       ",
                "   {server_mspt}        avg ms per tick (1 decimal)             ",
                "   {top1_money_name}    name of the richest online player       ",
                "   {top1_money_amount}  their balance                           ",
                "   {top1_deaths_name}   name of the all-time deaths leader      ",
                "   {top1_deaths_count}  their death count                       ",
                "                                                                ",
                " Animations — cycle through frames automatically:                ",
                "   <a:frame1|frame2|frame3>                                     ",
                "   e.g. \"<a:&aWelcome|&eWelcome|&6Welcome>, &f{player}!\"        ",
                "   Frame cadence = animationIntervalTicks (below).              ",
                "                                                                ",
                " Conditional placeholders — show different text per situation:  ",
                "   <if:CONDITION?THEN|ELSE>                                     ",
                "   Conditions: op, notop, world=overworld, world=the_nether,    ",
                "               bal>N, bal<N, kills>N, deaths>N, lives>N,        ",
                "               online>N, perm>=N                                ",
                "   Examples:                                                    ",
                "     <if:op?&c[OP] |>{player}                                   ",
                "     <if:world=the_nether?&4Hellscape|&aOverworld>              ",
                "     <if:bal>1000?&6Rich!|&7Poor>                               ",
                "                                                                ",
                " Color codes: &0..&f (colors), &k &l &m &n &o (effects),        ",
                "              &r reset.  Use \\n for line breaks inside a line. ",
                "                                                                ",
                " Hot-reload: edit any config/skullmod/*.toml — NeoForge picks   ",
                " up changes automatically. Run /skull tabreload to force every  ",
                " online player's tab to redraw immediately with the new values. ",
                "================================================================"
        ).push("tab");
        TAB_ENABLED = b.define("enabled", true);
        TAB_REFRESH_TICKS = b
                .comment(" Refresh cadence in server ticks (20 = 1 second).")
                .defineInRange("refreshTicks", 40, 5, 6000);
        TAB_HEADER_LINES = b
                .comment(" Lines shown ABOVE the player list (one entry per line).")
                .defineList("headerLines",
                        List.of(
                                "&6&l\u2620 SKULL SERVER \u2620",
                                "&7Welcome, &f{player}&7!",
                                "&7Online: &a{online}"
                        ),
                        () -> "",
                        o -> o instanceof String);
        TAB_FOOTER_LINES = b
                .comment(" Lines shown BELOW the player list.",
                        " Default is a single 'Your balance' line — matches the dense",
                        " Kwadratowa-style PvP server tab the look is modelled after.")
                .defineList("footerLines",
                        List.of(
                                "&f{hearts}",
                                "&7Balance: &a{symbol}{balance}  &7Kills: &e{kills}  &7Deaths: &c{deaths}  &7K/D: &f{kdr}"
                        ),
                        () -> "",
                        o -> o instanceof String);
        TAB_HEADER_COLOR = b
                .comment(" Default color for header lines that don't specify a & code.")
                .define("headerColor", "gold");
        TAB_FOOTER_COLOR = b.define("footerColor", "gray");
        TAB_HEADER_BOLD = b.define("headerBold", true);
        TAB_FOOTER_BOLD = b.define("footerBold", false);
        TAB_PLAYER_FORMAT = b
                .comment(" Format applied to each player name in the tab list.",
                        " {player} is the name. Other placeholders also work.")
                .define("playerFormat", "&f{player}");
        TAB_PLAYER_COLOR = b.define("playerColor", "white");
        b.pop();

        b.comment(
                " Custom side slots — extra fake entries shown in the tab list",
                " alongside real players. Useful for showing server info like",
                " website, store, teamspeak, or per-player stats.",
                "",
                " Each entry is one slot. Empty string = blank divider.",
                " Example pairs (same group on consecutive lines render side by",
                " side as a small column on most clients):"
        ).push("customSlots");
        TAB_CUSTOM_SLOTS_ENABLED = b
                .comment(" Master switch for the custom side slots.")
                .define("enabled", false);
        TAB_CUSTOM_SLOTS = b
                .comment(" The list of slot lines. Up to 60 entries.",
                        " (Only used when tab.columns.enabled = false.)")
                .defineList("slots",
                        List.of(
                                "&bWebsite:",
                                "&fmyserver.net",
                                "",
                                "&bStore:",
                                "&fshop.myserver.net",
                                "",
                                "&bName:",
                                "&f{player}",
                                "",
                                "&bRank:",
                                "&f{rank}",
                                "",
                                "&bWorld:",
                                "&f{world}",
                                "",
                                "&bTime:",
                                "&f[{time}]",
                                "",
                                "&bKills/Deaths:",
                                "&f{kills} / {deaths}"
                        ),
                        () -> "",
                        o -> o instanceof String);
        b.pop();

        b.comment(
                "================================================================",
                " 3-COLUMN SERVER-INFO LAYOUT  (RECOMMENDED)                     ",
                "================================================================",
                " When enabled, the tab list looks like the popular TAB plugin:  ",
                " three columns at the top, each with a colored header and a   ",
                " URL underneath, then a stack of labelled info rows in        ",
                " column 1. Real player names go in the rightmost column.      ",
                "                                                                ",
                " Layout:                                                        ",
                "   col 1            col 2          col 3        col 4 (real)   ",
                "   Website:         TeamSpeak:     Store:                       ",
                "   myserver.net     ts.myser..     shop.myser..                 ",
                "   (blank)          (blank)        (blank)                      ",
                "   Name:                                                        ",
                "   {player}                                                     ",
                "   Rank: {rank}                                                 ",
                "   World: {world}                                               ",
                "   Time: {time}                                                 ",
                "   Kills: {kills}                                               ",
                "   Deaths: {deaths}                                             ",
                "   K/D: {kdr}                                                   ",
                "                                                                ",
                " Disable tab.customSlots.enabled when using this.              ",
                "================================================================"
        ).push("columns");
        TAB_COLUMNS_ENABLED = b
                .comment(" Master switch. true = use this layout instead of customSlots.")
                .define("enabled", true);
        TAB_COLUMN_HEADERS = b
                .comment(" One header per column (max 3). Use & color codes.",
                        " Default: Website / TeamSpeak / Store")
                .defineList("columnHeaders",
                        List.of("&b&lWebsite:", "&b&lTeamSpeak:", "&b&lStore:"),
                        () -> "",
                        o -> o instanceof String);
        TAB_COLUMN_URLS = b
                .comment(" One URL per column, shown right under each header.",
                        " Must match columnHeaders length.")
                .defineList("columnUrls",
                        List.of("&fmyserver.net", "&fts.myserver.net", "&fshop.myserver.net"),
                        () -> "",
                        o -> o instanceof String);
        TAB_INFO_ROWS = b
                .comment(" Info rows shown under the column headers, in column 1.",
                        " Each entry is a single line; placeholders work.",
                        " Use \"\" for a blank divider line.",
                        " Tip: keep this list short (up to ~14 rows) so it fits.")
                .defineList("infoRows",
                        List.of(
                                "&b&lName:",
                                "&f{player}",
                                "",
                                "&b&lRank: &f{rank}",
                                "&b&lWorld: &f{world}",
                                "&b&lTime: &f[{time}]",
                                "",
                                "&b&lKills: &f{kills}",
                                "&b&lDeaths: &f{deaths}",
                                "&b&lK/D: &f{kdr}",
                                "",
                                "&b&lBalance: &e{balance} {symbol}"
                        ),
                        () -> "",
                        o -> o instanceof String);
        b.pop();

        b.comment(
                "================================================================",
                " LEADERBOARD COLUMNS  (server-wide top players)                 ",
                "================================================================",
                " When enabled, the multi-column tab list rearranges to:        ",
                "   col 1 = info rows (Name/Rank/World/Time/...)                 ",
                "   col 2 = TOP DEATHS leaderboard (descending)                  ",
                "   col 3 = TOP MONEY leaderboard (descending)                   ",
                " Both leaderboards include OFFLINE players and refresh on the  ",
                " same cadence as the rest of the tab list (tab.refreshTicks).  ",
                "                                                                ",
                " Line format placeholders:                                     ",
                "   {rank}     position in the list (1, 2, 3, ...)               ",
                "   {name}     player username (cached on join, works offline)   ",
                "   {balance}  formatted balance (top-money column only)         ",
                "   {kills}    kill count (any column)                           ",
                "   {deaths}   death count (top-deaths column only)              ",
                "   {symbol}   currency symbol                                   ",
                "================================================================"
        ).push("leaderboards");
        TAB_LEADERBOARDS_ENABLED = b
                .comment(" Master switch.",
                        " Default: true")
                .define("enabled", true);
        TAB_LEADERBOARD_SIZE = b
                .comment(" How many entries to show in each leaderboard.",
                        " The ONLINE-PLAYERS list flows across the LEFT money columns",
                        " (default 3 columns x ~18 = up to 57 names). The TOP DEATHS",
                        " list lives in the RIGHTMOST column (up to 18).",
                        " Default: 57    Allowed: 1 - 60")
                .defineInRange("topN", 57, 1, 60);
        TAB_LB_MONEY_COLUMNS = b
                .comment(" How many of the 4 tab columns are devoted to the online-players",
                        " list (sorted by money balance, descending). The remaining",
                        " columns are used for the TOP DEATHS list.",
                        " Examples:  3 = three money columns + one deaths column (default).",
                        "            2 = two money columns + two deaths columns.",
                        " Default: 3    Allowed: 1 - 3")
                .defineInRange("moneyColumns", 3, 1, 3);
        TAB_LB_MONEY_HEADER = b
                .comment(" Header for the online-players money columns (left side).",
                        " {online}/{max} placeholders work here.",
                        " Default mimics the Kwadratowa look: 'Players 6/43' in green.")
                .define("moneyHeader", "&a&lPlayers &f{online}&7/&f{max}");
        TAB_LB_DEATHS_HEADER = b
                .comment(" Header for the top-deaths column (rightmost).",
                        " Top deaths is ALL-TIME and includes offline players.")
                .define("deathsHeader", "&c&lDeaths");
        TAB_LB_MONEY_FORMAT = b
                .comment(" Per-row format for the online-players money columns.",
                        " Sorted by current balance, descending. Includes offline-style",
                        " '$1560 PlayerName' (no rank number).",
                        " Placeholders: {rank} {name} {balance} {symbol} {skull}",
                        " {skull} expands to the colored skull symbol when the player is",
                        " marked, or empty otherwise. If you OMIT {skull} and the player",
                        " has a skull, it's automatically appended after {name} so the",
                        " skull shows in the tab without any config change.",
                        " Default: \"&a{symbol}{balance} &f{name}\"")
                .define("moneyFormat", "&a{symbol}{balance} &f{name}");
        TAB_LB_DEATHS_FORMAT = b
                .comment(" Per-row format for the top-deaths column.",
                        " All-time deaths regardless of online status.",
                        " Placeholders: {rank} {name} {deaths} {kills} {skull}",
                        " {skull} behaviour matches moneyFormat (auto-appended if omitted).",
                        " Default: \"&c{deaths} &f{name}\"")
                .define("deathsFormat", "&c{deaths} &f{name}");

        TAB_ANIMATION_INTERVAL_TICKS = b
                .comment(" How many server ticks each <a:frame1|frame2|...> frame stays on",
                        " screen before advancing to the next. 20 = 1 second per frame.",
                        " Lower values = faster animation; minimum 5 to avoid flicker.",
                        " Frames advance once per tab refresh, so the effective speed is",
                        " max(refreshTicks, animationIntervalTicks).")
                .defineInRange("animationIntervalTicks", 20, 5, 6000);
        b.pop();

        return b.build();
    }

    // ============================================================
    // signs.toml — PaySigns and ChestShops
    // ============================================================
    private static ModConfigSpec buildSigns() {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();

        b.comment(
                "================================================================",
                " SKULLMOD :: SIGNS                                              ",
                "================================================================",
                " PAYSIGN — pays the sign owner when right-clicked.              ",
                "   Place a sign:                                                ",
                "     line 1: [Pay]                                              ",
                "     line 2: <amount>                                           ",
                "   Right-clicker pays the placer. The sign briefly emits a     ",
                "   redstone pulse (configurable below) so you can wire up      ",
                "   doors, dispensers, lights, etc.                              ",
                "                                                                ",
                " CHESTSHOP — buy/sell items via a sign on a chest.              ",
                "   Place a sign on/beside a chest:                              ",
                "     line 1: [Shop]                                             ",
                "     line 2: <quantity>                                         ",
                "     line 3: B <buy>  S <sell>   (either may be 0)              ",
                "     line 4: <item id, e.g. minecraft:diamond>                  ",
                "================================================================"
        ).push("paySign");
        PAYSIGN_ENABLED = b
                .comment(" Master switch for [Pay] signs.")
                .define("enabled", true);
        PAYSIGN_HEADER = b
                .comment(" The header text on line 1 of a PaySign (case-insensitive).")
                .define("header", "[Pay]");
        PAYSIGN_HEADER_COLOR = b
                .comment(" Color name applied to the header line.")
                .define("headerColor", "gold");
        PAYSIGN_REDSTONE_ENABLED = b
                .comment("",
                        " >>> BUTTON-STYLE PULSE ON SUCCESSFUL PAYMENT <<<",
                        " On payment the sign behaves like a vanilla button: every",
                        " adjacent door, trapdoor, fence-gate or redstone lamp is",
                        " briefly opened / lit, then automatically reverts after the",
                        " pulse duration below. Nothing is placed or broken in the",
                        " world — no visible redstone block, no clobbered builds.")
                .define("redstoneEnabled", true);
        PAYSIGN_REDSTONE_TICKS = b
                .comment(" How long doors / trapdoors / lamps stay activated, in server",
                        " ticks (20 = 1 second). Default 20 = 1 s, similar to a wooden",
                        " button on a door.")
                .defineInRange("redstoneTicks", 20, 1, 200);
        PAYSIGN_REDSTONE_OFFSET = b
                .comment(" DEPRECATED — kept only so existing config files don't error.",
                        " Pulses now act on every neighbour automatically (button-",
                        " style), so an explicit offset is no longer needed. Safe to",
                        " leave at the default; the value is ignored.")
                .define("redstoneOffset", "down");
        PAYSIGN_PRESS_ANIMATION_ENABLED = b
                .comment("",
                        " >>> SIGN PRESS ANIMATION <<<",
                        " When ON, the [Pay] sign block itself briefly turns into a",
                        " pressed stone button when right-clicked, then turns back",
                        " into the original sign (with all its text, colors, owner",
                        " and amount intact). Visually identical to clicking a real",
                        " vanilla button. Adjacent doors / lamps still pulse via the",
                        " redstone toggle above.")
                .define("pressAnimationEnabled", true);
        PAYSIGN_PRESS_ANIMATION_TICKS = b
                .comment(" How long the sign stays in its 'pressed button' state, in",
                        " server ticks (20 = 1 second). Default 20 = 1 s, matching a",
                        " vanilla stone button.")
                .defineInRange("pressAnimationTicks", 20, 5, 60);
        b.pop();

        b.push("chestShop");
        CHESTSHOP_ENABLED = b
                .comment(" Master switch for [Shop] signs.")
                .define("enabled", true);
        CHESTSHOP_HEADER = b
                .comment(" The header text on line 1 of a ChestShop sign.")
                .define("header", "[Shop]");
        CHESTSHOP_HEADER_COLOR = b
                .comment(" Color name applied to the header line.")
                .define("headerColor", "aqua");
        CHESTSHOP_HOLOGRAM_BUY_COLOR = b
                .comment(" Color name for the \"BUY\" label on the price hologram above shops.",
                        " Accepts any vanilla ChatFormatting color (e.g. green, dark_green,",
                        " aqua, gold, red, light_purple, ...). Falls back to GOLD if invalid.",
                        " Default: gold (orange) — easy to spot against most builds and",
                        " visually distinct from the GREEN price text below it.")
                .define("hologramBuyColor", "gold");
        CHESTSHOP_HOLOGRAM_SELL_COLOR = b
                .comment(" Color name for the \"SELL\" label on the price hologram above shops.",
                        " Falls back to GOLD if invalid.",
                        " Default: gold")
                .define("hologramSellColor", "gold");
        CHESTSHOP_HOLOGRAM_PRICE_COLOR = b
                .comment(" Color name for the price text (e.g. \"10 for $5\") on the price",
                        " hologram. Used for both BUY and SELL price portions.",
                        " Falls back to GREEN if invalid. Default: green")
                .define("hologramPriceColor", "green");
        CHESTSHOP_HOLOGRAM_SEPARATOR_COLOR = b
                .comment(" Color name for the \" | \" separator between BUY and SELL on dual",
                        " shops. Falls back to DARK_GRAY if invalid. Default: dark_gray")
                .define("hologramSeparatorColor", "dark_gray");
        CHESTSHOP_FLOAT_ITEM = b
                .comment("",
                        " >>> FLOATING ITEM PREVIEW ABOVE THE CHEST <<<",
                        " Spawns a slowly rotating, gravity-less item display above",
                        " the chest so players can see what's being sold from afar.",
                        " Just like the popular ChestShop plugin.")
                .define("floatItem", true);
        CHESTSHOP_FLOAT_HEIGHT = b
                .comment(" Vertical offset (in blocks) from the chest's top.")
                .defineInRange("floatHeight", 1.2, 0.5, 3.0);
        CHESTSHOP_SHOW_PRICE_HOLOGRAM = b
                .comment("",
                        " >>> PRICE LINE ABOVE THE CHEST <<<",
                        " Adds a floating text line under the item showing the buy /",
                        " sell prices, e.g. \"B 100 | S 50\". Players can see the deal",
                        " from across the room.")
                .define("showPriceHologram", true);
        CHESTSHOP_SHOW_OWNER_HOLOGRAM = b
                .comment("",
                        " >>> OWNER NAME ABOVE THE CHEST <<<",
                        " Adds a second floating text line showing the owner's name,",
                        " or \"ADMIN\" (in gold) for admin shops. Mirrors the look of",
                        " the popular ChestShop plugin.")
                .define("showOwnerHologram", true);
        CHESTSHOP_SHOW_ITEMNAME_HOLOGRAM = b
                .comment("",
                        " >>> ITEM NAME LINE ON TOP <<<",
                        " Adds a third (top-most) floating text line showing the",
                        " item's display name (e.g. 'Carrots'). Stacked clean above",
                        " the owner + price lines like premium ChestShop plugins.")
                .define("showItemNameHologram", true);
        CHESTSHOP_PROTECT_CHEST = b
                .comment("",
                        " >>> CHEST PROTECTION <<<",
                        " When enabled, the chest linked to a shop sign can only be",
                        " broken by the shop owner or an op. Other players get a red",
                        " message and the break is cancelled. The shop sign itself",
                        " is always protected (regardless of this setting).",
                        " Default: true")
                .define("protectChest", true);

        b.comment("",
                " >>> ANIMATED HOLOGRAMS (premium-style polish) <<<",
                " A single master switch toggles ALL of these:",
                "   - the floating item slowly rotates around the Y axis",
                "   - the price line briefly flashes (1.2x scale) on every",
                "     successful buy / sell",
                "   - the owner line turns red, glows, and reads",
                "     \"OUT OF STOCK\" when a player shop's chest can't fulfil",
                "     one transaction.",
                " Set animations.enabled = false to make every shop hologram",
                " completely static (useful on potato servers).",
                "================================================================"
        ).push("animations");
        CHESTSHOP_ANIMATIONS_ENABLED = b
                .comment(" Master switch for all chest-shop hologram animations.")
                .define("enabled", true);
        CHESTSHOP_ITEM_ROT_RAD_PER_SEC = b
                .comment(" How fast the floating item rotates around the Y axis.",
                        " Units: radians per second.",
                        "   6.2832 ~= one full turn per second  (very fast)",
                        "   1.5708 ~= 4 sec/turn",
                        "   0.5    ~= 12.6 sec/turn (default, calm and readable)",
                        "   0.0    = no rotation (item still floats)")
                .defineInRange("itemRotateRadiansPerSec", 0.5, 0.0, 6.2832);
        CHESTSHOP_FLOAT_ITEM_BLOCK_SCALE = b
                .comment(" Uniform scale applied to the floating 3D preview when the sold item",
                        " is a BLOCK (cobblestone, oak_log, diamond_block, etc.).",
                        " Full-size blocks look oversized next to the text holograms; ~0.45",
                        " makes them roughly the same visual footprint as a flat item.",
                        " Default: 0.45    Allowed: 0.1 – 2.0")
                .defineInRange("floatItemBlockScale", 0.45, 0.1, 2.0);
        CHESTSHOP_FLOAT_ITEM_SCALE = b
                .comment(" Uniform scale applied to the floating 3D preview for non-block items",
                        " (carrot, diamond, apple, etc.). 1.0 = vanilla size.",
                        " Default: 1.0    Allowed: 0.1 – 2.0")
                .defineInRange("floatItemScale", 1.0, 0.1, 2.0);
        b.pop();
        b.pop();

        return b.build();
    }

    // ============================================================
    // messages.toml — customizable messages and broadcasts
    // ============================================================
    private static ModConfigSpec buildMessages() {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();

        b.comment(
                "================================================================",
                " SKULLMOD :: MESSAGES                                           ",
                "================================================================",
                " Customize text shown to players. Placeholders:                ",
                "   {player}   subject player                                   ",
                "   {reward}   amount earned                                    ",
                "   {punish}   amount deducted                                  ",
                "   {balance}  the player's balance                             ",
                "   {symbol}   currency symbol                                  ",
                "================================================================"
        ).push("broadcast");
        BROADCAST_ON_GAIN = b
                .comment(" Announce to ALL players when someone gets a skull.")
                .define("onSkullGain", false);
        BROADCAST_ON_LOSE = b
                .comment(" Announce to ALL players when someone loses their skull.")
                .define("onSkullLose", false);
        b.pop();

        b.push("messages");
        MSG_SKULL_GAINED = b.define("skullGained",
                "You have been marked with a skull! (-{punish} {symbol})");
        MSG_SKULL_REMOVED = b.define("skullRemoved",
                "Your skull has been removed!");
        MSG_SKULL_REWARD = b.define("skullReward",
                "You killed a skull-bearer and earned {reward} {symbol}!");
        MSG_KILLED_INNOCENT = b.define("killedInnocent",
                "You killed an innocent player and received a skull!");
        MSG_BROADCAST_GAIN = b.define("broadcastGain",
                "{player} has been marked with a skull!");
        MSG_BROADCAST_LOSE = b.define("broadcastLose",
                "{player} has lost their skull!");
        b.pop();

        return b.build();
    }

    // ============================================================
    // lives.toml — limited lives, temp-ban, and life bottle
    // ============================================================
    private static ModConfigSpec buildLives() {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();

        b.comment(
                "================================================================",
                " SKULLMOD :: LIVES                                              ",
                "================================================================",
                " Each player gets a limited number of lives. Dying removes one.",
                " Reaching 0 lives triggers a temporary ban. After the ban      ",
                " expires the player rejoins with a restored number of lives.   ",
                "                                                                ",
                " Admins can dispense a drinkable 'Life Bottle' item via        ",
                " /lives bottle <player> [count]. The item can be placed in an  ",
                " admin chest shop so players can buy extra lives.              ",
                "================================================================"
        ).push("lives");

        LIVES_STARTING = b
                .comment(" Lives a brand-new player starts with.",
                        " Default: 3    Allowed: 1 - 100")
                .defineInRange("startingLives", 3, 1, 100);
        LIVES_MAX = b
                .comment(" Hard cap — lives can never exceed this via any means.",
                        " Default: 10   Allowed: 1 - 100")
                .defineInRange("maxLives", 10, 1, 100);
        LIVES_BAN_DURATION_HOURS = b
                .comment(" Hours a player is banned after reaching 0 lives.",
                        " Default: 24   Allowed: 1 - 720")
                .defineInRange("banDurationHours", 24, 1, 720);
        LIVES_RESTORED_AFTER_BAN = b
                .comment(" Lives restored to the player when their ban expires.",
                        " Default: 1    Allowed: 1 - 100")
                .defineInRange("livesRestoredAfterBan", 1, 1, 100);
        LIVES_LOSE_ON_NON_PVP = b
                .comment(" If true, ANY death (mob, fall, void, …) costs a life.",
                        " If false, only PvP deaths (killed by another player) reduce lives.",
                        " Default: true")
                .define("loseOnNonPvp", true);

        b.pop();
        b.push("bottle");

        LIVES_BOTTLE_GAIN = b
                .comment(" Lives gained by drinking one Life Bottle.",
                        " Default: 1    Allowed: 1 - 10")
                .defineInRange("gainPerBottle", 1, 1, 10);
        LIVES_BOTTLE_NAME = b
                .comment(" Display name for the Life Bottle item.",
                        " Use & color codes (e.g. &c&lLife Bottle).",
                        " Red ❤ symbols are added automatically on each side by the mod.",
                        " Default: \"&c&lLife Bottle\"")
                .define("displayName", "&c&lLife Bottle");
        LIVES_BOTTLE_COLOR = b
                .comment(" Potion color name used for the bottle tint.",
                        " One of: red, light_purple, blue, green, gold, white, gray, dark_gray, …",
                        " Unrecognised names fall back to red.",
                        " Default: \"red\"")
                .define("color", "red");
        LIVES_HEARTS_IN_NAMETAG = b
                .comment(" When true, the hearts string is shown as a team prefix above each",
                        " player's head AND before their name in the vanilla tab player entry.",
                        " When false (default), hearts are only shown in the tab footer via",
                        " the {hearts} placeholder — keeping player name entries clean.",
                        " Default: false")
                .define("heartsInNametag", false);

        b.pop();
        return b.build();
    }

    // ============================================================
    // feedback.toml — particle + sound cues for key game events
    // ============================================================
    private static ModConfigSpec buildFeedback() {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();

        b.comment(
                "================================================================",
                " SKULLMOD :: FEEDBACK                                           ",
                "================================================================",
                " Tasteful particle bursts and soft sound cues for key moments: ",
                "   - ChestShop buy / sell success                               ",
                "   - Failed shop transaction (out of stock, no funds, full inv) ",
                "   - Skull given to a player (dark-smoke ring + ominous tone)   ",
                "   - Skull cleared / killer reward (uplifting burst + tone)     ",
                "   - Lightning-on-death tail sound (if lightningOnDeath is on)  ",
                "                                                                ",
                " All cues are conservative by default; volumes are set low so  ",
                " a busy shopping district never becomes noisy.                  ",
                " Set master 'enabled = false' to silence everything at once.   ",
                "================================================================"
        ).push("feedback");

        FEEDBACK_ENABLED = b
                .comment(" Master switch — false disables every particle and sound cue.")
                .define("enabled", true);
        FEEDBACK_NEARBY_RADIUS = b
                .comment(" Radius (in blocks) around the event position within which",
                        " nearby players also hear the sound cue.",
                        " Particles are always visible to anyone whose client renders",
                        " the chunk, so this only governs sounds.",
                        " Default: 24.0    Allowed: 1.0 - 128.0")
                .defineInRange("nearbyRadius", 24.0, 1.0, 128.0);

        b.comment(" --- Shop buy success ---").push("shopBuy");
        FEEDBACK_SHOP_BUY_ENABLED = b
                .comment(" Particle burst (happy_villager) + confirmation sound for buyer;",
                        " quieter 'ka-ching' cue (note_block.bell) for the seller if online.")
                .define("enabled", true);
        FEEDBACK_SHOP_BUY_VOLUME = b
                .comment(" Volume for the buyer confirmation sound (0.0 – 1.0).",
                        " Default: 0.4")
                .defineInRange("volume", 0.4, 0.0, 1.0);
        FEEDBACK_SHOP_BUY_PARTICLES = b
                .comment(" Number of happy_villager particles to spawn at the chest.",
                        " Default: 8    Allowed: 0 - 64")
                .defineInRange("particleCount", 8, 0, 64);
        b.pop();

        b.comment(" --- Shop sell success ---").push("shopSell");
        FEEDBACK_SHOP_SELL_ENABLED = b
                .comment(" Composter particles + complementary sound for the seller.",
                        " Shop owner gets a quieter notification cue if online.")
                .define("enabled", true);
        FEEDBACK_SHOP_SELL_VOLUME = b
                .comment(" Volume for the seller confirmation sound (0.0 – 1.0).",
                        " Default: 0.35")
                .defineInRange("volume", 0.35, 0.0, 1.0);
        FEEDBACK_SHOP_SELL_PARTICLES = b
                .comment(" Number of composter/happy particles to spawn at the chest.",
                        " Default: 6    Allowed: 0 - 64")
                .defineInRange("particleCount", 6, 0, 64);
        b.pop();

        b.comment(" --- Failed shop transaction ---").push("shopFail");
        FEEDBACK_SHOP_FAIL_ENABLED = b
                .comment(" A single low 'blocked' click sound played only to the buyer.",
                        " A small smoke puff is also shown at the chest so onlookers",
                        " get a visual 'blocked' hint. Only played on failure — never on success.")
                .define("enabled", true);
        FEEDBACK_SHOP_FAIL_VOLUME = b
                .comment(" Volume for the blocked sound (0.0 – 1.0).",
                        " Default: 0.3")
                .defineInRange("volume", 0.3, 0.0, 1.0);
        FEEDBACK_SHOP_FAIL_SMOKE_PARTICLES = b
                .comment(" Number of smoke particles to puff at the chest on failure.",
                        " Visible to all nearby players as a visual 'blocked' hint.",
                        " Default: 4    Allowed: 0 - 32")
                .defineInRange("smokeParticleCount", 4, 0, 32);
        b.pop();

        b.comment(" --- Shop creation ---").push("shopCreate");
        FEEDBACK_SHOP_CREATE_ENABLED = b
                .comment(" Short upbeat sound + celebratory particle burst when a shop is created.",
                        " Default: true")
                .define("enabled", true);
        FEEDBACK_SHOP_CREATE_VOLUME = b
                .comment(" Volume for the creation sound (0.0 – 1.0).",
                        " Default: 0.5")
                .defineInRange("volume", 0.5, 0.0, 1.0);
        FEEDBACK_SHOP_CREATE_PARTICLES = b
                .comment(" Number of happy_villager + end_rod particles for the creation burst.",
                        " Default: 10    Allowed: 0 - 64")
                .defineInRange("particleCount", 10, 0, 64);
        b.pop();

        b.comment(" --- Shop removal ---").push("shopRemove");
        FEEDBACK_SHOP_REMOVE_ENABLED = b
                .comment(" Soft 'poof' sound + smoke particle puff when a shop is removed.",
                        " Default: true")
                .define("enabled", true);
        FEEDBACK_SHOP_REMOVE_VOLUME = b
                .comment(" Volume for the removal sound (0.0 – 1.0).",
                        " Default: 0.4")
                .defineInRange("volume", 0.4, 0.0, 1.0);
        FEEDBACK_SHOP_REMOVE_PARTICLES = b
                .comment(" Number of smoke particles in the removal puff.",
                        " Default: 8    Allowed: 0 - 64")
                .defineInRange("particleCount", 8, 0, 64);
        b.pop();

        b.comment(" --- Out-of-stock owner alert ---").push("shopOutOfStock");
        FEEDBACK_SHOP_OOS_ENABLED = b
                .comment(" When a shop transitions into out-of-stock after a buy, the owner",
                        " (if online and within range) receives a private chat warning and",
                        " a quiet alert sound. Fires exactly once per transition.",
                        " Default: true")
                .define("enabled", true);
        FEEDBACK_SHOP_OOS_VOLUME = b
                .comment(" Volume for the out-of-stock alert sound (0.0 – 1.0).",
                        " Default: 0.45")
                .defineInRange("volume", 0.45, 0.0, 1.0);
        b.pop();

        b.comment(" --- Restock confirmation ---").push("shopRestocked");
        FEEDBACK_SHOP_RESTOCK_ENABLED = b
                .comment(" When a shop transitions back to in-stock (owner refilled the chest),",
                        " a quiet confirmation cue is played for the owner if they are online.",
                        " Default: true")
                .define("enabled", true);
        FEEDBACK_SHOP_RESTOCK_VOLUME = b
                .comment(" Volume for the restock confirmation sound (0.0 – 1.0).",
                        " Default: 0.35")
                .defineInRange("volume", 0.35, 0.0, 1.0);
        b.pop();

        b.comment("",
                " === ENHANCED BUY / SELL COIN BURST ===",
                " These keys extend the existing shopBuy / shopSell sections with",
                " coin-style dust particles and an optional secondary 'cha-ching'",
                " tone layered after the primary confirmation.").push("shopBuyCoin");
        FEEDBACK_SHOP_BUY_SECONDARY_VOLUME = b
                .comment(" Volume for the secondary 'cha-ching' bell tone played to the",
                        " buyer after the primary confirmation sound.",
                        " Set to 0.0 to silence the secondary tone.",
                        " Default: 0.3    Allowed: 0.0 – 1.0")
                .defineInRange("secondaryVolume", 0.3, 0.0, 1.0);
        FEEDBACK_SHOP_BUY_COIN_PARTICLES = b
                .comment(" Number of gold-tinted dust particles spawned between buyer and chest",
                        " on a successful buy. 0 = disable.",
                        " Default: 6    Allowed: 0 - 32")
                .defineInRange("coinParticleCount", 6, 0, 32);
        b.pop();

        b.comment("").push("shopSellCoin");
        FEEDBACK_SHOP_SELL_COIN_PARTICLES = b
                .comment(" Number of gold-tinted dust particles spawned between seller and chest",
                        " on a successful sell. 0 = disable.",
                        " Default: 6    Allowed: 0 - 32")
                .defineInRange("coinParticleCount", 6, 0, 32);
        b.pop();

        b.comment("",
                " === AMBIENT SHOP SHIMMER (off by default) ===",
                " When enabled, every loaded chest shop emits a single enchant-style",
                " particle every few seconds, making busy shop districts shimmer softly.",
                " Disabled by default — zero extra cost for vanilla-feel servers.",
                " Set enabled = true to opt in.").push("shopAmbient");
        FEEDBACK_SHOP_AMBIENT_ENABLED = b
                .comment(" Master switch for ambient shop shimmer. Default: false")
                .define("enabled", false);
        FEEDBACK_SHOP_AMBIENT_PERIOD_TICKS = b
                .comment(" How often (in server ticks) each shop emits its ambient particle.",
                        " 20 = once per second. Lower = more frequent (higher cost).",
                        " Default: 60    Allowed: 10 - 600")
                .defineInRange("periodTicks", 60, 10, 600);
        FEEDBACK_SHOP_AMBIENT_PARTICLES = b
                .comment(" Number of enchant particles emitted per period per shop.",
                        " Keep this very low (1-3) for a subtle shimmer.",
                        " Default: 1    Allowed: 1 - 16")
                .defineInRange("particleCount", 1, 1, 16);
        b.pop();

        b.comment(" --- Skull given to a player ---").push("skullGiven");
        FEEDBACK_SKULL_GIVEN_ENABLED = b
                .comment(" Dark-smoke / soul particle ring around the newly marked player",
                        " plus a low ominous ambient tone (entity.wither.ambient).")
                .define("enabled", true);
        FEEDBACK_SKULL_GIVEN_VOLUME = b
                .comment(" Volume for the ominous sound (0.0 – 1.0).",
                        " Default: 0.25")
                .defineInRange("volume", 0.25, 0.0, 1.0);
        FEEDBACK_SKULL_GIVEN_PARTICLES = b
                .comment(" Number of soul particles in the ring.",
                        " Default: 12   Allowed: 0 - 64")
                .defineInRange("particleCount", 12, 0, 64);
        b.pop();

        b.comment(" --- Skull cleared / killer reward ---").push("skullCleared");
        FEEDBACK_SKULL_CLEARED_ENABLED = b
                .comment(" Small uplifting particle burst (end_rod) around the killer",
                        " and a positive level-up sound cue.")
                .define("enabled", true);
        FEEDBACK_SKULL_CLEARED_VOLUME = b
                .comment(" Volume for the positive sound (0.0 – 1.0).",
                        " Default: 0.4")
                .defineInRange("volume", 0.4, 0.0, 1.0);
        FEEDBACK_SKULL_CLEARED_PARTICLES = b
                .comment(" Number of end_rod particles for the uplifting burst.",
                        " Default: 10   Allowed: 0 - 64")
                .defineInRange("particleCount", 10, 0, 64);
        b.pop();

        b.comment(" --- Lightning-on-death tail sound ---").push("lightning");
        FEEDBACK_LIGHTNING_ENABLED = b
                .comment(" Play a thunder-tail sound after the cosmetic lightning bolt.",
                        " Only fires when general.toml lightningOnDeath is also true.")
                .define("enabled", true);
        FEEDBACK_LIGHTNING_VOLUME = b
                .comment(" Volume for the thunder sound (0.0 – 1.0).",
                        " Default: 0.5")
                .defineInRange("volume", 0.5, 0.0, 1.0);
        b.pop();

        b.pop();
        return b.build();
    }

    private Config() {}
}
