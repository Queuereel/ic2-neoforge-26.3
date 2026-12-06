package ic2.neoforge.client;

import ic2.core.fluid.Ic2FluidStack;
import ic2.core.proxy.ClientEnvProxy;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import org.jspecify.annotations.Nullable;

/**
 * Client registrations. Callers run from registry setup, which can land before or after NeoForge's
 * client registration events, so each registration is applied immediately once its event has fired
 * and queued until then.
 */
public final class NeoClientEnvProxy implements ClientEnvProxy {
  private static final Map<Item, ItemColor> ITEM_COLORS = new IdentityHashMap<>();
  private static final Map<Item, Map<Identifier, ModelPredicate>> ITEM_PREDICATES = new IdentityHashMap<>();
  private static final Map<Identifier, ModelPredicate> GENERIC_PREDICATES = new HashMap<>();
  private static final Map<Block, ChunkSectionLayer> BLOCK_LAYERS = new IdentityHashMap<>();

  private static final List<ScreenRegistration<?>> SCREENS = new ArrayList<>();
  private static final List<BlockColorRegistration> BLOCK_COLORS = new ArrayList<>();
  private static final List<KeyMapping> KEYS = new ArrayList<>();
  private static final List<EntityRegistration<?>> ENTITIES = new ArrayList<>();
  private static final List<BlockEntityRegistration<?, ?>> BLOCK_ENTITIES = new ArrayList<>();

  private static RegisterMenuScreensEvent screensEvent;
  private static RegisterColorHandlersEvent.BlockTintSources blockColorsEvent;
  private static RegisterKeyMappingsEvent keysEvent;
  private static EntityRenderersEvent.RegisterRenderers renderersEvent;

  public static @Nullable ItemColor itemColor(Item item) {
    return ITEM_COLORS.get(item);
  }

  public static @Nullable ModelPredicate modelPredicate(Item item, Identifier id) {
    Map<Identifier, ModelPredicate> predicates = ITEM_PREDICATES.get(item);
    ModelPredicate result = predicates == null ? null : predicates.get(id);
    return result != null ? result : GENERIC_PREDICATES.get(id);
  }

  public static @Nullable ChunkSectionLayer blockLayer(Block block) {
    return BLOCK_LAYERS.get(block);
  }

  static void onScreens(RegisterMenuScreensEvent event) {
    screensEvent = event;
    for (ScreenRegistration<?> registration : SCREENS) {
      registration.apply(event);
    }
    SCREENS.clear();
  }

  static void onBlockColors(RegisterColorHandlersEvent.BlockTintSources event) {
    blockColorsEvent = event;
    for (BlockColorRegistration registration : BLOCK_COLORS) {
      registration.apply(event);
    }
    BLOCK_COLORS.clear();
  }

  static void onKeys(RegisterKeyMappingsEvent event) {
    keysEvent = event;
    for (KeyMapping key : KEYS) {
      event.register(key);
    }
    KEYS.clear();
  }

  static void onRenderers(EntityRenderersEvent.RegisterRenderers event) {
    renderersEvent = event;
    for (EntityRegistration<?> registration : ENTITIES) {
      registration.apply(event);
    }
    ENTITIES.clear();
    for (BlockEntityRegistration<?, ?> registration : BLOCK_ENTITIES) {
      registration.apply(event);
    }
    BLOCK_ENTITIES.clear();
  }

  @Override
  public <H extends AbstractContainerMenu> void registerScreen(MenuType<H> type, ScreenFactory<H> factory) {
    ScreenRegistration<H> registration = new ScreenRegistration<>(type, factory);
    if (screensEvent != null) {
      registration.apply(screensEvent);
    } else {
      SCREENS.add(registration);
    }
  }

  @Override
  public File getMinecraftDir() {
    return FMLPaths.GAMEDIR.get().toFile();
  }

  @Override
  public void registerColorProvider(BlockColor provider, Block... blocks) {
    BlockColorRegistration registration = new BlockColorRegistration(provider, blocks);
    if (blockColorsEvent != null) {
      registration.apply(blockColorsEvent);
    } else {
      BLOCK_COLORS.add(registration);
    }
  }

  @Override
  public void registerColorProvider(ItemColor provider, ItemLike... items) {
    for (ItemLike item : items) {
      ITEM_COLORS.put(item.asItem(), provider);
    }
  }

  @Override
  public void registerKeyBinding(KeyMapping binding) {
    if (keysEvent != null) {
      keysEvent.register(binding);
    } else {
      KEYS.add(binding);
    }
  }

  @Override
  public <E extends BlockEntity, S extends BlockEntityRenderState> void registerBer(
      BlockEntityType<E> type, BlockEntityRendererProvider<? super E, ? super S> factory) {
    registerBlockEntityRenderer(type, factory);
  }

  @Override
  public void registerModelPredicateProvider(Identifier id, ModelPredicate provider) {
    GENERIC_PREDICATES.put(id, provider);
  }

  @Override
  public void registerModelPredicateProvider(Item item, Identifier id, ModelPredicate provider) {
    ITEM_PREDICATES.computeIfAbsent(item, ignored -> new HashMap<>()).put(id, provider);
  }

  @Override
  public void registerBlockLayer(ChunkSectionLayer layer, Block... blocks) {
    for (Block block : blocks) {
      BLOCK_LAYERS.put(block, layer);
    }
  }

  @Override
  public <E extends Entity> void registerEntityRenderer(
      EntityType<? extends E> type, EntityRendererProvider<E> factory) {
    EntityRegistration<E> registration = new EntityRegistration<>(type, factory);
    if (renderersEvent != null) {
      registration.apply(renderersEvent);
    } else {
      ENTITIES.add(registration);
    }
  }

  @Override
  public <E extends BlockEntity, S extends BlockEntityRenderState> void registerBlockEntityRenderer(
      BlockEntityType<? extends E> type, BlockEntityRendererProvider<E, S> factory) {
    BlockEntityRegistration<E, S> registration = new BlockEntityRegistration<>(type, factory);
    if (renderersEvent != null) {
      registration.apply(renderersEvent);
    } else {
      BLOCK_ENTITIES.add(registration);
    }
  }

  @Override
  public TextureAtlasSprite getFluidStillSprite(Ic2FluidStack stack) {
    return Minecraft.getInstance()
        .getModelManager()
        .getFluidStateModelSet()
        .get(stack.getFluid().defaultFluidState())
        .stillMaterial()
        .sprite();
  }

  @Override
  public int getFluidColor(Ic2FluidStack stack) {
    return ic2.core.fluid.FluidHandler.getColor(stack.getFluid());
  }

  @Override
  public String getFluidName(Ic2FluidStack stack) {
    return stack.getFluid().getFluidType().getDescription().getString();
  }

  private record ScreenRegistration<H extends AbstractContainerMenu>(MenuType<H> type, ScreenFactory<H> factory) {
    void apply(RegisterMenuScreensEvent event) {
      event.register(type, factory::create);
    }
  }

  private record BlockColorRegistration(BlockColor provider, Block[] blocks) {
    void apply(RegisterColorHandlersEvent.BlockTintSources event) {
      event.register(List.of(new Ic2BlockTint(provider)), blocks);
    }
  }

  private record EntityRegistration<E extends Entity>(
      EntityType<? extends E> type, EntityRendererProvider<E> factory) {
    void apply(EntityRenderersEvent.RegisterRenderers event) {
      event.registerEntityRenderer(type, factory);
    }
  }

  private record BlockEntityRegistration<E extends BlockEntity, S extends BlockEntityRenderState>(
      BlockEntityType<? extends E> type, BlockEntityRendererProvider<E, S> factory) {
    void apply(EntityRenderersEvent.RegisterRenderers event) {
      event.registerBlockEntityRenderer(type, factory);
    }
  }

  private record Ic2BlockTint(BlockColor provider) implements BlockTintSource {
    @Override
    public int color(BlockState state) {
      return colorInWorld(state, null, null);
    }

    @Override
    public int colorInWorld(BlockState state, @Nullable BlockAndTintGetter level, @Nullable BlockPos pos) {
      int tint = provider.getColor(state, level, pos, 0);
      return (tint & 0xFF000000) == 0 ? 0xFF000000 | tint : tint;
    }
  }
}
