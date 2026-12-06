package ic2.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import ic2.core.event.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Tells IC2 tools a player broke a block.
 *
 * <p>NeoForge has an event before a player break but none after it. Both removal paths of
 * {@code destroyBlock} (with and without drops) go through the patched {@code removeBlock}, which
 * runs the block's destroy hook; IC2 is notified right after a successful removal, before drops.
 */
@Mixin(ServerPlayerGameMode.class)
abstract class ServerPlayerGameModeMixin {
  @Shadow protected ServerLevel level;
  @Shadow @Final protected ServerPlayer player;

  @WrapOperation(
      method = "destroyBlock",
      at =
          @At(
              value = "INVOKE",
              target =
                  "Lnet/minecraft/server/level/ServerPlayerGameMode;removeBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;ZLnet/minecraft/world/item/ItemStack;)Z"),
      require = 2)
  private boolean ic2$notifyAfterBreak(
      ServerPlayerGameMode self,
      BlockPos pos,
      BlockState state,
      boolean canHarvest,
      ItemStack tool,
      Operation<Boolean> original) {
    BlockEntity blockEntity = level.getBlockEntity(pos);
    boolean removed = original.call(self, pos, state, canHarvest, tool);
    if (removed) {
      EventHandler.afterBlockBreak(level, player, pos, state, blockEntity);
    }
    return removed;
  }
}
