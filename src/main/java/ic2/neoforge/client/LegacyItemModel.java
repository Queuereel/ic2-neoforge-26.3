package ic2.neoforge.client;

import com.google.gson.JsonObject;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import ic2.core.model.BlockMesh;
import ic2.core.model.MeshQuad;
import ic2.neoforge.client.model.MaskOverlayItemModel;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.dispatch.BlockModelRotation;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.resources.model.ResolvableModel;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterItemModelsEvent;
import org.joml.Matrix4fc;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/**
 * Item model that still understands IC2's block-model {@code overrides}, mask overlay and item
 * tint providers. Vanilla 26.3 item definitions no longer read those fields.
 */
public final class LegacyItemModel implements ItemModel {
  public static final MapCodec<Unbaked> CODEC =
      RecordCodecBuilder.mapCodec(
          instance ->
              instance
                  .group(Identifier.CODEC.fieldOf("model").forGetter(Unbaked::model))
                  .apply(instance, Unbaked::new));

  private final BlockMesh defaultModel;
  private final @Nullable MaskOverlayItemModel overlay;
  private final List<ModelOverride> overrides;
  private final Identifier id;

  private LegacyItemModel(
      Identifier id, BlockMesh defaultModel, @Nullable MaskOverlayItemModel overlay, List<ModelOverride> overrides) {
    this.id = id;
    this.defaultModel = defaultModel;
    this.overlay = overlay;
    this.overrides = overrides;
  }

  static void register(IEventBus modBus) {
    modBus.addListener(
        RegisterItemModelsEvent.class,
        event -> event.register(Identifier.fromNamespaceAndPath("ic2", "legacy"), CODEC));
  }

  @Override
  public void update(
      ItemStackRenderState renderState,
      ItemStack stack,
      ItemModelResolver resolver,
      ItemDisplayContext display,
      @Nullable ClientLevel level,
      @Nullable ItemOwner owner,
      int seed) {
    LivingEntity living = owner == null ? null : owner.asLivingEntity();
    BlockMesh selected = overlay == null ? defaultModel : overlay.resolveForStack(stack);
    for (int i = overrides.size() - 1; i >= 0; i--) {
      ModelOverride candidate = overrides.get(i);
      boolean matches = true;
      for (var predicate : candidate.predicates.entrySet()) {
        var provider = NeoClientEnvProxy.modelPredicate(stack.getItem(), predicate.getKey());
        float value =
            provider == null
                ? vanillaPredicate(predicate.getKey(), stack)
                : provider.unclampedCall(stack, level, living, seed);
        if (value < predicate.getValue()) {
          matches = false;
          break;
        }
      }
      if (matches) {
        selected = candidate.model;
        break;
      }
    }
    var layer = renderState.newLayer();
    var tintProvider = NeoClientEnvProxy.itemColor(stack.getItem());
    List<BakedQuad> quads = new ArrayList<>();
    List<Vector3fc> extents = new ArrayList<>();
    var random = RandomSource.create(seed);
    for (int side = 0; side < 7; side++) {
      for (MeshQuad quad : selected.getQuads(null, side == 6 ? null : Direction.values()[side], random)) {
        int abgr = quad.getVertices()[3];
        int color = abgr & 0xff00ff00 | (abgr & 255) << 16 | (abgr >>> 16 & 255);
        if (quad.getTintIndex() >= 0 && tintProvider != null) {
          int tint = tintProvider.getColor(stack, quad.getTintIndex());
          if ((tint & 0xff000000) == 0) {
            tint |= 0xff000000;
          }
          color = multiply(color, tint);
        }
        int tintIndex = layer.tintLayers().size();
        layer.tintLayers().add(color);
        BakedQuad nativeQuad = quad.toNative(tintIndex);
        quads.add(nativeQuad);
        for (int vertex = 0; vertex < 4; vertex++) {
          extents.add(nativeQuad.position(vertex));
        }
      }
    }
    Vector3fc[] bounds = extents.toArray(Vector3fc[]::new);
    layer.setQuads(ItemQuads.split(quads));
    layer.setExtents(() -> bounds);
    layer.setParticleMaterial(selected.particleMaterial());
    layer.setUsesBlockLight(selected.usesBlockLight());
    layer.setItemTransform(selected.getTransforms().getTransform(display));
    layer.setFoilType(stack.hasFoil() ? ItemStackRenderState.FoilType.STANDARD : ItemStackRenderState.FoilType.NONE);
    renderState.appendModelIdentityElement(selected);
  }

  private static int multiply(int color, int tint) {
    int r = ((color >> 16) & 255) * ((tint >> 16) & 255) / 255;
    int g = ((color >> 8) & 255) * ((tint >> 8) & 255) / 255;
    int b = (color & 255) * (tint & 255) / 255;
    int a = (color >>> 24) * (tint >>> 24) / 255;
    return a << 24 | r << 16 | g << 8 | b;
  }

  private static float vanillaPredicate(Identifier id, ItemStack stack) {
    if (!id.getNamespace().equals("minecraft")) {
      return Float.NEGATIVE_INFINITY;
    }
    return switch (id.getPath()) {
      case "damaged" -> stack.isDamaged() ? 1f : 0f;
      case "damage" -> stack.isDamageableItem() ? (float) stack.getDamageValue() / stack.getMaxDamage() : 0f;
      default -> Float.NEGATIVE_INFINITY;
    };
  }

  private record ModelOverride(Map<Identifier, Float> predicates, BlockMesh model) {}

  public record Unbaked(Identifier model) implements ItemModel.Unbaked {
    @Override
    public MapCodec<? extends ItemModel.Unbaked> type() {
      return CODEC;
    }

    @Override
    public void resolveDependencies(ResolvableModel.Resolver resolver) {
      resolver.markDependency(model);
      JsonObject json = read(model);
      if (json.has("base")) {
        resolver.markDependency(Identifier.parse(json.get("base").getAsString()));
      }
      if (json.has("overrides")) {
        for (var entry : json.getAsJsonArray("overrides")) {
          resolver.markDependency(Identifier.parse(entry.getAsJsonObject().get("model").getAsString()));
        }
      }
    }

    @Override
    public ItemModel bake(BakingContext context, Matrix4fc transform) {
      JsonObject json = read(model);
      var baker = context.blockModelBaker();
      BlockMesh base = BlockMesh.bake(baker, model, BlockModelRotation.IDENTITY);
      MaskOverlayItemModel mask = null;
      if (json.has("loader") && "ic2:mask_overlay".equals(json.get("loader").getAsString())) {
        mask =
            new MaskOverlayItemModel(
                Identifier.parse(json.get("base").getAsString()),
                Identifier.parse(json.get("mask").getAsString()),
                json.get("scale_overlay").getAsBoolean(),
                json.get("offset").getAsFloat());
        mask.bake(
            baker, material -> baker.materials().get(material, model::toString).sprite(), BlockModelRotation.IDENTITY);
        base = mask;
      }
      List<ModelOverride> overrides = new ArrayList<>();
      if (json.has("overrides")) {
        for (var entry : json.getAsJsonArray("overrides")) {
          var override = entry.getAsJsonObject();
          Map<Identifier, Float> predicates = new LinkedHashMap<>();
          override
              .getAsJsonObject("predicate")
              .entrySet()
              .forEach(
                  value -> predicates.put(Identifier.parse(value.getKey()), value.getValue().getAsFloat()));
          overrides.add(
              new ModelOverride(
                  predicates,
                  BlockMesh.bake(
                      baker, Identifier.parse(override.get("model").getAsString()), BlockModelRotation.IDENTITY)));
        }
      }
      return new LegacyItemModel(model, base, mask, overrides);
    }

    private static JsonObject read(Identifier id) {
      return Ic2ModelJson.get(id);
    }
  }
}
