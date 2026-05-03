package com.skullmod.manager;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.skullmod.SkullMod;
import com.skullmod.config.Config;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundTabListPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

import net.minecraft.stats.Stats;

import javax.annotation.Nullable;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Manages the 4-column tab list for every player.
 *
 * Layout (matches the Polish "Kwadratowa" pvp-server look):
 *   - Columns 1..N (default 3) = ONLINE players sorted by money balance,
 *     descending. Header "Players X/Y".
 *   - Last column = ALL-TIME top deaths (offline players included).
 *
 * Each refresh cycle sends:
 *   1. Header/footer text (ClientboundTabListPacket).
 *   2. "Fake" tab-slot entries for the leaderboard columns. Real player
 *      rows carry the player's UUID + a copy of their textures property
 *      so their skin face appears. Empty/spacer/header rows use a shared
 *      dummy UUID and a transparent skin texture so the vanilla client
 *      renders no head graphic for them.
 *   3. Per-viewer profile-UUID cache: when a slot's profile UUID changes
 *      (spacer ↔ player), we REMOVE+ADD instead of UPDATE_DISPLAY_NAME
 *      so the client refreshes its cached GameProfile (otherwise the
 *      previous skin texture stays stuck on the slot).
 *
 * Latency / ping icon: vanilla 1.21.1 always renders SOME ping sprite
 * for every listed tab entry (no protocol-level "no icon" state without
 * a client-side mod). To minimise visual noise on empty cells:
 *   - Real player rows  → latency 0   (5 green bars, normal look).
 *   - Spacer/header rows → latency SPACER_LATENCY_MS (1 small bar — the
 *     least visible of the available sprites and NOT the red "crossed"
 *     no-connection icon used for negative latency).
 */
public class TabManager {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DecimalFormat THOUSANDS_FMT;
    static {
        DecimalFormatSymbols sym = new DecimalFormatSymbols(Locale.ROOT);
        sym.setGroupingSeparator(',');
        sym.setDecimalSeparator('.');
        THOUSANDS_FMT = new DecimalFormat("#,##0.##", sym);
    }

    /**
     * GameProfile UUID used for all empty/spacer fake slots. All dummy rows
     * share the same UUID + transparent textures property → vanilla client
     * renders nothing in the head slot for empty/header rows.
     */
    private static final UUID DUMMY_PROFILE_UUID =
            UUID.nameUUIDFromBytes("skullmod-dummy-slot".getBytes());

    // Publicly-known signed transparent skin (Mojang-signed, distributed
    // by open-source tab plugins). The SKIN URL points at a fully
    // transparent PNG so the vanilla client renders no visible head.
    private static final String TRANSPARENT_SKIN_VALUE =
            "ewogICJ0aW1lc3RhbXAiIDogMTYxNTU0NTcyOTQyOSwKICAicHJvZmlsZUlkIiA6ICJjNDhmYzM3MGU2YzM0NjEzYTNlYTQ4OTEwMTk4ZGRmNyIsCiAgInByb2ZpbGVOYW1lIiA6ICJUcmFuc3BhcmVudCIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS84NjY3YmE3MWI4NWE4Yjg4YzU0NjQxODM2Zjk0MjFiYWY4Y2UzYjNkZjcyYzBlMGQ4YjFiYmUwYTRjOGQxMGZmIgogICAgfQogIH0KfQ==";
    private static final String TRANSPARENT_SKIN_SIGNATURE =
            "u11AwLU2WbN0RJ8RFuAk6f5VfWbSPLrmyt+1HsKPvmxK64Yw0sOcMmM0JuUmaQR/YTLQQX6N7kIwS5kFYcMZ8mjqfJrIWf0pEjbNcHhV2VBM7dCTQT6Bb/7ScHsfrPbEvxXY8O9WmF0vKp2rFKgSi8e3wTMAVqJ8x7BvONFxqYpqGmqNV9ZsT0n+TOiFhTOnLspf1HzShBp7sLA+x8O+Wjl6dnpf7r0XIcRkXuPnHPzPkVa5KAlmSsx5PChYXlQOaGTDepO/JyJJg5mZspVdjgwUgIQbBaNLg65zTNwMhEd0V/qQrGo/VAnqJBsjHOHQzMMWpCyz0kfkYlXkbXDNg==";

    /** Lazily-built shared textures property for all spacer rows. */
    private static final Property TRANSPARENT_TEXTURES =
            new Property("textures", TRANSPARENT_SKIN_VALUE, TRANSPARENT_SKIN_SIGNATURE);

    /**
     * Latency value used for spacer/header rows. Vanilla 1.21.1's
     * PlayerTabOverlay.renderPingIcon picks the ping sprite by latency:
     *   <0   → "no_connection" (red crossed icon)
     *   <150 → 5 bars,  <300 → 4 bars,  <600 → 3 bars,
     *   <1000 → 2 bars, ≥1000 → 1 bar
     * 1000 ms gives the smallest available bar (1 bar) and avoids the
     * red "crossed" icon. Anything ≥1000 works; we use exactly 1000.
     */
    private static final int SPACER_LATENCY_MS = 1000;

    private final MinecraftServer server;
    private final SkullManager skullManager;

    private int tickCounter = 0;

    /**
     * Monotonically-increasing animation frame index. Advances by 1 every
     * time {@link #refreshAll()} runs, then is divided by the configured
     * frame interval to derive the displayed frame for any given
     * {@code <a:f1|f2|f3>} directive. Wraps naturally on int overflow.
     */
    private int animationStep = 0;

    /** Per-viewer set of fake-slot UUIDs currently shown in their tab list. */
    private final Map<UUID, Set<UUID>> activeFakeSlots = new HashMap<>();

    /**
     * Per-viewer map of slot-UUID → profile UUID currently displayed.
     * Used to detect when a slot needs a full REMOVE+ADD because its
     * profile (skin/name) changed — otherwise UPDATE_DISPLAY_NAME alone
     * leaves the previous skin texture stuck on the slot.
     */
    private final Map<UUID, Map<UUID, UUID>> activeSlotProfiles = new HashMap<>();

    /**
     * Per-viewer set of real-player UUIDs we've sent UPDATE_LISTED=false for,
     * so the vanilla tab list stops drawing a duplicate row at the end of our
     * 80 fake slots. Tracked so we don't re-send every refresh, and so we can
     * re-list them if the custom tab is later disabled.
     */
    private final Map<UUID, Set<UUID>> unlistedRealPlayers = new HashMap<>();

    // ============================================================
    //  Row data — text plus the player UUID for skin copying.
    // ============================================================

    private record RowData(String text, @Nullable UUID playerUuid) {
        static RowData empty(String text) { return new RowData(text, null); }
    }

    public TabManager(MinecraftServer server, SkullManager skullManager) {
        this.server = server;
        this.skullManager = skullManager;
    }

    public void onServerTick() {
        if (!Config.TAB_ENABLED.get()) return;
        int every = Math.max(5, Config.TAB_REFRESH_TICKS.get());
        tickCounter++;
        if (tickCounter < every) return;
        tickCounter = 0;
        refreshAll();
    }

    public void refreshAll() {
        if (!Config.TAB_ENABLED.get()) return;
        animationStep++;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            sendTabFor(p);
        }
    }

    /**
     * Force every online player's tab to re-render right now, regardless of
     * the configured {@code refreshTicks} cadence. Called by
     * {@code /skull tabreload} after an admin edits {@code tab.toml}.
     */
    public void forceRefreshAll() {
        // Skipping the TAB_ENABLED guard here is intentional: if an admin
        // just toggled enabled=false they still want stale fake slots torn
        // down. sendTabFor() already short-circuits when disabled, but the
        // syncCustomSlots cleanup path inside it does the right tear-down.
        animationStep++;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            sendTabFor(p);
        }
    }

    public void sendTabFor(ServerPlayer player) {
        if (!Config.TAB_ENABLED.get()) return;

        Component header = buildLines(Config.TAB_HEADER_LINES.get(), player,
                Config.TAB_HEADER_COLOR.get(), Config.TAB_HEADER_BOLD.get());
        Component footer = buildLines(footerLines(), player,
                Config.TAB_FOOTER_COLOR.get(), Config.TAB_FOOTER_BOLD.get());
        player.connection.send(new ClientboundTabListPacket(header, footer));

        syncCustomSlots(player);
    }

    /**
     * Returns the configured footer lines, but auto-injects a "&f{hearts}"
     * line at the top when the lives system is enabled and the user's
     * footer config doesn't already reference {hearts}. This makes the
     * heart row appear without forcing existing servers to delete their
     * tab.toml after upgrading.
     */
    private List<String> footerLines() {
        List<? extends String> raw = Config.TAB_FOOTER_LINES.get();
        List<String> out = new ArrayList<>();
        boolean hasHearts = false;
        if (raw != null) {
            for (String s : raw) {
                if (s == null) continue;
                if (s.contains("{hearts}")) hasHearts = true;
                out.add(s);
            }
        }
        if (!hasHearts && skullManager.getLivesManager() != null) {
            out.add(0, "&f{hearts}");
        }
        return out;
    }

    // ============================================================
    //  Custom slots (fake tab entries)
    // ============================================================

    private void syncCustomSlots(ServerPlayer viewer) {
        Set<UUID> active = activeFakeSlots.computeIfAbsent(viewer.getUUID(),
                k -> new HashSet<>());
        Map<UUID, UUID> profileCache = activeSlotProfiles.computeIfAbsent(viewer.getUUID(),
                k -> new HashMap<>());
        Set<UUID> unlisted = unlistedRealPlayers.computeIfAbsent(viewer.getUUID(),
                k -> new HashSet<>());

        boolean columnsOn = Config.TAB_COLUMNS_ENABLED.get();
        boolean customOn  = Config.TAB_CUSTOM_SLOTS_ENABLED.get();
        if (!columnsOn && !customOn) {
            if (!active.isEmpty()) {
                viewer.connection.send(new ClientboundPlayerInfoRemovePacket(new ArrayList<>(active)));
                active.clear();
                profileCache.clear();
            }
            // Tab disabled — re-list any real players we previously hid so
            // they reappear in the vanilla tab list.
            relistAllRealPlayers(viewer, unlisted);
            return;
        }

        // Hide every real-player entry from the vanilla tab list. Without
        // this, MC renders one extra row per online player AFTER our 80
        // fake slots, which dumped the local player's face into whatever
        // cell was left over (e.g. the bottom of the deaths column). We
        // already show online players inside our leaderboard rows, so the
        // duplicate vanilla row is pure noise.
        unlistAllRealPlayers(viewer, unlisted);

        // All 80 cells are ours: 4 columns x 20 rows. Real players are now
        // listed = false (above), so they no longer occupy tab slots.
        int fakeBudget = TAB_SIZE;

        List<RowData> slots;
        if (columnsOn) {
            slots = buildColumnSlots(viewer, fakeBudget);
        } else {
            List<? extends String> raw = Config.TAB_CUSTOM_SLOTS.get();
            if (raw == null) raw = List.of();
            slots = new ArrayList<>(raw.size());
            for (String s : raw) slots.add(RowData.empty(s == null ? "" : s));
        }

        int n = Math.min(slots.size(), fakeBudget);

        Set<UUID> desired = new HashSet<>();
        List<ClientboundPlayerInfoUpdatePacket.Entry> toAdd = new ArrayList<>();
        List<ClientboundPlayerInfoUpdatePacket.Entry> toUpdateName = new ArrayList<>();
        List<UUID> toRemoveBeforeAdd = new ArrayList<>();

        for (int i = 0; i < n; i++) {
            RowData data = slots.get(i);
            String raw  = data.text() == null ? "" : data.text();
            String text = applyPlaceholders(raw, viewer);
            MutableComponent name = (text.indexOf('&') >= 0 || text.indexOf('\u00a7') >= 0)
                    ? ItemCurrencyManager.colorize(text)
                    : Component.literal(text);
            UUID slotUuid = slotUuid(i);
            desired.add(slotUuid);

            // Build the GameProfile for this slot:
            //   • Online-player rows → use the player's real UUID + real
            //     username so the client mixin does NOT filter the slot
            //     (head + ping both render). Textures are copied from the
            //     live player so the face shows instantly.
            //   • Offline-player rows (e.g. an offline name in the deaths
            //     column) → real UUID, but a U+200B-prefixed name so the
            //     mixin DOES filter the head + ping (no fake "5 green bars"
            //     for a player who isn't actually connected).
            //   • Spacer/header/empty rows → DUMMY_PROFILE_UUID + the
            //     shared TRANSPARENT_TEXTURES property, so the vanilla
            //     client renders no visible head for those slots.
            UUID profileUuid = (data.playerUuid() != null) ? data.playerUuid() : DUMMY_PROFILE_UUID;
            ServerPlayer onlinePlayer = (data.playerUuid() != null)
                    ? server.getPlayerList().getPlayer(data.playerUuid())
                    : null;
            // Slot identification scheme (read by client mixins):
            //   • Every slot's profile name starts with U+200B (ZWSP) +
            //     2-hex slot index. This keeps the vanilla client's
            //     name-based tab sort stable and in slot-index order, so
            //     our fixed grid layout (Players col 1, Deaths col 4,
            //     etc.) is preserved.
            //   • Online-player leaderboard rows additionally APPEND
            //     U+200C (ZWNJ) as a marker that means "render the head
            //     and ping for this slot". Spacer rows have no marker.
            //   • Real (vanilla) player entries never start with ZWSP, so
            //     the mixin leaves them untouched.
            String hiddenName = "\u200B" + String.format(Locale.ROOT, "%02x", i);
            if (onlinePlayer != null) {
                hiddenName = hiddenName + "\u200C";
            }
            GameProfile profile = new GameProfile(profileUuid, hiddenName);

            if (data.playerUuid() != null) {
                // Real-player row → copy their actual textures so their
                // skin face appears in the tab (online players only).
                if (onlinePlayer != null) {
                    var texProps = onlinePlayer.getGameProfile().getProperties().get("textures");
                    if (texProps != null && !texProps.isEmpty()) {
                        profile.getProperties().put("textures", texProps.iterator().next());
                    }
                }
            } else {
                // Spacer/header/empty row → attach a fully transparent skin
                // texture so the vanilla client renders no head graphic in
                // this slot. Same texture is shared across every spacer row
                // for a clean, uniform empty-cell look.
                profile.getProperties().put("textures", TRANSPARENT_TEXTURES);
            }

            // Real rows: latency 0 (5 green bars).
            // Spacer/header rows: SPACER_LATENCY_MS (1 small bar — least
            // visible non-negative sprite, never the red "crossed" icon).
            int latency = (data.playerUuid() != null) ? 0 : SPACER_LATENCY_MS;

            ClientboundPlayerInfoUpdatePacket.Entry entry =
                    new ClientboundPlayerInfoUpdatePacket.Entry(
                            slotUuid, profile, true, latency,
                            GameType.SURVIVAL, name, null);

            UUID prevProfile = profileCache.get(slotUuid);
            boolean isNewSlot = !active.contains(slotUuid);
            boolean profileChanged = prevProfile != null && !prevProfile.equals(profileUuid);

            if (isNewSlot) {
                toAdd.add(entry);
                active.add(slotUuid);
            } else if (profileChanged) {
                // Profile (skin/identity) changed — must REMOVE+ADD because
                // UPDATE_DISPLAY_NAME does not update the cached GameProfile
                // on the client, leaving the previous skin texture stuck.
                toRemoveBeforeAdd.add(slotUuid);
                toAdd.add(entry);
            } else {
                toUpdateName.add(entry);
            }
            profileCache.put(slotUuid, profileUuid);
        }

        // Drop fake entries that are no longer desired.
        Set<UUID> toRemove = new HashSet<>(active);
        toRemove.removeAll(desired);
        toRemove.addAll(toRemoveBeforeAdd);
        if (!toRemove.isEmpty()) {
            viewer.connection.send(new ClientboundPlayerInfoRemovePacket(new ArrayList<>(toRemove)));
            for (UUID u : toRemove) {
                active.remove(u);
                if (!desired.contains(u)) profileCache.remove(u);
            }
            // Re-mark the re-added slots as active.
            for (UUID u : toRemoveBeforeAdd) active.add(u);
        }

        if (!toAdd.isEmpty()) {
            viewer.connection.send(buildPacket(
                    EnumSet.of(
                            ClientboundPlayerInfoUpdatePacket.Action.ADD_PLAYER,
                            ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LISTED,
                            ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LATENCY,
                            ClientboundPlayerInfoUpdatePacket.Action.UPDATE_DISPLAY_NAME),
                    toAdd));
        }
        if (!toUpdateName.isEmpty()) {
            viewer.connection.send(buildPacket(
                    EnumSet.of(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_DISPLAY_NAME),
                    toUpdateName));
        }
    }

    private static ClientboundPlayerInfoUpdatePacket buildPacket(
            EnumSet<ClientboundPlayerInfoUpdatePacket.Action> actions,
            List<ClientboundPlayerInfoUpdatePacket.Entry> entries) {
        return PacketBuilder.build(actions, entries);
    }

    public void onPlayerLeave(ServerPlayer player) {
        activeFakeSlots.remove(player.getUUID());
        activeSlotProfiles.remove(player.getUUID());
        unlistedRealPlayers.remove(player.getUUID());
        // Forget that this player was unlisted for any other viewer — the
        // vanilla server has already broadcast a remove packet for them.
        for (Set<UUID> set : unlistedRealPlayers.values()) {
            set.remove(player.getUUID());
        }
    }

    /**
     * Send an UPDATE_LISTED=false packet for every online real player not yet
     * known to be unlisted for {@code viewer}. Vanilla then stops rendering
     * those entries in the tab list (they remain visible in Social
     * Interactions / chat / nametags / scoreboards — only the tab row is
     * suppressed). Idempotent: only diffs versus the {@code unlisted} cache.
     */
    private void unlistAllRealPlayers(ServerPlayer viewer, Set<UUID> unlisted) {
        List<ClientboundPlayerInfoUpdatePacket.Entry> entries = new ArrayList<>();
        Set<UUID> currentOnline = new HashSet<>();
        for (ServerPlayer real : server.getPlayerList().getPlayers()) {
            UUID id = real.getUUID();
            currentOnline.add(id);
            if (unlisted.contains(id)) continue;
            entries.add(new ClientboundPlayerInfoUpdatePacket.Entry(
                    id, real.getGameProfile(),
                    /* listed */ false,
                    /* latency */ 0,
                    GameType.SURVIVAL,
                    /* displayName */ null,
                    /* chatSession */ null));
        }
        // Drop cache entries for players no longer online (vanilla auto-removed
        // their PlayerInfo client-side).
        unlisted.retainAll(currentOnline);
        if (!entries.isEmpty()) {
            viewer.connection.send(buildPacket(
                    EnumSet.of(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LISTED),
                    entries));
            for (ClientboundPlayerInfoUpdatePacket.Entry e : entries) {
                unlisted.add(e.profileId());
            }
        }
    }

    /** Re-list every real player we previously hid (used when tab is disabled). */
    private void relistAllRealPlayers(ServerPlayer viewer, Set<UUID> unlisted) {
        if (unlisted.isEmpty()) return;
        List<ClientboundPlayerInfoUpdatePacket.Entry> entries = new ArrayList<>();
        for (UUID id : unlisted) {
            ServerPlayer real = server.getPlayerList().getPlayer(id);
            if (real == null) continue;
            entries.add(new ClientboundPlayerInfoUpdatePacket.Entry(
                    id, real.getGameProfile(),
                    /* listed */ true,
                    /* latency */ 0,
                    GameType.SURVIVAL,
                    /* displayName */ null,
                    /* chatSession */ null));
        }
        unlisted.clear();
        if (!entries.isEmpty()) {
            viewer.connection.send(buildPacket(
                    EnumSet.of(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LISTED),
                    entries));
        }
    }

    // ============================================================
    //  Header/footer rendering
    // ============================================================

    private Component buildLines(List<? extends String> lines, ServerPlayer player,
                                 String defaultColor, boolean bold) {
        if (lines == null || lines.isEmpty()) return Component.empty();
        ChatFormatting color = parseColor(defaultColor);
        Style baseStyle = Style.EMPTY.withColor(color);
        if (bold) baseStyle = baseStyle.withBold(true);

        MutableComponent root = Component.empty();
        boolean first = true;
        for (String raw : lines) {
            if (raw == null) raw = "";
            String text = applyPlaceholders(raw, player);
            if (!first) root.append(Component.literal("\n").withStyle(Style.EMPTY));
            MutableComponent line;
            if (text.indexOf('&') >= 0 || text.indexOf('\u00a7') >= 0) {
                line = ItemCurrencyManager.colorize(text);
            } else {
                line = Component.literal(text).withStyle(baseStyle);
            }
            root.append(line);
            first = false;
        }
        return root;
    }

    private String applyPlaceholders(String template, ServerPlayer player) {
        if (template == null) return "";

        // Snapshot stats once — these feed both the directive evaluator and
        // the simple {placeholder} substitution below.
        PlayerStats s = snapshotStats(player);

        // Pipeline: \n → animation frames → conditional branches → simple
        // {placeholders}. Directives are expanded BEFORE placeholders so a
        // directive's chosen branch can itself contain {placeholders}.
        String text = template.replace("\\n", "\n");
        text = expandAnimations(text);
        text = expandConditionals(text, player, s);
        return applySimplePlaceholders(text, player, s);
    }

    /**
     * Evaluated player snapshot used by both directive (<if:...>) evaluation
     * and the simple {placeholder} pass below. Centralises the lookups so we
     * compute economy / stats / lives exactly once per template expansion.
     */
    private record PlayerStats(double bal, int kills, int deaths, String world,
                               int livesCount, int livesMax, String heartsStr,
                               int permLevel) {}

    private PlayerStats snapshotStats(ServerPlayer player) {
        double bal = skullManager.getEconomy().getBalance(player);
        int kills = 0, deaths = 0;
        if (SkullMod.getStorage() != null) {
            kills = SkullMod.getStorage().getKills(player.getUUID());
            deaths = SkullMod.getStorage().getDeaths(player.getUUID());
        }
        String world = player.level().dimension().location().getPath();
        int livesCount = 0;
        int livesMax = 3;
        String heartsStr = "";
        if (skullManager.getLivesManager() != null) {
            livesCount = skullManager.getLivesManager().getLives(player.getUUID());
            livesMax   = skullManager.getLivesManager().getMax();
            heartsStr  = com.skullmod.manager.LivesManager.buildHeartsString(livesCount, livesMax);
        }
        // Determine effective permission level (0..4) — vanilla doesn't expose
        // a getter so we probe; cheap because hasPermissions short-circuits.
        int perm = 0;
        for (int i = 4; i >= 1; i--) {
            if (player.hasPermissions(i)) { perm = i; break; }
        }
        return new PlayerStats(bal, kills, deaths, world,
                livesCount, livesMax, heartsStr, perm);
    }

    private String applySimplePlaceholders(String text, ServerPlayer player, PlayerStats s) {
        int online = server.getPlayerList().getPlayerCount();
        int max = server.getMaxPlayers();
        String motd = server.getMotd() == null ? "" : server.getMotd();
        double tps = computeTps();
        double mspt = computeMspt();
        String kdr = (s.deaths == 0)
                ? (s.kills == 0 ? "0.00" : String.valueOf(s.kills))
                : String.format(Locale.ROOT, "%.2f", s.kills / (double) s.deaths);
        String time = LocalTime.now().format(TIME_FMT);
        String date = LocalDate.now().format(DATE_FMT);
        String day  = LocalDate.now().getDayOfWeek()
                .getDisplayName(TextStyle.SHORT, Locale.ENGLISH);
        String rank = player.hasPermissions(2) ? "OP" : "player";
        int ping = player.connection == null ? 0 : player.connection.latency();
        String playtime = formatPlaytime(player);

        text = text
                .replace("{player}", player.getGameProfile().getName())
                .replace("{online}", String.valueOf(online))
                .replace("{max}", String.valueOf(max))
                .replace("{balance_formatted}", THOUSANDS_FMT.format(s.bal))
                .replace("{balance}", SkullManager.formatAmount(s.bal))
                .replace("{symbol}", Config.CURRENCY_SYMBOL.get())
                .replace("{currency}", Config.CURRENCY_NAME.get())
                .replace("{tps}", String.format(Locale.ROOT, "%.1f", tps))
                .replace("{server_mspt}", String.format(Locale.ROOT, "%.1f", mspt))
                .replace("{motd}", motd)
                .replace("{kills}", String.valueOf(s.kills))
                .replace("{deaths}", String.valueOf(s.deaths))
                .replace("{kdr}", kdr)
                .replace("{world}", s.world)
                .replace("{time}", time)
                .replace("{date}", date)
                .replace("{day}", day)
                .replace("{rank}", rank)
                .replace("{ping}", String.valueOf(ping))
                .replace("{playtime}", playtime)
                .replace("{lives}", String.valueOf(s.livesCount))
                .replace("{lives_max}", String.valueOf(s.livesMax))
                .replace("{hearts}", s.heartsStr);

        // Top-N placeholders are slightly more expensive to compute (sort
        // online players, query storage) — only resolve them when actually
        // referenced in the template.
        if (text.contains("{top1_money_")) {
            String[] top = topMoney();
            text = text
                    .replace("{top1_money_name}",   top[0])
                    .replace("{top1_money_amount}", top[1]);
        }
        if (text.contains("{top1_deaths_")) {
            String[] top = topDeaths();
            text = text
                    .replace("{top1_deaths_name}",  top[0])
                    .replace("{top1_deaths_count}", top[1]);
        }
        return text;
    }

    private String formatPlaytime(ServerPlayer player) {
        try {
            int ticks = player.getStats().getValue(Stats.CUSTOM.get(Stats.PLAY_TIME));
            int seconds = ticks / 20;
            int hours   = seconds / 3600;
            int minutes = (seconds % 3600) / 60;
            return hours + "h " + minutes + "m";
        } catch (Exception e) {
            return "0h 0m";
        }
    }

    private double computeMspt() {
        long[] times = server.getTickTimesNanos();
        if (times == null || times.length == 0) return 0.0;
        long sum = 0;
        for (long t : times) sum += t;
        return (sum / (double) times.length) / 1_000_000.0;
    }

    /** Returns {name, formatted-balance} for the richest online player, or {"-","0"}. */
    private String[] topMoney() {
        ServerPlayer best = null;
        double bestBal = Double.NEGATIVE_INFINITY;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            double b = skullManager.getEconomy().getBalance(p);
            if (b > bestBal) { bestBal = b; best = p; }
        }
        if (best == null) return new String[] { "-", "0" };
        return new String[] {
                best.getGameProfile().getName(),
                SkullManager.formatAmount(bestBal) };
    }

    /** Returns {name, deaths-as-string} for the all-time deaths leader, or {"-","0"}. */
    private String[] topDeaths() {
        if (SkullMod.getStorage() == null) return new String[] { "-", "0" };
        var rows = SkullMod.getStorage().topDeaths(1);
        if (rows.isEmpty()) return new String[] { "-", "0" };
        var e = rows.get(0);
        String name = SkullMod.getStorage().getName(e.getKey());
        return new String[] { name == null ? "-" : name, String.valueOf(e.getValue()) };
    }

    // ============================================================
    //  Directive expansion: <a:...> animations and <if:...> conditionals.
    //  Both are evaluated BEFORE simple {placeholder} substitution so the
    //  selected branch / frame can itself reference {placeholders}.
    //
    //  Syntax notes:
    //    • <a:f1|f2|f3>          → cycles through frames
    //    • <if:COND?THEN|ELSE>   → THEN if cond is true, else ELSE
    //  Frames / branches cannot contain '|' or '>' (Round 1 limitation).
    // ============================================================

    /**
     * Replace every <a:f1|f2|...> with one of its frames based on the
     * current {@link #animationStep} divided by the configured frame
     * interval. Unknown / malformed directives are left untouched.
     */
    private String expandAnimations(String text) {
        int from = 0;
        int interval = Math.max(1, Config.TAB_ANIMATION_INTERVAL_TICKS.get()
                / Math.max(1, Config.TAB_REFRESH_TICKS.get()));
        // The animationStep increments once per refresh, so dividing it by
        // (animationIntervalTicks / refreshTicks) yields the frame index.
        int frameIdx = Math.floorDiv(animationStep, interval);
        StringBuilder out = new StringBuilder(text.length());
        while (true) {
            int start = text.indexOf("<a:", from);
            if (start < 0) { out.append(text, from, text.length()); break; }
            int end = text.indexOf('>', start + 3);
            if (end < 0) { out.append(text, from, text.length()); break; }
            out.append(text, from, start);
            String body = text.substring(start + 3, end);
            String[] frames = body.split("\\|", -1);
            if (frames.length == 0) {
                out.append(text, start, end + 1);
            } else {
                int i = Math.floorMod(frameIdx, frames.length);
                out.append(frames[i]);
            }
            from = end + 1;
        }
        return out.toString();
    }

    /**
     * Replace every <if:COND?THEN|ELSE> with THEN or ELSE based on the
     * condition. Malformed directives are left as-is. ELSE is optional —
     * <if:cond?THEN> with no '|' uses the empty string for ELSE.
     */
    private String expandConditionals(String text, ServerPlayer viewer, PlayerStats s) {
        int from = 0;
        StringBuilder out = new StringBuilder(text.length());
        while (true) {
            int start = text.indexOf("<if:", from);
            if (start < 0) { out.append(text, from, text.length()); break; }
            int end = text.indexOf('>', start + 4);
            if (end < 0) { out.append(text, from, text.length()); break; }
            String body = text.substring(start + 4, end); // "COND?THEN|ELSE"
            int q = body.indexOf('?');
            if (q < 0) {
                out.append(text, from, end + 1);
                from = end + 1;
                continue;
            }
            String cond = body.substring(0, q).trim();
            String rest = body.substring(q + 1);
            int pipe = rest.indexOf('|');
            String thenBranch = (pipe < 0) ? rest : rest.substring(0, pipe);
            String elseBranch = (pipe < 0) ? ""   : rest.substring(pipe + 1);
            out.append(text, from, start);
            out.append(evalCondition(cond, viewer, s) ? thenBranch : elseBranch);
            from = end + 1;
        }
        return out.toString();
    }

    /**
     * Tiny condition evaluator used by {@link #expandConditionals}. Returns
     * {@code false} for any unrecognised / malformed condition (fail-soft —
     * we never want a typo in tab.toml to throw and break the whole tab).
     */
    private boolean evalCondition(String cond, ServerPlayer viewer, PlayerStats s) {
        if (cond == null || cond.isEmpty()) return false;
        try {
            String c = cond.toLowerCase(Locale.ROOT);
            if (c.equals("op"))    return viewer.hasPermissions(2);
            if (c.equals("notop")) return !viewer.hasPermissions(2);
            if (c.startsWith("world=")) {
                return s.world.equalsIgnoreCase(c.substring(6).trim());
            }
            // Generic numeric: <field><op><number>, supports >, <, >=, <=, =, ==
            return evalNumeric(c, s, server.getPlayerList().getPlayerCount());
        } catch (Exception e) {
            return false;
        }
    }

    private boolean evalNumeric(String c, PlayerStats s, int online) {
        // Order matters: check longer operators (>=, <=, ==) before single-char.
        String[] ops = { ">=", "<=", "==", ">", "<", "=" };
        String op = null;
        int opIdx = -1;
        for (String candidate : ops) {
            int i = c.indexOf(candidate);
            if (i > 0) { op = candidate; opIdx = i; break; }
        }
        if (op == null) return false;
        String field = c.substring(0, opIdx).trim();
        double rhs;
        try { rhs = Double.parseDouble(c.substring(opIdx + op.length()).trim()); }
        catch (NumberFormatException nfe) { return false; }
        double lhs;
        switch (field) {
            case "bal": case "balance": lhs = s.bal; break;
            case "kills":   lhs = s.kills; break;
            case "deaths":  lhs = s.deaths; break;
            case "lives":   lhs = s.livesCount; break;
            case "online":  lhs = online; break;
            case "perm": case "permission": lhs = s.permLevel; break;
            default: return false;
        }
        switch (op) {
            case ">":  return lhs >  rhs;
            case "<":  return lhs <  rhs;
            case ">=": return lhs >= rhs;
            case "<=": return lhs <= rhs;
            case "=": case "==": return lhs == rhs;
            default: return false;
        }
    }

    private double computeTps() {
        long[] times = server.getTickTimesNanos();
        if (times == null || times.length == 0) return 20.0;
        long sum = 0;
        for (long t : times) sum += t;
        double meanMs = (sum / (double) times.length) / 1_000_000.0;
        if (meanMs <= 0) return 20.0;
        return Math.min(20.0, 1000.0 / meanMs);
    }

    private static ChatFormatting parseColor(String name) {
        if (name == null) return ChatFormatting.WHITE;
        ChatFormatting c = ChatFormatting.getByName(name.toLowerCase(Locale.ROOT));
        return c != null ? c : ChatFormatting.WHITE;
    }

    /**
     * Returns the colorized skull marker (e.g. "§4☠") for a player, or
     * the empty string when the player has no skull / the skull system
     * isn't available. The result is meant to be inlined into a row's
     * format string before {@code colorize()} runs, so it uses § codes
     * directly. A trailing §r resets formatting so the skull color
     * doesn't bleed into following text.
     */
    private String skullMark(UUID uuid) {
        if (uuid == null || skullManager == null) return "";
        if (!skullManager.hasSkull(uuid)) return "";
        ChatFormatting color = parseColor(Config.SKULL_COLOR.get());
        String symbol = Config.SKULL_SYMBOL.get();
        return "\u00a7" + color.getChar() + symbol + "\u00a7r";
    }

    /**
     * Decorates a player name with a trailing skull marker when the
     * row's format string does NOT already contain an explicit
     * {@code {skull}} placeholder. Lets existing tab.toml configs
     * (written before {skull} was added) automatically show skulls in
     * the leaderboard without requiring any config edits, while still
     * letting users place {skull} manually for custom positioning.
     */
    private String skullDecoratedName(String format, String rawName, UUID uuid) {
        if (rawName == null) rawName = "";
        if (format != null && format.contains("{skull}")) return rawName;
        String mark = skullMark(uuid);
        return mark.isEmpty() ? rawName : (rawName + " " + mark);
    }

    /** Stable per-slot UUID so repeated sends update (not duplicate) the same slot. */
    private static UUID slotUuid(int index) {
        return UUID.nameUUIDFromBytes(("skullmod-tab-slot-" + index).getBytes());
    }

    /** Clear the tab header/footer for a player (called when leaving). */
    public void clearForPlayer(ServerPlayer player) {
        player.connection.send(new ClientboundTabListPacket(Component.empty(), Component.empty()));
        onPlayerLeave(player);
    }

    // ============================================================
    //  4-column server-info layout.
    //
    //  Vanilla MC tab is column-major:
    //    indices  0..19 = column 1
    //    indices 20..39 = column 2
    //    indices 40..59 = column 3
    //    indices 60..79 = column 4
    //
    //  Default split: columns 1..3 = online players sorted by money balance,
    //  column 4 = all-time top deaths.
    // ============================================================
    private static final int TAB_ROWS = 20;
    private static final int TAB_COLS = 4;
    private static final int TAB_SIZE = TAB_ROWS * TAB_COLS; // 80

    /**
     * Build a flat RowData list (length TAB_SIZE) for the configured layout:
     *   • Money side (columns 0..moneyCols-1): online players by balance,
     *     descending. First slot of column 0 = "Players X/Y" header.
     *   • Deaths side (columns moneyCols..TAB_COLS-1): all-time top deaths,
     *     including offline players. First slot of the deaths column = header.
     */
    private List<RowData> buildColumnSlots(ServerPlayer viewer, int fakeBudget) {
        RowData[] grid = new RowData[TAB_SIZE];
        for (int i = 0; i < TAB_SIZE; i++) grid[i] = RowData.empty("");

        boolean lbOn = Config.TAB_LEADERBOARDS_ENABLED.get();
        if (!lbOn) {
            List<? extends String> raw = Config.TAB_CUSTOM_SLOTS.get();
            if (raw != null) {
                int n = Math.min(raw.size(), TAB_SIZE);
                for (int i = 0; i < n; i++) {
                    grid[i] = RowData.empty(raw.get(i) == null ? "" : raw.get(i));
                }
            }
            return new ArrayList<>(Arrays.asList(grid));
        }

        int moneyCols  = clamp(Config.TAB_LB_MONEY_COLUMNS.get(), 1, TAB_COLS - 1);
        int deathsCols = TAB_COLS - moneyCols;
        int maxIndex = Math.min(TAB_SIZE, fakeBudget) - 1;

        List<RowData> money  = buildOnlineBalanceRows();
        List<RowData> deaths = buildAllTimeDeathsRows();

        String moneyHeader  = applyPlaceholders(Config.TAB_LB_MONEY_HEADER.get(), viewer);
        String deathsHeader = applyPlaceholders(Config.TAB_LB_DEATHS_HEADER.get(), viewer);

        // ---- Money columns (0..moneyCols-1) ----
        // Header takes slot 0 of column 0 only. Subsequent rows fill
        // contiguously across the money columns (column-major order).
        int moneyCapacity = moneyCols * TAB_ROWS - 1; // -1 for the header
        placeIfRoom(grid, 0, maxIndex, RowData.empty(moneyHeader));

        int written = 0;
        for (int i = 0; i < money.size() && written < moneyCapacity; i++) {
            // Slot index = 1 + written, but mapped column-major:
            //   linear[written] → grid index = column-major position from slot 1.
            int slotInMoneyArea = 1 + written; // 1..moneyCapacity
            int col = slotInMoneyArea / TAB_ROWS;
            int row = slotInMoneyArea % TAB_ROWS;
            int gridIdx = col * TAB_ROWS + row;
            placeIfRoom(grid, gridIdx, maxIndex, money.get(i));
            written++;
        }

        // ---- Deaths columns (moneyCols..TAB_COLS-1) ----
        if (deathsCols > 0) {
            int deathsBase = moneyCols * TAB_ROWS;
            int deathsCapacity = deathsCols * TAB_ROWS - 1; // -1 for the header
            placeIfRoom(grid, deathsBase, maxIndex, RowData.empty(deathsHeader));

            int dWritten = 0;
            for (int i = 0; i < deaths.size() && dWritten < deathsCapacity; i++) {
                int slotInDeathsArea = 1 + dWritten;
                int col = slotInDeathsArea / TAB_ROWS;
                int row = slotInDeathsArea % TAB_ROWS;
                int gridIdx = deathsBase + col * TAB_ROWS + row;
                placeIfRoom(grid, gridIdx, maxIndex, deaths.get(i));
                dWritten++;
            }
        }

        return new ArrayList<>(Arrays.asList(grid));
    }

    private static int clamp(int v, int lo, int hi) {
        if (v < lo) return lo;
        if (v > hi) return hi;
        return v;
    }

    private static void placeIfRoom(RowData[] grid, int idx, int maxIndex, RowData value) {
        if (idx < 0 || idx > maxIndex || idx >= grid.length) return;
        grid[idx] = value == null ? RowData.empty("") : value;
    }

    /**
     * Build rows for the online-players money columns. Online players only,
     * sorted by current balance, descending. Format from
     * {@link Config#TAB_LB_MONEY_FORMAT}.
     */
    private List<RowData> buildOnlineBalanceRows() {
        List<ServerPlayer> online = new ArrayList<>(server.getPlayerList().getPlayers());
        if (online.isEmpty()) return List.of();

        // Snapshot (player, balance) and sort desc.
        List<Map.Entry<ServerPlayer, Double>> ranked = new ArrayList<>(online.size());
        for (ServerPlayer p : online) {
            double bal = skullManager.getEconomy().getBalance(p);
            ranked.add(Map.entry(p, bal));
        }
        ranked.sort(Comparator.<Map.Entry<ServerPlayer, Double>>comparingDouble(Map.Entry::getValue).reversed());

        String fmt = Config.TAB_LB_MONEY_FORMAT.get();
        String sym = Config.CURRENCY_SYMBOL.get();
        int top = Config.TAB_LEADERBOARD_SIZE.get();
        int n = Math.min(ranked.size(), top);
        List<RowData> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            var e = ranked.get(i);
            ServerPlayer p = e.getKey();
            String text = fmt
                    .replace("{rank}",    String.valueOf(i + 1))
                    .replace("{name}",    skullDecoratedName(fmt, p.getGameProfile().getName(), p.getUUID()))
                    .replace("{skull}",   skullMark(p.getUUID()))
                    .replace("{balance}", SkullManager.formatAmount(e.getValue()))
                    .replace("{symbol}",  sym);
            out.add(new RowData(text, p.getUUID()));
        }
        return out;
    }

    /**
     * Build rows for the all-time deaths column. Includes offline players
     * (uses cached usernames from {@code ModStorage}). Format from
     * {@link Config#TAB_LB_DEATHS_FORMAT}.
     */
    private List<RowData> buildAllTimeDeathsRows() {
        if (SkullMod.getStorage() == null) return List.of();
        int top = Config.TAB_LEADERBOARD_SIZE.get();
        String fmt = Config.TAB_LB_DEATHS_FORMAT.get();
        var rows = SkullMod.getStorage().topDeaths(top);
        List<RowData> out = new ArrayList<>(rows.size());
        for (int i = 0; i < rows.size(); i++) {
            var e = rows.get(i);
            UUID uuid = e.getKey();
            String name = SkullMod.getStorage().getName(uuid);
            int kills = SkullMod.getStorage().getKills(uuid);
            String text = fmt
                    .replace("{rank}",   String.valueOf(i + 1))
                    .replace("{name}",   skullDecoratedName(fmt, name, uuid))
                    .replace("{skull}",  skullMark(uuid))
                    .replace("{deaths}", String.valueOf(e.getValue()))
                    .replace("{kills}",  String.valueOf(kills));
            // Pass the UUID so online players' faces show in the deaths column too.
            out.add(new RowData(text, e.getKey()));
        }
        return out;
    }
}
