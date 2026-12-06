package ic2.neoforge.client.model;

import ic2.core.model.MeshQuad;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;

/** Turns IC2 face meshes into one vanilla model part. */
final class ModelParts {
  private ModelParts() {}

  static void addFaces(
      List<MeshQuad>[] faces,
      Material.Baked particle,
      boolean ambientOcclusion,
      int flags,
      List<BlockStateModelPart> parts) {
    addFaces(java.util.Arrays.asList(faces), particle, ambientOcclusion, flags, parts);
  }

  static void addFaces(
      List<? extends List<MeshQuad>> faces,
      Material.Baked particle,
      boolean ambientOcclusion,
      int flags,
      List<BlockStateModelPart> parts) {
    List<List<BakedQuad>> baked = new ArrayList<>(7);
    for (int face = 0; face < 7; face++) {
      List<MeshQuad> quads = face < faces.size() && faces.get(face) != null ? faces.get(face) : List.of();
      baked.add(quads.stream().map(MeshQuad::toNative).toList());
    }
    parts.add(
        new BlockStateModelPart() {
          @Override
          public List<BakedQuad> getQuads(Direction side) {
            return baked.get(side == null ? 6 : side.ordinal());
          }

          @Override
          public boolean useAmbientOcclusion() {
            return ambientOcclusion;
          }

          @Override
          public Material.Baked particleMaterial() {
            return particle;
          }

          @Override
          public int materialFlags() {
            return flags;
          }
        });
  }
}
