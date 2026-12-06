package ic2.neoforge.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.ResourceManager;

/**
 * IC2 block-model JSON, loaded before {@code ModelManager} bakes item models.
 *
 * <p>{@code prepareSharedState} runs for every listener before any reload starts, so the legacy
 * item model can read overrides and the obscurator mask without touching {@code Minecraft} from a
 * worker thread.
 */
public final class Ic2ModelJson implements PreparableReloadListener {
  private static volatile Map<Identifier, JsonObject> models = Map.of();

  static JsonObject get(Identifier id) {
    JsonObject json = models.get(id);
    if (json == null) {
      throw new IllegalStateException("Missing IC2 model json " + id);
    }
    return json;
  }

  @Override
  public void prepareSharedState(SharedState state) {
    models = scan(state.resourceManager());
  }

  @Override
  public CompletableFuture<Void> reload(
      SharedState state, Executor background, PreparationBarrier barrier, Executor game) {
    return barrier.wait(null).thenRunAsync(() -> {}, game);
  }

  private static Map<Identifier, JsonObject> scan(ResourceManager manager) {
    Map<Identifier, JsonObject> found = new HashMap<>();
    manager.listResources("models", path -> path.getPath().endsWith(".json")).forEach((file, resource) -> {
      if (!file.getNamespace().equals("ic2")) {
        return;
      }
      try (var reader = resource.openAsReader()) {
        String path = file.getPath();
        Identifier id = file.withPath(path.substring("models/".length(), path.length() - ".json".length()));
        found.put(id, JsonParser.parseReader(reader).getAsJsonObject());
      } catch (Exception exception) {
        throw new IllegalStateException("Cannot read IC2 model " + file, exception);
      }
    });
    return Map.copyOf(found);
  }
}
