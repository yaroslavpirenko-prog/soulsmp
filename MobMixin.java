package fan.soulsmp.mixin;

import fan.soulsmp.SoulItems;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Mob.class)
public abstract class MobMixin {
    @Redirect(method = "aiStep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Mob;wantsToPickUp(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/item/ItemStack;)Z"))
    private boolean soulsmp$mobsIgnoreSouls(Mob mob, ServerLevel level, ItemStack stack) {
        return !SoulItems.isSoul(stack) && mob.wantsToPickUp(level, stack);
    }
}
