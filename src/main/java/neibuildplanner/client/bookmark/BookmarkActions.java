package neibuildplanner.client.bookmark;

import java.util.List;

import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.item.ItemStack;

import codechicken.lib.gui.GuiDraw;
import codechicken.nei.BookmarkPanel.BookmarkViewMode;
import codechicken.nei.ItemPanels;
import codechicken.nei.ItemQuantityField;
import codechicken.nei.ItemStackAmount;
import codechicken.nei.bookmark.BookmarkGrid;
import codechicken.nei.bookmark.BookmarkItem;
import codechicken.nei.bookmark.BookmarksGridSlot;
import codechicken.nei.recipe.GuiRecipe;
import codechicken.nei.recipe.chain.RecipeChainMath;
import neibuildplanner.client.ChatMessages;
import neibuildplanner.client.ae2.GroupCraftRequester;
import neibuildplanner.client.ae2.TerminalStorage;

public final class BookmarkActions {

    private BookmarkActions() {}

    /**
     * Adds the stack to the default bookmark group even when it is already there. NEI's own bookmark key is a toggle
     * and would remove the existing entry instead.
     */
    public static boolean addAlways(ItemStack hovered) {
        if (hovered == null) {
            return false;
        }

        final java.awt.Point mouse = GuiDraw.getMousePosition();
        ItemStack stack = hovered.copy();

        if (ItemPanels.itemPanel.containsWithSubpanels(mouse.x, mouse.y)) {
            // Item list: use the amount typed into NEI's quantity field, like NEI's own bookmark key does.
            stack = ItemQuantityField.prepareStackWithQuantity(stack, 0);
        }

        ItemPanels.bookmarkPanel.getGrid()
            .addItem(BookmarkItem.of(BookmarkGrid.DEFAULT_GROUP_ID, stack), true);
        return true;
    }

    /** Adds the stacks as a new bookmark group, so the same item can sit in many groups at once. */
    public static void addGroup(List<ItemStack> stacks, String name) {
        if (ItemPanels.bookmarkPanel.addGroup(stacks, (BookmarkViewMode) null, false)) {
            ChatMessages.send("neibuildplanner.chat.group_added", name);
        }
    }

    /** @return the group under the mouse in the bookmark panel, or -1. */
    public static int hoveredGroupId() {
        final BookmarksGridSlot slot = hoveredSlot();

        if (slot != null) {
            return slot.getGroupId();
        }

        final java.awt.Point mouse = GuiDraw.getMousePosition();
        return ItemPanels.bookmarkPanel.contains(mouse.x, mouse.y) ? ItemPanels.bookmarkPanel.getHoveredGroupId(true)
            : -1;
    }

    /**
     * True when the mouse is on a bookmark outside any group. NEI keeps those together in its default group, but they
     * have nothing to do with each other.
     */
    public static boolean isUngroupedItemHovered() {
        final BookmarksGridSlot slot = hoveredSlot();
        return slot != null && slot.getGroupId() == BookmarkGrid.DEFAULT_GROUP_ID;
    }

    private static BookmarksGridSlot hoveredSlot() {
        final java.awt.Point mouse = GuiDraw.getMousePosition();
        return ItemPanels.bookmarkPanel.contains(mouse.x, mouse.y)
            ? ItemPanels.bookmarkPanel.getSlotMouseOver(mouse.x, mouse.y)
            : null;
    }

    /** @param ignoreStorage request the full amounts instead of what storage and inventory lack. */
    public static boolean requestGroupCrafts(GuiContainer gui, boolean ignoreStorage) {
        final int groupId = hoveredGroupId();

        if (groupId < 0) {
            return false;
        }

        final ItemStackAmount required = hoveredRequirements(groupId);

        if (required == null) {
            return false;
        }

        if (!TerminalStorage.isAvailable()) {
            ChatMessages.send("neibuildplanner.chat.craft_no_terminal");
            return true;
        }

        final GuiContainer terminal = underlyingContainer(gui);

        if (terminal != gui) {
            // A recipe page opened from the terminal: go back to the terminal first, as NEE does for Ctrl+click.
            gui.mc.displayGuiScreen(terminal);
        }

        GroupCraftRequester.request(terminal, required, ignoreStorage);
        return true;
    }

    /** @return what the hovered group needs, or only the hovered item when it is in no group. */
    private static ItemStackAmount hoveredRequirements(int groupId) {
        if (isUngroupedItemHovered()) {
            final BookmarksGridSlot slot = hoveredSlot();
            return GroupRequirements.ofItem(slot.getBookmarkItem(), slot.getMultiplier());
        }

        final RecipeChainMath math = ItemPanels.bookmarkPanel.getGrid()
            .createRecipeChainMath(groupId);
        return math == null ? null : GroupRequirements.of(math);
    }

    /** The container a recipe page was opened from, or the GUI itself. */
    public static GuiContainer underlyingContainer(GuiContainer gui) {
        return gui instanceof GuiRecipe ? ((GuiRecipe<?>) gui).firstGui : gui;
    }

    /** True when Alt+C would request crafts: a bookmark or group is hovered and an AE2 terminal is behind the GUI. */
    public static boolean canRequestGroupCrafts(GuiContainer gui) {
        return hoveredGroupId() >= 0 && TerminalStorage.isAvailable()
            && TerminalStorage.isTerminal(underlyingContainer(gui));
    }
}
