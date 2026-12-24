package neibuildplanner.client.planner;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;

import com.gtnewhorizon.structurelib.structure.IStructureElement;
import com.gtnewhorizon.structurelib.structure.IStructureElementChain;

import blockrenderer6343.client.utils.BRUtil;
import blockrenderer6343.client.world.DummyWorld;
import blockrenderer6343.integration.nei.StructureHacks;
import gregtech.api.util.HatchElementBuilder;
import it.unimi.dsi.fastutil.longs.LongSet;
import neibuildplanner.NEIBuildPlanner;

/**
 * Reads what each hint dot accepts from the structure elements behind it. GregTech's hatch builder keeps the item
 * filter that autoplace uses, so the filter can be asked directly instead of guessing from the placed blocks. Touches
 * GregTech classes: only use it for GregTech previews.
 */
final class DotStructureReader {

    /** GregTech lifts its hatch tier cap for trigger stacks of 10 and up. */
    private static final int UNCAPPED_TIER = 64;
    private static final Map<Class<?>, Field> BUILDER_FIELDS = new HashMap<Class<?>, Field>();

    private final Object controller;
    private final ItemStack trigger;
    private final List<HatchElementBuilder<Object>> builders = new ArrayList<HatchElementBuilder<Object>>();
    private final Set<Object> visited = Collections.newSetFromMap(new IdentityHashMap<Object, Boolean>());
    private final DotStructure result = new DotStructure();

    private DotStructureReader(Object controller, ItemStack trigger) {
        this.controller = controller;
        this.trigger = trigger;
    }

    /** @return the structure per hint dot; a dot that can't be read is left out. */
    static Map<Integer, DotStructure> read(Object controller, ItemStack trigger,
        Map<Long, IStructureElement<Object>> elements, Map<Integer, LongSet> dotPositions) {
        final Map<Integer, DotStructure> structures = new HashMap<Integer, DotStructure>();

        for (Map.Entry<Integer, LongSet> entry : dotPositions.entrySet()) {
            try {
                final DotStructureReader reader = new DotStructureReader(controller, trigger);

                for (long position : entry.getValue()) {
                    reader.collect(elements.get(position));
                }

                structures.put(entry.getKey(), reader.finish());
            } catch (Throwable error) {
                NEIBuildPlanner.LOG.error("Could not read what hint dot " + entry.getKey() + " accepts", error);
            }
        }

        return structures;
    }

    @SuppressWarnings("unchecked")
    private void collect(IStructureElement<Object> element) {
        if (element == null || !visited.add(element)) {
            return;
        }

        final HatchElementBuilder<Object> builder = builderOf(element);

        if (builder != null) {
            builders.add(builder);
            return;
        }

        if (element instanceof IStructureElementChain) {
            final IStructureElement<Object>[] fallbacks = ((IStructureElementChain<Object>) element).fallbacks();

            if (fallbacks != null) {
                for (int i = 0, count = fallbacks.length; i < count; i++) {
                    collect(fallbacks[i]);
                }
            }

            return;
        }

        final IStructureElement<Object> channelBacking = ChannelWrappers.unwrap(element);
        final IStructureElement<Object> inner = channelBacking != null ? channelBacking
            : StructureHacks.getUnderlyingElement(controller, element);

        if (inner != null && inner != element) {
            collect(inner);
        } else if (result.casing == null) {
            result.casing = blockOf(element);
        }
    }

    private ItemStack blockOf(IStructureElement<Object> element) {
        try {
            final IStructureElement.BlocksToPlace blocks = element
                .getBlocksToPlace(controller, DummyWorld.INSTANCE, 0, 0, 0, trigger, BRUtil.AUTO_PLACE_ENVIRONMENT);

            if (blocks == null || blocks.getStacks() == null) {
                return null;
            }

            final Iterator<ItemStack> stacks = blocks.getStacks()
                .iterator();
            final ItemStack first = stacks.hasNext() ? stacks.next() : null;

            if (first == null || first.getItem() == null) {
                return null;
            }

            final ItemStack block = first.copy();
            block.stackSize = 1;
            return block;
        } catch (RuntimeException exception) {
            return null; // Some elements only answer inside a real world; the dot then has no known casing.
        }
    }

    private DotStructure finish() {
        final List<ItemStack> hatches = HatchCatalog.machineSpecificHatches();
        final List<Predicate<ItemStack>> filters = new ArrayList<Predicate<ItemStack>>();

        for (int i = 0, count = builders.size(); i < count; i++) {
            final HatchElementBuilder<Object> builder = builders.get(i);
            final Predicate<ItemStack> filter = filterOf(builder);

            if (filter == null) {
                continue;
            }

            filters.add(filter);

            // Without a "reject" condition nothing counts the hatches, so autoplace never stops adding them.
            if (builder.getReject() == null) {
                result.fills.add(new DotStructure.Fill(filter, intendedHatch(builder, filter, hatches)));
            }
        }

        final Set<String> families = new HashSet<String>();

        for (int i = 0, count = hatches.size(); i < count; i++) {
            final ItemStack hatch = hatches.get(i);
            final String family = HatchCatalog.familyOf(hatch);

            if (families.contains(family)) {
                continue;
            }

            for (int j = 0, filterCount = filters.size(); j < filterCount; j++) {
                if (filters.get(j)
                    .test(hatch)) {
                    families.add(family);
                    result.specificHatches.add(hatch);
                    break;
                }
            }
        }

        return result;
    }

    /** The accepted hatch named like the builder's own description ("Data Access Hatch"), or null. */
    private static ItemStack intendedHatch(HatchElementBuilder<Object> builder, Predicate<ItemStack> filter,
        List<ItemStack> hatches) {
        final List<String> keys = builder.getDescriptionNames() == null ? null
            : builder.getDescriptionNames()
                .get();

        // Several descriptions mean several kinds, none of them the intended one.
        if (keys == null || keys.size() != 1) {
            return null;
        }

        final String name = StatCollector.translateToLocal(keys.get(0));

        for (int i = 0, count = hatches.size(); i < count; i++) {
            final ItemStack hatch = hatches.get(i);

            if (name.equals(hatch.getDisplayName()) && filter.test(hatch)) {
                return hatch;
            }
        }

        return null;
    }

    /** The builder's item filter with the tier cap lifted, or null when it has none. Never throws. */
    private Predicate<ItemStack> filterOf(HatchElementBuilder<Object> builder) {
        if (builder.getHatchItemFilter() == null) {
            return null;
        }

        final ItemStack uncapped = trigger.copy();
        uncapped.stackSize = UNCAPPED_TIER;

        try {
            final Predicate<ItemStack> filter = builder.getHatchItemFilter()
                .apply(controller, uncapped);
            return stack -> {
                try {
                    return filter.test(stack);
                } catch (RuntimeException exception) {
                    return false;
                }
            };
        } catch (RuntimeException exception) {
            return null;
        }
    }

    /** GregTech's hatch elements are anonymous classes inside the builder, holding it in a synthetic field. */
    @SuppressWarnings("unchecked")
    private static HatchElementBuilder<Object> builderOf(IStructureElement<?> element) {
        final Class<?> type = element.getClass();

        if (!BUILDER_FIELDS.containsKey(type)) {
            Field found = null;
            final Field[] fields = type.getDeclaredFields();

            for (int i = 0, count = fields.length; i < count; i++) {
                if (HatchElementBuilder.class.isAssignableFrom(fields[i].getType())) {
                    found = fields[i];
                    found.setAccessible(true);
                    break;
                }
            }

            BUILDER_FIELDS.put(type, found);
        }

        final Field field = BUILDER_FIELDS.get(type);

        try {
            return field == null ? null : (HatchElementBuilder<Object>) field.get(element);
        } catch (IllegalAccessException exception) {
            return null;
        }
    }
}
