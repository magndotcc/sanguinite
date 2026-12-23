import com.mojang.datafixers.util.Pair;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderSet;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.RegistrySynchronization;
import net.minecraft.core.component.DataComponentInitializers;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializer;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.WorldLoader;
import net.minecraft.server.packs.repository.KnownPack;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.tags.TagLoader;
import net.minecraft.tags.TagNetworkSerialization.NetworkPayload;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.WorldDataConfiguration;

/** Vanilla's classes, started once: its own data pack, and registries built from what a server sent. */
final class Game {
  static CloseableResourceManager pack;
  /** The packs a vanilla client says it knows. */
  static List<KnownPack> clientPacks;
  /** The registries vanilla's own data pack gives. */
  static RegistryAccess.Frozen vanilla;
  /** What vanilla's own server would send, by registry: element id to contents, and tag to members. */
  static final Map<ResourceKey<?>, Map<Identifier, Tag>> vanillaElements = new HashMap<>();
  static final Map<ResourceKey<?>, Map<Identifier, Set<Identifier>>> vanillaTags = new HashMap<>();
  /** For each entity type its class and the type of every synced field. */
  static final Map<EntityType<?>, Class<?>> entityClass = new IdentityHashMap<>();
  private static final Map<Class<?>, EntityDataSerializer<?>[]> fields = new HashMap<>();

  static void start() throws Exception {
    SharedConstants.tryDetectVersion();
    Bootstrap.bootStrap();
    Pair<WorldDataConfiguration, CloseableResourceManager> packs =
        new WorldLoader.PackConfig(ServerPacksSource.createVanillaTrustedRepository(), WorldDataConfiguration.DEFAULT, false, true)
            .createResourceManager();
    pack = packs.getSecond();
    clientPacks = pack.listPacks().flatMap(p -> p.location().knownPackInfo().stream()).toList();
    LayeredRegistryAccess<RegistryLayer> initial = RegistryLayer.createRegistryAccess();
    List<Registry.PendingTags<?>> tags = TagLoader.loadTagsForExistingRegistries(pack, initial.getLayer(RegistryLayer.STATIC));
    List<HolderLookup.RegistryLookup<?>> lookups = TagLoader.buildUpdatedLookups(initial.getAccessForLoading(RegistryLayer.WORLD), tags);
    RegistryAccess.Frozen world = RegistryDataLoader.load(pack, lookups, RegistryDataLoader.WORLD_REGISTRIES, Runnable::run).join();
    LayeredRegistryAccess<RegistryLayer> layers = initial.replaceFrom(RegistryLayer.WORLD, world);
    vanilla = layers.compositeAccess();
    RegistrySynchronization.packRegistries(
        layers.compositeAccess().createSerializationContext(NbtOps.INSTANCE), world, Set.of(),
        (key, entries) -> {
          Map<Identifier, Tag> m = new LinkedHashMap<>();
          entries.forEach(e -> m.put(e.id(), e.data().orElseThrow()));
          vanillaElements.put(key, m);
        });
    tags.forEach(Registry.PendingTags::apply);
    initial.getLayer(RegistryLayer.STATIC).registries().forEach(e -> vanillaTags.put(e.key(), members(e.value())));
    world.registries().filter(e -> RegistrySynchronization.isNetworkable(e.key())).forEach(e -> vanillaTags.put(e.key(), members(e.value())));
    Expected.load(layers, tags);
    findEntityClasses();
  }

  static Map<Identifier, Set<Identifier>> members(HolderLookup.RegistryLookup<?> registry) {
    Map<Identifier, Set<Identifier>> out = new HashMap<>();
    registry.listTags().forEach(t -> {
      HolderSet<?> set = t;
      out.put(t.key().location(), set.stream().map(h -> h.unwrapKey().orElseThrow().identifier()).collect(Collectors.toSet()));
    });
    return out;
  }

  private static void findEntityClasses() throws Exception {
    for (Field f : EntityTypes.class.getDeclaredFields()) {
      if (!Modifier.isStatic(f.getModifiers()) || f.getType() != EntityType.class) continue;
      f.setAccessible(true);
      Type arg = ((ParameterizedType) f.getGenericType()).getActualTypeArguments()[0];
      Class<?> c = arg instanceof ParameterizedType p ? (Class<?>) p.getRawType() : (Class<?>) arg;
      entityClass.put((EntityType<?>) f.get(null), c);
      fieldsOf(c);
    }
    for (EntityType<?> t : BuiltInRegistries.ENTITY_TYPE)
      if (!entityClass.containsKey(t)) throw new IllegalStateException("no class known for " + t);
  }

  /** The serializer of every synced field of an entity class, by field number. */
  static EntityDataSerializer<?>[] fieldsOf(Class<?> c) throws Exception {
    EntityDataSerializer<?>[] have = fields.get(c);
    if (have != null) return have;
    List<EntityDataSerializer<?>> all = new ArrayList<>();
    for (Class<?> k = c; k != null && k != Object.class; k = k.getSuperclass()) {
      Class.forName(k.getName());
      for (Field f : k.getDeclaredFields()) {
        if (!Modifier.isStatic(f.getModifiers()) || f.getType() != EntityDataAccessor.class) continue;
        f.setAccessible(true);
        EntityDataAccessor<?> a = (EntityDataAccessor<?>) f.get(null);
        while (all.size() <= a.id()) all.add(null);
        if (all.set(a.id(), a.serializer()) != null) throw new IllegalStateException("field " + a.id() + " twice in " + c);
      }
    }
    if (all.contains(null)) throw new IllegalStateException("a field without a definition in " + c + ": " + all);
    EntityDataSerializer<?>[] out = all.toArray(new EntityDataSerializer<?>[0]);
    fields.put(c, out);
    return out;
  }

  /** Everything a client collected during configuration. */
  static final class Collected {
    final Map<ResourceKey<? extends Registry<?>>, List<RegistrySynchronization.PackedRegistryEntry>> elements = new LinkedHashMap<>();
    Map<ResourceKey<? extends Registry<?>>, NetworkPayload> tags;
  }

  /** Builds the client's registries as the real client does; throws what its loader throws. */
  static RegistryAccess.Frozen build(Collected got) {
    RegistryAccess.Frozen fixed = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
    Map<ResourceKey<? extends Registry<?>>, RegistryDataLoader.NetworkedRegistryData> load = new HashMap<>();
    got.elements.forEach((k, v) -> load.put(k, new RegistryDataLoader.NetworkedRegistryData(v, NetworkPayload.EMPTY)));
    List<Registry.PendingTags<?>> pending = new ArrayList<>();
    got.tags.forEach((key, tags) -> {
      if (tags.isEmpty()) return;
      if (RegistrySynchronization.isNetworkable(key)) {
        load.compute(key, (k, was) -> new RegistryDataLoader.NetworkedRegistryData(was == null ? List.of() : was.elements(), tags));
      } else {
        pending.add(resolve(fixed, key, tags));
      }
    });
    List<HolderLookup.RegistryLookup<?>> context = TagLoader.buildUpdatedLookups(fixed, pending);
    RegistryAccess.Frozen remote = RegistryDataLoader.load(load, pack, context, RegistryDataLoader.SYNCHRONIZED_REGISTRIES, Runnable::run).join();
    List<Registry<?>> all = new ArrayList<>();
    fixed.registries().forEach(e -> all.add(e.value()));
    remote.registries().forEach(e -> all.add(e.value()));
    RegistryAccess.Frozen access = new RegistryAccess.ImmutableRegistryAccess(all).freeze();
    pending.forEach(Registry.PendingTags::apply);
    BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(access).forEach(DataComponentInitializers.PendingComponents::apply);
    return access;
  }

  @SuppressWarnings({"unchecked", "rawtypes"})
  static Registry.PendingTags<?> resolve(RegistryAccess access, ResourceKey<? extends Registry<?>> key, NetworkPayload tags) {
    Registry registry = access.lookupOrThrow((ResourceKey) key);
    return registry.prepareTagReload(tags.resolve(registry));
  }

  /** Vanilla's contents of the registries, in the order and form a server has to send them. */
  static void compare(Collected got, boolean knewPack, RegistryAccess access, Report r) {
    Set<ResourceKey<?>> missing = new java.util.HashSet<>(vanillaElements.keySet());
    missing.removeAll(got.elements.keySet());
    if (!missing.isEmpty()) r.add(Report.Level.ERROR, "registry_data", "registries never sent", missing.toString(), null);
    got.elements.forEach((key, list) -> {
      Map<Identifier, Tag> want = vanillaElements.get(key);
      String name = key.identifier().toString();
      if (want == null) {
        r.add(Report.Level.ERROR, "registry_data", "registry that is not synced: " + name, name, null);
        return;
      }
      List<Identifier> ids = list.stream().map(RegistrySynchronization.PackedRegistryEntry::id).toList();
      if (ids.size() != Set.copyOf(ids).size()) r.add(Report.Level.ERROR, "registry_data", "an id twice in " + name, ids.toString(), null);
      if (!Set.copyOf(ids).equals(want.keySet())) r.add(Report.Level.ERROR, "registry_data", "other entries than vanilla in " + name, "got " + ids + " want " + want.keySet(), null);
      else if (!ids.equals(List.copyOf(want.keySet()))) r.add(Report.Level.ODD, "registry_data", "other order than vanilla in " + name, "got " + ids + " want " + want.keySet(), null);
      for (RegistrySynchronization.PackedRegistryEntry e : list) {
        if (knewPack && e.data().isPresent()) r.add(Report.Level.ODD, "registry_data", "contents sent although the pack is known", name + " " + e.id(), null);
        if (!knewPack && e.data().isEmpty()) r.add(Report.Level.ERROR, "registry_data", "no contents although no pack is known", name + " " + e.id(), null);
        if (e.data().isPresent() && want.containsKey(e.id()) && !want.get(e.id()).equals(e.data().get()))
          r.add(Report.Level.ERROR, "registry_data", "other contents than vanilla in " + name, e.id() + ": got " + e.data().get() + " want " + want.get(e.id()), null);
      }
    });
    vanillaTags.forEach((key, want) -> {
      if (want.isEmpty()) return;
      String name = key.identifier().toString();
      NetworkPayload p = got.tags.get(key);
      if (p == null) {
        r.add(Report.Level.ERROR, "update_tags", "no tags for " + name, name + " has " + want.size(), null);
        return;
      }
      Registry<?> reg = registry(access, key);
      Map<Identifier, Set<Identifier>> have = new HashMap<>();
      p.tags().forEach((tag, ids) -> {
        Set<Identifier> s = new java.util.HashSet<>();
        for (int id : ids) {
          var h = reg.get(id);
          if (h.isEmpty()) r.add(Report.Level.ERROR, "update_tags", "id that is not in " + name, tag + " has " + id + " of " + reg.size(), null);
          else if (!s.add(h.get().key().identifier())) r.add(Report.Level.ERROR, "update_tags", "an entry twice in a tag of " + name, tag + " has " + id + " twice", null);
        }
        have.put(tag, s);
      });
      if (!have.keySet().equals(want.keySet())) {
        Set<Identifier> a = new java.util.TreeSet<>(want.keySet());
        a.removeAll(have.keySet());
        Set<Identifier> b = new java.util.TreeSet<>(have.keySet());
        b.removeAll(want.keySet());
        r.add(Report.Level.ERROR, "update_tags", "other tags than vanilla for " + name, "missing " + a + " extra " + b, null);
      }
      want.forEach((tag, ids) -> {
        if (have.containsKey(tag) && !have.get(tag).equals(ids))
          r.add(Report.Level.ERROR, "update_tags", "other members than vanilla in a tag of " + name, tag + ": got " + have.get(tag) + " want " + ids, null);
      });
    });
    got.tags.keySet().forEach(k -> {
      if (!vanillaTags.containsKey(k)) r.add(Report.Level.ERROR, "update_tags", "tags for a registry vanilla has none for", k.toString(), null);
      else if (vanillaTags.get(k).isEmpty()) r.add(Report.Level.ODD, "update_tags", "empty tag list sent, vanilla leaves it out", k.toString(), null);
    });
  }

  @SuppressWarnings({"unchecked", "rawtypes"})
  static Registry<?> registry(RegistryAccess access, ResourceKey<?> key) {
    return access.lookupOrThrow((ResourceKey) key);
  }

  static ByteBuf buf(byte[] b) {
    return Unpooled.wrappedBuffer(b);
  }
}
