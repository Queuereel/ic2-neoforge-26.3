package ic2.neoforge;

import com.mojang.authlib.GameProfile;
import ic2.core.block.personal.IPersonalBlock;
import ic2.core.item.EnvItemHandler;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.Direction;
import net.minecraft.world.Container;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.ResourceHandlerUtil;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.item.VanillaContainerWrapper;
import net.neoforged.neoforge.transfer.item.WorldlyContainerWrapper;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jetbrains.annotations.Nullable;

/** Item transfer through NeoForge's resource handlers; simulation rolls back a transaction. */
public final class NeoItemHandler implements EnvItemHandler {
  private record Inventory(ResourceHandler<ItemResource> handler, Direction side)
      implements AdjacentInventory {
    @Override
    public Direction getSide() {
      return side;
    }
  }

  private static ResourceHandler<ItemResource> wrap(Container container, Direction side) {
    return container instanceof WorldlyContainer worldly
        ? new WorldlyContainerWrapper(worldly, side)
        : VanillaContainerWrapper.of(container);
  }

  private static @Nullable Inventory lookup(BlockEntity target, Direction side, GameProfile accessor) {
    if (target == null) return null;
    // Do not fall through to public storage if a personal inventory rejects its accessor.
    if (target instanceof IPersonalBlock personal && accessor != null) {
      if (!personal.permitsAccess(accessor)) return null;
      Container inventory = personal.getPrivilegedInventory(accessor);
      return inventory == null ? null : new Inventory(wrap(inventory, side), side);
    }
    if (target.getLevel() != null) {
      var handler =
          target
              .getLevel()
              .getCapability(
                  Capabilities.Item.BLOCK, target.getBlockPos(), target.getBlockState(), target, side);
      if (handler != null) return new Inventory(handler, side);
    }
    return target instanceof Container container ? new Inventory(wrap(container, side), side) : null;
  }

  private static @Nullable Inventory unwrap(AdjacentInventory inventory) {
    if (inventory == null) return null;
    if (inventory instanceof Inventory result) return result;
    throw new IllegalArgumentException("Inventory belongs to a different platform");
  }

  @Override
  public int fetch(BlockEntity source, ItemStack stack, boolean simulate) {
    if (stack.isEmpty()) return 0;
    ItemResource resource = ItemResource.of(stack);
    int extracted = 0;
    try (var tx = Transaction.openRoot()) {
      for (var adjacent : getAdjacentInventories(source)) {
        extracted += unwrap(adjacent).handler.extract(resource, stack.getCount() - extracted, tx);
        if (extracted == stack.getCount()) break;
      }
      if (!simulate) tx.commit();
    }
    return extracted;
  }

  @Override
  public int deposit(
      BlockEntity target, Direction side, ItemStack stack, GameProfile accessor, boolean simulate) {
    return deposit(lookup(target, side, accessor), stack, simulate);
  }

  @Override
  public int deposit(AdjacentInventory adjacent, ItemStack stack, boolean simulate) {
    var inventory = unwrap(adjacent);
    if (inventory == null || stack.isEmpty()) return 0;
    try (var tx = Transaction.openRoot()) {
      int inserted = inventory.handler.insert(ItemResource.of(stack), stack.getCount(), tx);
      if (!simulate) tx.commit();
      return inserted;
    }
  }

  @Override
  public int distribute(BlockEntity source, ItemStack stack, boolean simulate) {
    if (stack.isEmpty()) return 0;
    ItemResource resource = ItemResource.of(stack);
    int inserted = 0;
    try (var tx = Transaction.openRoot()) {
      for (var adjacent : getAdjacentInventories(source)) {
        inserted += unwrap(adjacent).handler.insert(resource, stack.getCount() - inserted, tx);
        if (inserted == stack.getCount()) break;
      }
      if (!simulate) tx.commit();
    }
    return inserted;
  }

  @Override
  public @Nullable AdjacentInventory getAdjacentInventory(BlockEntity source, Direction side) {
    if (source.getLevel() == null) return null;
    var target = source.getLevel().getBlockEntity(source.getBlockPos().relative(side));
    GameProfile accessor = source instanceof IPersonalBlock personal ? personal.getOwner() : null;
    var adjacent = lookup(target, side.getOpposite(), accessor);
    return adjacent == null ? null : new Inventory(adjacent.handler, side);
  }

  @Override
  public List<? extends AdjacentInventory> getAdjacentInventories(BlockEntity source) {
    var inventories = new ArrayList<Inventory>();
    var seen = Collections.newSetFromMap(new IdentityHashMap<ResourceHandler<ItemResource>, Boolean>());
    for (var direction : Direction.values()) {
      var inventory = unwrap(getAdjacentInventory(source, direction));
      if (inventory != null && seen.add(inventory.handler)) inventories.add(inventory);
    }
    return inventories;
  }

  @Override
  public AdjacentInventory wrapInventory(BlockEntity target, Direction side) {
    return lookup(target, side, null);
  }

  @Override
  public int transfer(AdjacentInventory from, AdjacentInventory to, int maxAmount) {
    return transfer(from, to, maxAmount, stack -> true);
  }

  @Override
  public int transfer(
      AdjacentInventory from, AdjacentInventory to, int maxAmount, Predicate<ItemStack> filter) {
    var source = unwrap(from);
    var target = unwrap(to);
    if (source == null || target == null || source.handler == target.handler || maxAmount <= 0) {
      return 0;
    }
    try (var tx = Transaction.openRoot()) {
      int moved =
          ResourceHandlerUtil.move(
              source.handler, target.handler, resource -> filter.test(resource.toStack()), maxAmount, tx);
      tx.commit();
      return moved;
    }
  }
}
