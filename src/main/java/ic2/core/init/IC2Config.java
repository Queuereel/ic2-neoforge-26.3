package ic2.core.init;

import java.util.ArrayList;
import java.util.List;
import ic2.core.config.ConfigSpec;

public class IC2Config {
  public static final ConfigSpec SPEC;

  public static final Worldgen worldgen;
  public static final Protection protection;
  public static final Balance balance;
  public static final Recipes recipes;
  public static final Misc misc;
  public static final Debug debug;

  static {
    ConfigSpec.Builder b = new ConfigSpec.Builder();

    worldgen = new Worldgen(b);
    protection = new Protection(b);
    balance = new Balance(b);
    recipes = new Recipes(b);
    misc = new Misc(b);
    debug = new Debug(b);

    SPEC = b.build();
  }

  // -- worldgen ------------------------------------------------------------

  public static class Worldgen {
    public final ConfigSpec.BooleanValue rubberTree;
    public final ConfigSpec.ConfigValue<String> rubberTreeBlacklist;
    public final ConfigSpec.DoubleValue oreDensityFactor;
    public final ConfigSpec.DoubleValue treeDensityFactor;
    public final ConfigSpec.BooleanValue normalizeHeight;
    public final ConfigSpec.IntValue retrogenCheckLimit;
    public final ConfigSpec.IntValue retrogenUpdateLimit;

    Worldgen(ConfigSpec.Builder b) {
      b.push("worldgen");
      b.comment(
          "Enable generation of rubber trees in the world.",
          "If you want to control the rubber tree generation on NeoForge side,",
          "you need to modify the files under data/ic2/neoforge/biome_modifier.");
      rubberTree = b.define("rubberTree", true);
      b.comment(
          "Comma separated list of dimensions to not generate rubber trees in. Does nothing if rubber tree generation is disabled.");
      rubberTreeBlacklist = b.define("rubberTreeBlacklist", "");
      b.comment("Factor scaling the IC2 ore generation quantity.");
      oreDensityFactor = b.defineInRange("oreDensityFactor", 1.0, 0.0, Double.MAX_VALUE);
      b.comment("Factor scaling the IC2 tree generation quantity.");
      treeDensityFactor = b.defineInRange("treeDensityFactor", 1.0, 0.0, Double.MAX_VALUE);
      b.comment(
          "Enable scaling the generation y levels and quantities to the sea level according to the formula",
          "newValue = configuredValue * sealevel / 64.",
          "The ore density (ratio between stone and ores) will be independent on the world's sea level if enabled.");
      normalizeHeight = b.define("normalizeHeight", true);
      b.comment(
          "Maximum amount of chunks to check for retrogen viability each tick.",
          "Retrogen is the retroactive generation of terrain features, e.g. ores and trees.",
          "Set it to 0 to disable retrogen.",
          "When enabling this the recommended value is 16.");
      retrogenCheckLimit = b.defineInRange("retrogenCheckLimit", 0, 0, Integer.MAX_VALUE);
      b.comment(
          "Maximum amount of chunks to process for retrogen each tick. Values exceeding retrogenCheckLimit are being truncated.");
      retrogenUpdateLimit = b.defineInRange("retrogenUpdateLimit", 2, 0, Integer.MAX_VALUE);
      b.pop();
    }
  }

  // -- protection ----------------------------------------------------------

  public static class Protection {
    public final ConfigSpec.BooleanValue wrenchLogging;
    public final ConfigSpec.DoubleValue nukeExplosionPowerLimit;
    public final ConfigSpec.DoubleValue reactorExplosionPowerLimit;
    public final ConfigSpec.BooleanValue enableNuke;

    Protection(ConfigSpec.Builder b) {
      b.push("protection");
      b.comment("Enable logging of players when they remove a machine using a wrench.");
      wrenchLogging = b.define("wrenchLogging", true);
      b.comment("Maximum Explosion power of a nuke, where TNT is 4.");
      nukeExplosionPowerLimit =
          b.defineInRange("nukeExplosionPowerLimit", 60.0, 0.0, Double.MAX_VALUE);
      b.comment("Maximum explosion power of a nuclear reactor, where TNT is 4.");
      reactorExplosionPowerLimit =
          b.defineInRange("reactorExplosionPowerLimit", 45.0, 0.0, Double.MAX_VALUE);
      b.comment("Enable the nuke.");
      enableNuke = b.define("enableNuke", true);
      b.pop();
    }
  }

  // -- balance -------------------------------------------------------------

  public static class Balance {
    public final ConfigSpec.IntValue minerDischargeTier;
    public final ConfigSpec.BooleanValue teleporterUseInventoryWeight;
    public final ConfigSpec.DoubleValue energyRetainedInStorageBlockDrops;
    public final ConfigSpec.IntValue massFabricatorTier;
    public final ConfigSpec.IntValue matterFabricatorTier;
    public final ConfigSpec.DoubleValue uuEnergyFactor;
    public final ConfigSpec.BooleanValue disableEnderChest;
    public final ConfigSpec.ConfigValue<String> recyclerBlacklist;
    public final ConfigSpec.ConfigValue<String> recyclerWhitelist;
    public final ConfigSpec.BooleanValue ignoreWrenchRequirement;
    public final ConfigSpec.BooleanValue watermillAutomation;
    public final ConfigSpec.DoubleValue euPerChunk;

    public final Energy energy;
    public final SteamKineticGenerator steamKineticGenerator;
    public final SteamGenerator steamGenerator;
    public final SteamRepressurizer steamRepressurizer;
    public final Fermenter fermenter;
    public final UuValues uuValues;

    Balance(ConfigSpec.Builder b) {
      b.push("balance");
      b.comment(
          "Maximum battery tier usable by the miner. 1 = batteries, 2 = lead batteries, 3 = energy crystals, 4 = lapotron crystals.");
      minerDischargeTier = b.defineInRange("minerDischargeTier", 1, 1, 4);
      b.comment(
          "Increase the energy use by the player's inventory weight when going through a teleporter.");
      teleporterUseInventoryWeight = b.define("teleporterUseInventoryWeight", true);
      b.comment(
          "Ratio of energy retained inside energy storage block Items when wrenched. 0 (nothing) ... 1 (100%), default 0.8 (80%).");
      energyRetainedInStorageBlockDrops =
          b.defineInRange("energyRetainedInStorageBlockDrops", 0.8, 0.0, 1.0);
      b.comment("Power tier of the Mass Fabricator.");
      massFabricatorTier = b.defineInRange("massFabricatorTier", 3, 1, Integer.MAX_VALUE);
      b.comment("Power tier of the Matter Fabricator.");
      matterFabricatorTier = b.defineInRange("matterFabricatorTier", 3, 1, Integer.MAX_VALUE);
      b.comment("Factor to scale the UU-Matter production energy requirement.");
      uuEnergyFactor = b.defineInRange("uuEnergyFactor", 1.0, 0.0, Double.MAX_VALUE);
      b.comment("Disable the vanilla ender chest, removing existing ones from the world as well.");
      disableEnderChest = b.define("disableEnderChest", false);
      b.comment(
          "Comma separated list of blocks and items which should not be turned into scrap by the recycler.",
          "Format: <name>[@metadata], metadata * matches any.",
          "Ore dictionary entries can be specified with OreDict:<ore dict name> as the name.");
      recyclerBlacklist =
          b.define(
              "recyclerBlacklist",
              "minecraft:glass_pane, minecraft:stick, minecraft:snowball, minecraft:snow, minecraft:snow_block");
      b.comment(
          "Whitelist for blocks/items allowed to be recycled.",
          "The whitelist will be used instead of the blacklist approach if it's non-empty, disallowing everything else.",
          "The format is the same as the blacklist.");
      recyclerWhitelist = b.define("recyclerWhitelist", "");
      b.comment("Allow to pick blocks up using just a pickaxe instead of needing a wrench.");
      ignoreWrenchRequirement = b.define("ignoreWrenchRequirement", false);
      b.comment("Allow the water slot of water mills to be automated.");
      watermillAutomation = b.define("watermillAutomation", false);
      b.comment("How many EU the Chunkloader uses per chunk it loads.");
      euPerChunk = b.defineInRange("euPerChunk", 1.0, 0.0, Double.MAX_VALUE);

      energy = new Energy(b);
      steamKineticGenerator = new SteamKineticGenerator(b);
      steamGenerator = new SteamGenerator(b);
      steamRepressurizer = new SteamRepressurizer(b);
      fermenter = new Fermenter(b);
      uuValues = new UuValues(b);
      b.pop();
    }

    public static class Energy {
      public final Generator generator;
      public final HeatGenerator heatGenerator;
      public final KineticGenerator kineticGenerator;
      public final FluidConversion fluidConversion;
      public final FluidReactor fluidReactor;

      Energy(ConfigSpec.Builder b) {
        b.push("energy");
        generator = new Generator(b);
        heatGenerator = new HeatGenerator(b);
        kineticGenerator = new KineticGenerator(b);
        fluidConversion = new FluidConversion(b);
        fluidReactor = new FluidReactor(b);
        b.pop();
      }

      public static class Generator {
        public final ConfigSpec.DoubleValue generator;
        public final ConfigSpec.DoubleValue geothermal;
        public final ConfigSpec.DoubleValue water;
        public final ConfigSpec.DoubleValue solar;
        public final ConfigSpec.DoubleValue wind;
        public final ConfigSpec.DoubleValue nuclear;

        /** Multiplier on base 32 EU/t for each semi-fluid fuel (0 disables registration). */
        public final ConfigSpec.DoubleValue semiFluidBiogas;

        public final ConfigSpec.DoubleValue semiFluidBiomass;
        public final ConfigSpec.DoubleValue semiFluidHydrogen;
        public final ConfigSpec.DoubleValue semiFluidCreosote;
        public final ConfigSpec.DoubleValue stirling;
        public final ConfigSpec.DoubleValue kinetic;
        public final ConfigSpec.DoubleValue radioisotope;

        Generator(ConfigSpec.Builder b) {
          b.push("generator");
          b.comment("Base energy generation factors - increase for higher energy yield.");
          generator = b.defineInRange("generator", 1.0, 0.0, Double.MAX_VALUE);
          geothermal = b.defineInRange("geothermal", 1.0, 0.0, Double.MAX_VALUE);
          water = b.defineInRange("water", 1.0, 0.0, Double.MAX_VALUE);
          solar = b.defineInRange("solar", 1.0, 0.0, Double.MAX_VALUE);
          wind = b.defineInRange("wind", 1.0, 0.0, Double.MAX_VALUE);
          nuclear = b.defineInRange("nuclear", 1.0, 0.0, Double.MAX_VALUE);
          b.comment(
              "Semi-fluid generator fuel EU/t multipliers (base 32 EU/t; 0 disables that fuel).");
          semiFluidBiogas = b.defineInRange("semiFluidBiogas", 1.0, 0.0, Double.MAX_VALUE);
          semiFluidBiomass = b.defineInRange("semiFluidBiomass", 1.0, 0.0, Double.MAX_VALUE);
          semiFluidHydrogen = b.defineInRange("semiFluidHydrogen", 1.0, 0.0, Double.MAX_VALUE);
          semiFluidCreosote = b.defineInRange("semiFluidCreosote", 1.0, 0.0, Double.MAX_VALUE);
          stirling = b.defineInRange("Stirling", 1.0, 0.0, Double.MAX_VALUE);
          kinetic = b.defineInRange("Kinetic", 1.0, 0.0, Double.MAX_VALUE);
          radioisotope = b.defineInRange("radioisotope", 1.0, 0.0, Double.MAX_VALUE);
          b.pop();
        }
      }

      public static class HeatGenerator {
        /** Multiplier on fluid heat generator fuels (0 disables that fuel). */
        public final ConfigSpec.DoubleValue semiFluidBiogas;

        public final ConfigSpec.DoubleValue solid;
        public final ConfigSpec.DoubleValue radioisotope;
        public final ConfigSpec.DoubleValue electric;

        HeatGenerator(ConfigSpec.Builder b) {
          b.push("heatgenerator");
          b.comment("Base heat generation factors - increase for higher heat yield.");
          semiFluidBiogas = b.defineInRange("semiFluidBiogas", 1.0, 0.0, Double.MAX_VALUE);
          solid = b.defineInRange("solid", 1.0, 0.0, Double.MAX_VALUE);
          radioisotope = b.defineInRange("radioisotope", 1.0, 0.0, Double.MAX_VALUE);
          electric = b.defineInRange("electric", 1.0, 0.0, Double.MAX_VALUE);
          b.pop();
        }
      }

      public static class KineticGenerator {
        public final ConfigSpec.DoubleValue water;
        public final ConfigSpec.DoubleValue wind;
        public final ConfigSpec.DoubleValue manual;
        public final ConfigSpec.DoubleValue steam;
        public final ConfigSpec.DoubleValue electric;

        KineticGenerator(ConfigSpec.Builder b) {
          b.push("kineticgenerator");
          b.comment("Base kinetic generation factors - increase for higher kinetic energy yield.");
          water = b.defineInRange("water", 1.0, 0.0, Double.MAX_VALUE);
          wind = b.defineInRange("wind", 1.0, 0.0, Double.MAX_VALUE);
          manual = b.defineInRange("manual", 1.0, 0.0, Double.MAX_VALUE);
          steam = b.defineInRange("steam", 1.0, 0.0, Double.MAX_VALUE);
          electric = b.defineInRange("electric", 1.0, 0.0, Double.MAX_VALUE);
          b.pop();
        }
      }

      public static class FluidConversion {
        public final ConfigSpec.DoubleValue heatExchangerLava;
        public final ConfigSpec.DoubleValue heatExchangerHotCoolant;
        public final ConfigSpec.DoubleValue heatExchangerWater;

        FluidConversion(ConfigSpec.Builder b) {
          b.push("fluidconversion");
          b.comment("Basically the amount of hU the conversion of one mB of Liquid takes/gives");
          b.comment("Lava -> PahoehoeLava");
          heatExchangerLava = b.defineInRange("heatExchangerLava", 1.0, 0.0, Double.MAX_VALUE);
          b.comment("Hot Coolant <-> Cold Coolant");
          heatExchangerHotCoolant =
              b.defineInRange("heatExchangerHotCoolant", 1.0, 0.0, Double.MAX_VALUE);
          b.comment("Hot Water <- Water");
          heatExchangerWater = b.defineInRange("heatExchangerWater", 1.0, 0.0, Double.MAX_VALUE);
          b.pop();
        }
      }

      public static class FluidReactor {
        public final ConfigSpec.DoubleValue outputModifier;

        FluidReactor(ConfigSpec.Builder b) {
          b.push("FluidReactor");
          b.comment("Base Coolant conversion rate for FluidReactors.");
          outputModifier = b.defineInRange("outputModifier", 1.0, 0.0, Double.MAX_VALUE);
          b.pop();
        }
      }
    }

    public static class SteamKineticGenerator {
      public final ConfigSpec.IntValue rotorlivetime;

      SteamKineticGenerator(ConfigSpec.Builder b) {
        b.push("SteamKineticGenerator");
        b.comment("Balance value for turbine lifetime in sec. Default 86400 sec = 24h.");
        rotorlivetime = b.defineInRange("rotorlivetime", 86400, 0, Integer.MAX_VALUE);
        b.pop();
      }
    }

    public static class SteamGenerator {
      public final Calcification calcification;

      SteamGenerator(ConfigSpec.Builder b) {
        b.push("steamgenerator");
        calcification = new Calcification(b);
        b.pop();
      }

      public static class Calcification {
        public final ConfigSpec.IntValue maxcalcification;

        Calcification(ConfigSpec.Builder b) {
          b.push("calcification");
          b.comment("Balance values for calcification. Default 100,000 mB water to failure.");
          maxcalcification = b.defineInRange("maxcalcification", 100000, 0, Integer.MAX_VALUE);
          b.pop();
        }
      }
    }

    public static class SteamRepressurizer {
      public final ConfigSpec.IntValue steamPerSteam;
      public final ConfigSpec.IntValue steamPerSuperSteam;

      SteamRepressurizer(ConfigSpec.Builder b) {
        b.push("steamRepressurizer");
        b.comment("Amount (in mb) of standard steam per 10mb of IC2 steam.");
        steamPerSteam = b.defineInRange("steamPerSteam", 16, 0, Integer.MAX_VALUE);
        b.comment("Amount (in mb) of standard steam per 10mb of IC2 super-heated steam.");
        steamPerSuperSteam = b.defineInRange("steamPerSuperSteam", 32, 0, Integer.MAX_VALUE);
        b.pop();
      }
    }

    public static class Fermenter {
      public final ConfigSpec.IntValue needAmountBiomassPerRun;
      public final ConfigSpec.IntValue outputAmountBiogasPerRun;
      public final ConfigSpec.IntValue hUPerRun;
      public final ConfigSpec.IntValue biomassPerFertilizier;

      Fermenter(ConfigSpec.Builder b) {
        b.push("fermenter");
        b.comment("Balance values for Fermenter.");
        needAmountBiomassPerRun =
            b.defineInRange("need_amount_biomass_per_run", 20, 0, Integer.MAX_VALUE);
        outputAmountBiogasPerRun =
            b.defineInRange("output_amount_biogas_per_run", 400, 0, Integer.MAX_VALUE);
        hUPerRun = b.defineInRange("hU_per_run", 4000, 0, Integer.MAX_VALUE);
        biomassPerFertilizier =
            b.defineInRange("biomass_per_fertilizier", 500, 0, Integer.MAX_VALUE);
        b.pop();
      }
    }

    public static class UuValues {
      public final ConfigSpec.ConfigValue<List<? extends String>> predefined;
      public final ConfigSpec.ConfigValue<List<? extends String>> worldScan;

      UuValues(ConfigSpec.Builder b) {
        b.push("uu-values");
        b.comment(
            "Additional initial UU values. Format: \"mod:item value\".",
            "A value of 1 equals cobblestone.",
            "Recipes may cause the final value to be lower than the one specified here.");
        predefined =
            b.defineListAllowEmpty(
                "predefined",
                () -> {
                  List<String> defaults = new ArrayList<>();
                  defaults.add("ic2:iridium_ore 12000");
                  defaults.add("ic2:iridium_shard 1333");
                  return defaults;
                },
                e -> e instanceof String);
        b.comment("UU world scan values (populated by /ic2 uu-world-scan command).");
        worldScan = b.defineListAllowEmpty("worldScan", ArrayList::new, e -> e instanceof String);
        b.pop();
      }
    }
  }

  // -- recipes -------------------------------------------------------------

  public static class Recipes {
    public final ConfigSpec.ConfigValue<String> disable;
    public final ConfigSpec.ConfigValue<String> purge;
    public final ConfigSpec.ConfigValue<String> jetpackAttachmentBlacklist;
    public final ConfigSpec.BooleanValue allowCoinCrafting;
    public final ConfigSpec.BooleanValue requireIc2Circuits;
    public final ConfigSpec.BooleanValue smeltToIc2Items;
    public final ConfigSpec.BooleanValue ignoreInvalidRecipes;

    Recipes(ConfigSpec.Builder b) {
      b.push("recipes");
      b.comment(
          "To modify recipes or add custom recipes, copy the corresponding .ini file to",
          "\"minecraft/config/ic2\" and modify it.",
          "",
          "Disable IC2 crafting recipes with the specified output, comma separated list.",
          "Non-IC2 recipes can be removed via the purge list below.",
          "Format: <name>[@metadata], e.g. minecraft:bucket to disable IC2's bucket recipe from tin.");
      disable = b.define("disable", "");
      b.comment(
          "Purge all non-IC2 crafting recipes with the specified output, comma separated list.",
          "IC2 recipes can be removed via the disable list above.",
          "Format: <name>[@metadata], e.g. minecraft:tnt to disable crafting tnt.");
      purge = b.define("purge", "");
      b.comment(
          "Blacklist for items which the jetpack attachment plate cannot be used on.",
          "The format: <name>, e.g. minecraft:leather_chestplate to disable attaching jetpacks to leather tunics.");
      jetpackAttachmentBlacklist = b.define("jetpackAttachmentBlacklist", "");
      b.comment(
          "Enable crafting of IC2 coins, otherwise they have to be spawned in and are thus limited.");
      allowCoinCrafting = b.define("allowCoinCrafting", true);
      b.comment("Allow only IC2 circuits to be used in IC2's recipes.");
      requireIc2Circuits = b.define("requireIc2Circuits", false);
      b.comment("Adjust smelting recipes to always output IC2 items if available.");
      smeltToIc2Items = b.define("smeltToIc2Items", false);
      b.comment("Ignore invalid recipes.");
      ignoreInvalidRecipes = b.define("ignoreInvalidRecipes", false);
      b.pop();
    }
  }

  // -- misc ----------------------------------------------------------------

  public static class Misc {
    public final ConfigSpec.BooleanValue allowBurningScrap;
    public final ConfigSpec.ConfigValue<String> additionalValuableOres;
    public final ConfigSpec.BooleanValue useLinearTransferModel;
    public final ConfigSpec.BooleanValue roundEnetLoss;
    public final ConfigSpec.BooleanValue enableEnetExplosions;
    public final ConfigSpec.BooleanValue enableEnetCableMeltdown;

    Misc(ConfigSpec.Builder b) {
      b.push("misc");
      b.comment("Enable burning of scrap in a generator.");
      allowBurningScrap = b.define("allowBurningScrap", true);
      b.comment(
          "Comma separated list with ores the miner should harvest.",
          "Format: <name>[@metadata], e.g. minecraft:torch, minecraft:chest",
          "The metadata * will match any, e.g. minecraft:log@*.",
          "Ore dictionary entries can be specified with OreDict:<ore dict name> as the name.");
      additionalValuableOres = b.define("additionalValuableOres", "");
      b.comment(
          "Use the new highly experimental current + voltage energy net model with energy loss. Only set this to true if you know what you are doing.");
      useLinearTransferModel = b.define("useLinearTransferModel", false);
      b.comment("Configure whether energy loss is rounded down to the nearest whole EU or not.");
      roundEnetLoss = b.define("roundEnetLoss", true);
      b.comment(
          "If you really really really don't want to have your machines explode if you don't pay attention to voltage, you can disable that here.");
      enableEnetExplosions = b.define("enableEnetExplosions", true);
      b.comment("Same for cable meltdown.");
      enableEnetCableMeltdown = b.define("enableEnetCableMeltdown", true);
      b.pop();
    }
  }

  // -- debug ---------------------------------------------------------------

  public static class Debug {
    public final ConfigSpec.BooleanValue logEmptyWrenchDrops;
    public final ConfigSpec.BooleanValue logIncorrectItemDamaging;
    public final ConfigSpec.BooleanValue logGridUpdateIssues;
    public final ConfigSpec.BooleanValue logEnetApiAccesses;
    public final ConfigSpec.BooleanValue logEnetApiAccessTraces;
    public final ConfigSpec.BooleanValue logGridUpdatesVerbose;
    public final ConfigSpec.BooleanValue logGridCalculationIssues;

    Debug(ConfigSpec.Builder b) {
      b.push("debug");
      b.comment("Log whenever wrenching didn't produce any drops.");
      logEmptyWrenchDrops = b.define("logEmptyWrenchDrops", true);
      b.comment(
          "Log incorrect damage applications to items that aren't supposed to ever take damage.");
      logIncorrectItemDamaging = b.define("logIncorrectItemDamaging", false);
      b.comment(
          "Log problems occurring when processing connectivity updates in the energy network.");
      logGridUpdateIssues = b.define("logGridUpdateIssues", true);
      b.comment("Log EnergyNet API accesses that aren't read-only - use this to debug IC2 addons.");
      logEnetApiAccesses = b.define("logEnetApiAccesses", false);
      b.comment(
          "Log EnergyNet API accesses with stack traces that aren't read-only - use this to debug IC2 addons.");
      logEnetApiAccessTraces = b.define("logEnetApiAccessTraces", false);
      b.comment("Log all energy net connectivity updates in detail.");
      logGridUpdatesVerbose = b.define("logGridUpdatesVerbose", false);
      b.comment("Log problems occurring during energy network calculations.");
      logGridCalculationIssues = b.define("logGridCalculationIssues", true);
      b.pop();
    }
  }
}
