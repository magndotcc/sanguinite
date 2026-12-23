// Writes hands.txt: what vanilla's block entities do when somebody opens, fills, reads, loads or removes them. The format is
// that of others.txt, described in other_tests.blood; the steps only this file has are listed in hand_tests.blood.
//   GenHands OUT_DIR CASES   CASES is the recorded `block_entity` set, whose inputs are loaded one after the other here.
import com.google.gson.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.*;
import net.minecraft.server.ReloadableServerRegistries;
import net.minecraft.server.network.FilteredText;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.*;

public class GenHands {
    // The blocks below can only be named once the game is ready.
    static { Vanilla.load(); }

    static PrintWriter out;
    static Random random;
    static final BlockPos P = new BlockPos(5, 64, 5);

    static OtherLevel level() { return GenOthers.level; }
    static BlockEntity at(BlockPos p) { return level().getBlockEntity(p); }
    static void step(String line, Runnable what) { GenOthers.step(line, what); }
    static String at3(BlockPos p) { return TickLevel.at(p); }

    static void start(String name) {
        GenOthers.start(name);
        GenTicks.level = level();
    }

    static void put(BlockPos p, BlockState s) { GenOthers.put(p, s); }
    static void put(BlockPos p, Block b) { GenOthers.put(p, b.defaultBlockState()); }
    static void load(BlockPos p, String snbt) { GenOthers.load(p, snbt); }

    static void remove(BlockPos p, BlockState s) {
        step("remove " + at3(p) + " " + Block.getId(s), () -> level().getChunk(p.getX() >> 4, p.getZ() >> 4).setBlockState(p, s, 2 | 16 | 512));
    }

    static void signal(BlockPos p, Direction d) {
        step("signal " + at3(p), () -> level().late.add("signal " + level().getBlockState(p).getAnalogOutputSignal(level(), p, d)));
    }

    // ---------- data ----------

    static String items(int slots, int one) {
        List<String> all = new ArrayList<>();
        for (int i = 0; i < slots; i++) if (random.nextInt(one) == 0) {
            String s = TickLevel.snbt(GenTicks.anyItem());
            all.add("{Slot:" + i + "b," + s.substring(1));
        }
        return "Items:[" + String.join(",", all) + "]";
    }

    /** A loot table to be opened, and what is in it. */
    static String loot(BlockPos p) {
        String table = random.nextBoolean() ? "minecraft:chests/simple_dungeon" : "minecraft:chests/village/village_weaponsmith";
        long seed = 1 + random.nextInt(1000);
        TickLevel other = TickLevel.create(5, 0);
        other.place(p, at(p).getBlockState());
        var same = (RandomizableContainerBlockEntity) other.getBlockEntity(p);
        same.setLootTable(ResourceKey.create(Registries.LOOT_TABLE, Identifier.parse(table)), seed);
        same.unpackLootTable(null);
        out.println("loot " + table + " " + seed + " " + same.getContainerSize() + " " + GenTicks.list(same));
        return "{LootTable:'" + table + "',LootTableSeed:" + seed + "L}";
    }

    static final String[] COOKED = {"minecraft:iron_ingot_from_smelting_raw_iron", "minecraft:glass", "minecraft:charcoal", "minecraft:gold_ingot_from_smelting_raw_gold", "test:none", "minecraft:stick"};
    static final String[] BOOKS = {
        "{id:'minecraft:written_book',count:1,components:{written_book_content:{title:'t',author:'a',pages:['a','b','c','d','e'],resolved:1b}}}",
        "{id:'minecraft:writable_book',count:1,components:{writable_book_content:{pages:['a','b','c']}}}",
        "{id:'minecraft:writable_book',count:1}", "{id:'minecraft:book',count:1}",
        "{id:'minecraft:written_book',count:1,components:{written_book_content:{title:'t',author:'a',pages:['only'],resolved:1b}}}",
        "{id:'minecraft:written_book',count:1,components:{written_book_content:{title:'t',author:'a',pages:['1','2','3','4','5','6','7','8','9','10','11','12','13','14','15','16','17','18','19'],resolved:1b}}}",
    };

    static String book() { return BOOKS[random.nextInt(BOOKS.length)]; }

    static String disc() { return "{id:'minecraft:music_disc_" + List.of("11", "cat", "13", "pigstep").get(random.nextInt(4)) + "',count:1}"; }

    static BlockState any(Block b) {
        List<BlockState> all = b.getStateDefinition().getPossibleStates();
        return all.get(random.nextInt(all.size()));
    }

    /** Puts something into a block that was just placed. */
    static void fill(BlockPos p) {
        switch (at(p)) {
            case JukeboxBlockEntity x -> load(p, random.nextInt(5) == 0 ? "{}" : "{RecordItem:" + disc() + (random.nextBoolean() ? ",ticks_since_song_started:" + random.nextInt(900) + "L" : "") + "}");
            case LecternBlockEntity x -> load(p, random.nextInt(6) == 0 ? "{}" : "{Book:" + book() + ",Page:" + random.nextInt(8) + "}");
            case DecoratedPotBlockEntity x -> load(p, random.nextInt(4) == 0 ? "{}" : "{item:" + TickLevel.snbt(GenTicks.anyItem()) + "}");
            case CampfireBlockEntity x -> load(p, "{" + items(4, 2) + "}");
            case ChiseledBookShelfBlockEntity x -> load(p, "{Items:[{Slot:" + random.nextInt(6) + "b,id:'minecraft:book',count:1},{Slot:3b,id:'minecraft:written_book',count:1}],last_interacted_slot:" + (random.nextInt(7) - 1) + "}");
            case ShelfBlockEntity x -> load(p, "{" + items(3, 2) + "}");
            case CrafterBlockEntity x -> load(p, "{" + items(9, 3) + ",disabled_slots:[I;" + random.nextInt(9) + "," + random.nextInt(9) + "]}");
            case AbstractFurnaceBlockEntity x -> load(p, "{" + items(3, 2) + ",RecipesUsed:{'" + COOKED[random.nextInt(COOKED.length)] + "':" + (random.nextInt(4) == 0 ? random.nextInt(5000) : random.nextInt(12)) + "}}");
            case RandomizableContainerBlockEntity x when random.nextInt(4) == 0 -> load(p, loot(p));
            case Container x -> load(p, "{" + items(x.getContainerSize(), 1 + random.nextInt(4)) + "}");
            case SculkShriekerBlockEntity x -> load(p, "{warning_level:" + random.nextInt(4) + "}");
            case SculkSensorBlockEntity x -> load(p, "{last_vibration_frequency:" + random.nextInt(16) + "}");
            case CommandBlockEntity x -> load(p, "{SuccessCount:" + random.nextInt(40) + "}");
            default -> { }
        }
    }

    static final Block[] HOLDERS = {
        Blocks.CHEST, Blocks.TRAPPED_CHEST, Blocks.BARREL, Blocks.DISPENSER, Blocks.DROPPER, Blocks.HOPPER, Blocks.FURNACE, Blocks.SMOKER, Blocks.BLAST_FURNACE, Blocks.BREWING_STAND, Blocks.CRAFTER, Blocks.SHULKER_BOX,
        Blocks.DECORATED_POT, Blocks.OAK_SHELF, Blocks.CHISELED_BOOKSHELF, Blocks.JUKEBOX, Blocks.LECTERN, Blocks.CAMPFIRE, Blocks.SOUL_CAMPFIRE, Blocks.BEACON, Blocks.SCULK_SHRIEKER, Blocks.ENDER_CHEST, Blocks.ENCHANTING_TABLE,
        Blocks.OAK_SIGN, Blocks.BELL, Blocks.SCULK_SENSOR, Blocks.COMMAND_BLOCK,
    };

    static BlockState either(BlockState s, BooleanProperty p, boolean on) { return s.hasProperty(p) ? s.setValue(p, on) : s; }

    // ---------- worlds ----------

    static void removal(int n) {
        start("removal " + n);
        int x = 0;
        for (Block b : HOLDERS) {
            BlockPos p = new BlockPos(2 * x++, 64, 5);
            BlockState s = any(b);
            if (s.hasProperty(ChestBlock.TYPE)) s = s.setValue(ChestBlock.TYPE, ChestType.SINGLE);
            put(p, s);
            if (b == Blocks.JUKEBOX && random.nextBoolean()) put(p.above(), random.nextBoolean() ? Blocks.BARREL : Blocks.STONE);
            fill(p);
            remove(p, (random.nextBoolean() ? Blocks.AIR : Blocks.STONE).defaultBlockState());
        }
    }

    static BlockPos pair(BlockState right) {
        put(P, right);
        Direction d = ChestBlock.getConnectedDirection(right);
        BlockPos q = P.relative(d);
        put(q, right.setValue(ChestBlock.TYPE, ChestType.LEFT));
        return q;
    }

    static void signals(int n) {
        start("signals " + n);
        BlockState chest = (n % 2 == 0 ? Blocks.CHEST : Blocks.TRAPPED_CHEST).defaultBlockState().setValue(ChestBlock.FACING, Direction.from2DDataValue(n)).setValue(ChestBlock.TYPE, ChestType.RIGHT);
        BlockPos q = pair(chest);
        for (int i = 0; i < 3; i++) {
            fill(P);
            fill(q);
            signal(random.nextBoolean() ? P : q, Direction.UP);
        }
        int x = 0;
        for (Block b : HOLDERS) {
            if (!b.defaultBlockState().hasAnalogOutputSignal() || b == Blocks.SHULKER_BOX && n == 0) continue;
            BlockPos p = new BlockPos(2 * x++, 70, 5);
            BlockState s = any(b);
            if (s.hasProperty(ChestBlock.TYPE)) s = s.setValue(ChestBlock.TYPE, ChestType.SINGLE);
            s = either(s, LecternBlock.HAS_BOOK, true);
            if (s.hasProperty(SculkSensorBlock.PHASE)) s = s.setValue(SculkSensorBlock.PHASE, SculkSensorPhase.ACTIVE);
            put(p, s);
            for (int i = 0; i < 3; i++) {
                fill(p);
                signal(p, b == Blocks.OAK_SHELF ? s.getValue(ShelfBlock.FACING).getOpposite() : Direction.UP);
            }
        }
    }

    static void tellOpen(OtherLevel.Fake p) {
        StringBuilder s = new StringBuilder("opens " + p.getId() + " " + p.range);
        for (BlockPos q : new TreeSet<>(p.opened)) s.append(' ').append(at3(q).replace(' ', ','));
        out.println(s);
    }

    static final Block[] CHESTS = {Blocks.CHEST, Blocks.TRAPPED_CHEST, Blocks.ENDER_CHEST, Blocks.BARREL, Blocks.COPPER_CHEST.weathering().unaffected(), Blocks.COPPER_CHEST.weathering().weathered(), Blocks.COPPER_CHEST.waxed().oxidized(), Blocks.COPPER_CHEST.weathering().exposed()};

    static void openers(int n) {
        start("openers " + n);
        BlockState s = any(CHESTS[n % CHESTS.length]);
        boolean pair = s.hasProperty(ChestBlock.TYPE) && n / CHESTS.length % 2 == 1;
        if (s.hasProperty(ChestBlock.TYPE)) s = s.setValue(ChestBlock.TYPE, pair ? ChestType.RIGHT : ChestType.SINGLE);
        BlockPos q = null;
        if (pair) q = pair(s); else put(P, s);
        List<BlockPos> places = q == null ? List.of(P) : List.of(P, q);
        List<OtherLevel.Fake> all = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            var p = GenOthers.player(4 + i, 64, 7);
            p.range = 4.5 + i;
            tellOpen(p);
            all.add(p);
        }
        for (int i = 0; i < 40; i++) {
            var p = all.get(random.nextInt(3));
            switch (random.nextInt(6)) {
                case 0, 1, 2 -> {
                    boolean opens = p.opened.isEmpty();
                    if (opens) p.opened.addAll(places); else p.opened.clear();
                    tellOpen(p);
                    // Now and then somebody comes or goes without a word.
                    if (random.nextInt(5) == 0) continue;
                    BlockPos at = places.get(random.nextInt(places.size()));
                    step("lid " + at3(at) + " " + p.getId() + " " + (opens ? 1 : 0) + " " + p.range, () -> {
                        if (at(at) instanceof EnderChestBlockEntity e) {
                            if (opens) e.startOpen(p); else e.stopOpen(p);
                            return;
                        }
                        Container c = level().getBlockState(at).getBlock() instanceof ChestBlock b ? ChestBlock.getContainer(b, level().getBlockState(at), level(), at, true) : (Container) at(at);
                        if (opens) c.startOpen(p); else c.stopOpen(p);
                    });
                }
                case 3 -> GenOthers.move(p, random.nextInt(4) == 0 ? 30 : 4, 64, 8);
                default -> {
                    for (BlockPos at : places) step("recheck " + at3(at), () -> {
                        level().looking = true;
                        switch (at(at)) {
                            case ChestBlockEntity c -> c.recheckOpen();
                            case BarrelBlockEntity c -> c.recheckOpen();
                            case EnderChestBlockEntity c -> c.recheckOpen();
                            default -> throw new RuntimeException();
                        }
                        level().looking = false;
                    });
                }
            }
        }
    }

    static void campfire(int n) {
        start("campfire " + n);
        put(P, n % 2 == 0 ? Blocks.CAMPFIRE : Blocks.SOUL_CAMPFIRE);
        var who = GenOthers.player(6, 64, 7);
        for (int i = 0; i < 8; i++) {
            ItemStack food = GenTicks.of("beef", "potato", "kelp", "stone", "cod", "beef");
            step("food " + at3(P) + " " + who.getId() + " " + TickLevel.snbt(food), () -> { if (((CampfireBlockEntity) at(P)).placeFood(level(), who, food)) level().late.add("used"); });
            if (i == 5) load(P, "{Items:[{Slot:1b,id:'minecraft:beef',count:1}],CookingTimes:[I;3,4],CookingTotalTimes:[I;9]}");
            if (i == 6) load(P, "{}");
        }
    }

    static void lectern(int n) {
        start("lectern " + n);
        put(P, any(Blocks.LECTERN).setValue(LecternBlock.HAS_BOOK, true).setValue(LecternBlock.POWERED, false));
        for (int i = 0; i < 30; i++) {
            var b = (LecternBlockEntity) at(P);
            switch (random.nextInt(7)) {
                case 0 -> {
                    String s = book();
                    step("book " + at3(P) + " " + s, () -> b.setBook(GenTicks.stack(s)));
                }
                case 1 -> step("unbook " + at3(P), () -> {
                    ItemStack got = ((Container) GenOthers.field(b, "bookAccess")).removeItemNoUpdate(0);
                    level().late.add("got " + TickLevel.snbt(got));
                });
                default -> {
                    int page = random.nextInt(24) - 3;
                    step("page " + at3(P) + " " + page, () -> ((ContainerData) GenOthers.field(b, "dataAccess")).set(0, page));
                }
            }
            signal(P, Direction.UP);
        }
    }

    static void brushing(int n) {
        start("brushing " + n);
        put(P, n % 2 == 0 ? Blocks.SUSPICIOUS_SAND : Blocks.SUSPICIOUS_GRAVEL);
        String[] data = {"{LootTable:'test:key',LootTableSeed:" + n + "L}", "{LootTable:'test:sword'}", "{item:{id:'minecraft:stone',count:40}}", "{}", "{LootTable:'test:none'}", "{item:{id:'minecraft:egg',count:5},hit_direction:2b}"};
        load(P, data[n % data.length]);
        var who = GenOthers.player(6, 64, 7);
        for (int i = 0; i < 400 && at(P) instanceof BrushableBlockEntity; i++) {
            BlockEntity b = at(P);
            boolean strokes = i / 60 % 2 == 0;
            level().time++;
            out.println("time " + level().time);
            if (strokes && random.nextInt(3) != 0) {
                Direction d = GenOthers.anyDirection();
                step("brush " + at3(P) + " " + who.getId() + " " + d.get3DDataValue(), () -> { if (((BrushableBlockEntity) b).brush(level().time, level(), who, d, new ItemStack(Items.BRUSH))) level().late.add("done"); });
            }
            if (i % 2 == 0 && at(P) instanceof BrushableBlockEntity x) step("dust " + at3(P), () -> x.checkReset(level()));
        }
    }

    static void jukebox(int n) {
        start("jukebox " + n);
        put(P, any(Blocks.JUKEBOX));
        put(P.above(), n % 3 == 0 ? Blocks.STONE : n % 3 == 1 ? Blocks.BARREL : Blocks.CHEST);
        for (int i = 0; i < 10; i++) {
            if (n % 3 != 0 && random.nextBoolean()) load(P.above(), "{Items:[{Slot:" + random.nextInt(27) + "b," + disc().substring(1) + ",{Slot:" + random.nextInt(27) + "b," + disc().substring(1) + "]}");
            switch (random.nextInt(4)) {
                case 0 -> step("eject " + at3(P), () -> ((JukeboxBlockEntity) at(P)).popOutTheItem());
                case 1 -> load(P, "{RecordItem:" + disc() + ",ticks_since_song_started:" + (random.nextInt(3) == 0 ? 99999 : random.nextInt(900)) + "L,playlist_position:" + random.nextInt(30) + "}");
                case 2 -> load(P, "{RecordItem:" + disc() + "}");
                default -> fill(P);
            }
            signal(P, Direction.UP);
        }
    }

    static void furnace(int n) {
        start("furnace " + n);
        put(P, List.of(Blocks.FURNACE, Blocks.SMOKER, Blocks.BLAST_FURNACE).get(n % 3));
        for (int i = 0; i < 6; i++) {
            fill(P);
            double x = 3 + random.nextInt(5) * 0.5;
            step("pay " + at3(P) + " " + x + " 64.0 7.5", () -> {
                var b = (AbstractFurnaceBlockEntity) at(P);
                for (var r : b.getRecipesToAwardAndPopExperience(level(), new Vec3(x, 64, 7.5))) level().late.add("learned " + r.id().identifier());
                ((Map<?, ?>) GenOthers.field(b, "recipesUsed")).clear();
            });
        }
    }

    static final String[] SIDES = {
        "{messages:['a','','',{text:'d',bold:1b}]}", "{messages:[{text:'r',color:'red',italic:1b},{translate:'x.y',color:'#123456'},['a','b'],{text:'c',click_event:{action:'run_command',command:'say hi'}}],color:'lime',has_glowing_text:1b}",
        "{messages:[{text:'n',underlined:1b},'','',''],filtered_messages:[{text:'f',strikethrough:1b},{text:'g',color:'gold'},'','z']}", "{messages:[{text:'n',insertion:'i',font:'minecraft:alt'},{text:'h',hover_event:{action:'show_text',value:'v'}},'','']}",
    };
    static final String[] LINES = {"", "plain", "two words", "quote\"d", "\u00e4\u00f6\u4f60", "'", "\\"};

    static void sign(int n) {
        start("signs " + n);
        put(P, n % 2 == 0 ? Blocks.OAK_SIGN : Blocks.OAK_HANGING_SIGN);
        var who = GenOthers.player(6, 64, 7);
        long id = who.getUUID().getLeastSignificantBits();
        for (int i = 0; i < 10; i++) {
            if (random.nextBoolean()) load(P, "{front_text:" + SIDES[random.nextInt(4)] + ",back_text:" + SIDES[random.nextInt(4)] + ",is_waxed:" + (random.nextInt(4) == 0 ? 1 : 0) + "b}");
            if (random.nextInt(4) != 0) step("editor " + at3(P) + " " + id, () -> ((SignBlockEntity) at(P)).setAllowedPlayerEditor(who.getUUID()));
            boolean back = random.nextBoolean();
            who.filters = random.nextInt(3) == 0;
            List<String> lines = new ArrayList<>();
            for (int k = 0; k < 4; k++) lines.add(LINES[random.nextInt(LINES.length)]);
            ListTag list = new ListTag();
            for (String s : lines) list.add(StringTag.valueOf(s));
            step("write " + at3(P) + " " + id + " " + (back ? 1 : 0) + " " + (who.filters ? 1 : 0) + " " + list,
                () -> ((SignBlockEntity) at(P)).updateSignText(who, back ? SignTextSlot.BACK : SignTextSlot.FRONT, lines.stream().map(FilteredText::passThrough).toList()));
        }
    }

    /** Command blocks in a row. Commands that need a server do not work here; "Searge" always succeeds without one. */
    static void commands(int n) {
        start("commands " + n);
        level().rules.set(net.minecraft.world.level.gamerules.GameRules.COMMAND_BLOCKS_WORK, false, null);
        level().rules.set(net.minecraft.world.level.gamerules.GameRules.MAX_COMMAND_SEQUENCE_LENGTH, 20, null);
        List<BlockPos> all = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            BlockPos p = P.east(i % 4).north(i / 4);
            Block b = i == 0 || random.nextInt(4) == 0 ? (n % 2 == 0 ? Blocks.COMMAND_BLOCK : Blocks.REPEATING_COMMAND_BLOCK) : random.nextInt(12) == 0 ? Blocks.STONE : Blocks.CHAIN_COMMAND_BLOCK;
            BlockState s = b.defaultBlockState();
            if (b != Blocks.STONE) {
                all.add(p);
                s = s.setValue(CommandBlock.FACING, i == 3 ? Direction.NORTH : i > 3 ? Direction.WEST : random.nextInt(8) == 0 ? GenOthers.anyDirection() : Direction.EAST).setValue(CommandBlock.CONDITIONAL, random.nextInt(3) == 0);
            }
            put(p, s);
            if (b != Blocks.STONE) command(p);
        }
        for (int i = 0; i < 40; i++) {
            if (random.nextInt(3) == 0) out.println("time " + ++level().time);
            BlockPos p = random.nextInt(3) == 0 ? all.get(0) : all.get(random.nextInt(all.size()));
            switch (random.nextInt(4)) {
                case 0 -> {
                    boolean on = random.nextBoolean();
                    step("power " + at3(p) + " " + (on ? 1 : 0), () -> {
                        try {
                            var m = CommandBlock.class.getDeclaredMethod("setPoweredAndUpdate", net.minecraft.world.level.Level.class, BlockPos.class, CommandBlockEntity.class, boolean.class);
                            m.setAccessible(true);
                            m.invoke(level().getBlockState(p).getBlock(), level(), p, at(p), on);
                        } catch (Exception e) {
                            throw new RuntimeException(e);
                        }
                    });
                }
                case 1 -> { if (random.nextInt(3) == 0) command(p); }
                default -> step("run " + at3(p), () -> level().getBlockState(p).tick(level(), p, level().getRandom()));
            }
            signal(p, Direction.UP);
        }
    }

    static void command(BlockPos p) {
        load(p, "{Command:'" + List.of("", "Searge", "searge", "say x").get(random.nextInt(4)) + "',auto:" + random.nextInt(2) + "b,powered:" + random.nextInt(2) + "b,conditionMet:" + random.nextInt(2) + "b,SuccessCount:" + random.nextInt(3)
            + ",UpdateLastExecution:" + random.nextInt(2) + "b,TrackOutput:" + random.nextInt(2) + "b,LastOutput:'before'}");
    }

    /** Data loaded into block entities that have some already, as /data does. */
    static void reload(int n) {
        BlockEntityType<?> type = TYPES.get(n);
        String name = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(type).getPath();
        start("reload_" + name + " " + n);
        put(P, GenData.first(type));
        if (at(P) == null) return;
        List<String> all = new ArrayList<>(INPUTS.get(type));
        for (int i = 0; i < 24 && !all.isEmpty(); i++) load(P, all.get(random.nextInt(all.size())));
    }

    static final List<BlockEntityType<?>> TYPES = new ArrayList<>();
    static final Map<BlockEntityType<?>, List<String>> INPUTS = new HashMap<>();

    static void facts(String cases) throws Exception {
        for (String name : GenTicks.POOL) GenTicks.STACKS.add(new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(name))));
        GenTicks.STACKS.add(GenTicks.stack("{id:'minecraft:stone',count:1,components:{custom_name:'odd'}}"));
        GenTicks.STACKS.add(GenTicks.stack("{id:'minecraft:apple',count:1,components:{max_stack_size:5}}"));
        var made_up = TickLevel.tables;
        var vanilla = new ReloadableServerRegistries.Holder(Vanilla.reloadable);
        TickLevel.tables = name -> name.startsWith("test:") ? made_up.apply(name) : vanilla.getLootTable(ResourceKey.create(Registries.LOOT_TABLE, Identifier.parse(name)));
        for (RecipeHolder<?> r : Vanilla.recipes.getRecipes()) out.println("xp " + r.id().identifier() + " " + (r.value() instanceof AbstractCookingRecipe c ? c.experience() : 0.0F));
        for (Item i : BuiltInRegistries.ITEM) if (i != Items.AIR) {
            ItemStack s = new ItemStack(i);
            level().recipeAccess().getRecipeFor(RecipeType.CAMPFIRE_COOKING, new SingleRecipeInput(s), level()).ifPresent(r -> out.println("cook minecraft:campfire " + BuiltInRegistries.ITEM.getId(i) + " " + r.id().identifier() + " "
                + r.value().cookingTime() + " " + TickLevel.snbt(r.value().assemble(new SingleRecipeInput(s)))));
        }
        for (BlockEntityType<?> t : BuiltInRegistries.BLOCK_ENTITY_TYPE) {
            if (t == BlockEntityTypes.PISTON) continue;
            TYPES.add(t);
            INPUTS.put(t, new ArrayList<>());
        }
        for (String line : Files.readAllLines(Path.of(cases))) {
            JsonObject in = JsonParser.parseString(line).getAsJsonObject().getAsJsonObject("input");
            String snbt = in.get("snbt").getAsString();
            var list = INPUTS.get(BuiltInRegistries.BLOCK_ENTITY_TYPE.getValue(Identifier.parse(in.get("id").getAsString())));
            if (list != null && snbt.length() < 1500 && snbt.indexOf('\n') < 0) list.add(snbt);
        }
    }

    public static void main(String[] a) throws Exception {
        random = GenOthers.random = GenTicks.random = new Random(20261225);
        out = GenOthers.out = GenTicks.out = new PrintWriter(Files.newBufferedWriter(Path.of(a[0], "hands.txt")));
        GenOthers.level = OtherLevel.start(1, 0);
        GenOthers.facts();
        facts(a[1]);
        for (int i = 0; i < 24; i++) removal(i);
        for (int i = 0; i < 12; i++) signals(i);
        for (int i = 0; i < 32; i++) openers(i);
        for (int i = 0; i < 6; i++) campfire(i);
        for (int i = 0; i < 8; i++) lectern(i);
        for (int i = 0; i < 12; i++) brushing(i);
        for (int i = 0; i < 15; i++) jukebox(i);
        for (int i = 0; i < 9; i++) furnace(i);
        for (int i = 0; i < 12; i++) sign(i);
        for (int i = 0; i < 24; i++) commands(i);
        for (int i = 0; i < TYPES.size(); i++) reload(i);
        out.close();
    }
}
