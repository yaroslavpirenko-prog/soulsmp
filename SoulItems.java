package fan.soulsmp;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;

import java.util.List;
import java.util.UUID;

/** Душа и свиток это обычные предметы с меткой, поэтому мод на клиенте не нужен. */
public final class SoulItems {
    private static final String OWNER = "soul_owner";
    private static final String GENERATION = "soul_generation";
    private static final String SCROLL = "banishment_scroll";

    private SoulItems() {
    }

    public static ItemStack createSoul(UUID owner, String ownerName, int generation, int usesLeft) {
        ItemStack stack = new ItemStack(Items.ECHO_SHARD);
        CompoundTag tag = new CompoundTag();
        tag.putString(OWNER, owner.toString());
        tag.putString(GENERATION, Integer.toString(generation));
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        stack.set(DataComponents.MAX_STACK_SIZE, 1);
        stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        stack.set(DataComponents.ITEM_NAME,
                Component.literal("Душа " + ownerName).withStyle(ChatFormatting.AQUA));
        setUsesLeft(stack, ownerName, usesLeft);
        return stack;
    }

    public static void setUsesLeft(ItemStack stack, String ownerName, int usesLeft) {
        stack.set(DataComponents.LORE, new ItemLore(List.of(
                Component.literal("Привязана к " + ownerName).withStyle(ChatFormatting.GRAY),
                Component.literal("Прочность: " + usesLeft).withStyle(ChatFormatting.DARK_AQUA))));
    }

    private static CompoundTag data(ItemStack stack) {
        CustomData custom = stack.get(DataComponents.CUSTOM_DATA);
        return custom == null ? new CompoundTag() : custom.copyTag();
    }

    public static boolean isSoul(ItemStack stack) {
        return !stack.isEmpty() && owner(stack) != null;
    }

    public static UUID owner(ItemStack stack) {
        String raw = data(stack).getStringOr(OWNER, "");
        if (raw.isEmpty()) {
            return null;
        }
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public static int generation(ItemStack stack) {
        try {
            return Integer.parseInt(data(stack).getStringOr(GENERATION, "0"));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public static boolean isScroll(ItemStack stack) {
        return !stack.isEmpty() && data(stack).getBooleanOr(SCROLL, false);
    }
}
