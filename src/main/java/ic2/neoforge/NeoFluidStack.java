package ic2.neoforge;

import com.mojang.serialization.DynamicOps;
import ic2.core.IC2;
import ic2.core.fluid.Ic2FluidStack;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import net.neoforged.neoforge.transfer.fluid.FluidResource;

/**
 * NeoForge implementation of {@link Ic2FluidStack}: a {@link FluidResource} (fluid plus component
 * patch) with IC2's own mutable millibucket amount, so exact-fluid checks compare components too.
 */
public final class NeoFluidStack implements Ic2FluidStack {
  private static final String NBT_FLUID = "FluidName";
  private static final String NBT_AMOUNT = "Amount";
  private static final String NBT_VARIANT = "Variant";

  private final Fluid fluid;
  /** Filled on first use. Recipe loading runs before fluid components are bound. */
  private FluidResource resource;
  private int amountMb;

  NeoFluidStack(Fluid fluid, int amountMb) {
    if (fluid == null) {
      throw new NullPointerException("fluid");
    }
    this.fluid = fluid;
    this.setAmountMb(amountMb);
  }

  NeoFluidStack(FluidResource resource, int amountMb) {
    if (resource == null) {
      throw new NullPointerException("resource");
    }

    this.resource = resource;
    this.fluid = resource.getFluid();
    this.setAmountMb(amountMb);
  }

  /** {@return the fluid resource this stack holds} */
  public FluidResource resource() {
    FluidResource resolved = this.resource;
    if (resolved == null) {
      resolved = FluidResource.of(this.fluid);
      this.resource = resolved;
    }
    return resolved;
  }

  @Override
  public Ic2FluidStack copy() {
    return this.resource == null
        ? new NeoFluidStack(this.fluid, this.amountMb)
        : new NeoFluidStack(this.resource, this.amountMb);
  }

  @Override
  public Fluid getFluid() {
    return this.fluid;
  }

  @Override
  public boolean hasExactFluid(Fluid fluid) {
    return fluid == this.fluid && (this.resource == null || this.resource.isComponentsPatchEmpty());
  }

  @Override
  public boolean hasExactFluid(Ic2FluidStack other) {
    if (other instanceof NeoFluidStack neo) {
      if (this.resource == null && neo.resource == null) {
        return this.fluid == neo.fluid;
      }
      return this.resource().equals(neo.resource());
    }

    return (this.resource == null || this.resource.isComponentsPatchEmpty())
        && other.getFluid() == this.fluid;
  }

  @Override
  public int getAmountMb() {
    return this.amountMb;
  }

  @Override
  public void setAmountMb(int amountMb) {
    if (amountMb < 0) {
      throw new IllegalArgumentException("negative amount: " + amountMb);
    }

    this.amountMb = amountMb;
  }

  @Override
  public void toNbt(CompoundTag nbt) {
    // Legacy FluidName/Amount layout, matching what FluidHandler.readFluidStack expects.
    nbt.putString(NBT_FLUID, String.valueOf(BuiltInRegistries.FLUID.getKey(this.fluid)));
    nbt.putInt(NBT_AMOUNT, this.amountMb);

    if (this.resource != null && !this.resource.isComponentsPatchEmpty()) {
      nbt.put(NBT_VARIANT, FluidResource.CODEC.encodeStart(serializationOps(), this.resource).getOrThrow());
    } else {
      nbt.remove(NBT_VARIANT);
    }
  }

  /** Decodes the layout written by {@link #toNbt(CompoundTag)}, or {@code null} when unreadable. */
  static Ic2FluidStack fromNbt(CompoundTag nbt) {
    if (nbt.contains(NBT_VARIANT)) {
      Tag encoded = nbt.get(NBT_VARIANT);
      if (encoded != null) {
        var parsed = FluidResource.CODEC.parse(serializationOps(), encoded).result();
        if (parsed.isPresent()) {
          return new NeoFluidStack(parsed.get(), nbt.getIntOr(NBT_AMOUNT, 0));
        }
      }
    }

    String id = nbt.getStringOr(NBT_FLUID, "");
    int amount = nbt.getIntOr(NBT_AMOUNT, 0);
    if (id.isEmpty() || amount < 0) {
      return null;
    }

    Identifier key = Identifier.tryParse(id);
    if (key == null || !BuiltInRegistries.FLUID.containsKey(key)) {
      return null;
    }

    return new NeoFluidStack(BuiltInRegistries.FLUID.getValue(key), amount);
  }

  private static DynamicOps<Tag> serializationOps() {
    var server = ServerLifecycleHooks.getCurrentServer();
    if (server != null) return server.registryAccess().createSerializationContext(NbtOps.INSTANCE);
    var level = IC2.sideProxy.getPlayerWorld();
    if (level != null) return level.registryAccess().createSerializationContext(NbtOps.INSTANCE);
    return RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY)
        .createSerializationContext(NbtOps.INSTANCE);
  }

  @Override
  public boolean equals(Object obj) {
    if (this == obj) {
      return true;
    }

    if (!(obj instanceof Ic2FluidStack other)) {
      return false;
    }

    if (this.amountMb != other.getAmountMb() || this.getFluid() != other.getFluid()) {
      return false;
    }

    return other instanceof NeoFluidStack neo
        ? this.resource().equals(neo.resource())
        : this.resource().isComponentsPatchEmpty();
  }

  @Override
  public int hashCode() {
    return this.resource().hashCode() * 31 + this.amountMb;
  }

  @Override
  public String toString() {
    return "%dx%s@%s"
        .formatted(
            this.amountMb,
            BuiltInRegistries.FLUID.getKey(this.fluid),
            this.resource == null || this.resource.isComponentsPatchEmpty()
                ? "(-)"
                : this.resource.getComponentsPatch());
  }
}
