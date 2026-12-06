package ic2.neoforge.client;

import ic2.core.fluid.DensityDrivenFluid;
import ic2.neoforge.NeoFluidHandler;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.client.event.RegisterFluidModelsEvent;

/** Client fluid sprites, tints and the models NeoForge bakes for them. */
public final class NeoClientFluidHandler extends NeoFluidHandler {
  @Override
  public Identifier getStillSpriteId(Fluid fluid) {
    Identifier sprite = NeoFluidHandler.stillSprite(fluid);
    return sprite != null ? sprite : MissingTextureAtlasSprite.getLocation();
  }

  @Override
  public Identifier getFlowingSpriteId(Fluid fluid) {
    Identifier sprite = NeoFluidHandler.flowingSprite(fluid);
    return sprite != null ? sprite : MissingTextureAtlasSprite.getLocation();
  }

  @Override
  public int getColor(Fluid fluid) {
    return NeoFluidHandler.color(fluid);
  }

  /** Registers a model for every IC2 fluid. Upward gases are mirrored by {@code FluidRendererMixin}. */
  static void registerModels(RegisterFluidModelsEvent event) {
    for (Fluid fluid : BuiltInRegistries.FLUID) {
      Identifier still = NeoFluidHandler.stillSprite(fluid);
      if (still == null || !(fluid instanceof FlowingFluid flowing) || fluid != flowing.getSource()) {
        continue;
      }
      int tint = NeoFluidHandler.color(fluid);
      Identifier flowingSprite = NeoFluidHandler.flowingSprite(fluid);
      FluidModel.Unbaked model =
          new FluidModel.Unbaked(
              new Material(still, true),
              new Material(flowingSprite != null ? flowingSprite : still, true),
              null,
              state -> tint);
      event.register(model, flowing.getSource(), flowing.getFlowing());
    }
  }
}
