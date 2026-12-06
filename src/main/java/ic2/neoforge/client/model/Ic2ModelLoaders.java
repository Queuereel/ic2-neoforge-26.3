package ic2.neoforge.client.model;

import com.google.gson.JsonObject;
import ic2.core.block.tileentity.Ic2TileEntityBlock;
import ic2.core.block.wiring.CableFoam;
import ic2.core.block.wiring.CableType;
import ic2.core.model.MeshQuad;
import ic2.core.ref.Ic2Blocks;
import ic2.neoforge.client.NeoClientEnvProxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.block.dispatch.BlockModelRotation;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelDebugName;
import net.minecraft.client.resources.model.UnbakedModel;
import net.minecraft.client.resources.model.cuboid.ItemTransforms;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.geometry.UnbakedGeometry;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.client.resources.model.sprite.TextureSlots;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.UnbakedModelLoader;
import org.jspecify.annotations.Nullable;

/** Custom {@code ic2:*} model loaders and the baked wrappers for machines, walls and cutout. */
public final class Ic2ModelLoaders {
  private Ic2ModelLoaders() {}

  public static void registerLoaders(ModelEvent.RegisterLoaders event) {
    event.register(id("be"), (json, context) ->
        new ParentModel(Identifier.parse(json.get("id").getAsString().replace("block/be/", "block/"))));
    event.register(id("wall"), (json, context) ->
        new ParentModel(Identifier.fromNamespaceAndPath("ic2", "block/cf/wall_light_gray")));
    event.register(id("mask_overlay"), (json, context) ->
        new ParentModel(Identifier.parse(json.get("base").getAsString())));
    event.register(id("cable"), CableModelLoader.INSTANCE);
  }

  public static void wrapBakedModels(ModelEvent.ModifyBakingResult event) {
    Map<BlockState, BlockStateModel> models = event.getBakingResult().blockStateModels();
    BlockStateModel wall = new WallModelNeo(models::get);
    for (BlockState state : List.copyOf(models.keySet())) {
      BlockStateModel model = models.get(state);
      var layer = NeoClientEnvProxy.blockLayer(state.getBlock());
      if (layer != null) {
        model = new LayeredBlockModel(model, layer);
      }
      if (state.is(Ic2Blocks.OBSCURED_WALL)) {
        model = wall;
      } else if (state.getBlock() instanceof Ic2TileEntityBlock) {
        model = new DynamicMachineModel(state, model);
      }
      models.put(state, model);
    }
  }

  private static Identifier id(String path) {
    return Identifier.fromNamespaceAndPath("ic2", path);
  }

  private static final class ParentModel implements UnbakedModel {
    private final Identifier parent;

    private ParentModel(Identifier parent) {
      this.parent = parent;
    }

    @Override
    public @Nullable Identifier parent() {
      return parent;
    }

    @Override
    public TextureSlots.Data textureSlots() {
      return new TextureSlots.Data.Builder().build();
    }

    @Override
    public @Nullable Boolean ambientOcclusion() {
      return null;
    }

    @Override
    public UnbakedModel.GuiLight guiLight() {
      return null;
    }

    @Override
    public @Nullable ItemTransforms transforms() {
      return null;
    }

    @Override
    public @Nullable UnbakedGeometry geometry() {
      return null;
    }

    @Override
    public void fillAdditionalProperties(ContextMap.Builder propertiesBuilder) {}
  }

  private enum CableModelLoader implements UnbakedModelLoader<CableModel> {
    INSTANCE;

    @Override
    public CableModel read(JsonObject json, com.google.gson.JsonDeserializationContext context) {
      return new CableModel(
          CableType.valueOf(json.get("type").getAsString()),
          json.get("insulation").getAsInt(),
          CableFoam.get(json.get("foam").getAsString()),
          json.get("active").getAsBoolean());
    }
  }

  private static final class CableModel implements UnbakedModel {
    private final CableType type;
    private final int insulation;
    private final CableFoam foam;
    private final boolean active;

    private CableModel(CableType type, int insulation, CableFoam foam, boolean active) {
      this.type = type;
      this.insulation = insulation;
      this.foam = foam;
      this.active = active;
    }

    @Override
    public TextureSlots.Data textureSlots() {
      String path;
      if (foam != null && foam.isPresent()) {
        path = foam.isSoft() ? "block/cf/foam" : "block/cf/wall_" + foam.getColor().getSerializedName();
      } else {
        path = "block/wiring/cable/" + type.name() + "_cable_" + insulation;
        if (insulation >= type.minColoredInsulation) {
          path += "_black";
        }
        if (active && (type == CableType.detector || type == CableType.splitter)) {
          path += "_active";
        }
      }
      return new TextureSlots.Data.Builder()
          .addTexture("particle", new Material(Identifier.fromNamespaceAndPath("ic2", path)))
          .build();
    }

    @Override
    public @Nullable UnbakedGeometry geometry() {
      return (slots, baker, transform, debugName) -> bake(baker, debugName);
    }

    private QuadCollection bake(ModelBaker baker, ModelDebugName debugName) {
      DynamicCableModelNeo cable = new DynamicCableModelNeo(type, insulation, foam, active);
      cable.bake(baker, material -> baker.materials().get(material, debugName).sprite(), BlockModelRotation.IDENTITY);
      QuadCollection.Builder quads = new QuadCollection.Builder();
      RandomSource random = RandomSource.create(42);
      for (int face = 0; face < 7; face++) {
        Direction direction = face == 6 ? null : Direction.values()[face];
        for (MeshQuad quad : cable.getQuads(null, direction, random)) {
          if (direction == null) {
            quads.addUnculledFace(quad.toNative());
          } else {
            quads.addCulledFace(direction, quad.toNative());
          }
        }
      }
      return quads.build();
    }

    @Override
    public @Nullable Identifier parent() {
      return null;
    }

    @Override
    public @Nullable Boolean ambientOcclusion() {
      return true;
    }

    @Override
    public UnbakedModel.GuiLight guiLight() {
      return null;
    }

    @Override
    public @Nullable ItemTransforms transforms() {
      return null;
    }

    @Override
    public void fillAdditionalProperties(ContextMap.Builder propertiesBuilder) {}
  }
}
