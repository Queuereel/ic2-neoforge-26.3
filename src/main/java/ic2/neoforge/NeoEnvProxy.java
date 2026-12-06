package ic2.neoforge;

import com.mojang.authlib.GameProfile;
import com.mojang.serialization.MapCodec;
import ic2.api.crops.CropCard;
import ic2.api.crops.Crops;
import ic2.api.energy.ProfileEvent;
import ic2.api.event.ExplosionEvent;
import ic2.api.event.Ic2EventBus;
import ic2.api.event.RetextureEvent;
import ic2.api.item.IElectricItem;
import ic2.core.IC2;
import ic2.core.Ic2ItemGroupType;
import ic2.core.fluid.EnvFluidHandler;
import ic2.core.item.BlockItemEnergyStorage;
import ic2.core.item.ElectricItemManager;
import ic2.core.item.EnvItemHandler;
import ic2.core.item.ItemCropSeed;
import ic2.core.item.armor.ItemArmorFluidTank;
import ic2.core.network.GrowingBuffer;
import ic2.core.proxy.EnvProxy;
import ic2.core.ref.Ic2Items;
import ic2.core.util.StackUtil;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiFunction;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CookingFuel;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.block.state.properties.WoodType;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.levelgen.GenerationStep.Decoration;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.foliageplacers.FoliagePlacer;
import net.minecraft.world.level.levelgen.feature.foliageplacers.FoliagePlacerType;
import net.minecraft.world.level.levelgen.placement.PlacementModifier;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.providers.number.floats.ResolvableFloat;
import net.minecraft.world.level.storage.loot.providers.number.ints.ResolvableInt;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.ModifyDefaultComponentsEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/**
 * NeoForge implementation of {@link EnvProxy}.
 *
 * <p>Registrations write straight into the vanilla registries: every caller runs inside the
 * {@code RegisterEvent} pass driven by {@link Ic2NeoForge}, when NeoForge keeps all registries
 * open. Context-sensitive block queries use NeoForge's level-aware block-state hooks.
 */
public final class NeoEnvProxy implements EnvProxy {
  private static final boolean IS_CLIENT = FMLEnvironment.getDist() == Dist.CLIENT;

  /** Work needing item stacks, deferred until the registries and item components are bound. */
  private static final List<Runnable> afterRegistryInit = new ArrayList<>();

  /** Fuel values applied to the item prototypes when NeoForge builds default components. */
  private static final Map<Item, Integer> BURN_TIMES = new IdentityHashMap<>();

  private static boolean registryInitComplete;

  /** Runs once after vanilla binds item components, including on a remote client's first join. */
  public static synchronized void completeRegistryInit() {
    if (registryInitComplete || !componentsBound()) return;
    registryInitComplete = true;
    List<Runnable> pending = new ArrayList<>(afterRegistryInit);
    afterRegistryInit.clear();
    for (Runnable runnable : pending) {
      runnable.run();
    }
  }

  /**
   * Tag reload posts {@code TagsUpdatedEvent} from inside component binding, before holders have a
   * component map. Item stacks created then throw.
   */
  private static boolean componentsBound() {
    try {
      return net.minecraft.world.item.Items.STONE.builtInRegistryHolder().components() != null;
    } catch (NullPointerException ignored) {
      return false;
    }
  }

  /** Applies {@link #registerBurnTime} entries; registered on the mod event bus. */
  static void applyBurnTimes(ModifyDefaultComponentsEvent event) {
    BURN_TIMES.forEach(
        (item, ticks) ->
            event.modify(
                item,
                (components, context, ignored) ->
                    components.set(
                        DataComponents.COOKING_FUEL,
                        new CookingFuel(
                            new ResolvableInt.Constant(ticks), new ResolvableFloat.Constant(1.0F)))));
  }

  @Override
  public boolean isClientEnv() {
    return IS_CLIENT;
  }

  @Override
  public boolean isFabricEnv() {
    return false;
  }

  @Override
  public boolean isForgeEnv() {
    return true;
  }

  @Override
  public MinecraftServer getServer() {
    return ServerLifecycleHooks.getCurrentServer();
  }

  @Override
  public void registerBlock(Identifier id, Block block) {
    Registry.register(BuiltInRegistries.BLOCK, id, block);
  }

  @Override
  public <T extends BlockEntity> BlockEntityType<T> registerBlockEntity(
      Identifier id, BiFunction<BlockPos, BlockState, T> factory, Block... blocks) {
    return Registry.register(
        BuiltInRegistries.BLOCK_ENTITY_TYPE, id, new BlockEntityType<>(factory::apply, Set.of(blocks)));
  }

  @Override
  public <T extends AbstractContainerMenu> MenuType<T> registerScreenHandler(
      Identifier id, BiFunction<Integer, Inventory, T> factory) {
    return Registry.register(
        BuiltInRegistries.MENU, id, new MenuType<>(factory::apply, FeatureFlags.DEFAULT_FLAGS));
  }

  @Override
  public <T extends AbstractContainerMenu> MenuType<T> registerExtendedScreenHandler(
      Identifier id, EnvProxy.ExtendedClientScreenHandlerFactory<T> factory) {
    // The client reads the opening data written by openHandledScreen from the same buffer.
    return Registry.register(BuiltInRegistries.MENU, id, IMenuTypeExtension.create(factory::create));
  }

  @Override
  public void registerItem(Identifier id, Item item) {
    Registry.register(BuiltInRegistries.ITEM, id, item);
  }

  @Override
  public void registerEntity(Identifier id, EntityType<?> type) {
    Registry.register(BuiltInRegistries.ENTITY_TYPE, id, type);
  }

  @Override
  public WoodType registerSignType(String name) {
    return WoodType.register(new WoodType("ic2:" + name, BlockSetType.OAK));
  }

  @Override
  public void registerStatusEffect(Identifier id, MobEffect effect) {
    Registry.register(BuiltInRegistries.MOB_EFFECT, id, effect);
  }

  @Override
  public void registerFlammableBlock(Block block, int igniteOdds, int burnOdds) {
    ((FireBlock) Blocks.FIRE).setFlammable(block, igniteOdds, burnOdds);
  }

  @Override
  public SoundEvent registerSoundEvent(String id) {
    Identifier identifier = IC2.getIdentifier(id);
    return Registry.register(
        BuiltInRegistries.SOUND_EVENT, identifier, SoundEvent.createVariableRangeEvent(identifier));
  }

  @Override
  public GameEvent registerGameEvent(String id, int range) {
    Identifier identifier = IC2.getIdentifier(id);
    return Registry.register(BuiltInRegistries.GAME_EVENT, identifier, new GameEvent(range));
  }

  @Override
  public CompletableFuture<Holder<Feature>> registerConfiguredFeature(
      Identifier id, Feature feature) {
    // Configured and placed features are datapack entries loaded from data/ic2/worldgen. A direct
    // holder remains available to callers constructing a feature before datapacks load.
    return CompletableFuture.completedFuture(Holder.direct(feature));
  }

  @Override
  public void registerPlacedFeature(
      Identifier id, CompletableFuture<Holder<Feature>> feature, List<PlacementModifier> modifiers) {
    // Placed features are datapack entries (data/ic2/worldgen/placed_feature); nothing to register.
  }

  @Override
  public void attachPlacedFeatureToBiome(
      Identifier id, EnvProxy.BiomeSelector selector, Decoration step) {
    NeoBiomeModifier.add(id, selector, step);
  }

  @Override
  public void registerPlacementModifierType(
      Identifier id, MapCodec<? extends PlacementModifier> type) {
    Registry.register(BuiltInRegistries.PLACEMENT_MODIFIER_TYPE, id, type);
  }

  @Override
  public <T extends FoliagePlacer> FoliagePlacerType<T> registerFoliagePlacer(
      Identifier id, MapCodec<T> codec) {
    return Registry.register(
        BuiltInRegistries.FOLIAGE_PLACER_TYPE, id, new FoliagePlacerType<>(codec));
  }

  @Override
  public <T extends Recipe<?>> RecipeType<T> registerRecipeType(Identifier id) {
    RecipeType<T> type =
        new RecipeType<T>() {
          @Override
          public String toString() {
            return id.toString();
          }
        };
    return Registry.register(BuiltInRegistries.RECIPE_TYPE, id, type);
  }

  @Override
  public void registerRecipeSerializer(Identifier id, RecipeSerializer<?> serializer) {
    Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, id, serializer);
  }

  @Override
  public void runAfterRegistryInit(Runnable runnable) {
    synchronized (NeoEnvProxy.class) {
      if (registryInitComplete) {
        runnable.run();
      } else {
        afterRegistryInit.add(runnable);
      }
    }
  }

  @Override
  public CreativeModeTab createItemGroup(
      Identifier id, Supplier<ItemStack> iconSupplier, Ic2ItemGroupType groupType) {
    CreativeModeTab tab =
        CreativeModeTab.builder()
            .title(Component.translatable("itemGroup." + id.getNamespace() + "." + id.getPath()))
            .icon(iconSupplier)
            .displayItems((params, output) -> fillItemGroup(groupType, output))
            .build();
    return Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, id, tab);
  }

  private static void fillItemGroup(Ic2ItemGroupType groupType, CreativeModeTab.Output output) {
    List<Supplier<Item>> items = Ic2Items.CREATIVE_TAB_ITEMS.get(groupType);
    if (items != null) {
      items.sort(Comparator.comparing(s -> BuiltInRegistries.ITEM.getKey(s.get()).toString()));
      for (Supplier<Item> itemSupplier : items) {
        Item item = itemSupplier.get();
        output.accept(new ItemStack(item));
        if (item instanceof IElectricItem) {
          output.accept(ElectricItemManager.getCharged(item, Double.POSITIVE_INFINITY));
        }
        if (item instanceof BlockItemEnergyStorage energyItem) {
          ItemStack chargedStack = new ItemStack(item);
          StackUtil.updateNbtData(chargedStack, tag -> tag.putDouble("energy", energyItem.maxEnergy));
          output.accept(chargedStack);
        }
        if (item instanceof ItemArmorFluidTank tankItem) {
          ItemStack filledStack = new ItemStack(item);
          tankItem.fillTank(filledStack);
          output.accept(filledStack);
        }
      }
    }

    if (groupType == Ic2ItemGroupType.FARMING) {
      for (CropCard crop : Crops.instance.getCrops()) {
        output.accept(ItemCropSeed.generateItemStackFromValues(crop, 1, 1, 1, 4));
      }
    }
  }

  @Override
  public EnvFluidHandler createFluidStackHandler() {
    if (IS_CLIENT) return ClientServices.createFluidHandler();
    return new NeoFluidHandler();
  }

  /** Keeps client subclasses out of the common factory's verification and stack-map frames. */
  private static final class ClientServices {
    static EnvFluidHandler createFluidHandler() {
      return new ic2.neoforge.client.NeoClientFluidHandler();
    }
  }

  @Override
  public EnvItemHandler createItemHandler() {
    return new NeoItemHandler();
  }

  @Override
  public float getBlastResistance(
      BlockState state, BlockGetter world, BlockPos pos, Explosion explosion) {
    return state.getExplosionResistance(world, pos, explosion);
  }

  @Override
  public boolean isFlammable(BlockState state, Level world, BlockPos pos, Direction side) {
    return state.isFlammable(world, pos, side);
  }

  @Override
  public BlockState rotate(BlockState state, LevelAccessor world, BlockPos pos, Rotation rotation) {
    return state.rotate(world, pos, rotation);
  }

  @Override
  public boolean hasRecipeRemainder(ItemStack stack) {
    return stack.getItem().getCraftingRemainder(stack) != null;
  }

  @Override
  public ItemStack getRecipeRemainder(ItemStack stack) {
    var remainder = stack.getItem().getCraftingRemainder(stack);
    return remainder == null ? ItemStack.EMPTY : remainder.create();
  }

  @Override
  public void registerBurnTime(ItemLike item, int ticks) {
    BURN_TIMES.put(item.asItem(), ticks);
  }

  @Override
  public int getBurnTime(ItemStack stack) {
    CookingFuel fuel = stack.get(DataComponents.COOKING_FUEL);
    if (fuel == null) return 0;
    if (fuel.burnTime() instanceof ResolvableInt.Constant constant) return constant.value();
    MinecraftServer server = getServer();
    if (server == null) return 0;
    // This legacy ItemInfo query has no machine position. Use an empty context for
    // registry-backed item fuel values; actual providers still resolve through server data.
    LootContext context =
        new LootContext.Builder(
                new LootParams.Builder(server.overworld()).create(LootContextParamSets.EMPTY))
            .create(Optional.empty());
    return ResolvableInt.getFromItem(
        stack, DataComponents.COOKING_FUEL, CookingFuel::burnTime, context, 0);
  }

  @Override
  public boolean biomeHasType(Holder<Biome> biome, EnvProxy.BiomeType type) {
    return biome.is(biomeTag(type));
  }

  private static TagKey<Biome> biomeTag(EnvProxy.BiomeType type) {
    return switch (type) {
      case COLD -> Tags.Biomes.IS_COLD;
      case HOT -> Tags.Biomes.IS_HOT;
      case DRY -> Tags.Biomes.IS_DRY;
      case WET -> Tags.Biomes.IS_WET;
      case DENSE -> Tags.Biomes.IS_DENSE_VEGETATION;
      case SPARSE -> Tags.Biomes.IS_SPARSE_VEGETATION;
      case RARE -> Tags.Biomes.IS_RARE;
      case PLATEAU -> Tags.Biomes.IS_PLATEAU;
      case MODIFIED ->
          TagKey.create(Registries.BIOME, Identifier.fromNamespaceAndPath("c", "is_modified"));
      case END -> Tags.Biomes.IS_END;
      case NETHER -> Tags.Biomes.IS_NETHER;
      case OVERWORLD -> Tags.Biomes.IS_OVERWORLD;
      case BEACH -> Tags.Biomes.IS_BEACH;
      case CONIFEROUS -> Tags.Biomes.IS_CONIFEROUS_TREE;
      case DEAD -> Tags.Biomes.IS_DEAD;
      case FOREST -> Tags.Biomes.IS_FOREST;
      case HILLS -> Tags.Biomes.IS_HILL;
      case JUNGLE -> Tags.Biomes.IS_JUNGLE;
      case LUSH -> Tags.Biomes.IS_LUSH;
      case MAGICAL -> Tags.Biomes.IS_MAGICAL;
      case MESA -> Tags.Biomes.IS_BADLANDS;
      case MOUNTAIN -> Tags.Biomes.IS_MOUNTAIN;
      case MUSHROOM -> Tags.Biomes.IS_MUSHROOM;
      case OCEAN -> Tags.Biomes.IS_OCEAN;
      case PLAINS -> Tags.Biomes.IS_PLAINS;
      case RIVER -> Tags.Biomes.IS_RIVER;
      case SANDY -> Tags.Biomes.IS_SANDY;
      case SAVANNA -> Tags.Biomes.IS_SAVANNA;
      case SNOWY -> Tags.Biomes.IS_SNOWY;
      case SPOOKY -> Tags.Biomes.IS_SPOOKY;
      case SWAMP -> Tags.Biomes.IS_SWAMP;
      case VOID -> Tags.Biomes.IS_VOID;
      case WASTELAND -> Tags.Biomes.IS_WASTELAND;
      case WATER -> Tags.Biomes.IS_AQUATIC;
    };
  }

  @Override
  public Collection<EnvProxy.BiomeType> getBiomeTypes(Holder<Biome> biome) {
    EnumSet<EnvProxy.BiomeType> types = EnumSet.noneOf(EnvProxy.BiomeType.class);
    for (EnvProxy.BiomeType type : EnvProxy.BiomeType.values()) {
      if (biomeHasType(biome, type)) types.add(type);
    }
    return types;
  }

  @Override
  public boolean openHandledScreen(Player player, MenuProvider factory, GrowingBuffer data) {
    if (!(player instanceof ServerPlayer serverPlayer)) {
      return false;
    }

    serverPlayer.openMenu(factory, data::writeTo);
    return true;
  }

  @Override
  public boolean isFakePlayer(Player entity) {
    return entity instanceof FakePlayer;
  }

  @Override
  public Player createFakePlayer(ServerLevel world, GameProfile profile) {
    return FakePlayerFactory.get(world, profile);
  }

  @Override
  public void announceProfileLoad(Set<String> loaded, String active) {
    Ic2EventBus.INSTANCE.post(new ProfileEvent.Load(loaded, active));
  }

  @Override
  public void announceProfileSwitch(String from, String to) {
    Ic2EventBus.INSTANCE.post(new ProfileEvent.Switch(from, to));
  }

  @Override
  public boolean announceRetexture(
      Level world,
      BlockPos pos,
      BlockState state,
      Direction side,
      Player player,
      BlockState refState,
      String refVariant,
      Direction refSide,
      int[] refColorMultipliers) {
    RetextureEvent event =
        Ic2EventBus.INSTANCE.post(
            new RetextureEvent(
                world, pos, state, side, player, refState, refVariant, refSide, refColorMultipliers));
    return event.applied;
  }

  @Override
  public boolean announceExplosion(
      Level world,
      Entity entity,
      Vec3 pos,
      double power,
      LivingEntity igniter,
      int radiationRange,
      double rangeLimit) {
    ExplosionEvent event =
        Ic2EventBus.INSTANCE.post(
            new ExplosionEvent(world, entity, pos, power, igniter, radiationRange, rangeLimit));
    return !event.isCanceled();
  }
}
