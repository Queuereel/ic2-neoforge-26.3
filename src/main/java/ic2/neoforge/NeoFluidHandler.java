package ic2.neoforge;

import ic2.core.block.misc.AirBlock;
import ic2.core.block.misc.ConstructionFoamBlock;
import ic2.core.block.misc.HotCoolantBlock;
import ic2.core.block.misc.HotWaterBlock;
import ic2.core.block.misc.HydrogenBlock;
import ic2.core.block.misc.PahoehoeLavaBlock;
import ic2.core.block.misc.SteamBlock;
import ic2.core.block.misc.UUMatterBlock;
import ic2.core.fluid.DensityDrivenFlowingFluid;
import ic2.core.fluid.DensityDrivenFluid;
import ic2.core.fluid.EnvFluidHandler;
import ic2.core.fluid.FluidBeBridge;
import ic2.core.fluid.Ic2FluidBlock;
import ic2.core.fluid.Ic2FluidItem;
import ic2.core.fluid.Ic2FluidStack;
import ic2.core.util.StackUtil;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidType;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.ResourceHandlerUtil;
import net.neoforged.neoforge.transfer.access.ItemAccess;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.item.VanillaContainerWrapper;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import org.apache.commons.lang3.mutable.Mutable;
import org.jetbrains.annotations.Nullable;

/**
 * NeoForge implementation of {@link EnvFluidHandler}.
 *
 * <p>Each IC2 fluid is a source/flowing pair of {@link DensityDrivenFlowingFluid}s with its own
 * {@link FluidType} carrying density, viscosity, temperature and light. Block and item fluid stores
 * are reached through NeoForge's fluid capabilities inside transactions; simulation rolls the
 * transaction back. NeoForge counts fluid in millibuckets, IC2's own unit.
 */
public class NeoFluidHandler implements EnvFluidHandler {
  private static final Map<Fluid, Integer> DENSITY = new HashMap<>();
  private static final Map<Fluid, Integer> VISCOSITY = new HashMap<>();
  private static final Map<Fluid, Boolean> GASEOUS = new HashMap<>();
  private static final Map<Fluid, Identifier> STILL_SPRITES = new HashMap<>();
  private static final Map<Fluid, Identifier> FLOWING_SPRITES = new HashMap<>();
  private static final Map<Fluid, Integer> COLORS = new HashMap<>();

  private static final List<Runnable> PENDING_ITEM_REGISTRATIONS = new ArrayList<>();

  /** Runs item registrations that had to wait for the fluid/block registration pass. */
  public static void registerPendingItems() {
    for (Runnable runnable : PENDING_ITEM_REGISTRATIONS) {
      runnable.run();
    }

    PENDING_ITEM_REGISTRATIONS.clear();
  }

  /** {@return the still sprite declared for {@code fluid}, or {@code null}} */
  public static @Nullable Identifier stillSprite(Fluid fluid) {
    return STILL_SPRITES.get(sourceOf(fluid));
  }

  /** {@return the flowing sprite declared for {@code fluid}, falling back to the still sprite} */
  public static @Nullable Identifier flowingSprite(Fluid fluid) {
    fluid = sourceOf(fluid);
    Identifier flowing = FLOWING_SPRITES.get(fluid);
    return flowing != null ? flowing : STILL_SPRITES.get(fluid);
  }

  /** {@return the tint declared for {@code fluid}, or {@code -1} when unspecified} */
  public static int color(Fluid fluid) {
    Integer color = COLORS.get(sourceOf(fluid));
    return color != null ? color : -1;
  }

  private static Fluid sourceOf(Fluid fluid) {
    return fluid instanceof FlowingFluid flowing ? flowing.getSource() : fluid;
  }

  static FluidResource resourceOf(Ic2FluidStack stack) {
    if (stack == null || stack.isEmpty()) {
      return FluidResource.EMPTY;
    }

    return stack instanceof NeoFluidStack neo ? neo.resource() : FluidResource.of(stack.getFluid());
  }

  private static LiquidBlock createFluidBlock(
      String fluidName, FlowingFluid fluid, BlockBehaviour.Properties properties) {
    return switch (fluidName) {
      case "hot_coolant" -> new HotCoolantBlock(fluid, properties);
      case "air" -> new AirBlock(fluid, properties);
      case "hydrogen" -> new HydrogenBlock(fluid, properties);
      case "hot_water" -> new HotWaterBlock(fluid, properties);
      case "uu_matter" -> new UUMatterBlock(fluid, properties);
      case "construction_foam" -> new ConstructionFoamBlock(fluid, properties);
      case "steam", "superheated_steam" -> new SteamBlock(fluid, properties);
      case "pahoehoe_lava" -> new PahoehoeLavaBlock(fluid, properties);
      default -> new LiquidBlock(fluid, properties);
    };
  }

  @Override
  public EnvFluidHandler.FluidRefs createFluid(
      Identifier id,
      int density,
      int viscosity,
      int luminosity,
      int temperature,
      boolean isGaseous,
      Identifier stillSpriteId,
      Identifier flowingSpriteId,
      int color) {
    EnvFluidHandler.FluidRefs refs = new EnvFluidHandler.FluidRefs(null, null, null, null);

    FluidType type =
        new FluidType(
            FluidType.Properties.create()
                .density(density)
                .viscosity(viscosity)
                .lightLevel(luminosity)
                .temperature(temperature));
    Registry.register(NeoForgeRegistries.FLUID_TYPES, id, type);

    Fluid still = new SourceFluid(refs, type);
    Fluid flowing = new FlowingFluidImpl(refs, type);
    refs.still(still);
    refs.flowing(flowing);

    Registry.register(BuiltInRegistries.FLUID, id, still);
    Registry.register(
        BuiltInRegistries.FLUID,
        Identifier.fromNamespaceAndPath(id.getNamespace(), "flowing_" + id.getPath()),
        flowing);

    DENSITY.put(still, density);
    VISCOSITY.put(still, viscosity);
    GASEOUS.put(still, isGaseous);
    if (stillSpriteId != null) {
      STILL_SPRITES.put(still, stillSpriteId);
    }
    if (flowingSpriteId != null) {
      FLOWING_SPRITES.put(still, flowingSpriteId);
    }
    COLORS.put(still, color);

    Identifier blockId =
        Identifier.fromNamespaceAndPath(id.getNamespace(), "fluid_block_" + id.getPath());
    BlockBehaviour.Properties fluidBlockProperties =
        BlockBehaviour.Properties.ofFullCopy(Blocks.WATER)
            .setId(ResourceKey.create(Registries.BLOCK, blockId))
            .lightLevel(state -> luminosity)
            .noLootTable()
            .noCollision()
            .randomTicks()
            .pushReaction(PushReaction.POPPED);
    LiquidBlock fluidBlock = createFluidBlock(id.getPath(), (FlowingFluid) still, fluidBlockProperties);
    Registry.register(BuiltInRegistries.BLOCK, blockId, fluidBlock);
    refs.block(fluidBlock);

    Identifier bucketId =
        Identifier.fromNamespaceAndPath(id.getNamespace(), id.getPath() + "_bucket");
    // The bucket is an item, so it is registered in the item step that runs after blocks.
    PENDING_ITEM_REGISTRATIONS.add(
        () -> {
          BucketItem bucket =
              new BucketItem(
                  still,
                  new Item.Properties()
                      .setId(ResourceKey.create(Registries.ITEM, bucketId))
                      .craftRemainder(Items.BUCKET)
                      .stacksTo(1));
          Registry.register(BuiltInRegistries.ITEM, bucketId, bucket);
          refs.bucket(bucket);
        });

    return refs;
  }

  @Override
  public Collection<Fluid> getAllFluids() {
    return BuiltInRegistries.FLUID.stream().toList();
  }

  @Override
  public int getDensity(Fluid fluid) {
    return densityOf(fluid);
  }

  private static int densityOf(Fluid fluid) {
    Integer recorded = DENSITY.get(sourceOf(fluid));
    return recorded != null ? recorded : fluid.getFluidType().getDensity();
  }

  @Override
  public int getTemperature(Fluid fluid) {
    return fluid.getFluidType().getTemperature();
  }

  @Override
  public boolean isGaseous(Fluid fluid) {
    Boolean recorded = GASEOUS.get(sourceOf(fluid));
    return recorded != null ? recorded : fluid.getFluidType().isLighterThanAir();
  }

  @Override
  public Identifier getStillSpriteId(Fluid fluid) {
    throw new UnsupportedOperationException("client only");
  }

  @Override
  public Identifier getFlowingSpriteId(Fluid fluid) {
    throw new UnsupportedOperationException("client only");
  }

  @Override
  public int getColor(Fluid fluid) {
    throw new UnsupportedOperationException("client only");
  }

  @Override
  public Ic2FluidStack createFluidStackMb(Fluid fluid, int amount, @Nullable CompoundTag nbt) {
    if (nbt != null && !nbt.isEmpty()) {
      Ic2FluidStack parsed = NeoFluidStack.fromNbt(nbt);
      if (parsed != null && !parsed.isEmpty()) {
        return parsed.copyWithAmountMb(amount);
      }
    }

    return new NeoFluidStack(FluidResource.of(fluid), amount);
  }

  @Override
  public Ic2FluidStack getFluidStack(ItemStack stack) {
    if (StackUtil.isEmpty(stack)) {
      return null;
    }

    Ic2FluidItem fluidItem = fluidItem(stack);
    if (fluidItem != null) {
      // IC2's own containers answer directly. A stacked container deliberately exposes nothing,
      // because IC2 only supports fluid operations on a single cell at a time.
      return stack.getCount() == 1 ? fluidItem.getFluidStack(stack) : Ic2FluidStack.EMPTY;
    }

    Ic2FluidStack[] all = readItemTanks(stack);
    if (all == null) {
      return null;
    }

    for (Ic2FluidStack candidate : all) {
      if (!candidate.isEmpty()) {
        return candidate;
      }
    }

    return Ic2FluidStack.EMPTY;
  }

  @Override
  public Ic2FluidStack[] getFluidStacks(ItemStack stack) {
    if (StackUtil.isEmpty(stack)) {
      return null;
    }

    Ic2FluidItem fluidItem = fluidItem(stack);
    if (fluidItem != null) {
      return new Ic2FluidStack[] {
        stack.getCount() == 1 ? fluidItem.getFluidStack(stack) : Ic2FluidStack.EMPTY
      };
    }

    return readItemTanks(stack);
  }

  private static Ic2FluidStack @Nullable [] readItemTanks(ItemStack stack) {
    ResourceHandler<FluidResource> handler = new ItemSlot(StackUtil.copyWithSize(stack, 1)).fluids();
    if (handler == null) {
      return null;
    }

    List<Ic2FluidStack> tanks = new ArrayList<>();
    for (int index = 0; index < handler.size(); index++) {
      FluidResource resource = handler.getResource(index);
      int amount = handler.getAmountAsInt(index);
      if (!resource.isEmpty() && amount > 0) {
        tanks.add(new NeoFluidStack(resource, amount));
      }
    }

    if (tanks.isEmpty()) {
      tanks.add(Ic2FluidStack.EMPTY);
    }

    return tanks.toArray(new Ic2FluidStack[0]);
  }

  @Override
  public Ic2FluidStack readFluidStack(CompoundTag nbt) {
    return NeoFluidStack.fromNbt(nbt);
  }

  @Override
  public CompoundTag getFluidStackNbt(Ic2FluidStack fs) {
    if (fs instanceof NeoFluidStack neo && !neo.resource().isComponentsPatchEmpty()) {
      CompoundTag ret = new CompoundTag();
      neo.toNbt(ret);
      return ret;
    }

    return null;
  }

  @Override
  public Ic2FluidStack drainMb(
      ItemStack stack, int amount, boolean simulate, @Nullable Mutable<ItemStack> newStack) {
    if (newStack != null) {
      newStack.setValue(stack);
    }

    if (amount < 0) {
      throw new IllegalArgumentException("negative amount");
    }

    if (amount == 0) {
      return Ic2FluidStack.EMPTY;
    }

    Ic2FluidItem fluidItem = fluidItem(stack);
    if (fluidItem != null) {
      return stack.getCount() == 1
          ? fluidItem.drainMb(stack, amount, simulate, newStack)
          : Ic2FluidStack.EMPTY;
    }

    ItemSlot slot = ItemSlot.single(stack);
    ResourceHandler<FluidResource> handler = slot.fluids();
    if (handler == null) {
      return Ic2FluidStack.EMPTY;
    }

    try (Transaction transaction = Transaction.openRoot()) {
      FluidResource resource =
          ResourceHandlerUtil.findExtractableResource(handler, candidate -> true, transaction);
      if (resource == null || resource.isEmpty()) {
        return Ic2FluidStack.EMPTY;
      }

      int drained = handler.extract(resource, amount, transaction);
      if (drained <= 0) {
        return Ic2FluidStack.EMPTY;
      }

      // The slot already holds the resulting container while the transaction is open; a
      // simulation reports it too, so callers can check where the container would go.
      if (newStack != null) {
        newStack.setValue(slot.stack().copy());
      }

      if (!simulate) {
        transaction.commit();
      }

      return new NeoFluidStack(resource, drained);
    }
  }

  @Override
  public int drainMb(
      ItemStack stack, Ic2FluidStack drainFs, boolean simulate, @Nullable Mutable<ItemStack> newStack) {
    if (newStack != null) {
      newStack.setValue(stack);
    }

    if (drainFs == null) {
      throw new IllegalArgumentException("invalid drain medium");
    }

    if (drainFs.isEmpty()) {
      return 0;
    }

    Ic2FluidItem fluidItem = fluidItem(stack);
    if (fluidItem != null) {
      return stack.getCount() == 1 ? fluidItem.drainMb(stack, drainFs, simulate, newStack) : 0;
    }

    return transferItem(stack, drainFs, simulate, newStack, false);
  }

  @Override
  public int fillMb(
      ItemStack stack, Ic2FluidStack fillFs, boolean simulate, @Nullable Mutable<ItemStack> newStack) {
    if (newStack != null) {
      newStack.setValue(stack);
    }

    if (fillFs == null) {
      throw new IllegalArgumentException("invalid fill medium");
    }

    if (fillFs.isEmpty()) {
      return 0;
    }

    Ic2FluidItem fluidItem = fluidItem(stack);
    if (fluidItem != null) {
      return stack.getCount() == 1 ? fluidItem.fillMb(stack, fillFs, simulate, newStack) : 0;
    }

    return transferItem(stack, fillFs, simulate, newStack, true);
  }

  /** Fills or drains a foreign fluid container item; the changed container goes to newStack. */
  private static int transferItem(
      ItemStack stack,
      Ic2FluidStack medium,
      boolean simulate,
      @Nullable Mutable<ItemStack> newStack,
      boolean fill) {
    ItemSlot slot = ItemSlot.single(stack);
    ResourceHandler<FluidResource> handler = slot.fluids();
    if (handler == null) {
      return 0;
    }

    try (Transaction transaction = Transaction.openRoot()) {
      FluidResource resource = resourceOf(medium);
      int moved =
          fill
              ? handler.insert(resource, medium.getAmountMb(), transaction)
              : handler.extract(resource, medium.getAmountMb(), transaction);
      if (moved <= 0) {
        return 0;
      }

      if (newStack != null) {
        newStack.setValue(slot.stack().copy());
      }

      if (!simulate) {
        transaction.commit();
      }

      return moved;
    }
  }

  private static @Nullable Ic2FluidItem fluidItem(ItemStack stack) {
    return stack.getItem() instanceof Ic2FluidItem item ? item : null;
  }

  /**
   * {@return IC2's own fluid block behind {@code be}, or {@code null}}
   *
   * <p>IC2's routing calls its own fluid blocks directly, which keeps their explicit {@code
   * simulate} flag. Foreign block entities go through NeoForge's fluid capability.
   */
  private static @Nullable Ic2FluidBlock blockFluidBlock(
      BlockState state, Level world, BlockPos pos, @Nullable BlockEntity be) {
    if (be instanceof FluidBeBridge bridge) {
      Ic2FluidBlock fluidBlock = bridge.getFluidBlock();
      return fluidBlock != null && fluidBlock.isFluidBlock(state, world, pos, be) ? fluidBlock : null;
    }

    if (be instanceof ic2.core.block.tileentity.Ic2TileEntity tile) {
      return tile.getComponent(ic2.core.block.comp.Fluids.class);
    }

    return null;
  }

  private static @Nullable ResourceHandler<FluidResource> blockHandler(
      BlockState state, Level world, BlockPos pos, @Nullable BlockEntity be, @Nullable Direction side) {
    if (be == null) {
      if (state.hasBlockEntity() && world != null && pos != null) {
        be = world.getBlockEntity(pos);
      }

      if (be == null) {
        return null;
      }
    }

    // FluidHandler#isFluidBlock(state, be, side) inspects a block entity without a world context,
    // so world and pos may be null; fall back to the block entity's own level and position.
    if (pos == null) {
      pos = be.getBlockPos();
    }

    Level level = world != null ? world : be.getLevel();
    return level == null
        ? null
        : level.getCapability(Capabilities.Fluid.BLOCK, pos, state, be, side);
  }

  @Override
  public boolean isFluidBlock(
      BlockState state, Level world, BlockPos pos, BlockEntity be, Direction side) {
    return blockFluidBlock(state, world, pos, be) != null
        || blockHandler(state, world, pos, be, side) != null;
  }

  @Override
  public Ic2FluidStack drainMb(
      BlockState state,
      Level world,
      BlockPos pos,
      BlockEntity be,
      Direction side,
      int amount,
      boolean simulate) {
    if (amount < 0) {
      throw new IllegalArgumentException("negative amount");
    }

    if (amount == 0) {
      return Ic2FluidStack.EMPTY;
    }

    Ic2FluidBlock fluidBlock = blockFluidBlock(state, world, pos, be);
    if (fluidBlock != null) {
      return fluidBlock.drainMb(state, world, pos, be, side, amount, simulate);
    }

    ResourceHandler<FluidResource> handler = blockHandler(state, world, pos, be, side);
    if (handler == null) {
      return null;
    }

    try (Transaction transaction = Transaction.openRoot()) {
      FluidResource resource =
          ResourceHandlerUtil.findExtractableResource(handler, candidate -> true, transaction);
      if (resource == null || resource.isEmpty()) {
        return Ic2FluidStack.EMPTY;
      }

      int drained = handler.extract(resource, amount, transaction);
      if (drained <= 0) {
        return Ic2FluidStack.EMPTY;
      }

      if (!simulate) {
        transaction.commit();
      }

      return new NeoFluidStack(resource, drained);
    }
  }

  @Override
  public int drainMb(
      BlockState state,
      Level world,
      BlockPos pos,
      BlockEntity be,
      Direction side,
      Ic2FluidStack drainFs,
      boolean simulate) {
    if (drainFs == null) {
      throw new IllegalArgumentException("invalid drain medium");
    }

    if (drainFs.isEmpty() || !state.hasBlockEntity()) {
      return 0;
    }

    Ic2FluidBlock fluidBlock = blockFluidBlock(state, world, pos, be);
    if (fluidBlock != null) {
      return fluidBlock.drainMb(state, world, pos, be, side, drainFs, simulate);
    }

    return transferBlock(blockHandler(state, world, pos, be, side), drainFs, simulate, false);
  }

  @Override
  public int fillMb(
      BlockState state,
      Level world,
      BlockPos pos,
      BlockEntity be,
      Direction side,
      Ic2FluidStack fillFs,
      boolean simulate) {
    if (fillFs == null) {
      throw new IllegalArgumentException("invalid fill medium");
    }

    if (fillFs.isEmpty() || !state.hasBlockEntity()) {
      return 0;
    }

    Ic2FluidBlock fluidBlock = blockFluidBlock(state, world, pos, be);
    if (fluidBlock != null) {
      return Math.max(fluidBlock.fillMb(state, world, pos, be, side, fillFs, simulate), 0);
    }

    return transferBlock(blockHandler(state, world, pos, be, side), fillFs, simulate, true);
  }

  private static int transferBlock(
      @Nullable ResourceHandler<FluidResource> handler,
      Ic2FluidStack medium,
      boolean simulate,
      boolean fill) {
    if (handler == null) {
      return 0;
    }

    try (Transaction transaction = Transaction.openRoot()) {
      FluidResource resource = resourceOf(medium);
      int moved =
          fill
              ? handler.insert(resource, medium.getAmountMb(), transaction)
              : handler.extract(resource, medium.getAmountMb(), transaction);
      if (moved > 0 && !simulate) {
        transaction.commit();
      }

      return Math.max(moved, 0);
    }
  }

  @Override
  public Fluid getWorldFluid(BlockState state, Level world, BlockPos pos) {
    return state.getBlock() instanceof LiquidBlock ? state.getFluidState().getType() : null;
  }

  @Override
  public int getWorldFluidLevel(BlockState state, Level world, BlockPos pos) {
    return state.getBlock() instanceof LiquidBlock ? state.getValue(LiquidBlock.LEVEL) : -1;
  }

  @Override
  public Ic2FluidStack drainWorldFluid(
      BlockState state, Level world, BlockPos pos, boolean simulate) {
    if (!(state.getBlock() instanceof LiquidBlock)) {
      return null;
    }

    FluidState fluidState = state.getFluidState();
    if (!fluidState.isSource()) {
      return null;
    }

    Fluid fluid = fluidState.getType();
    if (!simulate) {
      world.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
    }

    return Ic2FluidStack.create(fluid, 1000);
  }

  /**
   * Source/flowing IC2 fluid. The still/flowing/block/bucket cross-references are resolved through
   * the {@link FluidRefs} holder that {@link #createFluid} fills in.
   */
  private abstract static class Ic2FlowingFluid extends DensityDrivenFlowingFluid {
    private final EnvFluidHandler.FluidRefs refs;
    private final FluidType type;

    Ic2FlowingFluid(EnvFluidHandler.FluidRefs refs, FluidType type) {
      this.refs = refs;
      this.type = type;
    }

    @Override
    public FluidType getFluidType() {
      return this.type;
    }

    @Override
    public boolean flowsUpward() {
      return this.refs != null && DENSITY.getOrDefault(this.refs.still(), 1) <= 0;
    }

    @Override
    public boolean canDisplace(Fluid existing) {
      Fluid source = sourceOf(existing);
      // BlockIC2Fluid protects both source and flowing vanilla liquids unless the incoming IC2
      // fluid is denser. Reuse the same canonical densities as the fluid API.
      return source != Fluids.WATER && source != Fluids.LAVA || densityOf(this) > densityOf(source);
    }

    @Override
    public Fluid getFlowing() {
      return this.refs.flowing();
    }

    @Override
    public Fluid getSource() {
      return this.refs.still();
    }

    @Override
    protected boolean canConvertToSource(ServerLevel level) {
      return false;
    }

    @Override
    protected void beforeDestroyingBlock(LevelAccessor level, BlockPos pos, BlockState state) {
      BlockEntity blockEntity = state.hasBlockEntity() ? level.getBlockEntity(pos) : null;
      Block.dropResources(state, level, pos, blockEntity);
    }

    @Override
    protected int getSlopeFindDistance(LevelReader level) {
      return 4;
    }

    @Override
    protected int getDropOff(LevelReader level) {
      return 1;
    }

    @Override
    public int getTickDelay(LevelReader level) {
      // Forge's BlockFluidBase uses viscosity / 200; keep slow IC2 fluids slow.
      return Math.max(1, VISCOSITY.getOrDefault(this.refs.still(), 1000) / 200);
    }

    @Override
    protected float getExplosionResistance() {
      return 100.0F;
    }

    @Override
    protected boolean canBeReplacedWith(
        FluidState state, BlockGetter level, BlockPos pos, Fluid fluid, Direction direction) {
      return direction == (DensityDrivenFluid.isUpward(this) ? Direction.UP : Direction.DOWN);
    }

    @Override
    public Vec3 getFlow(BlockGetter level, BlockPos pos, FluidState state) {
      // BlockFluidBase#modifyAcceleration leaves entities untouched by upward-flowing fluids.
      return DensityDrivenFluid.isUpward(this) ? Vec3.ZERO : super.getFlow(level, pos, state);
    }

    @Override
    public VoxelShape getShape(FluidState state, BlockGetter level, BlockPos pos) {
      if (DensityDrivenFluid.isUpward(this)) {
        float height = state.getHeight(level, pos);
        return Shapes.box(0, 1.0 - height, 0, 1, 1, 1);
      }
      return super.getShape(state, level, pos);
    }

    @Override
    public Item getBucket() {
      BucketItem bucket = this.refs.bucket();
      return bucket != null ? bucket : Items.AIR;
    }

    @Override
    protected BlockState createLegacyBlock(FluidState state) {
      Block block = this.refs.block();
      return block == null
          ? Blocks.AIR.defaultBlockState()
          : block.defaultBlockState().setValue(LiquidBlock.LEVEL, getLegacyLevel(state));
    }

    @Override
    public boolean isSame(Fluid fluid) {
      return fluid == this.refs.still() || fluid == this.refs.flowing();
    }
  }

  private static final class SourceFluid extends Ic2FlowingFluid {
    SourceFluid(EnvFluidHandler.FluidRefs refs, FluidType type) {
      super(refs, type);
    }

    @Override
    public boolean isSource(FluidState state) {
      return true;
    }

    @Override
    public int getAmount(FluidState state) {
      return 8;
    }
  }

  private static final class FlowingFluidImpl extends Ic2FlowingFluid {
    FlowingFluidImpl(EnvFluidHandler.FluidRefs refs, FluidType type) {
      super(refs, type);
    }

    /** Only the flowing variant carries the {@code level} property, as in vanilla's water. */
    @Override
    protected void createFluidStateDefinition(StateDefinition.Builder<Fluid, FluidState> builder) {
      super.createFluidStateDefinition(builder);
      builder.add(LEVEL);
    }

    @Override
    public boolean isSource(FluidState state) {
      return false;
    }

    @Override
    public int getAmount(FluidState state) {
      return state.getValue(LEVEL);
    }
  }

  /**
   * A one-slot item container for running fluid capability operations on a single stack and reading
   * the resulting container back. Unlike {@code ItemAccess.forStack}, the slot may change item, as a
   * bucket does when it is filled.
   */
  private static final class ItemSlot implements ItemAccess {
    private final SimpleContainer container;
    private final ResourceHandler<ItemResource> slot;

    private ItemSlot(ItemStack stack) {
      this.container =
          new SimpleContainer(1) {
            // Keep oversized stacks unclamped; the slot only ever holds what IC2 put in it.
            @Override
            public void setItem(int index, ItemStack item, boolean performSideEffects) {
              getItems().set(index, item);
            }
          };
      this.container.getItems().set(0, stack);
      this.slot = VanillaContainerWrapper.of(this.container);
    }

    /** A copy holding one item of {@code stack}; fluid operations act on a single container. */
    static ItemSlot single(ItemStack stack) {
      return new ItemSlot(StackUtil.copyWithSize(stack, 1));
    }

    @Nullable ResourceHandler<FluidResource> fluids() {
      return stack().isEmpty() ? null : getCapability(Capabilities.Fluid.ITEM);
    }

    ItemStack stack() {
      return this.container.getItem(0);
    }

    @Override
    public ItemResource getResource() {
      return this.slot.getResource(0);
    }

    @Override
    public int getAmount() {
      return this.slot.getAmountAsInt(0);
    }

    @Override
    public int insert(ItemResource resource, int amount, TransactionContext transaction) {
      return this.slot.insert(0, resource, amount, transaction);
    }

    @Override
    public int extract(ItemResource resource, int amount, TransactionContext transaction) {
      return this.slot.extract(0, resource, amount, transaction);
    }
  }
}
