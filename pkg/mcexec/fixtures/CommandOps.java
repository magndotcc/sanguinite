package mcexecfixtures;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.*;
import net.minecraft.resources.Identifier;
import net.minecraft.server.permissions.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.*;

/**
 * Runs scenes of commands through vanilla and writes what each did: `CommandOps OUT SCENES...`.
 * A scene file holds a line for each step; see `step`.
 */
public final class CommandOps {
    static CommandRig rig;
    static PrintWriter out;

    public static void main(String[] a) throws Exception {
        PrintStream err = new PrintStream(new FileOutputStream(FileDescriptor.err), true);
        try {
            rig = new CommandRig(Path.of("files"));
            names(Path.of(a[0], "names.tsv"));
            for (int i = 1; i < a.length; i++) {
                Path in = Path.of(a[i]);
                Path to = Path.of(a[0], in.getFileName().toString().replace(".txt", ".log"));
                int commands = 0, n = 0;
                try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(to, StandardCharsets.UTF_8))) {
                    Watch.out = out = w;
                    for (String line : Files.readAllLines(in)) {
                        n++;
                        if (line.isBlank() || line.startsWith("#")) continue;
                        try { if (step(line)) commands++; } catch (Throwable t) { throw new IllegalStateException(in.getFileName() + ":" + n + ": " + line, t); }
                    }
                }
                err.println(commands + " commands -> " + to);
            }
        } catch (Throwable t) {
            for (Throwable c = t; c != null; c = c.getCause()) { err.println(c); for (int i = 0; i < Math.min(16, c.getStackTrace().length); i++) err.println("  at " + c.getStackTrace()[i]); }
            System.exit(1);
        }
        System.exit(0);
    }

    /** Every registry's names in the order of their numbers, and tags with their members. */
    static void names(Path to) throws IOException {
        try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(to, StandardCharsets.UTF_8))) {
            rig.access.registries().sorted(Comparator.comparing(r -> r.key().identifier().toString())).forEach(r -> {
                var reg = (net.minecraft.core.Registry<Object>) r.value();
                w.print("names\t" + r.key().identifier());
                for (int i = 0; i < reg.size(); i++) w.print("\t" + reg.getKey(reg.byId(i)));
                w.println();
                reg.getTags().sorted(Comparator.comparing(t -> t.key().location().toString())).forEach(t -> {
                    w.print("tag\t" + r.key().identifier() + "\t" + t.key().location());
                    t.stream().forEach(h -> w.print("\t" + reg.getId(h.value())));
                    w.println();
                });
            });
            GameRules rules = new GameRules(net.minecraft.world.flag.FeatureFlags.VANILLA_SET);
            rules.set(GameRules.MOB_DROPS, false, null);
            rules.availableRules().sorted(Comparator.comparing(r -> r.getIdentifier().toString())).forEach(r -> w.println("rule\t" + r.getIdentifier() + "\t" + rules.get(r)));
            for (var h : rig.advancements.getAllAdvancements())
                w.println("advancement\t" + h.id() + "\t" + Watch.text(net.minecraft.advancements.Advancement.name(h)) + "\t" + Watch.esc(String.join("\u001f", h.value().criteria().keySet())));
            for (var b : BuiltInRegistries.BLOCK) if (b.getLootTable().isPresent()) w.println("blockloot\t" + BuiltInRegistries.BLOCK.getId(b) + "\t" + b.getLootTable().get().identifier());
            // Loot that can't be used with the parameters of a set, by the set's number.
            var sets = BuiltInRegistries.CONTEXT_KEY_SET;
            for (var of : List.of(Registries.LOOT_TABLE, Registries.ITEM_MODIFIER, Registries.PREDICATE, Registries.SLOT_SOURCE, Registries.CONTEXT_INT_PROVIDER, Registries.CONTEXT_FLOAT_PROVIDER))
                for (int k = 2; k <= 11; k++) for (var h : (List<net.minecraft.core.Holder.Reference<net.minecraft.world.level.storage.loot.Validatable>>) (List<?>) rig.access.lookupOrThrow((net.minecraft.resources.ResourceKey<net.minecraft.core.Registry<Object>>) (Object) of).listElements().toList())
                    try { net.minecraft.commands.arguments.ValidationWrapper.Provider.IMMEDIATE.getOrCreate(h, sets.byId(k)); }
                    catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) { w.println("unfit\t" + k + " " + of.identifier() + "\t" + h.key().identifier()); }
            for (var h : rig.recipes.getRecipes()) if (h.value().isSpecial()) w.println("special\t" + h.id().identifier());
            // Entity types: whether they may be there in peaceful, and whether they are mobs.
            for (var t : BuiltInRegistries.ENTITY_TYPE)
                w.println("kind\t" + BuiltInRegistries.ENTITY_TYPE.getKey(t) + "\t" + t.isAllowedInPeaceful() + "\t" + (net.minecraft.world.entity.ai.attributes.DefaultAttributes.hasSupplier(t)
                    && !Set.of("player", "mannequin", "armor_stand").contains(BuiltInRegistries.ENTITY_TYPE.getKey(t).getPath())));
            // Game tests and their environments, as they are written.
            var ops = rig.access.createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE);
            for (var h : rig.access.lookupOrThrow(Registries.TEST_INSTANCE).listElements().toList())
                w.println("gametest\t" + h.key().identifier() + "\t" + Watch.nbt(net.minecraft.gametest.framework.GameTestInstance.DIRECT_CODEC.encodeStart(ops, h.value()).getOrThrow()));
            for (var h : rig.access.lookupOrThrow(Registries.TEST_ENVIRONMENT).listElements().toList())
                w.println("environment\t" + h.key().identifier() + "\t" + Watch.nbt(net.minecraft.gametest.framework.TestEnvironmentDefinition.DIRECT_CODEC.encodeStart(ops, h.value()).getOrThrow()));
            var english = net.minecraft.locale.Language.getInstance();
            // Every text of the server's language, for what is written down as plain text.
            try (var in = new java.io.InputStreamReader(net.minecraft.locale.Language.class.getResourceAsStream("/assets/minecraft/lang/en_us.json"), java.nio.charset.StandardCharsets.UTF_8)) {
                for (String key : com.google.gson.JsonParser.parseReader(in).getAsJsonObject().keySet()) w.println("text\t" + key + "\t" + Watch.esc(english.getOrDefault(key)));
            }
            for (var t : rig.access.lookupOrThrow(Registries.TIMELINE).listElements().toList())
                w.println("timeline\t" + rig.access.lookupOrThrow(Registries.TIMELINE).getId(t.value()) + "\t" + rig.clock(t.value().clock()) + "\t" + t.value().periodTicks().orElse(0));
        }
    }

    static Entity find(String n) { return rig.all.get(Integer.parseInt(n)); }

    /** True for a step that runs a command. */
    static boolean step(String line) throws Exception {
        String[] w = line.split(" ");
        switch (w[0]) {
            // scene NAME SEED
            case "scene" -> { rig.reset(Long.parseLong(w[2])); out.println(line); tell(); }
            // player NAME DIM X Y Z YAW PITCH MODE LEVEL
            case "player" -> {
                ServerPlayer p = rig.player(w[1], Integer.parseInt(w[2]), n(w[3]), n(w[4]), n(w[5]), (float) n(w[6]), (float) n(w[7]), GameType.byId(Integer.parseInt(w[8])));
                int level = Integer.parseInt(w[9]);
                if (level > 0) rig.players.op(p.nameAndId(), Optional.of(LevelBasedPermissionSet.forLevel(PermissionLevel.byId(level))), Optional.empty());
                tell();
            }
            // entity TYPE DIM X Y Z NBT
            case "entity" -> { rig.entity(w[1], Integer.parseInt(w[2]), n(w[3]), n(w[4]), n(w[5]), line.split(" ", 7)[6]); tell(); }
            // slot WHO NUMBER ITEM
            case "slot" -> {
                var item = net.minecraft.world.item.ItemStack.CODEC.parse(rig.access.createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE), net.minecraft.nbt.TagParser.parseCompoundFully(line.split(" ", 4)[3])).getOrThrow();
                var slot = find(w[1]).isRemoved() ? null : find(w[1]).getSlot(Integer.parseInt(w[2]));
                if (slot != null) slot.set(item);
                tell();
            }
            // problem REGISTRY VALUE: what is wrong with loot written out in a command
            case "problem" -> {
                String value = line.split(" ", 3)[2];
                var tag = net.minecraft.nbt.TagParser.create(net.minecraft.nbt.NbtOps.INSTANCE).parseFully(value);
                var codec = switch (w[1]) {
                    case "minecraft:loot_table" -> net.minecraft.world.level.storage.loot.LootTable.DIRECT_CODEC;
                    case "minecraft:predicate" -> net.minecraft.world.level.storage.loot.predicates.LootItemCondition.DIRECT_CODEC;
                    case "minecraft:context_int_provider" -> net.minecraft.world.level.storage.loot.providers.number.ints.ContextIntProviders.DIRECT_CODEC;
                    case "minecraft:context_float_provider" -> net.minecraft.world.level.storage.loot.providers.number.floats.ContextFloatProviders.DIRECT_CODEC;
                    default -> net.minecraft.world.level.storage.loot.functions.LootItemFunctions.DIRECT_CODEC;
                };
                var read = codec.parse(rig.access.createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE), tag);
                var e = read.error();
                if (e.isEmpty()) for (int k = 2; k <= 11; k++)
                    try { net.minecraft.commands.arguments.ValidationWrapper.Provider.IMMEDIATE.getOrCreate(net.minecraft.core.Holder.direct((net.minecraft.world.level.storage.loot.Validatable) read.getOrThrow()), BuiltInRegistries.CONTEXT_KEY_SET.byId(k)); }
                    catch (com.mojang.brigadier.exceptions.CommandSyntaxException x) { out.println("misfit\t" + k + " " + w[1] + "\t" + Watch.esc(value)); }
                if (e.isPresent()) out.println("problem\t" + w[1] + "\t" + Watch.esc(value) + "\t" + Watch.esc(e.get().message()));
            }
            case "pack" -> { WorldRig.pack(line.split(" ", 8)); }
            // packs SELECTED,.. DISABLED,..|-: which are used
            case "packs" -> {
                WorldRig.repository.reload();
                WorldRig.repository.setSelected(List.of(w[1].split(",")));
                WorldRig.disabled = new ArrayList<>(w[2].equals("-") ? List.of() : List.of(w[2].split(",")));
                tell();
            }
            // put X Y Z NUMBER ITEM: into a container of the overworld, if it is still there
            case "put" -> {
                var item = net.minecraft.world.item.ItemStack.CODEC.parse(rig.access.createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE), net.minecraft.nbt.TagParser.parseCompoundFully(line.split(" ", 6)[5])).getOrThrow();
                if (rig.levels.get(0).tiles.get(new BlockPos(Integer.parseInt(w[1]), Integer.parseInt(w[2]), Integer.parseInt(w[3]))) instanceof net.minecraft.world.Container c) c.setItem(Integer.parseInt(w[4]), item);
                tell();
            }
            // block DIM X Y Z STATE
            case "block" -> {
                var s = net.minecraft.commands.arguments.blocks.BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, w[5], false).blockState();
                rig.levels.get(Integer.parseInt(w[1])).write(new BlockPos(Integer.parseInt(w[2]), Integer.parseInt(w[3]), Integer.parseInt(w[4])), s);
                tell();
            }
            // floor DIM X0 Z0 X1 Z1 Y STATE
            case "floor" -> {
                var s = net.minecraft.commands.arguments.blocks.BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, w[7], false).blockState();
                for (int x = Integer.parseInt(w[2]); x <= Integer.parseInt(w[4]); x++) for (int z = Integer.parseInt(w[3]); z <= Integer.parseInt(w[5]); z++)
                    rig.levels.get(Integer.parseInt(w[1])).write(new BlockPos(x, Integer.parseInt(w[6]), z), s);
                tell();
            }
            // set WHAT VALUE
            case "set" -> {
                boolean on = w[2].equals("true");
                switch (w[1]) {
                    case "published" -> rig.server.published = on;
                    case "saves" -> rig.server.saves = on;
                    case "tellops" -> rig.server.tellOps = on;
                    case "rconops" -> rig.server.rconOps = on;
                    case "gear" -> rig.gear = on;
                    case "world" -> WorldRig.open = on;
                    case "tests" -> rig.tests = on;
                    case "forced" -> rig.server.forced = GameType.byId(Integer.parseInt(w[2]));
                    default -> throw new IllegalArgumentException(line);
                }
                out.println(line);
            }
            // function ID LINE|LINE
            case "function" -> {
                String[] p = line.split(" ", 3);
                String why = rig.function(p[1], List.of(p[2].split("\\|", -1)));
                out.println("function\t" + p[1] + "\t" + Watch.esc(p[2]) + "\t" + (why == null ? "-" : Watch.esc(why)));
            }
            case "functiontag" -> { rig.functionTag(w[1], List.of(w).subList(2, w.length)); out.println(line); }
            // testticks N: that many ticks of the game tests
            case "testticks" -> {
                for (int i = 0; i < Integer.parseInt(w[1]); i++) {
                    rig.now += 50;
                    out.println("testtick\t" + rig.now);
                    Watch.start();
                    WorldRig.tick();
                    Watch.stop();
                    out.println("end\t-");
                }
            }
            // hit MODE: every test block of this kind is triggered, as by redstone
            case "hit" -> {
                for (var l : rig.levels) for (var t : l.tiles.values()) if (t instanceof net.minecraft.world.level.block.entity.TestBlockEntity b && b.getMode().getSerializedName().equals(w[1])) {
                    b.trigger();
                    out.println("hit\t" + rig.dim(l) + "\t" + Watch.pos(b.getBlockPos()));
                }
                tell();
            }
            // time TICKS MILLIS: goes on, then runs what was scheduled
            case "time" -> {
                rig.gameTime += Long.parseLong(w[1]);
                rig.now += Long.parseLong(w[2]);
                out.println("time\t" + rig.gameTime + "\t" + rig.now);
                Watch.start();
                rig.server.getScheduledEvents().tick(rig.server, rig.gameTime);
                Watch.stop();
                out.println("end\t-");
            }
            // as WHO LEVEL COMMAND: WHO is `server`, `rcon`, `block` (a command block) or a player's number; LEVEL `-` for its own
            case "as" -> {
                String text = line.split(" ", 4)[3];
                CommandSourceStack s = switch (w[1]) { case "server" -> rig.server.createCommandSourceStack(rig.server.overworld()); case "rcon" -> rig.rcon.createCommandSourceStack(); case "block" -> block(rig); default -> ((ServerPlayer) find(w[1])).createCommandSourceStack(); };
                int level = w[2].equals("-") ? (s.permissions() instanceof LevelBasedPermissionSet p ? p.level().id() : 0) : Integer.parseInt(w[2]);
                if (!w[2].equals("-")) s = s.withPermission(LevelBasedPermissionSet.forLevel(PermissionLevel.byId(level)));
                String[] got = {"-"};
                s = s.withCallback((ok, v) -> got[0] = (ok ? "" : "!") + v);
                out.println("run\t" + w[1] + "\t" + level + "\t" + Watch.esc(text));
                Watch.start();
                WorldRig.running = true;
                rig.commands.performPrefixedCommand(s, text);
                WorldRig.running = false;
                Watch.stop();
                out.println("end\t" + got[0]);
                return true;
            }
            default -> throw new IllegalArgumentException(line);
        }
        return false;
    }
    static double n(String s) { return Double.parseDouble(s); }
    static void tell() { Watch.changes(':'); }

    /** The source of a command block at 1 1 6, as `performCommand` makes it. */
    static CommandSourceStack block(CommandRig rig) {
        try {
            var b = new net.minecraft.world.level.block.entity.CommandBlockEntity(new net.minecraft.core.BlockPos(1, 1, 6), net.minecraft.world.level.block.Blocks.COMMAND_BLOCK.defaultBlockState()).getCommandBlock();
            var make = net.minecraft.world.level.BaseCommandBlock.class.getDeclaredMethod("createSource", net.minecraft.server.level.ServerLevel.class);
            make.setAccessible(true);
            return b.createCommandSourceStack(rig.server.overworld(), (net.minecraft.commands.CommandSource) make.invoke(b, rig.server.overworld()));
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }
}
