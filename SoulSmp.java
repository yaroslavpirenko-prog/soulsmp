package fan.soulsmp;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DecoratedPotBlock;
import net.minecraft.world.level.block.ShelfBlock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class SoulSmp implements ModInitializer {
    public static final Logger LOGGER = LoggerFactory.getLogger("soulsmp");

    @Override
    public void onInitialize() {
        ServerLifecycleEvents.SERVER_STARTED.register(SoulStore::load);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> SoulStore.save());
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> SoulLogic.reset());
        ServerTickEvents.END_SERVER_TICK.register(SoulLogic::tick);

        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof ItemEntity item) {
                SoulLogic.track(item);
            }
        });

        ServerPlayerEvents.COPY_FROM.register((oldPlayer, newPlayer, alive) -> {
            if (!alive) {
                SoulLogic.onRespawn(oldPlayer, newPlayer);
            }
        });

        UseItemCallback.EVENT.register((player, level, hand) -> {
            ItemStack stack = player.getItemInHand(hand);
            if (player instanceof ServerPlayer serverPlayer && !player.isSpectator() && SoulItems.isSoul(stack)) {
                SoulLogic.wound(serverPlayer, stack);
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        });

        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (!(player instanceof ServerPlayer serverPlayer) || player.isSpectator()) {
                return InteractionResult.PASS;
            }
            Block block = level.getBlockState(hit.getBlockPos()).getBlock();
            ItemStack stack = player.getItemInHand(hand);
            if (hand == InteractionHand.MAIN_HAND && block == Blocks.LODESTONE && SoulItems.isScroll(stack)) {
                boolean done = SoulLogic.banish(serverPlayer);
                resync(serverPlayer);
                return done ? InteractionResult.SUCCESS : InteractionResult.FAIL;
            }
            if (SoulItems.isSoul(stack) && (block instanceof DecoratedPotBlock || block instanceof ShelfBlock)) {
                resync(serverPlayer);
                return InteractionResult.FAIL;
            }
            return InteractionResult.PASS;
        });

        // Душу нельзя отдать мобу, положить в рамку или на стойку.
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (player instanceof ServerPlayer serverPlayer && !(entity instanceof Player)
                    && SoulItems.isSoul(player.getItemInHand(hand))) {
                resync(serverPlayer);
                return InteractionResult.FAIL;
            }
            return InteractionResult.PASS;
        });

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                dispatcher.register(Commands.literal("soul")
                        .executes(context -> {
                            ServerPlayer player = context.getSource().getPlayerOrException();
                            SoulStore.PlayerData data = SoulStore.get(player.getUUID());
                            context.getSource().sendSuccess(() -> Component.literal(
                                    "Прочность твоей души: " + (SoulStore.durability() - data.wounds)
                                            + " из " + SoulStore.durability()), false);
                            return 1;
                        })
                        .then(Commands.literal("restore")
                                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                                .then(Commands.argument("player", EntityArgument.player())
                                        .executes(context -> {
                                            ServerPlayer target = EntityArgument.getPlayer(context, "player");
                                            SoulLogic.restore(target);
                                            context.getSource().sendSuccess(() -> Component.literal(
                                                    "Душа восстановлена: " + target.getScoreboardName()), true);
                                            return 1;
                                        })))));
    }

    /** Клиент мог уже "потратить" предмет у себя, присылаем ему настоящий инвентарь. */
    private static void resync(ServerPlayer player) {
        player.containerMenu.sendAllDataToRemote();
    }
}
