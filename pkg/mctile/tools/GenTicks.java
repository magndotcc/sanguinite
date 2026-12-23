// Writes containers.txt: small worlds of machines, hoppers and containers, and what vanilla's block entities do in them
// tick by tick. The format is described in tick_tests.blood.
import com.mojang.serialization.JsonOps;
import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.component.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.*;
import net.minecraft.tags.*;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.minecart.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.level.storage.loot.LootTable;

public class GenTicks {
    static PrintWriter out;
    static Random random;
    static TickLevel level;
    static final Map<BlockPos, String> saved = new TreeMap<>(), quiet = new TreeMap<>(), items = new TreeMap<>();
    static final Map<Integer, String> cargo = new TreeMap<>();

    /** What changes with every tick of a machine at work: only shown when something else changes too. */
    static final Set<String> COUNTERS = Set.of("TransferCooldown", "cooking_time_spent", "lit_time_remaining", "BrewTime", "CookingTimes", "ticks_since_song_started", "crafting_ticks_remaining");

    /** Those that change without a call of setChanged. A hopper that takes an item and puts it back makes one, which bmc leaves out. */
    static final Set<String> QUIET = Set.of("cooking_time_spent", "lit_time_remaining", "crafting_ticks_remaining");

    static ItemStack stack(String snbt) {
        try {
            if (snbt.equals("{}")) return ItemStack.EMPTY;
            return ItemStack.CODEC.parse(Vanilla.access.createSerializationContext(NbtOps.INSTANCE), TagParser.parseCompoundFully(snbt)).getOrThrow();
        } catch (Exception e) {
            throw new RuntimeException(snbt, e);
        }
    }

    // ---------- operations ----------

    static void put(BlockPos p, BlockState s) {
        level.place(p, s);
        out.println("put " + TickLevel.at(p) + " " + Block.getId(s));
    }

    static void load(BlockPos p, String snbt) {
        try {
            level.getBlockEntity(p).loadCustomOnly(TagValueInput.create(ProblemReporter.DISCARDING, Vanilla.access, TagParser.parseCompoundFully(snbt)));
        } catch (Exception e) {
            throw new RuntimeException(snbt, e);
        }
        out.println("load " + TickLevel.at(p) + " " + snbt);
    }

    static void item(BlockPos p, int slot, ItemStack s) {
        String text = TickLevel.snbt(s);
        ((Container) level.getBlockEntity(p)).setItem(slot, s);
        out.println("item " + TickLevel.at(p) + " " + slot + " " + text);
    }

    static void drop(BlockPos p, ItemStack s) {
        ItemEntity e = new ItemEntity(level, p.getX() + 0.5, p.getY() + 0.3, p.getZ() + 0.5, s.copy());
        level.entities.add(e);
        out.println("drop " + TickLevel.at(p) + " " + e.getId() + " " + TickLevel.snbt(s));
    }

    static void cart(BlockPos p) {
        AbstractMinecartContainer e = random.nextBoolean() ? new MinecartChest(EntityTypes.CHEST_MINECART, level) : new MinecartHopper(EntityTypes.HOPPER_MINECART, level);
        e.setPos(p.getX() + 0.5, p.getY() + 0.1, p.getZ() + 0.5);
        for (int i = 0; i < e.getContainerSize(); i++) if (random.nextInt(4) == 0) e.setItem(i, anyItem());
        level.entities.add(e);
        out.println("cart " + TickLevel.at(p) + " " + e.getId() + " " + list(e));
    }

    static String list(Container c) {
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < c.getContainerSize(); i++) parts.add(TickLevel.snbt(c.getItem(i)));
        return "[" + String.join(",", parts) + "]";
    }

    // ---------- what changed ----------

    static CompoundTag save(BlockPos p) {
        BlockEntity b = level.getBlockEntity(p);
        return b == null ? null : b.saveCustomOnly(Vanilla.access);
    }

    static String without(CompoundTag t, Set<String> names) {
        CompoundTag c = t.copy();
        names.forEach(c::remove);
        return c.toString();
    }

    static void note(boolean print, boolean all) {
        StringBuilder marks = new StringBuilder();
        List<String> lines = new ArrayList<>();
        Set<BlockPos> places = new TreeSet<>(saved.keySet());
        for (var c : level.chunks.values()) places.addAll(c.getBlockEntities().keySet());
        for (BlockPos p : places) {
            CompoundTag t = save(p);
            if (t == null) {
                saved.remove(p);
                quiet.remove(p);
                items.remove(p);
                lines.add("n " + TickLevel.at(p) + " -");
                continue;
            }
            String now = t.toString(), kept = without(t, COUNTERS), still = without(t, QUIET);
            if (level.changed.contains(p) && !still.equals(quiet.get(p))) marks.append(' ').append(p.getX()).append(',').append(p.getY()).append(',').append(p.getZ());
            if (all || !kept.equals(items.get(p))) lines.add("n " + TickLevel.at(p) + " " + now);
            saved.put(p.immutable(), now);
            quiet.put(p.immutable(), still);
            items.put(p.immutable(), kept);
        }
        for (Entity e : level.entities) {
            String now = e instanceof ItemEntity i ? (i.isRemoved() ? "{}" : TickLevel.snbt(i.getItem())) : list((Container) e);
            if (!now.equals(cargo.put(e.getId(), now))) lines.add("k " + e.getId() + " " + now);
        }
        level.changed.clear();
        if (!print) return;
        if (!marks.isEmpty()) out.println("> c" + marks);
        for (String s : lines) out.println("> " + s);
    }

    static void tick(boolean all) {
        // What an operation did is not the tick's.
        note(false, false);
        level.events.clear();
        level.tick();
        out.println("tick");
        for (String s : level.events) out.println("> " + s);
        level.events.clear();
        note(true, all);
        level.entities.removeIf(e -> e.isRemoved());
    }

    static void start(String name) {
        long seed = random.nextLong() & 0xffffffffffffL, time = random.nextInt(100000);
        level = TickLevel.create(seed, time);
        saved.clear();
        quiet.clear();
        items.clear();
        cargo.clear();
        out.println("world " + seed + " " + time + " " + name);
    }

    // ---------- things to put ----------

    static final String[] POOL = {
        "stone", "dirt", "sand", "cobblestone", "raw_iron", "beef", "potato", "oak_log", "coal", "charcoal", "stick", "lava_bucket", "bucket", "wet_sponge", "kelp", "oak_planks",
        "blaze_powder", "nether_wart", "glass_bottle", "redstone", "gunpowder", "dragon_breath", "fermented_spider_eye", "sugar", "book", "enchanted_book", "writable_book",
        "music_disc_11", "music_disc_cat", "shulker_box", "bone_meal", "apple", "wheat_seeds", "bread", "egg", "ender_pearl", "diamond_sword", "netherite_scrap", "ancient_debris", "bamboo", "clay_ball",
    };
    static final List<ItemStack> STACKS = new ArrayList<>();

    static ItemStack anyItem() {
        ItemStack s = STACKS.get(random.nextInt(STACKS.size())).copy();
        int max = s.getMaxStackSize();
        int kind = random.nextInt(4);
        s.setCount(kind == 0 ? max : kind == 1 ? 1 : 1 + random.nextInt(Math.min(max, 6)));
        return s;
    }

    static ItemStack of(String... names) {
        ItemStack s = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(names[random.nextInt(names.length)])));
        s.setCount(1 + random.nextInt(Math.min(s.getMaxStackSize(), 5)));
        return s;
    }

    static ItemStack potion(String kind) { return stack("{id:'minecraft:potion',count:1,components:{potion_contents:'" + kind + "'}}"); }

    static <T extends Comparable<T>> BlockState randomise(BlockState s, Property<T> p) {
        List<T> v = new ArrayList<>(p.getPossibleValues());
        return s.setValue(p, v.get(random.nextInt(v.size())));
    }

    static BlockState hopper(Direction d) { return Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, d); }

    static BlockState anyBlock() {
        Block[] pool = {
            Blocks.HOPPER, Blocks.HOPPER, Blocks.HOPPER, Blocks.HOPPER, Blocks.HOPPER, Blocks.HOPPER, Blocks.CHEST, Blocks.CHEST, Blocks.CHEST, Blocks.TRAPPED_CHEST, Blocks.BARREL, Blocks.DROPPER,
            Blocks.DISPENSER, Blocks.FURNACE, Blocks.SMOKER, Blocks.BLAST_FURNACE, Blocks.CRAFTER, Blocks.BREWING_STAND, Blocks.SHULKER_BOX, Blocks.JUKEBOX, Blocks.CHISELED_BOOKSHELF, Blocks.OAK_SHELF,
            Blocks.DECORATED_POT, Blocks.COMPOSTER, Blocks.CAMPFIRE, Blocks.STONE, Blocks.OAK_SLAB, Blocks.BEE_NEST, Blocks.OAK_SIGN, Blocks.ENDER_CHEST, Blocks.LECTERN,
        };
        BlockState s = pool[random.nextInt(pool.length)].defaultBlockState();
        if (s.is(Blocks.HOPPER)) {
            s = randomise(s, HopperBlock.FACING);
            return random.nextInt(8) == 0 ? s.setValue(HopperBlock.ENABLED, false) : s;
        }
        if (s.is(Blocks.CHEST) || s.is(Blocks.TRAPPED_CHEST)) return randomise(s.setValue(ChestBlock.FACING, random.nextInt(3) == 0 ? Direction.EAST : Direction.NORTH), ChestBlock.TYPE);
        if (s.is(Blocks.COMPOSTER)) return randomise(s, ComposterBlock.LEVEL);
        if (s.is(Blocks.CAMPFIRE)) return randomise(s, CampfireBlock.LIT);
        if (s.is(Blocks.CRAFTER)) return randomise(s, CrafterBlock.CRAFTING);
        return s;
    }

    static void fill(BlockPos p) {
        if (!(level.getBlockEntity(p) instanceof BlockEntity b)) return;
        if (b instanceof JukeboxBlockEntity && random.nextInt(3) == 0) {
            load(p, "{RecordItem:{id:'minecraft:music_disc_11',count:1},ticks_since_song_started:" + (1300 + random.nextInt(140)) + "L}");
            return;
        }
        if (b instanceof CampfireBlockEntity) {
            load(p, "{Items:[{Slot:0b,id:'minecraft:beef',count:1},{Slot:2b,id:'minecraft:" + (random.nextBoolean() ? "potato" : "stone") + "',count:1}],CookingTimes:[I;" + random.nextInt(30) + ",5,"
                + random.nextInt(30) + ",0],CookingTotalTimes:[I;" + (20 + random.nextInt(40)) + ",600,40,0]}");
            return;
        }
        if (b instanceof CrafterBlockEntity) {
            load(p, "{crafting_ticks_remaining:" + random.nextInt(8) + ",disabled_slots:[I;" + random.nextInt(9) + "," + random.nextInt(9) + "],Items:[{Slot:" + random.nextInt(9) + "b,id:'minecraft:stick',count:2}]}");
        }
        if (b instanceof HopperBlockEntity && random.nextInt(3) == 0) load(p, "{TransferCooldown:" + (random.nextInt(24) - 3) + "}");
        if (b instanceof RandomizableContainerBlockEntity r && random.nextInt(7) == 0) {
            String table = random.nextBoolean() ? "minecraft:chests/simple_dungeon" : "minecraft:chests/village/village_weaponsmith";
            long seed = 1 + random.nextInt(1000);
            // The fixture says what comes out of it: rolling loot is another package's work.
            TickLevel other = TickLevel.create(5, 0);
            other.place(p, b.getBlockState());
            var same = (RandomizableContainerBlockEntity) other.getBlockEntity(p);
            same.setLootTable(ResourceKey.create(Registries.LOOT_TABLE, Identifier.parse(table)), seed);
            same.unpackLootTable(null);
            out.println("loot " + table + " " + seed + " " + same.getContainerSize() + " " + list(same));
            load(p, "{LootTable:'" + table + "',LootTableSeed:" + seed + "L}");
            return;
        }
        if (!(b instanceof Container c)) return;
        for (int i = 0; i < c.getContainerSize(); i++) {
            if (random.nextInt(c.getContainerSize() > 9 ? 6 : 3) != 0) continue;
            ItemStack s = anyItem();
            if (b instanceof AbstractFurnaceBlockEntity) s = i == 0 ? of("raw_iron", "beef", "potato", "sand", "kelp", "wet_sponge", "stone") : i == 1 ? of("coal", "stick", "lava_bucket", "bucket", "bamboo") : of("iron_ingot", "cooked_beef", "glass");
            if (b instanceof BrewingStandBlockEntity) s = i < 3 ? potion(random.nextBoolean() ? "water" : "awkward") : i == 3 ? of("nether_wart", "sugar", "redstone", "gunpowder", "dragon_breath") : of("blaze_powder");
            if (b instanceof ChiseledBookShelfBlockEntity) s = of("book").copyWithCount(1);
            if (b instanceof JukeboxBlockEntity) s = of("music_disc_11", "music_disc_cat");
            item(p, i, s);
        }
    }

    static BlockPos anywhere(int size) { return new BlockPos(3 + random.nextInt(size), 64 + random.nextInt(size), 3 + random.nextInt(size)); }

    static void disturb(int size) {
        BlockPos p = anywhere(size);
        BlockState s = level.getBlockState(p);
        switch (random.nextInt(6)) {
            case 0 -> {
                put(p, anyBlock());
                fill(p);
            }
            case 1 -> {
                if (s.is(Blocks.HOPPER)) put(p, s.cycle(HopperBlock.ENABLED));
                else if (s.is(Blocks.CAMPFIRE)) put(p, s.cycle(CampfireBlock.LIT));
                else put(p, Blocks.AIR.defaultBlockState());
            }
            case 2, 3 -> {
                if (level.getBlockEntity(p) instanceof Container c) item(p, random.nextInt(c.getContainerSize()), random.nextInt(3) == 0 ? ItemStack.EMPTY : anyItem());
            }
            case 4 -> drop(p, anyItem());
            default -> { if (random.nextInt(4) == 0) cart(p); else drop(p, anyItem()); }
        }
    }

    static void soup(int number) {
        int size = 2 + random.nextInt(3);
        start("soup " + number);
        List<BlockPos> places = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(3, 64, 3, 2 + size, 63 + size, 2 + size)) places.add(p.immutable());
        Collections.shuffle(places, random);
        for (BlockPos p : places) if (random.nextInt(5) != 0) put(p, anyBlock());
        for (BlockPos p : places) fill(p);
        int ticks = 60 + random.nextInt(60);
        for (int i = 1; i <= ticks; i++) {
            if (random.nextInt(8) == 0) disturb(size);
            tick(i % 20 == 0);
        }
    }

    /** Chest, hopper, furnace and all around it, run to the end. */
    static void smeltery(int number) {
        start("smeltery " + number);
        BlockPos f = new BlockPos(5, 66, 5);
        BlockState[] kinds = {Blocks.FURNACE.defaultBlockState(), Blocks.SMOKER.defaultBlockState(), Blocks.BLAST_FURNACE.defaultBlockState(), Blocks.BREWING_STAND.defaultBlockState()};
        List<Runnable> steps = new ArrayList<>(List.of(
            () -> put(f, kinds[number % 4]), () -> put(f.above(), hopper(Direction.DOWN)), () -> put(f.above(2), Blocks.CHEST.defaultBlockState()),
            () -> put(f.east(), hopper(Direction.WEST)), () -> put(f.below(), hopper(Direction.SOUTH)), () -> put(f.below().south(), Blocks.BARREL.defaultBlockState())));
        Collections.shuffle(steps, random);
        steps.forEach(Runnable::run);
        if (number % 4 == 3) {
            for (int i = 0; i < 3; i++) item(f, i, potion(i == 2 ? "awkward" : "water"));
            item(f.above(2), 4, of("nether_wart"));
            item(f.above(2), 5, of("sugar", "redstone", "dragon_breath"));
            item(f.east(), 0, of("blaze_powder"));
        } else {
            for (int i = 0; i < 4; i++) item(f.above(2), i * 3, of(number % 4 == 1 ? "beef" : "raw_iron", "potato", "sand", "beef", "wet_sponge"));
            item(f.east(), 1, of("stick", "coal", "bamboo", "lava_bucket"));
            item(f.east(), 2, of("coal", "bucket"));
        }
        for (int i = 1; i <= 900; i++) tick(i % 50 == 0);
    }

    /** A jukebox under a container that feeds it. */
    static void party(int number) {
        start("party " + number);
        BlockPos p = new BlockPos(5, 64, 5);
        Block[] above = {Blocks.CHEST, Blocks.BARREL, Blocks.HOPPER, Blocks.DROPPER, Blocks.STONE, Blocks.SHULKER_BOX};
        boolean list = random.nextBoolean();
        put(p, Blocks.JUKEBOX.defaultBlockState().setValue(JukeboxBlock.PLAYLIST_MODE, list));
        put(p.above(), above[number % above.length].defaultBlockState());
        if (level.getBlockEntity(p.above()) instanceof Container c) for (int i = 0; i < c.getContainerSize(); i++) if (random.nextInt(3) == 0) item(p.above(), i, random.nextInt(3) == 0 ? of("stone") : of("music_disc_11", "music_disc_cat"));
        if (random.nextBoolean()) load(p, "{RecordItem:{id:'minecraft:music_disc_11',count:1},ticks_since_song_started:" + (1400 + random.nextInt(35)) + "L,playlist_position:" + random.nextInt(9) + "}");
        for (int i = 1; i <= 80; i++) {
            if (i == 50 && level.getBlockEntity(p.above()) instanceof Container c) item(p.above(), 2, of("music_disc_cat"));
            tick(i % 20 == 0);
        }
    }

    // ---------- what the game knows ----------

    static void facts() throws Exception {
        for (String name : POOL) STACKS.add(new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(name))));
        STACKS.add(stack("{id:'minecraft:stone',count:1,components:{custom_name:'odd'}}"));
        STACKS.add(stack("{id:'minecraft:apple',count:1,components:{max_stack_size:5}}"));
        STACKS.add(stack("{id:'minecraft:dirt',count:1,components:{lore:['a']}}"));
        STACKS.add(stack("{id:'minecraft:raw_iron',count:1,components:{custom_name:'ore'}}"));
        STACKS.add(potion("water"));
        STACKS.add(potion("awkward"));
        level = TickLevel.create(1, 0);
        BlockPos p = BlockPos.ZERO.above(64);
        List<ItemStack> all = new ArrayList<>();
        for (Item i : BuiltInRegistries.ITEM) if (i != Items.AIR) all.add(new ItemStack(i));
        Object[][] stations = {{Blocks.FURNACE, RecipeType.SMELTING}, {Blocks.SMOKER, RecipeType.SMOKING}, {Blocks.BLAST_FURNACE, RecipeType.BLASTING}, {Blocks.CAMPFIRE, RecipeType.CAMPFIRE_COOKING}};
        for (Object[] station : stations) {
            BlockState s = ((Block) station[0]).defaultBlockState();
            level.place(p, s);
            BlockEntity b = level.getBlockEntity(p);
            String kind = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(b.getType()).toString();
            for (ItemStack i : all) {
                @SuppressWarnings("unchecked") var type = (RecipeType<AbstractCookingRecipe>) station[1];
                level.recipeAccess().getRecipeFor(type, new SingleRecipeInput(i), level).ifPresent(r -> out.println("cook " + kind + " " + BuiltInRegistries.ITEM.getId(i.getItem()) + " " + r.id().identifier() + " "
                    + r.value().cookingTime() + " " + TickLevel.snbt(r.value().assemble(new SingleRecipeInput(i)))));
                if (b instanceof AbstractFurnaceBlockEntity && i.has(DataComponents.COOKING_FUEL)) {
                    Method burn = AbstractFurnaceBlockEntity.class.getDeclaredMethod("getBurnDuration", net.minecraft.server.level.ServerLevel.class, ItemStack.class);
                    Method speed = AbstractFurnaceBlockEntity.class.getDeclaredMethod("getSpeedMultiplier", net.minecraft.server.level.ServerLevel.class, ItemStack.class);
                    burn.setAccessible(true);
                    speed.setAccessible(true);
                    out.println("burn " + kind + " " + BuiltInRegistries.ITEM.getId(i.getItem()) + " " + burn.invoke(b, level, i) + " " + speed.invoke(b, level, i));
                }
            }
        }
        level.place(p, Blocks.BREWING_STAND.defaultBlockState());
        BrewingStandBlockEntity stand = (BrewingStandBlockEntity) level.getBlockEntity(p);
        Set<String> done = new HashSet<>();
        Deque<ItemStack> potions = new ArrayDeque<>(List.of(potion("water"), potion("awkward")));
        List<ItemStack> reagents = new ArrayList<>();
        for (ItemStack i : all) {
            int id = BuiltInRegistries.ITEM.getId(i.getItem());
            var fuel = i.get(DataComponents.BREWING_FUEL);
            if (fuel != null) {
                Method uses = BrewingStandBlockEntity.class.getDeclaredMethod("getUses", net.minecraft.server.level.ServerLevel.class, fuel.getClass());
                Method speed = BrewingStandBlockEntity.class.getDeclaredMethod("getSpeedMultiplier", net.minecraft.server.level.ServerLevel.class, fuel.getClass());
                uses.setAccessible(true);
                speed.setAccessible(true);
                out.println("brewfuel " + id + " " + uses.invoke(stand, level, fuel) + " " + speed.invoke(stand, level, fuel));
            }
            if (stand.canPlaceItem(3, i)) {
                out.println("reagent " + id);
                if (Arrays.asList(POOL).contains(BuiltInRegistries.ITEM.getKey(i.getItem()).getPath())) reagents.add(i);
            }
            if (i.getItem().getCraftingRemainder() != null) out.println("rest " + id + " " + TickLevel.snbt(i.getItem().getCraftingRemainder().create()));
            if (i.is(ItemTags.BOOKSHELF_BOOKS)) out.println("book " + id);
            if (i.is(ItemTags.FURNACE_FUEL_BOTTOM_TAKEABLE)) out.println("bottom " + id);
            var compost = i.get(DataComponents.COMPOSTABLE);
            if (compost != null) {
                String layers = compost.toString();
                int chance = layers.contains("low_medium") ? 50 : layers.contains("medium_high") ? 85 : layers.contains("medium") ? 65 : layers.contains("low") ? 30 : 100;
                out.println("compost " + id + " " + chance);
            }
        }
        while (!potions.isEmpty()) {
            ItemStack potion = potions.poll();
            if (!done.add(TickLevel.snbt(potion))) continue;
            for (ItemStack r : reagents) {
                level.recipeAccess().getRecipeFor(RecipeType.BREWING, new BrewingInput(potion, r), level).ifPresent(x -> {
                    ItemStack made = x.value().assemble(new BrewingInput(potion, r));
                    out.println("brew " + BuiltInRegistries.ITEM.getId(r.getItem()) + " " + TickLevel.snbt(potion) + "|" + TickLevel.snbt(made));
                    potions.add(made);
                });
            }
        }
        List<ItemStack> tried = new ArrayList<>(all);
        tried.addAll(STACKS);
        for (String s : done) tried.add(stack(s));
        for (ItemStack i : tried) if (stand.canPlaceItem(0, i)) out.println("brewable " + TickLevel.snbt(i));
        for (Block b : BuiltInRegistries.BLOCK) for (BlockState s : b.getStateDefinition().getPossibleStates()) if (b != Blocks.MOVING_PISTON && s.isCollisionShapeFullBlock(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO) && b.hasDynamicShape() == false && (s.hasBlockEntity() || s.is(Blocks.STONE))) out.println("solid " + Block.getId(s));
    }

    public static void main(String[] a) throws Exception {
        Vanilla.load();
        random = new Random(20261223);
        out = new PrintWriter(Files.newBufferedWriter(Path.of(a[0], "containers.txt")));
        facts();
        for (int i = 0; i < 160; i++) soup(i);
        for (int i = 0; i < 24; i++) smeltery(i);
        for (int i = 0; i < 40; i++) party(i);
        out.close();
    }
}
