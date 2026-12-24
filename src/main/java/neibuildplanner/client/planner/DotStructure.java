package neibuildplanner.client.planner;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import net.minecraft.item.ItemStack;

/** What the structure definition says about one hint dot, beyond what the preview happened to place there. */
final class DotStructure {

    /** A part of the dot that takes any number of hatches of one kind, so the preview puts one in every free spot. */
    static final class Fill {

        final Predicate<ItemStack> accepts;
        /** The hatch this part is meant for, or null when that isn't clear from the structure. */
        final ItemStack intended;

        Fill(Predicate<ItemStack> accepts, ItemStack intended) {
            this.accepts = accepts;
            this.intended = intended;
        }
    }

    /** The block for positions without a hatch, or null when only hatches fit. */
    ItemStack casing;
    final List<Fill> fills = new ArrayList<Fill>();
    /** One item of each machine-specific hatch kind the dot accepts, placed in the preview or not. */
    final List<ItemStack> specificHatches = new ArrayList<ItemStack>();
}
