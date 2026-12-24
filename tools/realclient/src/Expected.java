import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.RootCommandNode;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import net.minecraft.commands.CommandBox;
import net.minecraft.commands.SuggestionBox;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.core.Registry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundCommandsPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateRecipesPacket;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.ReloadableServerResources;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.flag.FeatureFlags;

/** What vanilla's own server would send a joining player from its data pack: the command tree and the recipes' inputs. */
final class Expected {
  private static ReloadableServerResources managers;
  private static LayeredRegistryAccess<RegistryLayer> layers;
  private static List<Registry.PendingTags<?>> tags;
  private static final Map<String, List<String>> trees = new HashMap<>();
  /** Vanilla's commands by the features of the world: some game rules exist only with one. */
  private static final Map<FeatureFlagSet, net.minecraft.commands.Commands> commands = new HashMap<>();
  private static Map<String, TreeSet<String>> recipes;
  private static List<String> stonecutter;

  static void load(LayeredRegistryAccess<RegistryLayer> layers, List<Registry.PendingTags<?>> tags) {
    Expected.layers = layers;
    Expected.tags = tags;
    managers = ReloadableServerResources.loadResources(
            Game.pack, layers, tags, FeatureFlags.DEFAULT_FLAGS, net.minecraft.commands.Commands.CommandSelection.DEDICATED,
            PermissionSet.ALL_PERMISSIONS, Runnable::run, Runnable::run)
        .join();
    managers.updateComponentsAndStaticRegistryTags();
    managers.getRecipeManager().finalizeRecipeLoading(FeatureFlags.DEFAULT_FLAGS);
  }

  private static net.minecraft.commands.Commands commandsWith(FeatureFlagSet features) {
    if (features.equals(FeatureFlags.DEFAULT_FLAGS)) return managers.getCommands();
    return commands.computeIfAbsent(features, f -> ReloadableServerResources.loadResources(
            Game.pack, layers, tags, f, net.minecraft.commands.Commands.CommandSelection.DEDICATED, PermissionSet.ALL_PERMISSIONS, Runnable::run, Runnable::run)
        .join().getCommands());
  }

  /** The command tree for an operator level, one line for each node, in vanilla's order. */
  static List<String> commands(int level, FeatureFlagSet features) {
    return trees.computeIfAbsent(level + " " + FeatureFlags.REGISTRY.toNames(features), k -> {
      try {
        PermissionSet may = LevelBasedPermissionSet.forLevel(PermissionLevel.values()[level]);
        Class<?> context = Class.forName("net.minecraft.commands.suggestions.SuggestionContext");
        Object who = Proxy.newProxyInstance(Expected.class.getClassLoader(), new Class<?>[] {context}, (p, m, a) -> switch (m.getName()) {
          case "permissions" -> may;
          case "enabledFeatures" -> features;
          default -> throw new UnsupportedOperationException(m.getName());
        });
        SuggestionBox box = commandsWith(features).suggestionBox();
        var field = CommandBox.class.getDeclaredField("dispatcher");
        field.setAccessible(true);
        CommandNode<?> from = ((com.mojang.brigadier.CommandDispatcher<?>) field.get(box)).getRoot();
        RootCommandNode<?> to = new RootCommandNode<>();
        Map<Object, Object> done = new HashMap<>();
        done.put(from, to);
        for (Method f : SuggestionBox.class.getDeclaredMethods()) {
          if (!f.getName().equals("fillUsableCommands")) continue;
          f.setAccessible(true);
          f.invoke(null, from, to, who, done);
        }
        var inspector = SuggestionBox.class.getDeclaredField("COMMAND_NODE_INSPECTOR");
        inspector.setAccessible(true);
        @SuppressWarnings({"unchecked", "rawtypes"})
        ClientboundCommandsPacket p = new ClientboundCommandsPacket((RootCommandNode) to, (ClientboundCommandsPacket.NodeInspector) inspector.get(null));
        return lines(p);
      } catch (ReflectiveOperationException e) {
        throw new IllegalStateException(e);
      }
    });
  }

  /** Every node of a tree with its place, kind, type, suggestions and flags. */
  static List<String> lines(ClientboundCommandsPacket p) {
    List<String> flags = new ArrayList<>();
    var root = p.getRoot(new ClientboundCommandsPacket.NodeBuilder<Object>() {
      @Override
      public com.mojang.brigadier.builder.ArgumentBuilder<Object, ?> createLiteral(String id) {
        return com.mojang.brigadier.builder.LiteralArgumentBuilder.literal(id);
      }

      @Override
      public com.mojang.brigadier.builder.ArgumentBuilder<Object, ?> createArgument(String id, com.mojang.brigadier.arguments.ArgumentType<?> t, net.minecraft.commands.suggestions.CustomSuggestion s) {
        var b = com.mojang.brigadier.builder.RequiredArgumentBuilder.<Object, Object>argument(id, cast(t));
        if (s != null) b.suggests(new Named(s));
        return b;
      }

      @Override
      public com.mojang.brigadier.builder.ArgumentBuilder<Object, ?> configure(com.mojang.brigadier.builder.ArgumentBuilder<Object, ?> b, boolean executable, boolean restricted) {
        if (executable) b.executes(x -> 0);
        return restricted ? b.requires(new Restricted()) : b;
      }
    });
    Map<CommandNode<Object>, String> names = new java.util.IdentityHashMap<>();
    name(root, "", names);
    List<String> out = new ArrayList<>();
    list(root, names, out, java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>()));
    return out;
  }

  @SuppressWarnings("unchecked")
  private static com.mojang.brigadier.arguments.ArgumentType<Object> cast(com.mojang.brigadier.arguments.ArgumentType<?> t) {
    return (com.mojang.brigadier.arguments.ArgumentType<Object>) t;
  }

  private record Named(net.minecraft.commands.suggestions.CustomSuggestion s) implements com.mojang.brigadier.suggestion.SuggestionProvider<Object> {
    @Override
    public java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> getSuggestions(com.mojang.brigadier.context.CommandContext<Object> c, com.mojang.brigadier.suggestion.SuggestionsBuilder b) {
      return b.buildFuture();
    }
  }

  private static final class Restricted implements java.util.function.Predicate<Object> {
    @Override
    public boolean test(Object o) {
      return true;
    }
  }

  private static void name(CommandNode<Object> n, String at, Map<CommandNode<Object>, String> names) {
    if (names.putIfAbsent(n, at) != null) return;
    for (CommandNode<Object> c : n.getChildren()) name(c, at + "/" + c.getName(), names);
  }

  private static void list(CommandNode<Object> n, Map<CommandNode<Object>, String> names, List<String> out, java.util.Set<Object> done) {
    if (!done.add(n)) return;
    StringBuilder s = new StringBuilder(names.get(n));
    if (n instanceof ArgumentCommandNode<Object, ?> a) {
      s.append(" <").append(type(a.getType())).append('>');
      if (a.getCustomSuggestions() instanceof Named q) s.append(" suggests ").append(named(q.s()));
    }
    if (n.getCommand() != null) s.append(" runs");
    if (n.getRequirement() instanceof Restricted) s.append(" restricted");
    if (n.getRedirect() != null) s.append(" -> ").append(names.get(n.getRedirect()));
    out.add(s.toString());
    for (CommandNode<Object> c : n.getChildren()) list(c, names, out, done);
  }

  private static String named(Object suggestion) {
    ByteBuf b = Unpooled.buffer();
    @SuppressWarnings({"unchecked", "rawtypes"})
    net.minecraft.network.codec.StreamCodec<ByteBuf, Object> c = (net.minecraft.network.codec.StreamCodec) net.minecraft.commands.suggestions.SerializableSuggestionTypes.STREAM_CODEC;
    c.encode(new RegistryFriendlyByteBuf(b, Game.vanilla), suggestion);
    return io.netty.buffer.ByteBufUtil.hexDump(b);
  }

  private static String type(com.mojang.brigadier.arguments.ArgumentType<?> t) {
    ByteBuf b = Unpooled.buffer();
    @SuppressWarnings({"unchecked", "rawtypes"})
    net.minecraft.network.codec.StreamCodec<ByteBuf, Object> c = (net.minecraft.network.codec.StreamCodec) net.minecraft.commands.arguments.SerializableArgumentTypes.STREAM_CODEC;
    c.encode(new RegistryFriendlyByteBuf(b, Game.vanilla), net.minecraft.commands.arguments.SerializableArgument.unwrapOrThrow(t));
    return t.getClass().getSimpleName() + " " + io.netty.buffer.ByteBufUtil.hexDump(b);
  }

  static void compare(ClientboundCommandsPacket p, int level, FeatureFlagSet features, World.Say say) {
    List<String> got = rulesSorted(lines(p));
    List<String> want = rulesSorted(commands(level, features));
    if (got.equals(want)) return;
    List<String> missing = new ArrayList<>(want);
    missing.removeAll(got);
    List<String> extra = new ArrayList<>(got);
    extra.removeAll(want);
    if (missing.isEmpty() && extra.isEmpty()) {
      int i = 0;
      while (got.get(i).equals(want.get(i))) i++;
      say.odd("command tree in another order than vanilla", "level " + level + ", first at node " + i + ": got " + got.get(i) + " want " + want.get(i));
    }
    else say.error("command tree is not vanilla's", "level " + level + ": " + missing.size() + " nodes missing " + few(missing) + ", " + extra.size() + " too many " + few(extra));
  }

  /** Vanilla's game rules are in the order of a Reference2ObjectOpenHashMap, which every start of the JVM changes. */
  private static List<String> rulesSorted(List<String> all) {
    List<String> rules = new ArrayList<>(all.stream().filter(l -> l.startsWith("/gamerule/")).sorted().toList());
    List<String> out = new ArrayList<>();
    int next = 0;
    for (String l : all) out.add(l.startsWith("/gamerule/") ? rules.get(next++) : l);
    return out;
  }

  static String few(List<String> l) {
    return l.size() <= 12 ? l.toString() : l.subList(0, 12) + "...";
  }

  static void compare(ClientboundUpdateRecipesPacket p, World.Say say) {
    if (recipes == null) {
      recipes = new HashMap<>();
      stonecutter = new ArrayList<>();
      // As the client gets it: written and read once.
      ByteBuf b = Unpooled.buffer();
      RegistryFriendlyByteBuf r = new RegistryFriendlyByteBuf(b, Game.vanilla);
      ClientboundUpdateRecipesPacket.STREAM_CODEC.encode(r, new ClientboundUpdateRecipesPacket(managers.getRecipeManager().getSynchronizedItemProperties(), managers.getRecipeManager().getSynchronizedStonecutterRecipes()));
      dump(ClientboundUpdateRecipesPacket.STREAM_CODEC.decode(r), recipes, stonecutter);
    }
    Map<String, TreeSet<String>> got = new HashMap<>();
    List<String> cut = new ArrayList<>();
    dump(p, got, cut);
    for (String k : recipes.keySet()) {
      if (!recipes.get(k).equals(got.get(k))) say.error("recipe inputs are not vanilla's: " + k, "got " + got.get(k) + " want " + recipes.get(k));
    }
    if (!got.keySet().equals(recipes.keySet())) say.error("recipe input lists are not vanilla's", got.keySet() + " want " + recipes.keySet());
    if (!cut.equals(stonecutter)) {
      if (new TreeSet<>(cut).equals(new TreeSet<>(stonecutter))) say.odd("stonecutter recipes in another order than vanilla", "");
      else say.error("stonecutter recipes are not vanilla's", cut.size() + " wants " + stonecutter.size());
    }
  }

  private static void dump(ClientboundUpdateRecipesPacket p, Map<String, TreeSet<String>> sets, List<String> cut) {
    p.itemSets().forEach((k, v) -> {
      TreeSet<String> s = new TreeSet<>();
      net.minecraft.core.registries.BuiltInRegistries.ITEM.listElements().forEach(i -> {
        if (v.test(new net.minecraft.world.item.ItemStack(i))) s.add(i.key().identifier().toString());
      });
      sets.put(k.identifier().toString(), s);
    });
    p.stonecutterRecipes().entries().forEach(e -> cut.add(e.input().items().map(h -> h.getRegisteredName()).toList() + " " + e.recipe().optionDisplay()));
  }
}
