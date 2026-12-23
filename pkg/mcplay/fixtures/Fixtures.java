import io.netty.buffer.*;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.network.*;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.PacketType;
import net.minecraft.core.*;
import net.minecraft.resources.ResourceKey;
import net.minecraft.core.registries.IdMapProvider;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import java.lang.reflect.*;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import com.google.common.collect.ImmutableMultimap;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import com.mojang.brigadier.tree.RootCommandNode;
import com.mojang.datafixers.util.Either;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.SuggestLiteralString;
import net.minecraft.core.particles.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.*;
import net.minecraft.network.chat.numbers.*;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.protocol.game.*;
import net.minecraft.network.protocol.common.*;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.ServerLinks;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.stats.*;
import net.minecraft.util.Unit;
import net.minecraft.util.debug.*;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.BossEvent;
import net.minecraft.world.clock.*;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.PositionPath;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.PositionStep;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.animal.armadillo.Armadillo;
import net.minecraft.world.entity.animal.golem.CopperGolemState;
import net.minecraft.world.entity.animal.sniffer.Sniffer;
import net.minecraft.world.entity.decoration.painting.PaintingVariant;
import net.minecraft.world.entity.player.ProfilePublicKey;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.entity.vehicle.minecart.NewMinecartBehavior;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.item.crafting.display.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WeatheringCopper;
import net.minecraft.world.level.gameevent.*;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.Target;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.waypoints.*;
import net.minecraft.world.entity.EquipmentSlot;
import com.mojang.datafixers.util.Pair;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.world.level.saveddata.maps.*;
import net.minecraft.world.phys.Vec3;
import java.security.PublicKey;
import org.joml.Quaternionf;
import org.joml.Vector3fc;
import org.joml.Vector3f;

class BaseGen {
  static final sun.misc.Unsafe U;
  static { try { Field f = sun.misc.Unsafe.class.getDeclaredField("theUnsafe"); f.setAccessible(true); U=(sun.misc.Unsafe)f.get(null); } catch(Exception e){ throw new RuntimeException(e); } }
  static RegistryAccess.Frozen RA;
  static HolderLookup.Provider FULL;
  static Map<String,String> out = new LinkedHashMap<>();
  static Set<String> wanted;
  static StringBuilder notes = new StringBuilder();

  static Object firstHolder(ResourceKey<? extends Registry<?>> key) {
    Registry<?> br = BuiltInRegistries.REGISTRY.getValue((ResourceKey) key);
    if (br != null) return br.getAny().orElseThrow();
    return FULL.lookupOrThrow((ResourceKey) key).listElements().sorted(Comparator.comparing((Holder.Reference h) -> h.key().identifier())).findFirst().orElseThrow();
  }

  static Object allocNested(Class<?> t, int depth) throws Exception {
    if (t.isRecord()) {
      RecordComponent[] rc = t.getRecordComponents();
      Class<?>[] ps = new Class<?>[rc.length];
      Object[] args = new Object[rc.length];
      for (int i=0;i<rc.length;i++) { ps[i]=rc[i].getType(); args[i]=defaultValue(ps[i], rc[i].getGenericType(), t, rc[i].getName(), depth); }
      Constructor<?> c = t.getDeclaredConstructor(ps);
      c.setAccessible(true);
      return c.newInstance(args);
    }
    Object o = U.allocateInstance(t);
    fillFields(t, o, depth);
    return o;
  }

  static Object defaultValue(Class<?> t, Type gt, Class<?> owner, String fname, int depth) throws Exception {
    String tn = t.getName();
    // explicit field overrides
    if (owner.getName().equals("net.minecraft.network.protocol.game.ClientboundPlayerTeamPacket")) {}
    if (t == boolean.class || t == Boolean.class) return true;
    if (t == byte.class || t == Byte.class) return (byte)1;
    if (t == short.class || t == Short.class) return (short)1;
    if (t == int.class || t == Integer.class) return 1;
    if (t == long.class || t == Long.class) return 2L;
    if (t == float.class || t == Float.class) return 0.5f;
    if (t == double.class || t == Double.class) return 1.5;
    if (t == char.class || t == Character.class) return (char)1;
    if (t == String.class) return "a";
    if (t == UUID.class) return new UUID(1L, 2L);
    if (t == Optional.class) return Optional.empty();
    if (t == OptionalInt.class) return OptionalInt.empty();
    if (t == BitSet.class) return new BitSet();
    if (t == EnumSet.class) {
      if (gt instanceof ParameterizedType) {
        Type a = ((ParameterizedType)gt).getActualTypeArguments()[0];
        if (a instanceof Class && ((Class<?>)a).isEnum()) return EnumSet.noneOf((Class) a);
      }
      return EnumSet.noneOf(java.lang.annotation.ElementType.class);
    }
    if (tn.equals("it.unimi.dsi.fastutil.ints.IntList")) return new it.unimi.dsi.fastutil.ints.IntArrayList();
    if (tn.equals("it.unimi.dsi.fastutil.objects.Object2IntMap")) return new it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap<>();
    if (tn.equals("it.unimi.dsi.fastutil.shorts.ShortSet")) return new it.unimi.dsi.fastutil.shorts.ShortOpenHashSet();
    if (Set.class.isAssignableFrom(t)) return new HashSet<>();
    if (List.class.isAssignableFrom(t)) return new ArrayList<>();
    if (tn.equals("java.util.Collection")) return new ArrayList<>();
    if (Map.class.isAssignableFrom(t)) return new HashMap<>();
    if (tn.equals("net.minecraft.network.chat.Component")) return net.minecraft.network.chat.Component.literal("x");
    if (tn.equals("net.minecraft.core.BlockPos")) return new BlockPos(1,2,3);
    if (tn.equals("net.minecraft.world.level.ChunkPos")) return new net.minecraft.world.level.ChunkPos(1,2);
    if (tn.equals("net.minecraft.world.phys.Vec3")) return new net.minecraft.world.phys.Vec3(1.0,2.0,3.0);
    if (tn.equals("net.minecraft.resources.Identifier") || tn.equals("net.minecraft.resources.ResourceLocation")) return net.minecraft.resources.Identifier.fromNamespaceAndPath("minecraft","stone");
    if (tn.equals("net.minecraft.resources.ResourceKey")) {
      if (owner.getSimpleName().equals("ClientboundSetTimePacket")) return null;
      return Level.OVERWORLD;
    }
    if (tn.equals("net.minecraft.nbt.Tag") || tn.equals("net.minecraft.nbt.CompoundTag")) return new net.minecraft.nbt.CompoundTag();
    if (tn.equals("net.minecraft.world.item.ItemStack")) return ItemStack.EMPTY;
    if (tn.equals("net.minecraft.world.level.block.state.BlockState")) return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
    if (tn.equals("net.minecraft.world.entity.EntityType")) return net.minecraft.world.entity.EntityTypes.PIG;
    if (tn.equals("net.minecraft.world.level.block.entity.BlockEntityType")) return net.minecraft.world.level.block.entity.BlockEntityTypes.CHEST;
    if (tn.equals("net.minecraft.world.inventory.MenuType")) return net.minecraft.world.inventory.MenuType.ANVIL;
    if (tn.equals("net.minecraft.core.particles.ParticleOptions")) return net.minecraft.core.particles.ParticleTypes.CRIT;
    if (tn.equals("net.minecraft.core.particles.ParticleType")) return net.minecraft.core.particles.ParticleTypes.CRIT;
    if (tn.equals("net.minecraft.network.protocol.common.custom.CustomPacketPayload")) return new net.minecraft.network.protocol.common.custom.BrandPayload("a");
    if (tn.equals("net.minecraft.network.protocol.game.VecDelta")) return net.minecraft.network.protocol.game.VecDelta.ZERO;
    if (tn.equals("net.minecraft.world.entity.PositionPath")) return net.minecraft.world.entity.PositionPath.of(new net.minecraft.world.phys.Vec3(1.0,2.0,3.0));
    if (tn.equals("net.minecraft.world.entity.PositionMoveRotation")) return new net.minecraft.world.entity.PositionMoveRotation(new net.minecraft.world.phys.Vec3(1.0,2.0,3.0), new net.minecraft.world.phys.Vec3(1.0,2.0,3.0), 0.5f, 0.5f);
    if (tn.equals("net.minecraft.core.PositionAndRotation")) return net.minecraft.core.PositionAndRotation.of(new net.minecraft.world.phys.Vec3(1.0,2.0,3.0), 0.5f, 0.5f);
    if (tn.equals("net.minecraft.core.SectionPos")) return net.minecraft.core.SectionPos.of(1,2,3);
    if (tn.equals("net.minecraft.core.GlobalPos")) return net.minecraft.core.GlobalPos.of(Level.OVERWORLD, new BlockPos(1,2,3));
    if (tn.equals("net.minecraft.world.level.storage.LevelData$RespawnData")) return new net.minecraft.world.level.storage.LevelData.RespawnData(net.minecraft.core.GlobalPos.of(Level.OVERWORLD, new BlockPos(1,2,3)), 0.5f, 0.5f);
    if (tn.equals("net.minecraft.stats.RecipeBookSettings")) return new net.minecraft.stats.RecipeBookSettings();
    if (tn.equals("net.minecraft.network.chat.ChatType$Bound")) return net.minecraft.network.chat.ChatType.bind(net.minecraft.network.chat.ChatType.CHAT, FULL, net.minecraft.network.chat.Component.literal("x"));
    if (tn.equals("net.minecraft.network.chat.SignedMessageBody$Packed")) return new net.minecraft.network.chat.SignedMessageBody.Packed("a", Instant.ofEpochSecond(2), 2L, net.minecraft.network.chat.LastSeenMessages.Packed.EMPTY);
    if (tn.equals("net.minecraft.network.chat.FilterMask")) return net.minecraft.network.chat.FilterMask.PASS_THROUGH;
    if (tn.equals("net.minecraft.world.item.crafting.display.RecipeDisplay")) return new net.minecraft.world.item.crafting.display.ShapelessCraftingRecipeDisplay(List.of(), net.minecraft.world.item.crafting.display.SlotDisplay.Empty.INSTANCE, net.minecraft.world.item.crafting.display.SlotDisplay.Empty.INSTANCE);
    if (tn.equals("net.minecraft.world.level.saveddata.maps.MapId")) return new net.minecraft.world.level.saveddata.maps.MapId(1);
    if (tn.equals("net.minecraft.util.debug.DebugSubscription$Update")) return net.minecraft.util.debug.DebugSubscriptions.ENTITY_BLOCK_INTERSECTIONS.emptyUpdate();
    if (tn.equals("net.minecraft.util.debug.DebugSubscription$Event")) return net.minecraft.util.debug.DebugSubscriptions.ENTITY_BLOCK_INTERSECTIONS.packEvent(net.minecraft.util.debug.DebugEntityBlockIntersection.IN_AIR);
    if (t == byte[].class) return new byte[]{1};
    if (t == short[].class) return new short[]{1};
    if (t.getName().equals("[Lnet.minecraft.world.level.block.state.BlockState;")) return new net.minecraft.world.level.block.state.BlockState[]{net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()};
    if (tn.equals("net.minecraft.world.level.block.Block")) return net.minecraft.world.level.block.Blocks.STONE;
    if (tn.equals("net.minecraft.network.chat.MessageSignature$Packed")) return new net.minecraft.network.chat.MessageSignature.Packed(1);
    if (tn.equals("net.minecraft.world.item.component.SwingAnimation")) return net.minecraft.world.item.component.SwingAnimation.DEFAULT;
    if (tn.equals("net.minecraft.util.random.WeightedList")) return net.minecraft.util.random.WeightedList.of();
    if (tn.equals("net.minecraft.world.item.crafting.SelectableRecipe$SingleInputSet")) return net.minecraft.world.item.crafting.SelectableRecipe.SingleInputSet.empty();
    if (t == int[].class) return new int[]{1};
    if (t == long[].class) return new long[]{2};
    if (tn.equals("net.minecraft.core.Holder")) {
      Type a = gt instanceof ParameterizedType ? ((ParameterizedType)gt).getActualTypeArguments()[0] : null;
      String an = (a instanceof Class) ? ((Class<?>)a).getSimpleName() : "";
      switch (an) {
        case "SoundEvent": return Holder.direct(new net.minecraft.sounds.SoundEvent(net.minecraft.resources.Identifier.fromNamespaceAndPath("minecraft","stone"), Optional.of(0.5f)));
        case "MobEffect": return net.minecraft.world.effect.MobEffects.SPEED;
        case "Attribute": return net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED;
        case "DimensionType": return firstHolder(net.minecraft.core.registries.Registries.DIMENSION_TYPE);
        case "WorldClock": return firstHolder(net.minecraft.core.registries.Registries.WORLD_CLOCK);
        case "ChatType": return FULL.lookupOrThrow(net.minecraft.core.registries.Registries.CHAT_TYPE).getOrThrow(net.minecraft.network.chat.ChatType.CHAT);
        case "Dialog": return firstHolder(net.minecraft.core.registries.Registries.DIALOG);
        case "DamageType": return firstHolder(net.minecraft.core.registries.Registries.DAMAGE_TYPE);
        case "Item": return Items.STONE.builtInRegistryHolder();
        default: return null;
      }
    }
    if (t.isEnum()) return t.getEnumConstants()[0];
    if (t.isPrimitive()) return null;
    if (tn.startsWith("net.minecraft.network.protocol.")) return allocNested(t, depth+1);
    if (tn.startsWith("java.")) {
      try { Constructor<?> c = t.getDeclaredConstructor(); c.setAccessible(true); return c.newInstance(); } catch (Exception e) { return null; }
    }
    return null;
  }

  static void fillFields(Class<?> cls, Object obj, int depth) throws Exception {
    for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
      for (Field f : c.getDeclaredFields()) {
        if (Modifier.isStatic(f.getModifiers())) continue;
        Object v = defaultValue(f.getType(), f.getGenericType(), cls, f.getName(), depth);
        long off = U.objectFieldOffset(f);
        if (v == null) {
          if (f.getType().isPrimitive()) throw new RuntimeException("null primitive "+cls.getSimpleName()+"."+f.getName());
          notes.append("nullfield ").append(cls.getSimpleName()).append(".").append(f.getName()).append(" type=").append(f.getType().getName()).append("\n");
          continue;
        }
        if (f.getType() == boolean.class) U.putBoolean(obj, off, (Boolean)v);
        else if (f.getType() == byte.class) U.putByte(obj, off, (Byte)v);
        else if (f.getType() == short.class) U.putShort(obj, off, (Short)v);
        else if (f.getType() == int.class) U.putInt(obj, off, (Integer)v);
        else if (f.getType() == long.class) U.putLong(obj, off, (Long)v);
        else if (f.getType() == float.class) U.putFloat(obj, off, (Float)v);
        else if (f.getType() == double.class) U.putDouble(obj, off, (Double)v);
        else if (f.getType() == char.class) U.putChar(obj, off, (Character)v);
        else U.putObject(obj, off, v);
      }
    }
  }

  static Object makePacket(Class<?> cls) throws Exception {
    if (cls == net.minecraft.network.protocol.game.ClientboundBossEventPacket.class)
      return net.minecraft.network.protocol.game.ClientboundBossEventPacket.createRemovePacket(new UUID(1L,2L));
    if (cls == net.minecraft.network.protocol.game.ClientboundTrackedWaypointPacket.class)
      return net.minecraft.network.protocol.game.ClientboundTrackedWaypointPacket.removeWaypoint(new UUID(1L,2L));
    for (Field f : cls.getDeclaredFields()) {
      if (Modifier.isStatic(f.getModifiers()) && f.getName().equals("INSTANCE") && cls.isAssignableFrom(f.getType())) {
        f.setAccessible(true); return f.get(null);
      }
    }
    if (cls == net.minecraft.network.protocol.game.ClientboundBundleDelimiterPacket.class) {
      Constructor<?> c = cls.getDeclaredConstructor(); c.setAccessible(true); return c.newInstance();
    }
    if (cls.isRecord()) return allocNested(cls, 0);
    Object o = U.allocateInstance(cls);
    fillFields(cls, o, 0);
    return o;
  }

  @SuppressWarnings("unchecked")
  static String encode(Class<?> cls, Object pkt) throws Exception {
    Field f;
    try { f = cls.getField("STREAM_CODEC"); }
    catch (NoSuchFieldException e) { f = cls.getField("GAMEPLAY_STREAM_CODEC"); }
    StreamCodec<ByteBuf, Object> codec = (StreamCodec<ByteBuf, Object>) f.get(null);
    ByteBuf raw = Unpooled.buffer();
    RegistryFriendlyByteBuf b = new RegistryFriendlyByteBuf(raw, FULL, new IdMapProvider() {
      public <T> IdMap<T> idMapOrThrow(ResourceKey<? extends Registry<T>> key) {
        Registry<T> br = (Registry<T>) BuiltInRegistries.REGISTRY.getValue((ResourceKey) key);
        if (br != null) return br;
        List<Holder.Reference<T>> list = FULL.lookupOrThrow(key).listElements().sorted(Comparator.comparing((Holder.Reference<T> h) -> h.key().identifier())).toList();
        Map<T, Integer> map = new IdentityHashMap<>();
        for (int i=0;i<list.size();i++) map.put(list.get(i).value(), i);
        return new IdMap<T>() {
          public int getId(T v) { Integer x = map.get(v); if (x==null) throw new IllegalArgumentException("unknown value "+v); return x; }
          public T byId(int id) { return list.get(id).value(); }
          public int size() { return list.size(); }
          public Iterator<T> iterator() { return list.stream().map(Holder.Reference::value).iterator(); }
        };
      }
      public <T> IdMap<Holder<T>> idHolderMapOrThrow(ResourceKey<? extends Registry<T>> key) {
        Registry<T> br = (Registry<T>) BuiltInRegistries.REGISTRY.getValue((ResourceKey) key);
        if (br != null) return br.asHolderIdMap();
        List<Holder.Reference<T>> list = FULL.lookupOrThrow(key).listElements().sorted(Comparator.comparing((Holder.Reference<T> h) -> h.key().identifier())).toList();
        Map<Holder<T>, Integer> map = new IdentityHashMap<>();
        for (int i=0;i<list.size();i++) map.put((Holder<T>)list.get(i), i);
        return new IdMap<Holder<T>>() {
          public int getId(Holder<T> v) { Integer x = map.get(v); if (x==null) throw new IllegalArgumentException("unknown holder "+v); return x; }
          public Holder<T> byId(int id) { return (Holder<T>)list.get(id); }
          public int size() { return list.size(); }
          public Iterator<Holder<T>> iterator() { return list.stream().map(h->(Holder<T>)h).iterator(); }
        };
      }
    });
    codec.encode(b, pkt);
    return ByteBufUtil.hexDump(raw);
  }

  static void run(String[] args) throws Exception {
    String outDir = args.length > 0 ? args[0] : ".";
    FULL = VanillaRegistries.createWorldLookup();
    String json = Files.readString(java.nio.file.Path.of("/tmp/mc-ref-26/generated/reports/packets.json"));
    wanted = new LinkedHashSet<>();
    int pi = json.indexOf("\"clientbound\"", json.indexOf("\"play\""));
    int pb = json.indexOf('{', pi);
    int depth=0, i=pb;
    for (;i<json.length();i++){ char c=json.charAt(i); if(c=='{')depth++; else if(c=='}'){depth--; if(depth==0){i++;break;}} }
    String block = json.substring(pb,i);
    java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"minecraft:([^\"]+)\"").matcher(block);
    while (m.find()) wanted.add(m.group(1));

    String[] holders = {"net.minecraft.network.protocol.game.GamePacketTypes","net.minecraft.network.protocol.common.CommonPacketTypes","net.minecraft.network.protocol.cookie.CookiePacketTypes","net.minecraft.network.protocol.ping.PingPacketTypes"};
    Map<String,Class<?>> classes = new LinkedHashMap<>();
    for (String hn : holders) {
      Class<?> h = Class.forName(hn);
      for (Field f : h.getFields()) {
        if (!f.getName().startsWith("CLIENTBOUND_")) continue;
        if (!PacketType.class.isAssignableFrom(f.getType())) continue;
        Type gt = f.getGenericType();
        if (!(gt instanceof ParameterizedType)) continue;
        Type arg = ((ParameterizedType)gt).getActualTypeArguments()[0];
        if (!(arg instanceof Class)) continue;
        Class<?> cls = (Class<?>)arg;
        String rest = f.getName().substring("CLIENTBOUND_".length()).toLowerCase(Locale.ROOT);
        String name = rest;
        if (rest.equals("debug_block_value")) name="debug/block_value";
        if (rest.equals("debug_chunk_value")) name="debug/chunk_value";
        if (rest.equals("debug_entity_value")) name="debug/entity_value";
        if (rest.equals("debug_event")) name="debug/event";
        if (wanted.contains(name)) classes.put(name, cls);
      }
    }
    List<String> fails = new ArrayList<>();
    for (String name : wanted) {
      Class<?> cls = classes.get(name);
      if (cls==null) { fails.add(name+": NO CLASS"); continue; }
      try {
        if (cls == net.minecraft.network.protocol.game.ClientboundBundleDelimiterPacket.class) { out.put(name, ""); continue; }
        Object pkt = makePacket(cls);
        String hex = encode(cls, pkt);
        out.put(name, hex);
      } catch (Throwable e) {
        Throwable c = e.getCause()!=null ? e.getCause() : e;
        fails.add(name+": "+c.getClass().getSimpleName()+": "+c.getMessage());
      }
    }
    StringBuilder sb = new StringBuilder();
    for (var e : out.entrySet()) sb.append(e.getKey()).append("=").append(e.getValue()).append('\n');
    Files.writeString(java.nio.file.Path.of(outDir, "fixtures3.txt"), sb.toString());
    StringBuilder fb = new StringBuilder();
    for (String x : fails) fb.append(x).append('\n');
    Files.writeString(java.nio.file.Path.of(outDir, "fails3.txt"), fb.toString());
    // dump some registry ids for test notes
    for (var key : List.of(net.minecraft.core.registries.Registries.DIMENSION_TYPE, net.minecraft.core.registries.Registries.DIALOG, net.minecraft.core.registries.Registries.CHAT_TYPE, net.minecraft.core.registries.Registries.WORLD_CLOCK)) {
      var list = FULL.lookupOrThrow((ResourceKey)key).listElements().toList();
      var first = list.get(0);
      notes.append(key.identifier()).append("\n");
      notes.append(key.identifier()).append(" size=").append(list.size()).append("\n");
    }
    Files.writeString(java.nio.file.Path.of(outDir, "notes3.txt"), notes.toString());
  }
}

class VariantGen {
  static final sun.misc.Unsafe U;
  static { try { Field f = sun.misc.Unsafe.class.getDeclaredField("theUnsafe"); f.setAccessible(true); U=(sun.misc.Unsafe)f.get(null); } catch(Exception e){ throw new RuntimeException(e); } }
  static HolderLookup.Provider FULL;
  static final Map<String,String> out = new LinkedHashMap<>();
  static final Map<String,String> hints = new LinkedHashMap<>();
  static final List<String> fails = new ArrayList<>();

  static Object firstHolder(ResourceKey<? extends Registry<?>> key) {
    Registry<?> br = BuiltInRegistries.REGISTRY.getValue((ResourceKey) key);
    if (br != null) return br.getAny().orElseThrow();
    return FULL.lookupOrThrow((ResourceKey) key).listElements().sorted(Comparator.comparing((Holder.Reference h) -> h.key().identifier())).findFirst().orElseThrow();
  }

  static void setField(Object o, String name, Object val) {
    for (Class<?> c = o.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
      try {
        Field f = c.getDeclaredField(name);
        long off = U.objectFieldOffset(f);
        Class<?> t = f.getType();
        if (t == boolean.class) U.putBoolean(o, off, (Boolean)val);
        else if (t == byte.class) U.putByte(o, off, (Byte)val);
        else if (t == short.class) U.putShort(o, off, (Short)val);
        else if (t == int.class) U.putInt(o, off, (Integer)val);
        else if (t == long.class) U.putLong(o, off, (Long)val);
        else if (t == float.class) U.putFloat(o, off, (Float)val);
        else if (t == double.class) U.putDouble(o, off, (Double)val);
        else if (t == char.class) U.putChar(o, off, (Character)val);
        else U.putObject(o, off, val);
        return;
      } catch (NoSuchFieldException ignored) { }
    }
    throw new RuntimeException("no field " + name + " on " + o.getClass());
  }

  static PublicKey fakeRsaKey(final byte[] encoded) {
    return new PublicKey() {
      public String getAlgorithm() { return "RSA"; }
      public String getFormat() { return "X.509"; }
      public byte[] getEncoded() { return encoded; }
    };
  }

  static RegistryFriendlyByteBuf newBuf() {
    ByteBuf raw = Unpooled.buffer();
    return new RegistryFriendlyByteBuf(raw, FULL, new IdMapProvider() {
      public <T> IdMap<T> idMapOrThrow(ResourceKey<? extends Registry<T>> key) {
        Registry<T> br = (Registry<T>) BuiltInRegistries.REGISTRY.getValue((ResourceKey) key);
        if (br != null) return br;
        List<Holder.Reference<T>> list = FULL.lookupOrThrow(key).listElements().sorted(Comparator.comparing((Holder.Reference<T> h) -> h.key().identifier())).toList();
        Map<T, Integer> map = new IdentityHashMap<>();
        for (int i=0;i<list.size();i++) map.put(list.get(i).value(), i);
        return new IdMap<T>() {
          public int getId(T v) { Integer x = map.get(v); if (x==null) throw new IllegalArgumentException("unknown value "+v); return x; }
          public T byId(int id) { return list.get(id).value(); }
          public int size() { return list.size(); }
          public Iterator<T> iterator() { return list.stream().map(Holder.Reference::value).iterator(); }
        };
      }
      public <T> IdMap<Holder<T>> idHolderMapOrThrow(ResourceKey<? extends Registry<T>> key) {
        Registry<T> br = (Registry<T>) BuiltInRegistries.REGISTRY.getValue((ResourceKey) key);
        if (br != null) return br.asHolderIdMap();
        List<Holder.Reference<T>> list = FULL.lookupOrThrow(key).listElements().sorted(Comparator.comparing((Holder.Reference<T> h) -> h.key().identifier())).toList();
        Map<Holder<T>, Integer> map = new IdentityHashMap<>();
        for (int i=0;i<list.size();i++) map.put((Holder<T>)list.get(i), i);
        return new IdMap<Holder<T>>() {
          public int getId(Holder<T> v) { Integer x = map.get(v); if (x==null) throw new IllegalArgumentException("unknown holder "+v); return x; }
          public Holder<T> byId(int id) { return (Holder<T>)list.get(id); }
          public int size() { return list.size(); }
          public Iterator<Holder<T>> iterator() { return list.stream().map(h->(Holder<T>)h).iterator(); }
        };
      }
    });
  }

  @SuppressWarnings("unchecked")
  static String raw(StreamCodec codec, Object value) {
    RegistryFriendlyByteBuf b = newBuf();
    codec.encode(b, value);
    return ByteBufUtil.hexDump(b);
  }

  @SuppressWarnings("unchecked")
  static String encode(Class<?> cls, Object pkt) throws Exception {
    Field f;
    try { f = cls.getField("STREAM_CODEC"); }
    catch (NoSuchFieldException e) { f = cls.getField("GAMEPLAY_STREAM_CODEC"); }
    return raw((StreamCodec) f.get(null), pkt);
  }

  static void add(String name, Class<?> cls, Object pkt) {
    try { out.put(name, encode(cls, pkt)); }
    catch (Throwable e) { Throwable c = e.getCause()!=null ? e.getCause() : e; fails.add(name+": "+c.getClass().getSimpleName()+": "+c.getMessage()); }
  }

  static void addPacket(String name, Object pkt) {
    add(name, pkt.getClass(), pkt);
  }

  static void hint(String name, String value) { hints.put(name, value); }

  static void hintInt(String name, int value) { hints.put(name, Integer.toString(value)); }

  static void hintQ(String name, long value) { hints.put(name, Long.toString(value)); }

  static void run(String[] args) throws Exception {
    String outDir = args.length > 0 ? args[0] : ".";
    FULL = VanillaRegistries.createWorldLookup();

    // ---- Boss event ----
    UUID bar = new UUID(1, 2);
    ServerBossEvent boss = new ServerBossEvent(bar, Component.literal("x"), BossEvent.BossBarColor.BLUE, BossEvent.BossBarOverlay.NOTCHED_10);
    boss.setProgress(0.5F);
    boss.setDarkenScreen(true).setPlayBossMusic(true).setCreateWorldFog(true);
    addPacket("boss_add", ClientboundBossEventPacket.createAddPacket(boss));
    addPacket("boss_progress", ClientboundBossEventPacket.createUpdateProgressPacket(boss));
    addPacket("boss_name", ClientboundBossEventPacket.createUpdateNamePacket(boss));
    addPacket("boss_style", ClientboundBossEventPacket.createUpdateStylePacket(boss));
    ServerBossEvent boss2 = new ServerBossEvent(bar, Component.literal("x"), BossEvent.BossBarColor.GREEN, BossEvent.BossBarOverlay.NOTCHED_20);
    boss2.setDarkenScreen(false).setPlayBossMusic(true).setCreateWorldFog(false);
    addPacket("boss_properties", ClientboundBossEventPacket.createUpdatePropertiesPacket(boss2));

    // ---- Objective ----
    ObjectiveCriteria.RenderType RT_H = ObjectiveCriteria.RenderType.HEARTS;
    Objective oAddPlain = new Objective(new net.minecraft.world.scores.Scoreboard(), "obj", ObjectiveCriteria.DUMMY, Component.literal("x"), ObjectiveCriteria.RenderType.INTEGER, false, null);
    addPacket("objective_add_plain", new ClientboundSetObjectivePacket(oAddPlain, 0));
    Objective oAddHearts = new Objective(new net.minecraft.world.scores.Scoreboard(), "obj", ObjectiveCriteria.DUMMY, Component.literal("x"), RT_H, false, new FixedFormat(Component.literal("x")));
    addPacket("objective_add_hearts_fixed", new ClientboundSetObjectivePacket(oAddHearts, 0));
    Objective oChangeBlank = new Objective(new net.minecraft.world.scores.Scoreboard(), "obj", ObjectiveCriteria.DUMMY, Component.literal("x"), ObjectiveCriteria.RenderType.INTEGER, false, BlankFormat.INSTANCE);
    addPacket("objective_change_blank", new ClientboundSetObjectivePacket(oChangeBlank, 2));
    Objective oChangeStyled = new Objective(new net.minecraft.world.scores.Scoreboard(), "obj", ObjectiveCriteria.DUMMY, Component.literal("x"), RT_H, false, StyledFormat.NO_STYLE);
    addPacket("objective_change_styled", new ClientboundSetObjectivePacket(oChangeStyled, 2));
    hint("style_empty", raw(Style.Serializer.TRUSTED_STREAM_CODEC, Style.EMPTY));

    // ---- Teams ----
    net.minecraft.world.scores.PlayerTeam team = new net.minecraft.world.scores.PlayerTeam(new net.minecraft.world.scores.Scoreboard(), "t");
    team.setDisplayName(Component.literal("x"));
    team.setPlayerPrefix(Component.literal("x"));
    team.setPlayerSuffix(Component.literal("x"));
    team.setNameTagVisibility(net.minecraft.world.scores.Team.Visibility.HIDE_FOR_OTHER_TEAMS);
    team.setCollisionRule(net.minecraft.world.scores.Team.CollisionRule.PUSH_OWN_TEAM);
    team.setColor(Optional.of(net.minecraft.world.scores.TeamColor.RED));
    team.setAllowFriendlyFire(true);
    team.setSeeFriendlyInvisibles(false);
    ((Set<String>)(Object)team.getPlayers()).add("a");
    ((Set<String>)(Object)team.getPlayers()).add("b");
    addPacket("team_add", ClientboundSetPlayerTeamPacket.createAddOrModifyPacket(team, true));
    addPacket("team_change", ClientboundSetPlayerTeamPacket.createAddOrModifyPacket(team, false));
    addPacket("team_add_players", ClientboundSetPlayerTeamPacket.createPlayerPacket(team, "a", ClientboundSetPlayerTeamPacket.Action.ADD));
    addPacket("team_remove_players", ClientboundSetPlayerTeamPacket.createPlayerPacket(team, "b", ClientboundSetPlayerTeamPacket.Action.REMOVE));

    // ---- Player info ----
    PropertyMap signedProps = new PropertyMap(ImmutableMultimap.of("textures", new Property("textures", "val", "sig")));
    PropertyMap unsignedProps = new PropertyMap(ImmutableMultimap.of("textures", new Property("textures", "val")));
    GameProfile profSigned = new GameProfile(new UUID(1, 2), "a", signedProps);
    GameProfile profUnsigned = new GameProfile(new UUID(1, 2), "a", unsignedProps);
    GameProfile profEmpty = new GameProfile(new UUID(1, 2), "a", PropertyMap.EMPTY);
    ProfilePublicKey.Data keyData = new ProfilePublicKey.Data(Instant.ofEpochMilli(1000), fakeRsaKey(new byte[]{1,2,3}), new byte[]{4,5});
    RemoteChatSession.Data chatData = new RemoteChatSession.Data(new UUID(3, 4), keyData);
    EnumSet<ClientboundPlayerInfoUpdatePacket.Action> allActions = EnumSet.allOf(ClientboundPlayerInfoUpdatePacket.Action.class);
    ClientboundPlayerInfoUpdatePacket.Entry infoAllTrue = new ClientboundPlayerInfoUpdatePacket.Entry(
      new UUID(1, 2), profSigned, true, 5, net.minecraft.world.level.GameType.SPECTATOR, Component.literal("x"), true, 7, chatData);
    ClientboundPlayerInfoUpdatePacket infoPkt = (ClientboundPlayerInfoUpdatePacket) U.allocateInstance(ClientboundPlayerInfoUpdatePacket.class);
    setField(infoPkt, "actions", allActions);
    setField(infoPkt, "entries", List.of(infoAllTrue));
    addPacket("info_all_true", infoPkt);
    ClientboundPlayerInfoUpdatePacket.Entry infoAllFalse = new ClientboundPlayerInfoUpdatePacket.Entry(
      new UUID(1, 2), profEmpty, false, 0, net.minecraft.world.level.GameType.SURVIVAL, null, false, 0, null);
    ClientboundPlayerInfoUpdatePacket infoPkt2 = (ClientboundPlayerInfoUpdatePacket) U.allocateInstance(ClientboundPlayerInfoUpdatePacket.class);
    setField(infoPkt2, "actions", allActions);
    setField(infoPkt2, "entries", List.of(infoAllFalse));
    addPacket("info_all_false", infoPkt2);
    EnumSet<ClientboundPlayerInfoUpdatePacket.Action> addDisp = EnumSet.of(ClientboundPlayerInfoUpdatePacket.Action.ADD_PLAYER, ClientboundPlayerInfoUpdatePacket.Action.UPDATE_DISPLAY_NAME);
    ClientboundPlayerInfoUpdatePacket.Entry infoSubset = new ClientboundPlayerInfoUpdatePacket.Entry(
      new UUID(1, 2), profUnsigned, false, 0, net.minecraft.world.level.GameType.SURVIVAL, Component.literal("x"), false, 0, null);
    ClientboundPlayerInfoUpdatePacket infoPkt3 = (ClientboundPlayerInfoUpdatePacket) U.allocateInstance(ClientboundPlayerInfoUpdatePacket.class);
    setField(infoPkt3, "actions", addDisp);
    setField(infoPkt3, "entries", List.of(infoSubset));
    addPacket("info_subset", infoPkt3);
    EnumSet<ClientboundPlayerInfoUpdatePacket.Action> misc = EnumSet.of(
      ClientboundPlayerInfoUpdatePacket.Action.INITIALIZE_CHAT,
      ClientboundPlayerInfoUpdatePacket.Action.UPDATE_GAME_MODE,
      ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LISTED,
      ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LATENCY,
      ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LIST_ORDER,
      ClientboundPlayerInfoUpdatePacket.Action.UPDATE_HAT);
    ClientboundPlayerInfoUpdatePacket.Entry infoMisc = new ClientboundPlayerInfoUpdatePacket.Entry(
      new UUID(1, 2), null, true, 9, net.minecraft.world.level.GameType.CREATIVE, null, true, 3, chatData);
    ClientboundPlayerInfoUpdatePacket infoPkt4 = (ClientboundPlayerInfoUpdatePacket) U.allocateInstance(ClientboundPlayerInfoUpdatePacket.class);
    setField(infoPkt4, "actions", misc);
    setField(infoPkt4, "entries", List.of(infoMisc));
    addPacket("info_misc", infoPkt4);

    // ---- Metadata 0..43 ----
    int stoneState = Block.getId(Blocks.STONE.defaultBlockState());
    hintInt("stone_state_id", stoneState);
    int itemStone = BuiltInRegistries.ITEM.getId(Items.STONE);
    hintInt("stone_item_id", itemStone);
    Holder<net.minecraft.world.entity.npc.villager.VillagerType> villagerType = (Holder) BuiltInRegistries.VILLAGER_TYPE.getAny().orElseThrow();
    Holder<net.minecraft.world.entity.npc.villager.VillagerProfession> villagerProf = (Holder) BuiltInRegistries.VILLAGER_PROFESSION.getAny().orElseThrow();
    int vtId = BuiltInRegistries.VILLAGER_TYPE.getId(villagerType.value());
    int vpId = BuiltInRegistries.VILLAGER_PROFESSION.getId(villagerProf.value());
    hintInt("villager_type_id", vtId);
    hintInt("villager_profession_id", vpId);
    hint("resolvable_profile", raw(ResolvableProfile.STREAM_CODEC, ResolvableProfile.createUnresolved("a")));

    Object[][] meta = new Object[][]{
      {EntityDataSerializers.BYTE, (byte)1},
      {EntityDataSerializers.INT, 1},
      {EntityDataSerializers.LONG, 2L},
      {EntityDataSerializers.FLOAT, 1.5F},
      {EntityDataSerializers.STRING, "a"},
      {EntityDataSerializers.COMPONENT, Component.literal("x")},
      {EntityDataSerializers.OPTIONAL_COMPONENT, Optional.of(Component.literal("x"))},
      {EntityDataSerializers.ITEM_STACK, ItemStack.EMPTY},
      {EntityDataSerializers.BOOLEAN, true},
      {EntityDataSerializers.ROTATIONS, new Rotations(1.0F, 2.0F, 3.0F)},
      {EntityDataSerializers.BLOCK_POS, new BlockPos(1, 2, 3)},
      {EntityDataSerializers.OPTIONAL_BLOCK_POS, Optional.of(new BlockPos(1, 2, 3))},
      {EntityDataSerializers.DIRECTION, Direction.NORTH},
      {EntityDataSerializers.OPTIONAL_LIVING_ENTITY_REFERENCE, Optional.of(EntityReference.of(new UUID(1, 2)))},
      {EntityDataSerializers.BLOCK_STATE, Blocks.STONE.defaultBlockState()},
      {EntityDataSerializers.OPTIONAL_BLOCK_STATE, Optional.of(Blocks.STONE.defaultBlockState())},
      {EntityDataSerializers.PARTICLE, ParticleTypes.CRIT},
      {EntityDataSerializers.PARTICLES, List.of(ParticleTypes.CRIT)},
      {EntityDataSerializers.VILLAGER_DATA, new net.minecraft.world.entity.npc.villager.VillagerData(villagerType, villagerProf, 2)},
      {EntityDataSerializers.OPTIONAL_UNSIGNED_INT, OptionalInt.of(1)},
      {EntityDataSerializers.POSE, Pose.SLEEPING},
      {EntityDataSerializers.CAT_VARIANT, firstHolder(Registries.CAT_VARIANT)},
      {EntityDataSerializers.CAT_SOUND_VARIANT, firstHolder(Registries.CAT_SOUND_VARIANT)},
      {EntityDataSerializers.COW_VARIANT, firstHolder(Registries.COW_VARIANT)},
      {EntityDataSerializers.COW_SOUND_VARIANT, firstHolder(Registries.COW_SOUND_VARIANT)},
      {EntityDataSerializers.WOLF_VARIANT, firstHolder(Registries.WOLF_VARIANT)},
      {EntityDataSerializers.WOLF_SOUND_VARIANT, firstHolder(Registries.WOLF_SOUND_VARIANT)},
      {EntityDataSerializers.FROG_VARIANT, firstHolder(Registries.FROG_VARIANT)},
      {EntityDataSerializers.PIG_VARIANT, firstHolder(Registries.PIG_VARIANT)},
      {EntityDataSerializers.PIG_SOUND_VARIANT, firstHolder(Registries.PIG_SOUND_VARIANT)},
      {EntityDataSerializers.CHICKEN_VARIANT, firstHolder(Registries.CHICKEN_VARIANT)},
      {EntityDataSerializers.CHICKEN_SOUND_VARIANT, firstHolder(Registries.CHICKEN_SOUND_VARIANT)},
      {EntityDataSerializers.ZOMBIE_NAUTILUS_VARIANT, firstHolder(Registries.ZOMBIE_NAUTILUS_VARIANT)},
      {EntityDataSerializers.OPTIONAL_GLOBAL_POS, Optional.of(GlobalPos.of(Level.OVERWORLD, new BlockPos(1, 2, 3)))},
      {EntityDataSerializers.PAINTING_VARIANT, firstHolder(Registries.PAINTING_VARIANT)},
      {EntityDataSerializers.SNIFFER_STATE, Sniffer.State.SNIFFING},
      {EntityDataSerializers.ARMADILLO_STATE, Armadillo.ArmadilloState.ROLLING},
      {EntityDataSerializers.COPPER_GOLEM_STATE, CopperGolemState.GETTING_ITEM},
      {EntityDataSerializers.WEATHERING_COPPER_STATE, WeatheringCopper.WeatherState.EXPOSED},
      {EntityDataSerializers.VECTOR3, new Vector3f(1.0F, 2.0F, 3.0F)},
      {EntityDataSerializers.QUATERNION, new Quaternionf(1.0F, 2.0F, 3.0F, 4.0F)},
      {EntityDataSerializers.RESOLVABLE_PROFILE, ResolvableProfile.createUnresolved("a")},
      {EntityDataSerializers.HUMANOID_ARM, HumanoidArm.RIGHT},
      {EntityDataSerializers.DYE_COLOR, DyeColor.LIME},
    };
    for (int i = 0; i < meta.length; i++) {
      var ser = (net.minecraft.network.syncher.EntityDataSerializer) meta[i][0];
      SynchedEntityData.DataValue<?> dv = new SynchedEntityData.DataValue<>(i, ser, meta[i][1]);
      addPacket("meta_" + i, new ClientboundSetEntityDataPacket(1, List.of(dv)));
    }
    // optional empty variants
    Object[][] metaEmpty = new Object[][]{
      {6, EntityDataSerializers.OPTIONAL_COMPONENT, Optional.empty()},
      {11, EntityDataSerializers.OPTIONAL_BLOCK_POS, Optional.empty()},
      {13, EntityDataSerializers.OPTIONAL_LIVING_ENTITY_REFERENCE, Optional.empty()},
      {15, EntityDataSerializers.OPTIONAL_BLOCK_STATE, Optional.empty()},
      {19, EntityDataSerializers.OPTIONAL_UNSIGNED_INT, OptionalInt.empty()},
      {33, EntityDataSerializers.OPTIONAL_GLOBAL_POS, Optional.empty()},
    };
    for (Object[] row : metaEmpty) {
      int idx = (Integer) row[0];
      var ser = (net.minecraft.network.syncher.EntityDataSerializer) row[1];
      SynchedEntityData.DataValue<?> dv = new SynchedEntityData.DataValue<>(idx, ser, row[2]);
      addPacket("meta_opt_empty_" + idx, new ClientboundSetEntityDataPacket(1, List.of(dv)));
    }

    // ---- Particles ----
    hint("item_stack_template", raw(ItemStackTemplate.STREAM_CODEC, new ItemStackTemplate(Items.STONE)));
    EntityPositionSource eps = (EntityPositionSource) U.allocateInstance(EntityPositionSource.class);
    setField(eps, "entityOrUuidOrId", Either.right(Either.right(5)));
    setField(eps, "yOffset", 0.25F);
    Object[][] particles = new Object[][]{
      {"simple", ParticleTypes.CRIT},
      {"block", new BlockParticleOption(ParticleTypes.BLOCK, Blocks.STONE.defaultBlockState())},
      {"block_marker", new BlockParticleOption(ParticleTypes.BLOCK_MARKER, Blocks.STONE.defaultBlockState())},
      {"geyser", new GeyserParticleOptions(ParticleTypes.GEYSER, 5)},
      {"geyser_base", new GeyserBaseParticleOptions(ParticleTypes.GEYSER_BASE, 6, 0.25F)},
      {"geyser_poof", new GeyserBaseParticleOptions(ParticleTypes.GEYSER_POOF, 7, 0.75F)},
      {"geyser_plume", new GeyserParticleOptions(ParticleTypes.GEYSER_PLUME, 8)},
      {"dragon_breath", PowerParticleOption.create(ParticleTypes.DRAGON_BREATH, 0.5F)},
      {"dust", new DustParticleOptions(0x112233, 1.5F)},
      {"dust_color_transition", new DustColorTransitionOptions(0x112233, 0x445566, 2.0F)},
      {"effect", SpellParticleOption.create(ParticleTypes.EFFECT, 0x112233, 0.5F)},
      {"entity_effect", ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, 0x112233)},
      {"falling_dust", new BlockParticleOption(ParticleTypes.FALLING_DUST, Blocks.STONE.defaultBlockState())},
      {"tinted_leaves", ColorParticleOption.create(ParticleTypes.TINTED_LEAVES, 0x112233)},
      {"sculk_charge", new SculkChargeParticleOptions(1.5F)},
      {"flash", ColorParticleOption.create(ParticleTypes.FLASH, 0x112233)},
      {"instant_effect", SpellParticleOption.create(ParticleTypes.INSTANT_EFFECT, 0x112233, 0.25F)},
      {"item", new ItemParticleOption(ParticleTypes.ITEM, new ItemStackTemplate(Items.STONE))},
      {"vibration_block", new VibrationParticleOption(new BlockPositionSource(new BlockPos(1, 2, 3)), 5)},
      {"vibration_entity", new VibrationParticleOption(eps, 7)},
      {"trail", new TrailParticleOption(new Vec3(1.0, 2.0, 3.0), 0x112233, 5)},
      {"current_down", new WaterCurrentDownParticleOptions(0.5F)},
      {"bubble_column_up", new BubbleColumnUpParticleOptions(0.25F)},
      {"shriek", new ShriekParticleOption(7)},
      {"dust_pillar", new BlockParticleOption(ParticleTypes.DUST_PILLAR, Blocks.STONE.defaultBlockState())},
      {"block_crumble", new BlockParticleOption(ParticleTypes.BLOCK_CRUMBLE, Blocks.STONE.defaultBlockState())},
    };
    for (Object[] row : particles) {
      String pname = (String) row[0];
      ParticleOptions opt = (ParticleOptions) row[1];
      var pkt = new ClientboundLevelParticlesPacket(opt, true, true, 1.0, 2.0, 3.0, 0.5F, 0.5F, 0.5F, 0.25F, 0.25F, 0.25F, 1,
        ClientboundLevelParticlesPacket.RandomizationType.DEFAULT);
      addPacket("particle_" + pname, pkt);
    }
    var prAlt = new ClientboundLevelParticlesPacket(ParticleTypes.CRIT, false, true, 1.0, 2.0, 3.0, 0.5F, 0.5F, 0.5F, 0.25F, 0.25F, 0.25F, 2,
      ClientboundLevelParticlesPacket.RandomizationType.ALTERNATIVE);
    addPacket("particle_random_alt", prAlt);
    var prAltSpeed = new ClientboundLevelParticlesPacket(ParticleTypes.CRIT, true, false, 1.0, 2.0, 3.0, 0.5F, 0.5F, 0.5F, 0.25F, 0.25F, 0.25F, 3,
      ClientboundLevelParticlesPacket.RandomizationType.ALTERNATIVE_WITH_SPEED);
    addPacket("particle_random_alt_speed", prAltSpeed);

    // ---- Map item data ----
    Holder.Reference<?> decor = BuiltInRegistries.MAP_DECORATION_TYPE.getAny().orElseThrow();
    int decorId = BuiltInRegistries.MAP_DECORATION_TYPE.getId((MapDecorationType) decor.value());
    hintInt("map_decoration_type_id", decorId);
    List<MapDecoration> decs = List.of(
      new MapDecoration((Holder<MapDecorationType>) decor, (byte)1, (byte)2, (byte)15, Optional.of(Component.literal("x"))),
      new MapDecoration((Holder<MapDecorationType>) decor, (byte)3, (byte)4, (byte)5, Optional.empty()));
    addPacket("map_decorations", new ClientboundMapItemDataPacket(new MapId(1), (byte)2, false, Optional.of(decs), Optional.empty()));
    addPacket("map_patch", new ClientboundMapItemDataPacket(new MapId(2), (byte)1, true, Optional.empty(),
      Optional.of(new MapItemSavedData.MapPatch(1, 2, 2, 1, new byte[]{7, 8}))));

    // ---- Command suggestions ----
    addPacket("suggestions_tooltips", new ClientboundCommandSuggestionsPacket(1, 1, 1, List.of(
      new ClientboundCommandSuggestionsPacket.Entry("a", Optional.of(Component.literal("x"))),
      new ClientboundCommandSuggestionsPacket.Entry("b", Optional.empty()))));

    // ---- Commands ----
    RootCommandNode<Object> root = new RootCommandNode<>();
    LiteralCommandNode<Object> runNode = LiteralArgumentBuilder.<Object>literal("run").build();
    root.addChild(runNode);
    ArgumentCommandNode<Object, String> argNode = RequiredArgumentBuilder.<Object, String>argument("arg", StringArgument.word()).build();
    runNode.addChild(argNode);
    RequiredArgumentBuilder<Object, String> pickB = RequiredArgumentBuilder.<Object, String>argument("pick", StringArgument.word());
    pickB.suggests((SuggestionProvider) SuggestLiteralString.suggestLiteral("a", "b"));
    runNode.addChild(pickB.build());
    LiteralCommandNode<Object> aliasNode = LiteralArgumentBuilder.<Object>literal("alias").redirect(runNode).build();
    root.addChild(aliasNode);
    var inspector = new ClientboundCommandsPacket.NodeInspector<Object>() {
      public boolean isExecutable(com.mojang.brigadier.tree.CommandNode<? extends Object> node) { return !node.getName().equals("arg"); }
      public boolean isRestricted(com.mojang.brigadier.tree.CommandNode<? extends Object> node) { return node.getName().equals("pick"); }
    };
    addPacket("commands_tree", new ClientboundCommandsPacket(root, inspector));
    hintInt("parser_word_id", BuiltInRegistries.COMMAND_ARGUMENT_TYPE.getId(StringArgument.Word.TYPE));

    // ---- Recipe book ----
    RecipeBookSettings rbs = new RecipeBookSettings();
    rbs.setOpen(net.minecraft.world.inventory.RecipeBookType.CRAFTING, true);
    rbs.setFiltering(net.minecraft.world.inventory.RecipeBookType.CRAFTING, false);
    rbs.setOpen(net.minecraft.world.inventory.RecipeBookType.FURNACE, false);
    rbs.setFiltering(net.minecraft.world.inventory.RecipeBookType.FURNACE, true);
    rbs.setOpen(net.minecraft.world.inventory.RecipeBookType.BLAST_FURNACE, true);
    rbs.setFiltering(net.minecraft.world.inventory.RecipeBookType.BLAST_FURNACE, true);
    rbs.setOpen(net.minecraft.world.inventory.RecipeBookType.SMOKER, false);
    rbs.setFiltering(net.minecraft.world.inventory.RecipeBookType.SMOKER, false);
    addPacket("recipe_book_settings_mixed", new ClientboundRecipeBookSettingsPacket(rbs));

    RecipeDisplayEntry rde = new RecipeDisplayEntry(
      new RecipeDisplayId(1),
      new ShapelessCraftingRecipeDisplay(List.of(), SlotDisplay.Empty.INSTANCE, SlotDisplay.Empty.INSTANCE),
      OptionalInt.of(3),
      RecipeBookCategories.CRAFTING_BUILDING_BLOCKS,
      Optional.empty());
    hint("recipe_display_entry", raw(RecipeDisplayEntry.STREAM_CODEC, rde));
    var rbEntry = new ClientboundRecipeBookAddPacket.Entry(rde, true, false);
    addPacket("recipe_book_add_one", new ClientboundRecipeBookAddPacket(List.of(rbEntry), false));
    addPacket("recipe_book_remove_items", new ClientboundRecipeBookRemovePacket(List.of(new RecipeDisplayId(1), new RecipeDisplayId(5))));

    // ---- Update recipes ----
    Constructor<RecipePropertySet> rpsCtor = RecipePropertySet.class.getDeclaredConstructor(Set.class);
    rpsCtor.setAccessible(true);
    RecipePropertySet rps = rpsCtor.newInstance(Set.of(Items.STONE.builtInRegistryHolder()));
    Map<ResourceKey<RecipePropertySet>, RecipePropertySet> sets = new HashMap<>();
    sets.put(RecipePropertySet.FURNACE_INPUT, rps);
    SelectableRecipe.SingleInputSet<StonecutterRecipe> scSet = new SelectableRecipe.SingleInputSet<>(List.of(
      new SelectableRecipe.SingleInputEntry<>(Ingredient.of(Items.STONE), new SelectableRecipe<>(SlotDisplay.Empty.INSTANCE, Optional.empty()))));
    hint("stonecutter_set", raw(SelectableRecipe.SingleInputSet.<StonecutterRecipe>noRecipeCodec(), scSet));
    addPacket("update_recipes_nonempty", new ClientboundUpdateRecipesPacket(sets, scSet));

    // ---- Attributes ----
    int attrSpeed = BuiltInRegistries.ATTRIBUTE.getId(Attributes.MOVEMENT_SPEED.value());
    int attrHealth = BuiltInRegistries.ATTRIBUTE.getId(Attributes.MAX_HEALTH.value());
    hintInt("attr_speed_id", attrSpeed);
    hintInt("attr_health_id", attrHealth);
    AttributeInstance ai1 = new AttributeInstance(Attributes.MOVEMENT_SPEED, a -> {});
    ai1.setBaseValue(0.25);
    ai1.addTransientModifier(new AttributeModifier(Identifier.fromNamespaceAndPath("minecraft", "a"), 1.5, AttributeModifier.Operation.ADD_VALUE));
    AttributeInstance ai2 = new AttributeInstance(Attributes.MAX_HEALTH, a -> {});
    ai2.setBaseValue(20.0);
    ai2.addTransientModifier(new AttributeModifier(Identifier.fromNamespaceAndPath("minecraft", "b"), 2.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    addPacket("update_attributes_with_modifiers", new ClientboundUpdateAttributesPacket(5, List.of(ai1, ai2)));

    // ---- Award stats ----
    int statTypeMined = BuiltInRegistries.STAT_TYPE.getId(Stats.BLOCK_MINED);
    hintInt("stat_type_mined_id", statTypeMined);
    var statMap = new it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap<Stat<?>>();
    statMap.put(Stats.BLOCK_MINED.get(Blocks.STONE), 3);
    addPacket("award_stats_block", new ClientboundAwardStatsPacket(statMap));

    // ---- Player chat ----
    byte[] sig256 = new byte[256];
    Arrays.fill(sig256, (byte)1);
    byte[] sig2 = new byte[256];
    Arrays.fill(sig2, (byte)2);
    var pchat1 = new ClientboundPlayerChatPacket(1, new UUID(1, 2), 1, Optional.of(new MessageSignature(sig256)),
      new SignedMessageBody.Packed("a", Instant.ofEpochMilli(2000), 2L,
        new LastSeenMessages.Packed(List.of(new MessageSignature.Packed(3), new MessageSignature.Packed(new MessageSignature(sig2))))),
      Optional.of(Component.literal("x")),
      FilterMask.FULLY_FILTERED,
      new ChatType.Bound(FULL.lookupOrThrow(Registries.CHAT_TYPE).getOrThrow(ChatType.MSG_COMMAND_INCOMING), Component.literal("x"), Optional.of(Component.literal("x"))));
    addPacket("player_chat_signed", pchat1);
    FilterMask partial = new FilterMask(3);
    partial.setFiltered(1);
    var pchat2 = new ClientboundPlayerChatPacket(2, new UUID(1, 2), 2, Optional.empty(),
      new SignedMessageBody.Packed("a", Instant.ofEpochMilli(2000), 2L, LastSeenMessages.Packed.EMPTY),
      Optional.empty(), partial, new ChatType.Bound(FULL.lookupOrThrow(Registries.CHAT_TYPE).getOrThrow(ChatType.CHAT), Component.literal("x"), Optional.empty()));
    addPacket("player_chat_partial", pchat2);

    addPacket("delete_chat_full", new ClientboundDeleteChatPacket(new MessageSignature.Packed(new MessageSignature(sig256))));

    // ---- Stop sound / misc optionals ----
    addPacket("stop_sound_source", new ClientboundStopSoundPacket(null, net.minecraft.sounds.SoundSource.BLOCKS));
    addPacket("stop_sound_sound", new ClientboundStopSoundPacket(Identifier.fromNamespaceAndPath("minecraft", "stone"), null));
    addPacket("stop_sound_none", new ClientboundStopSoundPacket(null, null));
    addPacket("resource_pack_pop_pack", new ClientboundResourcePackPopPacket(Optional.of(new UUID(1, 2))));
    addPacket("reset_score_absent", new ClientboundResetScorePacket("a", null));
    addPacket("select_advancements_closed", new ClientboundSelectAdvancementsTabPacket(null));
    addPacket("server_data_icon", new ClientboundServerDataPacket(Component.literal("x"), Optional.of(new byte[]{1, 2})));
    addPacket("set_score_display_fixed", new ClientboundSetScorePacket("a", "a", 1, Optional.of(Component.literal("x")), Optional.of(new FixedFormat(Component.literal("x")))));
    addPacket("set_score_styled", new ClientboundSetScorePacket("a", "a", 1, Optional.empty(), Optional.of(StyledFormat.NO_STYLE)));

    // ---- Explode ----
    int soundId = BuiltInRegistries.SOUND_EVENT.getId(SoundEvents.AMBIENT_CAVE.value());
    hintInt("sound_item_pickup_id_plus_1", soundId + 1);
    WeightedList<ExplosionParticleInfo> weighted = WeightedList.<ExplosionParticleInfo>builder()
      .add(new ExplosionParticleInfo(ParticleTypes.CRIT, 0.5F, 0.25F), 2)
      .build();
    var explodePkt = new ClientboundExplodePacket(
      new Vec3(1.0, 2.0, 3.0), 0.5F, 4,
      Optional.of(new DustParticleOptions(0x112233, 1.5F)),
      Optional.of(SoundEvents.AMBIENT_CAVE),
      weighted);
    addPacket("explode_particle_sound_blocks", explodePkt);

    // ---- Look at / entity movement ----
    addPacket("player_look_at_pos", new ClientboundPlayerLookAtPacket(
      net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, 1.0, 2.0, 3.0));
    addPacket("entity_position_sync_stepped", new ClientboundEntityPositionSyncPacket(1,
      PositionPath.stepped(List.of(new PositionStep(new Vec3(1.0, 2.0, 3.0), 4), new PositionStep(new Vec3(4.0, 5.0, 6.0), 5)), true),
      0.5F, 0.5F, 0.5F, false));
    var deltaSteps = List.of(
      new VecDelta.Stepped.DeltaStep((short)1, (short)2, (short)3, 4),
      new VecDelta.Stepped.DeltaStep((short)5, (short)6, (short)7, 8));
    addPacket("move_entity_pos_stepped", new ClientboundMoveEntityPacket.Pos(1, new VecDelta.Stepped(deltaSteps, true), false));
    addPacket("move_entity_pos_rot_stepped", new ClientboundMoveEntityPacket.PosRot(1, new VecDelta.Stepped(deltaSteps, false), (byte)5, (byte)6, true));
    addPacket("move_entity_rot_air", new ClientboundMoveEntityPacket.Rot(1, (byte)5, (byte)6, false));
    addPacket("move_minecart_steps", new ClientboundMoveMinecartPacket(1, List.of(
      new NewMinecartBehavior.MinecartStep(new Vec3(1.0, 2.0, 3.0), new Vec3(4.0, 5.0, 6.0), 90.0F, 45.0F, 1.5F))));

    // ---- Debug events: all 15 values ----
    Node node1 = new Node(1, 2, 3);
    setField(node1, "walkedDistance", 0.5F); setField(node1, "costMalus", 0.25F); setField(node1, "closed", true); setField(node1, "type", PathType.WALKABLE); setField(node1, "f", 1.5F);
    Node node2 = new Node(4, 5, 6);
    setField(node2, "walkedDistance", 1.5F); setField(node2, "costMalus", 0.75F); setField(node2, "closed", false); setField(node2, "type", PathType.OPEN); setField(node2, "f", 2.5F);
    Node node3 = new Node(7, 8, 9);
    setField(node3, "walkedDistance", 2.5F); setField(node3, "costMalus", 1.25F); setField(node3, "closed", false); setField(node3, "type", PathType.BLOCKED); setField(node3, "f", 3.5F);
    Target tgt = new Target(10, 11, 12);
    setField(tgt, "walkedDistance", 0.5F); setField(tgt, "costMalus", 0.25F); setField(tgt, "closed", true); setField(tgt, "type", PathType.WALKABLE); setField(tgt, "f", 1.5F);
    Path path = new Path(List.of(node1), new BlockPos(10, 11, 12), true);
    path.setNextNodeIndex(2);
    Path.DebugData dd = new Path.DebugData(List.of(node2), List.of(node3), new HashSet<>(List.of(tgt)));
    setField(path, "debugData", dd);
    Holder.Reference<?> poiH = BuiltInRegistries.POINT_OF_INTEREST_TYPE.getAny().orElseThrow();
    int poiId = BuiltInRegistries.POINT_OF_INTEREST_TYPE.getId((PoiType) poiH.value());
    hintInt("poi_type_id", poiId);

    DebugSubscription.Event<?>[] events = new DebugSubscription.Event<?>[]{
      DebugSubscriptions.BEES.packEvent(new DebugBeeInfo(Optional.of(new BlockPos(1, 2, 3)), Optional.of(new BlockPos(4, 5, 6)), 7, List.of(new BlockPos(7, 8, 9)))),
      DebugSubscriptions.BRAINS.packEvent(new DebugBrainDump("n", "p", 1, 0.5F, 1.5F, "inv", true, 2,
        List.of("a"), List.of("b"), List.of("c"), List.of("d"),
        new HashSet<>(List.of(new BlockPos(1, 2, 3))), new HashSet<>(List.of(new BlockPos(4, 5, 6))))),
      DebugSubscriptions.BREEZES.packEvent(new DebugBreezeInfo(Optional.of(5), Optional.of(new BlockPos(1, 2, 3)))),
      DebugSubscriptions.GOAL_SELECTORS.packEvent(new DebugGoalInfo(List.of(new DebugGoalInfo.DebugGoal(1, true, "g")))),
      DebugSubscriptions.ENTITY_PATHS.packEvent(new DebugPathInfo(path, 0.5F, 3)),
      DebugSubscriptions.ENTITY_BLOCK_INTERSECTIONS.packEvent(DebugEntityBlockIntersection.IN_BLOCK),
      DebugSubscriptions.BEE_HIVES.packEvent(new DebugHiveInfo(Blocks.STONE, 2, 3, true)),
      DebugSubscriptions.POIS.packEvent(new DebugPoiInfo(new BlockPos(1, 2, 3), (Holder<PoiType>) poiH, 4)),
      DebugSubscriptions.REDSTONE_WIRE_ORIENTATIONS.packEvent(Orientation.fromIndex(3)),
      DebugSubscriptions.VILLAGE_SECTIONS.packEvent(Unit.INSTANCE),
      DebugSubscriptions.RAIDS.packEvent(List.of(new BlockPos(1, 2, 3), new BlockPos(4, 5, 6))),
      DebugSubscriptions.STRUCTURES.packEvent(List.of(new DebugStructureInfo(
        new BoundingBox(1, 2, 3, 4, 5, 6),
        List.of(new DebugStructureInfo.Piece(new BoundingBox(7, 8, 9, 10, 11, 12), true))))),
      DebugSubscriptions.GAME_EVENT_LISTENERS.packEvent(new DebugGameEventListenerInfo(5)),
      DebugSubscriptions.NEIGHBOR_UPDATES.packEvent(new BlockPos(1, 2, 3)),
      DebugSubscriptions.GAME_EVENTS.packEvent(new DebugGameEventInfo(GameEvent.BLOCK_ACTIVATE, new Vec3(1.0, 2.0, 3.0))),
    };
    for (int i = 0; i < events.length; i++) {
      addPacket("debug_event_" + i, new ClientboundDebugEventPacket(events[i]));
    }
    var updateBee = DebugSubscriptions.BEES.packUpdate(new DebugBeeInfo(Optional.of(new BlockPos(1, 2, 3)), Optional.empty(), 7, List.of()));
    addPacket("debug_block_present", new ClientboundDebugBlockValuePacket(new BlockPos(1, 2, 3), updateBee));
    var updateUnit = DebugSubscriptions.VILLAGE_SECTIONS.packUpdate(Unit.INSTANCE);
    addPacket("debug_chunk_present", new ClientboundDebugChunkValuePacket(new ChunkPos(1, 2), updateUnit));
    var updateInter = DebugSubscriptions.ENTITY_BLOCK_INTERSECTIONS.packUpdate(DebugEntityBlockIntersection.IN_BLOCK);
    addPacket("debug_entity_present", new ClientboundDebugEntityValuePacket(5, updateInter));

    // ---- Extra list/struct variants ----
    var payload = new net.minecraft.tags.TagNetworkSerialization.NetworkPayload(Map.of(
      Identifier.fromNamespaceAndPath("minecraft", "stone"), new it.unimi.dsi.fastutil.ints.IntArrayList(new int[]{1})));
    Map<ResourceKey<? extends Registry<?>>, net.minecraft.tags.TagNetworkSerialization.NetworkPayload> tagMap = Map.of(Registries.ITEM, payload);
    addPacket("update_tags_one", new ClientboundUpdateTagsPacket(tagMap));

    var clockHolder = FULL.lookupOrThrow(Registries.WORLD_CLOCK).getOrThrow(WorldClocks.OVERWORLD);
    addPacket("set_time_clocks", new ClientboundSetTimePacket(1L, Map.of(clockHolder, new ClockNetworkState(2L, 0.5F, 1.0F))));

    addPacket("post_effects_one", new ClientboundPostEffectsPacket(List.of(Identifier.fromNamespaceAndPath("minecraft", "stone"))));

    var ruleKey = ResourceKey.create(Registries.GAME_RULE, Identifier.fromNamespaceAndPath("minecraft", "advance_time"));
    addPacket("game_rule_values_one", new ClientboundGameRuleValuesPacket(Map.of(ruleKey, "true")));

    addPacket("server_links_one", new ClientboundServerLinksPacket(List.of(
      new ServerLinks.UntrustedEntry(Either.left(ServerLinks.KnownLinkType.BUG_REPORT), "https://example.com"))));

    addPacket("transfer_props", new ClientboundTransferPacket("host", 25565, Map.of("a", "b")));


    // ---- Additional optional/list variants ----
    var dimType = FULL.lookupOrThrow(Registries.DIMENSION_TYPE).listElements()
      .sorted(Comparator.comparing((Holder.Reference<net.minecraft.world.level.dimension.DimensionType> h) -> h.key().identifier())).findFirst().orElseThrow();
    var spawn = new CommonPlayerSpawnInfo(
      dimType,
      Level.OVERWORLD,
      net.minecraft.world.level.GameType.ADVENTURE,
      Optional.of(net.minecraft.world.level.GameType.SPECTATOR),
      false,
      Optional.of(GlobalPos.of(Level.NETHER, new BlockPos(4, 5, 6))),
      7, 32);
    java.util.Set<ResourceKey<Level>> levelSet = new LinkedHashSet<>(List.of(Level.OVERWORLD, Level.NETHER));
    addPacket("login_full", new ClientboundLoginPacket(1, true, levelSet, 2, 3, 4, true, false, true, spawn, false, true));
    addPacket("respawn_last_death", new ClientboundRespawnPacket(spawn, (byte)3));

    addPacket("resource_pack_push_prompt", new ClientboundResourcePackPushPacket(new UUID(1, 2), "url", "hash", false, Optional.of(Component.literal("x"))));

    var dialogHolder = FULL.lookupOrThrow(Registries.DIALOG).listElements()
      .sorted(Comparator.comparing((Holder.Reference<Dialog> h) -> h.key().identifier())).findFirst().orElseThrow();
    var showInline = new ClientboundShowDialogPacket(Holder.<Dialog>direct(dialogHolder.value()));
    addPacket("show_dialog_inline", showInline);
    hint("dialog_inline", encode(ClientboundShowDialogPacket.class, showInline).substring(2));

    addPacket("server_links_custom", new ClientboundServerLinksPacket(List.of(
      new ServerLinks.UntrustedEntry(Either.right(Component.literal("x")), "https://example.com"))));
    addPacket("custom_report_details_one", new ClientboundCustomReportDetailsPacket(Map.of("a", "b")));
    addPacket("custom_chat_completions_remove", new ClientboundCustomChatCompletionsPacket(
      ClientboundCustomChatCompletionsPacket.Action.REMOVE, List.of("a", "b")));
    addPacket("custom_chat_completions_set", new ClientboundCustomChatCompletionsPacket(
      ClientboundCustomChatCompletionsPacket.Action.SET, List.of("a")));
    addPacket("chunks_biomes_one", new ClientboundChunksBiomesPacket(List.of(
      new ClientboundChunksBiomesPacket.ChunkBiomeData(new ChunkPos(1, 2), new byte[]{1, 2}))));

    addPacket("set_equipment_slots", new ClientboundSetEquipmentPacket(1, List.of(
      Pair.of(EquipmentSlot.MAINHAND, ItemStack.EMPTY),
      Pair.of(EquipmentSlot.HEAD, ItemStack.EMPTY))));
    addPacket("container_set_content_items", new ClientboundContainerSetContentPacket(1, 1,
      List.of(ItemStack.EMPTY), ItemStack.EMPTY));
    addPacket("merchant_offers_false", new ClientboundMerchantOffersPacket(1, new MerchantOffers(), 1, 1, false, false));
    addPacket("test_instance_status_size", new ClientboundTestInstanceBlockStatus(Component.literal("x"), Optional.of(new Vec3i(1, 2, 3))));
    addPacket("player_info_remove_one", new ClientboundPlayerInfoRemovePacket(List.of(new UUID(1, 2))));
    addPacket("disguised_chat_target", new ClientboundDisguisedChatPacket(Component.literal("x"),
      new ChatType.Bound(FULL.lookupOrThrow(Registries.CHAT_TYPE).getOrThrow(ChatType.CHAT), Component.literal("x"), Optional.of(Component.literal("x")))));
    addPacket("system_chat_overlay_false", new ClientboundSystemChatPacket(Component.literal("x"), false));

    SynchedEntityData.DataValue<?> effDv = new SynchedEntityData.DataValue<>(17, (net.minecraft.network.syncher.EntityDataSerializer) EntityDataSerializers.PARTICLES,
      List.of(ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, 0x112233)));
    addPacket("meta_effect_particles", new ClientboundSetEntityDataPacket(1, List.of(effDv)));

    // Waypoints
    Waypoint.Icon wi = new Waypoint.Icon();
    Waypoint.Icon wiColor = new Waypoint.Icon();
    wiColor.style = WaypointStyleAssets.BOWTIE;
    wiColor.color = Optional.of(0x112233);
    addPacket("waypoint_pos", ClientboundTrackedWaypointPacket.addWaypointPosition(new UUID(1, 2), wi, new Vec3i(1, 2, 3)));
    addPacket("waypoint_chunk", ClientboundTrackedWaypointPacket.addWaypointChunk(new UUID(1, 2), wi, new ChunkPos(1, 2)));
    addPacket("waypoint_azimuth", ClientboundTrackedWaypointPacket.addWaypointAzimuth(new UUID(1, 2), wi, 0.5F));
    addPacket("waypoint_pos_color", ClientboundTrackedWaypointPacket.updateWaypointPosition(new UUID(1, 2), wiColor, new Vec3i(4, 5, 6)));

    // ---- Emit ----
    StringBuilder sb = new StringBuilder();
    for (var e : out.entrySet()) sb.append(e.getKey()).append("=").append(e.getValue()).append('\n');
    Files.writeString(java.nio.file.Path.of(outDir, "variants.txt"), sb.toString());
    StringBuilder hb = new StringBuilder();
    for (var e : hints.entrySet()) hb.append(e.getKey()).append("=").append(e.getValue()).append('\n');
    Files.writeString(java.nio.file.Path.of(outDir, "variant_hints.txt"), hb.toString());
    StringBuilder fb = new StringBuilder();
    for (String x : fails) fb.append(x).append('\n');
    Files.writeString(java.nio.file.Path.of(outDir, "variant_fails.txt"), fb.toString());
    System.out.println("wrote " + out.size() + " variants, " + fails.size() + " fails");
  }
}

/// Generates every base and variant packet fixture from vanilla's STREAM_CODEC.
/// Run: javac -cp "$(cat /tmp/mc-oracle/classpath.txt)" Fixtures.java
///      java -cp "$(cat /tmp/mc-oracle/classpath.txt):." Fixtures [OUTPUT_DIR]
public class Fixtures {
  public static void main(String[] args) throws Exception {
    SharedConstants.tryDetectVersion();
    Bootstrap.bootStrap();
    BaseGen.run(args);
    VariantGen.run(args);
  }
}
