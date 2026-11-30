package com.ironlootfilter;

import com.google.inject.Provides;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.inject.Inject;
import net.runelite.api.*;
import net.runelite.api.events.*;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.callback.RenderCallback;
import net.runelite.client.callback.RenderCallbackManager;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.input.KeyManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.util.HotkeyListener;
import net.runelite.client.util.Text;

@PluginDescriptor(name = "Iron Loot Filter", description = "Hides ground loot your account cannot pick up. Covers every ironman type; group ironmen keep seeing their group's drops", tags = {"ironman", "iron", "uim", "hcim", "gim", "group", "ground", "items", "loot", "hide", "clutter"})
public class IronLootFilterPlugin extends Plugin
{
    private static final int ABSENT = 0, TAKEABLE = 1, BLOCKED = 2;
    private static final int[] NO_IDS = new int[0];

    @Inject private Client client;
    @Inject private ClientThread clientThread;
    @Inject private ConfigManager configManager;
    @Inject private IronLootFilterConfig config;
    @Inject private ItemManager itemManager;
    @Inject private KeyManager keyManager;
    @Inject private RenderCallbackManager renderCallbacks;
    /** Read from the render path, replaced wholesale on the client thread. */
    private volatile Rules rules = Rules.INACTIVE;
    /** Sorted and never mutated in place, so the render path can read it off-thread. */
    private volatile int[] excludedIds = NO_IDS;
    private volatile boolean revealing;
    private volatile boolean stale = true;
    /** Client thread only. Resolving a name reads the item cache, which the render path must not. */
    private final Set<Integer> classified = new HashSet<>();
    private Exclusions exclusions = Exclusions.NONE;

    /**
     * Unbound by default. Someone who has not asked for this should never have hidden loot appear
     * under their cursor because they happened to hold a key.
     */
    private final HotkeyListener revealListener = new HotkeyListener(() -> config.revealKey())
    {
        @Override public void hotkeyPressed() { revealing = true; }
        @Override public void hotkeyReleased() { revealing = false; }
        @Override public void focusLost() { super.focusLost(); revealing = false; }
    };

    /**
     * An ItemLayer is a TileObject rather than a Renderable, so it arrives through drawObject and
     * never through addEntity. It carries the items it is about to draw, so the decision is made
     * here from live state: a setting change or a pile changing hands shows up on the next frame
     * with nothing to recalculate or invalidate.
     */
    private final RenderCallback renderCallback = new RenderCallback()
    {
        @Override public boolean drawObject(Scene scene, TileObject object)
        { return !(object instanceof ItemLayer) || drawLayer((ItemLayer) object); }
    };

    @Provides IronLootFilterConfig provideConfig(ConfigManager configManager)
    { return configManager.getConfig(IronLootFilterConfig.class); }

    @Override protected void startUp()
    {
        stale = true;
        renderCallbacks.register(renderCallback);
        keyManager.registerKeyListener(revealListener);
        clientThread.invoke(this::apply);
    }
    @Override protected void shutDown()
    {
        renderCallbacks.unregister(renderCallback);
        keyManager.unregisterKeyListener(revealListener);
        rules = Rules.INACTIVE;
        revealing = false;
    }

    // Settings arrive on the Swing thread and a slider or a spammed checkbox can post several in a
    // row, so the change is only flagged here and picked up once on the next client tick.
    @Subscribe public void onConfigChanged(ConfigChanged event)
    {
        if (IronLootFilterConfig.GROUP.equals(event.getGroup())) stale = true;
    }
    @Subscribe public void onVarbitChanged(VarbitChanged event)
    {
        if (event.getVarbitId() == VarbitID.IRONMAN) stale = true;
    }
    @Subscribe public void onGameStateChanged(GameStateChanged event)
    {
        stale = true;
    }
    @Subscribe public void onItemSpawned(ItemSpawned event)
    {
        classify(event.getItem().getId());
    }
    @Subscribe public void onClientTick(ClientTick event)
    {
        if (stale) apply();
    }
    @Subscribe public void onMenuEntryAdded(MenuEntryAdded event)
    {
        Rules current = rules;
        if (!current.active) return;
        MenuEntry entry = event.getMenuEntry();
        MenuAction type = entry.getType();
        if (!isGroundItemAction(type)) return;
        int itemId = entry.getIdentifier();
        if (!ownershipBlocked(entry.getParam0(), entry.getParam1(), itemId, current)) return;
        if (revealing)
        {
            // Examine is the one option a ground item always has exactly once, so the offer is
            // attached there rather than repeated on every Take.
            if (type == MenuAction.EXAMINE_ITEM_GROUND) offerListChange(entry, itemId);
            return;
        }
        if (isExcluded(itemId) || !current.hideMenuEntries) return;
        if (type == MenuAction.EXAMINE_ITEM_GROUND && !current.hideExamine) return;
        client.getMenu().removeMenuEntry(entry);
    }

    /** Client thread only. */
    private void apply()
    {
        stale = false;
        int accountType = client.getGameState() == GameState.LOGGED_IN ? client.getVarbitValue(VarbitID.IRONMAN) : Takeable.NORMAL_ACCOUNT;
        boolean active = Takeable.isRestricted(accountType) || config.testOnNormalAccount();
        rules = active ? new Rules(true, config.hideModels(), config.hideMenuEntries(), config.hideExamine(), config.groupDropsTakeable()) : Rules.INACTIVE;

        exclusions = Exclusions.parse(config.excludedItems());
        classified.clear();
        excludedIds = NO_IDS;
        rescan();
    }

    /**
     * Names are resolved once per item ID as it is seen, but an edited list has to catch up with
     * what is already lying around, which only happens when the list changes or the scene does.
     */
    private void rescan()
    {
        if (exclusions.isEmpty() || client.getGameState() != GameState.LOGGED_IN) return;
        WorldView view = client.getTopLevelWorldView(); if (view == null) return;
        Scene scene = view.getScene(); if (scene == null) return;
        for (Tile[][] plane : scene.getTiles())
            for (Tile[] column : plane)
                for (Tile tile : column)
                {
                    if (tile == null) continue;
                    List<TileItem> items = tile.getGroundItems(); if (items == null) continue;
                    for (int i = 0; i < items.size(); i++) classify(items.get(i).getId());
                }
    }

    /** Client thread only. */
    private void classify(int itemId)
    {
        if (exclusions.isEmpty() || !classified.add(itemId)) return;
        ItemComposition composition = itemManager.getItemComposition(itemId);
        if (composition != null && exclusions.matches(composition.getName())) exclude(itemId);
    }

    private void exclude(int itemId)
    {
        int[] current = excludedIds;
        int at = Arrays.binarySearch(current, itemId);
        if (at >= 0) return;
        at = -at - 1;
        int[] next = new int[current.length + 1];
        System.arraycopy(current, 0, next, 0, at);
        next[at] = itemId;
        System.arraycopy(current, at, next, at + 1, current.length - at);
        excludedIds = next;
    }

    private boolean isExcluded(int itemId)
    { return Arrays.binarySearch(excludedIds, itemId) >= 0; }

    private void offerListChange(MenuEntry examine, int itemId)
    {
        boolean listed = isExcluded(itemId);
        client.getMenu().createMenuEntry(0)
            .setOption(listed ? "Rehide" : "Never hide")
            .setTarget(examine.getTarget())
            .setType(MenuAction.RUNELITE_LOW_PRIORITY)
            .onClick(clicked -> editList(itemId, !listed));
    }

    private void editList(int itemId, boolean add)
    {
        ItemComposition composition = itemManager.getItemComposition(itemId);
        if (composition == null) return;
        String name = composition.getName();
        String current = config.excludedItems();
        List<String> names;
        if (add)
        {
            names = new ArrayList<>(Text.fromCSV(current == null ? "" : current));
            names.add(name);
        }
        else
        {
            names = Exclusions.without(current, name);
        }
        configManager.setConfiguration(IronLootFilterConfig.GROUP, "excludedItems", Text.toCSV(names));
    }

    /**
     * A pile draws at most three items, and those are the only ones on screen to hide. A tile
     * holding anything still takeable is left alone; once that item goes, the next frame hides
     * what remains.
     */
    private boolean drawLayer(ItemLayer layer)
    {
        Rules current = rules;
        if (!current.active || !current.hideModels || revealing) return true;
        int bottom = verdict(layer.getBottom(), current), middle = verdict(layer.getMiddle(), current), top = verdict(layer.getTop(), current);
        if (bottom == TAKEABLE || middle == TAKEABLE || top == TAKEABLE) return true;
        return bottom != BLOCKED && middle != BLOCKED && top != BLOCKED;
    }

    private int verdict(Renderable renderable, Rules rules)
    {
        if (!(renderable instanceof TileItem)) return ABSENT;
        TileItem item = (TileItem) renderable;
        // A listed item counts as takeable, which keeps the whole pile drawn around it.
        if (isExcluded(item.getId())) return TAKEABLE;
        return Takeable.canTake(true, item.getOwnership(), rules.groupDropsTakeable) ? TAKEABLE : BLOCKED;
    }

    /**
     * Ownership only, so the caller can tell a listed item apart from one that was never blocked.
     * A menu entry carries the item ID but not the stack, so a tile holding two stacks of one ID
     * under different owners cannot be told apart. Such an entry counts as takeable.
     */
    private boolean ownershipBlocked(int sceneX, int sceneY, int itemId, Rules current)
    {
        WorldView view = client.getTopLevelWorldView(); if (view == null) return false;
        Scene scene = view.getScene(); if (scene == null) return false;
        Tile[][][] tiles = scene.getTiles();
        int plane = view.getPlane();
        if (plane < 0 || plane >= tiles.length || sceneX < 0 || sceneX >= tiles[plane].length || sceneY < 0 || sceneY >= tiles[plane][sceneX].length) return false;
        Tile tile = tiles[plane][sceneX][sceneY]; if (tile == null) return false;
        List<TileItem> items = tile.getGroundItems(); if (items == null) return false;
        boolean blocked = false;
        for (int i = 0; i < items.size(); i++)
        {
            TileItem item = items.get(i);
            if (item.getId() != itemId) continue;
            if (Takeable.canTake(true, item.getOwnership(), current.groupDropsTakeable)) return false;
            blocked = true;
        }
        return blocked;
    }

    private static boolean isGroundItemAction(MenuAction action)
    {
        switch (action)
        {
            case GROUND_ITEM_FIRST_OPTION:
            case GROUND_ITEM_SECOND_OPTION:
            case GROUND_ITEM_THIRD_OPTION:
            case GROUND_ITEM_FOURTH_OPTION:
            case GROUND_ITEM_FIFTH_OPTION:
            case WIDGET_TARGET_ON_GROUND_ITEM:
            case EXAMINE_ITEM_GROUND:
                return true;
            default:
                return false;
        }
    }

    /** One snapshot so the render path reads a consistent set rather than five separate fields. */
    private static final class Rules
    {
        static final Rules INACTIVE = new Rules(false, false, false, false, false);
        final boolean active, hideModels, hideMenuEntries, hideExamine, groupDropsTakeable;
        Rules(boolean active, boolean hideModels, boolean hideMenuEntries, boolean hideExamine, boolean groupDropsTakeable)
        { this.active = active; this.hideModels = hideModels; this.hideMenuEntries = hideMenuEntries; this.hideExamine = hideExamine; this.groupDropsTakeable = groupDropsTakeable; }
    }
}
