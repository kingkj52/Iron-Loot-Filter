package com.ironlootfilter;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.Keybind;

/**
 * Display preferences, stored by RuneLite so they survive a restart.
 * <p>
 * Nothing here changes what the account is allowed to pick up; the settings only decide how much
 * of what the server has already refused is drawn or offered.
 */
@ConfigGroup(IronLootFilterConfig.GROUP)
public interface IronLootFilterConfig extends Config
{
	String GROUP = "ironlootfilter";

	@ConfigItem(
		keyName = "hideModels",
		name = "Hide the item models",
		description = "Stop drawing piles that hold nothing you can pick up. A pile holding one of"
			+ " your own items stays visible until that item is gone",
		position = 0
	)
	default boolean hideModels()
	{
		return true;
	}

	@ConfigItem(
		keyName = "hideMenuEntries",
		name = "Remove the take options",
		description = "Drop Take entries for items you cannot pick up, so left click falls through to"
			+ " whatever is underneath and they never appear on right click",
		position = 1
	)
	default boolean hideMenuEntries()
	{
		return true;
	}

	@ConfigItem(
		keyName = "hideExamine",
		name = "Remove examine too",
		description = "Also drop the Examine entry for those items",
		position = 2
	)
	default boolean hideExamine()
	{
		return true;
	}

	@ConfigItem(
		keyName = "groupDropsTakeable",
		name = "Group drops are takeable",
		description = "Treat group owned items as yours. Turn this off if you are not a group ironman"
			+ " and still see group owned items you cannot take",
		position = 3
	)
	default boolean groupDropsTakeable()
	{
		return true;
	}

	@ConfigItem(
		keyName = "excludedItems",
		name = "Never hide these",
		description = "Comma separated item names to leave visible whoever dropped them, for shared"
			+ " loot such as the Dawnbringer. Capitals, apostrophes, hyphens and spacing are ignored,"
			+ " and * matches anything. Rehide removes every entry that matches the item",
		position = 4
	)
	default String excludedItems()
	{
		return "Dawnbringer";
	}

	@ConfigItem(
		keyName = "revealKey",
		name = "Hold to reveal",
		description = "A key to hold to turn the filter off while it is down. Right clicking loot"
			+ " while it is held offers Never hide, or Rehide for anything already on the list."
			+ " Unbound by default, which also means no extra right click options",
		position = 5
	)
	default Keybind revealKey()
	{
		return Keybind.NOT_SET;
	}

	@ConfigItem(
		keyName = "testOnNormalAccount",
		name = "Filter on a normal account",
		description = "Apply the ironman rules on an account that has no restrictions. Only useful for"
			+ " checking the plugin works before taking it to an ironman",
		position = 6
	)
	default boolean testOnNormalAccount()
	{
		return false;
	}
}
