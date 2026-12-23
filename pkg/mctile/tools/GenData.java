// Writes data.jsonl: what vanilla's block entities save, send to clients, and exchange with items.
//   GenData OUT_DIR CASES   CASES is the recorded `block_entity` set, whose inputs are loaded here too.
import com.google.gson.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.*;
import net.minecraft.core.component.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.*;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.storage.*;

public class GenData {
    static HolderLookup.Provider registries;
    static PrintWriter out;

    static BlockState first(BlockEntityType<?> type) {
        for (Block b : BuiltInRegistries.BLOCK) if (type.isValid(b.defaultBlockState())) return b.defaultBlockState();
        throw new IllegalStateException();
    }

    static BlockEntity make(BlockEntityType<?> type, BlockState state, String snbt) throws Exception {
        BlockEntity b = type.create(new BlockPos(-5, 70, 1234567), state);
        if (snbt != null) b.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, registries, TagParser.parseCompoundFully(snbt)));
        return b;
    }

    static String components(DataComponentMap map) {
        return DataComponentMap.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), map).getOrThrow().toString();
    }

    static void describe(JsonObject o, BlockEntity b) {
        o.addProperty("full", b.saveWithFullMetadata(registries).toString());
        o.addProperty("tag", b.getUpdateTag(registries).toString());
        boolean packet;
        try {
            packet = b.getUpdatePacket() != null;
        } catch (NullPointerException withoutLevel) {
            packet = true;
        }
        o.addProperty("packet", packet);
        o.addProperty("collected", components(b.collectComponents()));
    }

    static JsonObject row(String name, BlockEntity b) {
        JsonObject o = new JsonObject();
        o.addProperty("name", name);
        o.addProperty("id", BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(b.getType()).toString());
        o.addProperty("state", Block.getId(b.getBlockState()));
        return o;
    }

    static final String[] ITEMS = {
        "{}",
        "{custom_name:'Name'}",
        "{custom_name:{text:'x',color:'red'},lore:['a','b'],damage:3}",
        "{lock:{items:'minecraft:stick'}}",
        "{lock:{}}",
        "{lock:{count:{min:3}},custom_name:['a','b']}",
        "{container:[]}",
        "{container:[{slot:0,item:{id:'minecraft:stone',count:3}}]}",
        "{container:[{slot:1,item:{id:'minecraft:stone',count:3,components:{custom_name:'q'}}},{slot:2,item:{id:'dirt'}},{slot:5,item:{id:'dirt'}},{slot:26,item:{id:'apple',count:64}},{slot:40,item:{id:'apple'}}]}",
        "{container_loot:{loot_table:'minecraft:chests/igloo_chest',seed:77L}}",
        "{container_loot:{loot_table:'rig:none'},container:[{slot:0,item:{id:'stone'}}]}",
        "{bees:[{entity_data:{id:'minecraft:bee',HasNectar:1b},ticks_in_hive:4,min_ticks_in_hive:600},{entity_data:{id:'bee'},ticks_in_hive:1,min_ticks_in_hive:2}]}",
        "{banner_patterns:[{pattern:'creeper',color:'red'},{pattern:'minecraft:stripe_top',color:'black'}]}",
        "{pot_decorations:{back:'brick',left:'arms_up_pottery_sherd',right:'brick',front:'skull_pottery_sherd'}}",
        "{pot_decorations:{},container:[{slot:0,item:{id:'egg',count:16}}]}",
        "{pot_decorations:{front:'heart_pottery_sherd'},container:[{slot:1,item:{id:'egg',count:16}}]}",
        "{profile:'Somebody'}",
        "{profile:{name:'Somebody',id:[I;1,2,3,4],properties:[{name:'textures',value:'abc'}]},note_block_sound:'entity.pig.ambient',custom_name:'Head'}",
        "{note_block_sound:'rig:x'}",
        "{sign_text_front:{messages:['a','b','c','d'],color:'lime',has_glowing_text:1b}}",
        "{sign_text_back:{messages:['a','b','c',{text:'d',bold:1b}]},waxed:{}}",
        "{waxed:{}}",
        "{block_entity_data:{id:'minecraft:chest',Items:[]},block_state:{facing:'west',lit:'true'},unbreakable:{},rarity:'epic'}",
        "{custom_data:{a:1b,b:[1,2]},enchantment_glint_override:1b,max_stack_size:5,item_name:'other'}",
        "{'!custom_name':{},'!container':{},'!bees':{},'!banner_patterns':{},'!pot_decorations':{},'!lore':{},'!rarity':{}}",
    };

    public static void main(String[] a) throws Exception {
        registries = Vanilla.load();
        out = new PrintWriter(Files.newBufferedWriter(Path.of(a[0], "data.jsonl")));
        int rows = 0, bad = 0;
        Map<BlockEntityType<?>, List<String>> filled = new LinkedHashMap<>();
        for (BlockEntityType<?> type : BuiltInRegistries.BLOCK_ENTITY_TYPE) {
            filled.put(type, new ArrayList<>());
            // Every block of the type, and every state of a trial spawner and jigsaw.
            for (Block block : BuiltInRegistries.BLOCK) {
                if (!type.isValid(block.defaultBlockState())) continue;
                boolean all = block == Blocks.TRIAL_SPAWNER || block == Blocks.JIGSAW || block == Blocks.STRUCTURE_BLOCK || block == Blocks.TEST_BLOCK;
                for (BlockState s : all ? block.getStateDefinition().getPossibleStates() : List.of(block.defaultBlockState())) {
                    // Vanilla cannot save a moving piston without data.
                    String start = type == BlockEntityTypes.PISTON ? "{}" : null;
                    BlockEntity b = make(type, s, start);
                    JsonObject o = row("fresh", b);
                    if (start != null) o.addProperty("snbt", start);
                    describe(o, b);
                    out.println(o);
                    rows++;
                }
            }
        }
        for (String line : Files.readAllLines(Path.of(a[1]))) {
            JsonObject c = JsonParser.parseString(line).getAsJsonObject();
            JsonObject in = c.getAsJsonObject("input");
            BlockEntityType<?> type = BuiltInRegistries.BLOCK_ENTITY_TYPE.getValue(Identifier.parse(in.get("id").getAsString()));
            String snbt = in.get("snbt").getAsString();
            BlockState state = first(type);
            if (type == BlockEntityTypes.TRIAL_SPAWNER) state = state.setValue(TrialSpawnerBlock.STATE, net.minecraft.world.level.block.entity.trialspawner.TrialSpawnerState.values()[rows % 6]);
            BlockEntity b = make(type, state, snbt);
            JsonObject o = row(c.get("id").getAsString(), b);
            o.addProperty("snbt", snbt);
            describe(o, b);
            out.println(o);
            rows++;
            filled.get(type).add(snbt);
        }
        for (var e : filled.entrySet()) {
            BlockEntityType<?> type = e.getKey();
            BlockState state = first(type);
            List<String> starts = new ArrayList<>();
            if (type != BlockEntityTypes.PISTON) starts.add(null);
            // The longest inputs hold the most.
            e.getValue().stream().sorted(Comparator.comparing(s -> -s.length())).filter(s -> s.length() < 4000).limit(3).forEach(starts::add);
            Item item = state.getBlock().asItem();
            if (item == Items.AIR) item = Items.STONE;
            for (String start : starts) for (int i = 0; i < ITEMS.length; i++) {
                String text = "{id:'" + BuiltInRegistries.ITEM.getKey(item) + "',count:1,components:" + ITEMS[i] + "}";
                var stack = ItemStack.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), TagParser.parseCompoundFully(text));
                if (stack.isError()) {
                    bad++;
                    System.err.println(text + ": " + stack.error().get().message());
                    continue;
                }
                BlockEntity b = make(type, state, start);
                b.applyComponentsFromItemStack(stack.getOrThrow());
                JsonObject o = row("item " + i, b);
                if (start != null) o.addProperty("snbt", start);
                o.addProperty("item", text);
                describe(o, b);
                TagValueOutput left = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, registries);
                b.saveCustomOnly(left);
                b.removeComponentsFromTag(left);
                o.addProperty("left", left.buildResult().toString());
                out.println(o);
                rows++;
            }
        }
        out.close();
        Files.writeString(Path.of(a[0], "data.log"), rows + " rows, " + bad + " items refused\n");
    }
}
