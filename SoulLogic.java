package fan.soulsmp;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.level.GameType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class SoulLogic {
    private static final List<Item> RITUAL_ITEMS = List.of(
            Items.CREAKING_HEART, Items.ENDER_EYE, Items.NETHERITE_INGOT, Items.SCULK_CATALYST,
            Items.GOAT_HORN, Items.DRIED_GHAST, Items.OMINOUS_BOTTLE, Items.SPONGE);

    private static final Set<ItemEntity> DROPPED = new HashSet<>();
    private static final Map<UUID, Integer> LAST_WOUND = new HashMap<>();

    private SoulLogic() {
    }

    public static void reset() {
        DROPPED.clear();
        LAST_WOUND.clear();
    }

    public static void track(ItemEntity entity) {
        if (SoulItems.isSoul(entity.getItem())) {
            entity.setInvulnerable(true);
            DROPPED.add(entity);
        }
    }

    public static void tick(MinecraftServer server) {
        for (ItemEntity entity : new ArrayList<>(DROPPED)) {
            ItemStack stack = entity.getItem();
            if (entity.isRemoved() || !SoulItems.isSoul(stack)) {
                DROPPED.remove(entity);
                continue;
            }
            UUID owner = SoulItems.owner(stack);
            boolean stale = isStale(stack);
            boolean expiring = entity.getAge() >= 5900;
            boolean inVoid = entity.getY() < entity.level().getMinY() - 16;
            if (stale || expiring || inVoid) {
                entity.discard();
                DROPPED.remove(entity);
                if (!stale) {
                    SoulStore.get(owner).pending = true;
                }
            }
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.isAlive()) {
                tickPlayer(server, player);
            }
        }
        if (server.getTickCount() % 100 == 0) {
            SoulStore.save();
        }
    }

    private static void tickPlayer(MinecraftServer server, ServerPlayer player) {
        SoulStore.PlayerData data = SoulStore.get(player.getUUID());
        data.name = player.getScoreboardName();
        if (!data.granted) {
            data.granted = true;
            data.pending = true;
            SoulStore.save();
        }
        if (data.banished) {
            data.pending = false;
            if (!player.isSpectator()) {
                player.setGameMode(GameType.SPECTATOR);
            }
            return;
        }
        if (data.pending) {
            ItemStack soul = SoulItems.createSoul(player.getUUID(), data.name, data.generation,
                    SoulStore.durability() - data.wounds);
            if (player.getInventory().add(soul)) {
                data.pending = false;
                SoulStore.save();
            }
        }
        ejectFromContainers(player);
        ejectFromBundles(player);

        int souls = countSouls(player);
        if (souls > 0) {
            data.keepFlag = false;
        }
        applyHearts(player, souls);

        // Вместо прозрачности из оригинала: частицы душ вокруг игрока без души.
        if (souls == 0 && server.getTickCount() % 5 == 0) {
            ((ServerLevel) player.level()).sendParticles(ParticleTypes.SOUL,
                    player.getX(), player.getY() + 1.0, player.getZ(), 2, 0.3, 0.6, 0.3, 0.01);
        }
    }

    private static boolean isStale(ItemStack stack) {
        return SoulItems.generation(stack) != SoulStore.get(SoulItems.owner(stack)).generation;
    }

    /** Считает души в инвентаре и на курсоре, заодно удаляя устаревшие копии. */
    private static int countSouls(ServerPlayer player) {
        int count = 0;
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (SoulItems.isSoul(stack)) {
                if (isStale(stack)) {
                    inventory.setItem(i, ItemStack.EMPTY);
                } else {
                    count++;
                }
            }
        }
        ItemStack carried = player.containerMenu.getCarried();
        if (SoulItems.isSoul(carried)) {
            if (isStale(carried)) {
                player.containerMenu.setCarried(ItemStack.EMPTY);
            } else {
                count++;
            }
        }
        return count;
    }

    private static void ejectFromContainers(ServerPlayer player) {
        for (Slot slot : player.containerMenu.slots) {
            if (slot.container != player.getInventory() && SoulItems.isSoul(slot.getItem())) {
                ItemStack soul = slot.getItem().copy();
                slot.set(ItemStack.EMPTY);
                if (!player.getInventory().add(soul)) {
                    player.drop(soul, false);
                }
            }
        }
    }

    private static void ejectFromBundles(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack bundle = inventory.getItem(i);
            BundleContents contents = bundle.get(DataComponents.BUNDLE_CONTENTS);
            if (contents == null) {
                continue;
            }
            List<ItemStack> keep = new ArrayList<>();
            List<ItemStack> souls = new ArrayList<>();
            for (ItemStack inside : contents.itemsCopy()) {
                (SoulItems.isSoul(inside) ? souls : keep).add(inside);
            }
            if (souls.isEmpty()) {
                continue;
            }
            bundle.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(keep));
            for (ItemStack soul : souls) {
                if (!inventory.add(soul)) {
                    player.drop(soul, false);
                }
            }
        }
    }

    /** Без душ 5 сердец, с одной 10, каждая следующая даёт ещё одно. */
    private static void applyHearts(ServerPlayer player, int souls) {
        AttributeInstance health = player.getAttribute(Attributes.MAX_HEALTH);
        if (health == null) {
            return;
        }
        double target = souls == 0 ? 10.0 : 20.0 + 2.0 * (souls - 1);
        if (health.getBaseValue() != target) {
            health.setBaseValue(target);
        }
        if (player.getHealth() > player.getMaxHealth()) {
            player.setHealth(player.getMaxHealth());
        }
    }

    /** Вызывается при смерти. true значит инвентарь не выпадает. */
    public static boolean onDeathDrop(ServerPlayer player) {
        SoulStore.PlayerData data = SoulStore.get(player.getUUID());
        boolean keep = countSouls(player) == 0 && data.keepFlag;
        data.keepFlag = true;
        data.keeping = keep;
        SoulStore.save();
        return keep;
    }

    public static void onRespawn(ServerPlayer oldPlayer, ServerPlayer newPlayer) {
        SoulStore.PlayerData data = SoulStore.get(newPlayer.getUUID());
        if (data.keeping) {
            newPlayer.getInventory().replaceWith(oldPlayer.getInventory());
            data.keeping = false;
            SoulStore.save();
        }
    }

    /** ПКМ по чужой душе: минус одно сердце владельцу. */
    public static void wound(ServerPlayer holder, ItemStack stack) {
        UUID ownerId = SoulItems.owner(stack);
        if (ownerId.equals(holder.getUUID())) {
            tell(holder, "Это твоя душа. Береги её.");
            return;
        }
        if (isStale(stack)) {
            return;
        }
        MinecraftServer server = ((ServerLevel) holder.level()).getServer();
        ServerPlayer owner = server.getPlayerList().getPlayer(ownerId);
        if (owner == null || !owner.isAlive()) {
            tell(holder, "Владельца души сейчас нет в игре.");
            return;
        }
        int now = server.getTickCount();
        Integer last = LAST_WOUND.get(ownerId);
        if (last != null && now - last < 20) {
            return;
        }
        LAST_WOUND.put(ownerId, now);

        SoulStore.PlayerData data = SoulStore.get(ownerId);
        data.wounds++;
        ServerLevel level = (ServerLevel) owner.level();
        level.broadcastDamageEvent(owner, owner.damageSources().magic());

        if (data.wounds >= SoulStore.durability() || owner.getHealth() <= 2.0F) {
            stack.shrink(1);
            data.wounds = 0;
            data.pending = true;
            level.playSound(null, owner.blockPosition(), SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1.0F, 0.6F);
            tell(owner, "Твою душу раздавили.");
            owner.kill(level);
        } else {
            owner.setHealth(owner.getHealth() - 2.0F);
            SoulItems.setUsesLeft(stack, data.name, SoulStore.durability() - data.wounds);
            tell(owner, "Кто-то сжимает твою душу...");
        }
        SoulStore.save();
    }

    /** Ритуал изгнания: свиток в основной руке, душа в левой, ПКМ по лодстоуну. */
    public static boolean banish(ServerPlayer caster) {
        ItemStack scroll = caster.getMainHandItem();
        ItemStack soul = caster.getOffhandItem();
        if (!SoulItems.isSoul(soul) || isStale(soul)) {
            tell(caster, "Возьми чужую душу в левую руку.");
            return false;
        }
        UUID ownerId = SoulItems.owner(soul);
        if (ownerId.equals(caster.getUUID())) {
            tell(caster, "Нельзя изгнать собственную душу.");
            return false;
        }
        Inventory inventory = caster.getInventory();
        List<Integer> found = new ArrayList<>();
        for (Item needed : RITUAL_ITEMS) {
            int index = -1;
            for (int i = 0; i < inventory.getContainerSize(); i++) {
                if (inventory.getItem(i).is(needed)) {
                    index = i;
                    break;
                }
            }
            if (index < 0) {
                tell(caster, "Для ритуала не хватает предмета: " + new ItemStack(needed).getHoverName().getString());
                return false;
            }
            found.add(index);
        }
        for (int index : found) {
            inventory.getItem(index).shrink(1);
        }
        scroll.shrink(1);
        soul.shrink(1);

        SoulStore.PlayerData data = SoulStore.get(ownerId);
        data.banished = true;
        data.pending = false;
        data.generation++;
        SoulStore.save();

        MinecraftServer server = ((ServerLevel) caster.level()).getServer();
        server.getPlayerList().broadcastSystemMessage(
                Component.literal("Душа " + data.name + " изгнана.").withStyle(ChatFormatting.DARK_RED), false);
        return true;
    }

    /** Команда админа: вернуть игроку новую душу, старые копии станут недействительными. */
    public static void restore(ServerPlayer player) {
        SoulStore.PlayerData data = SoulStore.get(player.getUUID());
        if (data.banished) {
            data.banished = false;
            player.setGameMode(GameType.SURVIVAL);
        }
        data.generation++;
        data.wounds = 0;
        data.granted = true;
        data.pending = true;
        SoulStore.save();
    }

    public static void tell(ServerPlayer player, String text) {
        player.displayClientMessage(Component.literal(text).withStyle(ChatFormatting.AQUA), true);
    }
}
