package ic2.neoforge;

import com.mojang.serialization.MapCodec;
import ic2.core.proxy.EnvProxy;
import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.GenerationStep.Decoration;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.common.world.BiomeModifier;
import net.neoforged.neoforge.common.world.ModifiableBiomeInfo;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * Adds the placed features IC2 attaches through {@link EnvProxy#attachPlacedFeatureToBiome}.
 *
 * <p>NeoForge only modifies biomes from data-driven biome modifiers, so a single entry,
 * {@code data/ic2/neoforge/biome_modifier/attached_features.json}, selects this type. It adds every
 * attached feature to the biomes in its selector tag: the overworld for ores, and the jungle, forest
 * and swamp tags for the three rubber-tree placements.
 */
public final class NeoBiomeModifier implements BiomeModifier {
  private static final NeoBiomeModifier INSTANCE = new NeoBiomeModifier();
  private static final MapCodec<NeoBiomeModifier> CODEC = MapCodec.unit(INSTANCE);
  private static final Identifier TYPE_ID =
      Identifier.fromNamespaceAndPath(Ic2NeoForge.MOD_ID, "attached_features");

  private record Addition(ResourceKey<PlacedFeature> feature, TagKey<Biome> biomes, Decoration step) {}

  private static final Set<Addition> ADDITIONS = new LinkedHashSet<>();

  private NeoBiomeModifier() {}

  static void register(IEventBus modBus) {
    modBus.addListener(RegisterEvent.class, event ->
        event.register(NeoForgeRegistries.Keys.BIOME_MODIFIER_SERIALIZERS, TYPE_ID, () -> CODEC));
  }

  static void add(Identifier feature, EnvProxy.BiomeSelector selector, Decoration step) {
    TagKey<Biome> biomes =
        switch (selector) {
          case OVERWORLD -> BiomeTags.IS_OVERWORLD;
          case SWAMP -> Tags.Biomes.IS_SWAMP;
          case JUNGLE -> BiomeTags.IS_JUNGLE;
          case FOREST -> BiomeTags.IS_FOREST;
        };
    ADDITIONS.add(new Addition(ResourceKey.create(Registries.PLACED_FEATURE, feature), biomes, step));
  }

  @Override
  public void modify(
      RegistryAccess registries,
      Holder<Biome> biome,
      Phase phase,
      ModifiableBiomeInfo.BiomeInfo.Builder builder) {
    if (phase != Phase.ADD) {
      return;
    }

    var placedFeatures = registries.lookupOrThrow(Registries.PLACED_FEATURE);
    for (Addition addition : ADDITIONS) {
      if (biome.is(addition.biomes())) {
        builder
            .getGenerationSettings()
            .addFeature(addition.step(), placedFeatures.getOrThrow(addition.feature()));
      }
    }
  }

  @Override
  public MapCodec<? extends BiomeModifier> codec() {
    return CODEC;
  }
}
