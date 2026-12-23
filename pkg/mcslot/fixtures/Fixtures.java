// Generates vanilla 26.4.1 component wire/hash fixtures using vanilla's own codecs.
// Run (Java 25 source-file mode; writes output to the path given as arg 0):
//   tools/java -Xmx1g -cp "$(cat /tmp/mc-oracle/classpath.txt)" \
//       pkg/mcslot/fixtures/Fixtures.java /tmp/mcslot-fixtures.tsv
// The program loads the vanilla data pack registries, parses one sample NBT value for
// every one of the 123 data component types, then encodes each with its normal and
// length-prefixed untrusted stack stream codecs and hashes it with HashOps.CRC32C_INSTANCE.
import com.google.gson.JsonObject;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.DynamicOps;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentInitializers;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.HashedPatchMap;
import net.minecraft.network.HashedStack;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.WorldLoader;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.tags.TagLoader;
import com.google.common.hash.HashCode;
import net.minecraft.util.HashOps;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.core.Holder;
import net.minecraft.world.level.WorldDataConfiguration;

public class Fixtures {
  static RegistryAccess.Frozen access() throws Exception {
    PackRepository repository = ServerPacksSource.createVanillaTrustedRepository();
    Pair<WorldDataConfiguration, CloseableResourceManager> packs =
        new WorldLoader.PackConfig(repository, WorldDataConfiguration.DEFAULT, false, true).createResourceManager();
    CloseableResourceManager resources = packs.getSecond();
    LayeredRegistryAccess<RegistryLayer> initial = RegistryLayer.createRegistryAccess();
    List<Registry.PendingTags<?>> staticTags = TagLoader.loadTagsForExistingRegistries(resources, initial.getLayer(RegistryLayer.STATIC));
    RegistryAccess.Frozen context = initial.getAccessForLoading(RegistryLayer.WORLD);
    List<HolderLookup.RegistryLookup<?>> contextRegistries = TagLoader.buildUpdatedLookups(context, staticTags);
    RegistryAccess.Frozen world = RegistryDataLoader.load(resources, contextRegistries, RegistryDataLoader.WORLD_REGISTRIES, Runnable::run).join();
    staticTags.forEach(Registry.PendingTags::apply);
    initial.replaceFrom(RegistryLayer.WORLD, world);
    RegistryAccess.Frozen access = initial.replaceFrom(RegistryLayer.WORLD, world).compositeAccess();
    BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(access).forEach(DataComponentInitializers.PendingComponents::apply);
    return access;
  }

  static final Map<String, String> SAMPLES = new LinkedHashMap<>();
  static void s(String name, String snbt) { SAMPLES.put("minecraft:" + name, snbt); }

  static {
    s("custom_data", "{foo:\"bar\",n:1}");
    s("max_stack_size", "16");
    s("max_damage", "100");
    s("damage", "7");
    s("unbreakable", "{}");
    s("use_effects", "{can_sprint:1b,interact_vibrations:0b,speed_multiplier:0.3f}");
    s("custom_name", "{text:\"Hello\"}");
    s("minimum_attack_charge", "0.5f");
    s("damage_type", "\"minecraft:in_fire\"");
    s("item_name", "{translate:\"item.minecraft.stone\"}");
    s("item_model", "\"minecraft:dirt\"");
    s("lore", "[{text:\"line1\"},{text:\"line2\"}]");
    s("rarity", "\"rare\"");
    s("enchantments", "{\"minecraft:sharpness\":2}");
    s("can_place_on", "{blocks:\"minecraft:stone\"}");
    s("can_break", "{blocks:[\"minecraft:stone\",\"minecraft:dirt\"]}");
    s("attribute_modifiers", "[{type:\"minecraft:attack_damage\",id:\"minecraft:test\",amount:2.5d,operation:\"add_value\",slot:\"mainhand\",display:{type:\"default\"}}]");
    s("custom_model_data", "{floats:[1.0f],flags:[1b],strings:[\"a\"],colors:[255]}");
    s("tooltip_display", "{split_lines:1b,hide_tooltip:0b,hidden_components:[\"minecraft:damage\"]}");
    s("repair_cost", "3");
    s("creative_slot_lock", "{}");
    s("enchantment_glint_override", "1b");
    s("intangible_projectile", "{}");
    s("food", "{nutrition:4,saturation:0.3f,can_always_eat:1b}");
    s("consumable", "{consume_seconds:1.5f,animation:\"drink\",sound:\"minecraft:entity.generic.drink\",has_consume_particles:1b,on_consume_effects:[{type:\"minecraft:clear_all_effects\"}]}");
    s("use_remainder", "{id:\"minecraft:bowl\",count:1}");
    s("use_cooldown", "{seconds:1.5f,cooldown_group:\"minecraft:test\"}");
    s("damage_resistant", "{types:[\"minecraft:in_fire\"]}");
    s("tool", "{rules:[{blocks:\"#minecraft:mineable/pickaxe\",speed:8.0f,correct_for_drops:1b}],default_mining_speed:1.0f,damage_per_block:1,can_destroy_blocks_in_creative:1b}");
    s("weapon", "{item_damage_per_attack:2,disable_blocking_for_seconds:0.5f}");
    s("attack_range", "{min_reach:0.5f,max_reach:3.5f,min_creative_reach:1.0f,max_creative_reach:5.0f,hitbox_margin:0.3f,mob_factor:1.0f}");
    s("enchantable", "{value:15}");
    s("equippable", "{slot:\"head\",equip_sound:\"minecraft:item.armor.equip_iron\",asset_id:\"minecraft:iron\",camera_overlay:\"minecraft:iron\",allowed_entities:[\"minecraft:player\"],dispensable:1b,swappable:1b,damage_on_hurt:1b,equip_on_interact:0b,can_be_sheared:0b,shearing_sound:\"minecraft:item.shears.snip\"}");
    s("repairable", "{items:[\"minecraft:iron_ingot\"]}");
    s("glider", "{}");
    s("tooltip_style", "\"minecraft:default\"");
    s("death_protection", "{death_effects:[{type:\"minecraft:teleport_randomly\",diameter:16.0f,directional_particles:1b}]}");
    s("blocks_attacks", "{block_delay_seconds:0.0f,disable_cooldown_scale:1.0f,damage_reductions:[{horizontal_blocking_angle:90.0f,type:[\"minecraft:in_fire\"],base:1.0f,factor:0.5f}],item_damage:{threshold:1.0f,base:0.0f,factor:1.0f},bypassed_by:[\"minecraft:in_fire\"],block_sound:\"minecraft:item.shield.block\",disabled_sound:\"minecraft:item.shield.break\"}");
    s("piercing_weapon", "{deals_knockback:1b,dismounts:1b,sound:\"minecraft:item.trident.hit\",hit_sound:\"minecraft:item.trident.throw\"}");
    s("kinetic_weapon", "{contact_cooldown_ticks:5,delay_ticks:1,dismount_conditions:{max_duration_ticks:10,min_speed:0.1f,min_relative_speed:0.2f},knockback_conditions:{max_duration_ticks:10,min_speed:0.0f,min_relative_speed:0.0f},damage_conditions:{max_duration_ticks:10,min_speed:0.0f,min_relative_speed:0.0f},forward_movement:0.5f,damage_multiplier:1.5f,sound:\"minecraft:item.mace.smash_air\",hit_sound:\"minecraft:item.mace.smash_ground\"}");
    s("attack_animation", "{type:\"stab\",duration:5}");
    s("interact_animation", "{type:\"whack\",duration:7}");
    s("additional_trade_cost", "5");
    s("block_transformer", "\"minecraft:axe\"");
    s("villager_food", "{nutrition:3}");
    s("dispense_behavior", "\"minecraft:armor_stand\"");
    s("stored_enchantments", "{\"minecraft:sharpness\":1}");
    s("dye", "\"red\"");
    s("dyed_color", "16711680");
    s("map_id", "12");
    s("map_decorations", "{first:{type:\"minecraft:player\",x:1.0d,z:2.0d,rotation:0.0f}}");
    s("map_post_processing", "\"scale\"");
    s("charged_projectiles", "[{id:\"minecraft:arrow\",count:5}]");
    s("bundle_contents", "[{id:\"minecraft:diamond\",count:2}]");
    s("potion_contents", "{potion:\"minecraft:healing\",custom_color:12345,custom_effects:[{id:\"minecraft:speed\",amplifier:1,duration:100,ambient:1b,show_particles:1b,show_icon:1b,hidden_effect:{amplifier:2,duration:50,ambient:0b,show_particles:1b,show_icon:0b}}],custom_name:\"Fancy\"}");
    s("potion_duration_scale", "1.5f");
    s("suspicious_stew_effects", "[{id:\"minecraft:night_vision\",duration:200}]");
    s("writable_book_content", "{pages:[{raw:\"Hello\",filtered:\"Hi\"}]}");
    s("written_book_content", "{title:{raw:\"Title\",filtered:\"T\"},author:\"Author\",generation:1,pages:[{raw:{text:\"Page one\"},filtered:{text:\"Filtered\"}}],resolved:1b}");
    s("trim", "{material:\"minecraft:iron\",pattern:\"minecraft:coast\"}");
    s("debug_stick_state", "{\"minecraft:oak_stairs\":\"half\"}");
    s("entity_data", "{id:\"minecraft:pig\",CustomName:\"Piggy\"}");
    s("bucket_entity_data", "{NoAI:1b}");
    s("block_entity_data", "{id:\"minecraft:chest\",Lock:\"key\"}");
    s("instrument", "\"minecraft:admire_goat_horn\"");
    s("provides_trim_material", "\"minecraft:iron\"");
    s("ominous_bottle_amplifier", "2");
    s("jukebox_playable", "\"minecraft:cat\"");
    s("provides_banner_patterns", "[\"minecraft:base\"]");
    s("recipes", "[\"minecraft:stick\"]");
    s("lodestone_tracker", "{target:{dimension:\"minecraft:overworld\",pos:[I;1,2,3]},tracked:1b}");
    s("firework_explosion", "{shape:\"star\",colors:[1,2],fade_colors:[3],has_trail:1b,has_twinkle:1b}");
    s("fireworks", "{flight_duration:2,explosions:[{shape:\"star\",colors:[1],fade_colors:[2],has_trail:1b,has_twinkle:1b}]}");
    s("profile", "{name:\"Alex\",id:[I;1,2,3,4],properties:[{name:\"textures\",value:\"abc\",signature:\"sig\"}],texture:\"minecraft:stone\",cape:\"minecraft:dirt\",elytra:\"minecraft:iron_block\",model:\"slim\"}");
    s("note_block_sound", "\"minecraft:block.note_block.harp\"");
    s("banner_patterns", "[{pattern:\"minecraft:creeper\",color:\"red\"}]");
    s("base_color", "\"light_blue\"");
    s("pot_decorations", "{back:{id:\"minecraft:brick\"},front:{id:\"minecraft:brick\"}}");
    s("container", "[{slot:0,item:{id:\"minecraft:diamond\",count:3}}]");
    s("block_state", "{foo:\"bar\"}");
    s("bees", "[{entity_data:{id:\"minecraft:bee\"},ticks_in_hive:5,min_ticks_in_hive:10}]");
    s("sulfur_cube_content", "{id:\"minecraft:iron_block\"}");
    s("lock", "{items:\"minecraft:emerald\"}");
    s("container_loot", "{loot_table:\"minecraft:chests/simple_dungeon\",seed:42L}");
    s("break_sound", "\"minecraft:block.stone.break\"");
    s("compostable", "{layers:\"minecraft:compostable/medium\"}");
    s("cooking_fuel", "{burn_time:\"minecraft:cooking/time_coal\",speed_multiplier:\"minecraft:cooking/speed_default\"}");
    s("brewing_fuel", "{uses:\"minecraft:brewing/uses_default\",speed_multiplier:\"minecraft:brewing/speed_default\"}");
    s("mob_visibility", "{targeting_entity_types:\"minecraft:zombie\",visibility:0.5f}");
    s("villager/variant", "\"minecraft:plains\"");
    s("wolf/variant", "\"minecraft:pale\"");
    s("wolf/sound_variant", "\"minecraft:classic\"");
    s("wolf/collar", "\"red\"");
    s("fox/variant", "\"red\"");
    s("salmon/size", "\"large\"");
    s("parrot/variant", "\"red_blue\"");
    s("tropical_fish/pattern", "\"stripey\"");
    s("tropical_fish/base_color", "\"yellow\"");
    s("tropical_fish/pattern_color", "\"blue\"");
    s("mooshroom/variant", "\"brown\"");
    s("rabbit/variant", "\"gold\"");
    s("pig/variant", "\"minecraft:warm\"");
    s("pig/sound_variant", "\"minecraft:big\"");
    s("cow/variant", "\"minecraft:warm\"");
    s("cow/sound_variant", "\"minecraft:classic\"");
    s("chicken/variant", "\"minecraft:warm\"");
    s("chicken/sound_variant", "\"minecraft:classic\"");
    s("zombie_nautilus/variant", "\"minecraft:warm\"");
    s("frog/variant", "\"minecraft:warm\"");
    s("horse/variant", "\"white\"");
    s("painting/variant", "\"minecraft:alban\"");
    s("llama/variant", "\"creamy\"");
    s("axolotl/variant", "\"lucy\"");
    s("cat/variant", "\"minecraft:all_black\"");
    s("cat/sound_variant", "\"minecraft:classic\"");
    s("cat/collar", "\"red\"");
    s("sheep/color", "\"white\"");
    s("shulker/color", "\"purple\"");
    s("provides_pottery_pattern", "\"minecraft:angler\"");
    s("sign_text_front", "{messages:[\"a\",\"b\",\"c\",\"d\"],filtered_messages:[\"e\",\"f\",\"g\",\"h\"],color:\"black\",has_glowing_text:1b}");
    s("sign_text_back", "{messages:[\"w\",\"x\",\"y\",\"z\"],color:\"red\",has_glowing_text:0b}");
    s("waxed", "{}");
    s("cushion/color", "\"cyan\"");
  }

  static HashedPatchMap.HashGenerator generator(DynamicOps<HashCode> ops) {
    return comp -> {
      @SuppressWarnings("unchecked")
      TypedDataComponent<Object> typed = (TypedDataComponent<Object>) (TypedDataComponent<?>) comp;
      return typed.encodeValue(ops).getOrThrow().asInt();
    };
  }

  public static void main(String[] args) throws Exception {
    Path outPath = Path.of(args.length > 0 ? args[0] : "fixtures.tsv");
    SharedConstants.tryDetectVersion();
    Bootstrap.bootStrap();
    RegistryAccess.Frozen access = access();
    var ops = access.createSerializationContext(NbtOps.INSTANCE);
    DynamicOps<HashCode> hashOps = access.createSerializationContext(HashOps.CRC32C_INSTANCE);
    var parser = TagParser.create(NbtOps.INSTANCE);
    var lines = new StringBuilder();
    int ok = 0;
    for (Identifier id : BuiltInRegistries.DATA_COMPONENT_TYPE.keySet()) {
      String name = id.toString();
      DataComponentType<?> raw = BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(id);
      int numId = BuiltInRegistries.DATA_COMPONENT_TYPE.getId(raw);
      @SuppressWarnings("unchecked") DataComponentType<Object> type = (DataComponentType<Object>) raw;
      String snbt = SAMPLES.get(name);
      if (snbt == null) {
        lines.append("MISSING\t").append(numId).append('\t').append(name).append("\tno sample\n");
        continue;
      }
      try {
        Object value;
        if (type.codec() == null) {
          value = switch (name) {
            case "minecraft:creative_slot_lock" -> net.minecraft.util.Unit.INSTANCE;
            case "minecraft:additional_trade_cost" -> 5;
            case "minecraft:map_post_processing" -> net.minecraft.world.item.component.MapPostProcessing.SCALE;
            default -> throw new IllegalStateException("no codec for " + name);
          };
        } else {
          Tag tag = parser.parseFully(snbt);
          value = type.codec().parse(ops, tag).getOrThrow();
        }
        @SuppressWarnings("unchecked") TypedDataComponent<Object> typed = new TypedDataComponent<>(type, value);
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), access);
        type.streamCodec().encode(buf, value);
        String valueHex = ByteBufUtil.hexDump(buf);
        int hash;
        try {
          hash = typed.encodeValue(hashOps).getOrThrow().asInt();
        } catch (Throwable th) {
          hash = Integer.MIN_VALUE;
        }
        ItemStack stack = new ItemStack(Items.STONE, 1);
        stack.set(type, value);
        buf.clear();
        ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, stack);
        String stackHex = ByteBufUtil.hexDump(buf);
        buf.clear();
        ItemStack.OPTIONAL_UNTRUSTED_STREAM_CODEC.encode(buf, stack);
        String untrustedHex = ByteBufUtil.hexDump(buf);
        buf.clear();
        String hashedHex = "-";
        if (type.codec() != null) {
          HashedStack hs = HashedStack.create(stack, generator(hashOps));
          HashedStack.STREAM_CODEC.encode(buf, hs);
          hashedHex = ByteBufUtil.hexDump(buf);
        }
        int addedHash = Integer.MIN_VALUE;
        if (type.codec() != null) {
          HashedPatchMap hp = HashedPatchMap.create(stack.getComponentsPatch(), generator(hashOps));
          Integer v = hp.addedComponents().get(raw);
          addedHash = v == null ? Integer.MIN_VALUE : v;
        }
        lines.append("OK\t").append(numId).append('\t').append(name).append('\t')
            .append(valueHex).append('\t').append(hash).append('\t')
            .append(stackHex).append('\t').append(untrustedHex).append('\t').append(hashedHex)
            .append('\t').append(addedHash).append('\n');
        ok++;
      } catch (Throwable t) {
        String msg = t.getClass().getSimpleName() + ": " + String.valueOf(t.getMessage()).replace('\t',' ').replace('\n',' ');
        lines.append("ERR\t").append(numId).append('\t').append(name).append('\t').append(msg).append('\n');
      }
    }
    String[][] extras = {
      {"break_sound_inline", "minecraft:break_sound", "{sound_id:\"minecraft:test.sound\",range:8.0f}"},
      {"banner_patterns_inline", "minecraft:banner_patterns", "[{pattern:{asset_id:\"minecraft:test\",translation_key:\"test.key\"},color:\"red\"}]"},
      {"trim_inline", "minecraft:trim", "{material:{palette_id:\"minecraft:test\",description:{text:\"T\"}},pattern:{asset_id:\"minecraft:test\",description:{text:\"P\"},decal:1b}}"},
      {"instrument_inline", "minecraft:instrument", "{sound_event:{sound_id:\"minecraft:test.sound\",range:8.0f},use_duration:1.0f,range:16.0f,durability_damage:1,description:{text:\"Horn\"}}"},
      {"provides_trim_material_inline", "minecraft:provides_trim_material", "{palette_id:\"minecraft:test\",description:{text:\"I\"}}"},
      {"profile_part", "minecraft:profile", "{name:\"Alex\",properties:[{name:\"textures\",value:\"abc\"}]}"},
      {"can_place_multi", "minecraft:can_place_on", "[{blocks:\"minecraft:stone\"},{blocks:\"minecraft:dirt\"}]"}
    };
    for (String[] ex : extras) {
      String label = ex[0];
      String name = ex[1];
      String snbt = ex[2];
      try {
        Identifier cid = Identifier.parse(name);
        DataComponentType<?> raw = BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(cid);
        int numId = BuiltInRegistries.DATA_COMPONENT_TYPE.getId(raw);
        @SuppressWarnings("unchecked") DataComponentType<Object> type = (DataComponentType<Object>) raw;
        Object value = type.codec().parse(ops, parser.parseFully(snbt)).getOrThrow();
        @SuppressWarnings("unchecked") TypedDataComponent<Object> typed = new TypedDataComponent<>(type, value);
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), access);
        type.streamCodec().encode(buf, value);
        String valueHex = ByteBufUtil.hexDump(buf);
        int hash;
        try { hash = typed.encodeValue(hashOps).getOrThrow().asInt(); } catch (Throwable th) { hash = Integer.MIN_VALUE; }
        ItemStack stack = new ItemStack(Items.STONE, 1);
        stack.set(type, value);
        buf.clear(); ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, stack); String stackHex = ByteBufUtil.hexDump(buf);
        buf.clear(); ItemStack.OPTIONAL_UNTRUSTED_STREAM_CODEC.encode(buf, stack); String untrustedHex = ByteBufUtil.hexDump(buf);
        String hashedHex = "-";
        int addedHash = Integer.MIN_VALUE;
        if (hash != Integer.MIN_VALUE) {
          buf.clear(); HashedStack.STREAM_CODEC.encode(buf, HashedStack.create(stack, generator(hashOps))); hashedHex = ByteBufUtil.hexDump(buf);
          HashedPatchMap hp = HashedPatchMap.create(stack.getComponentsPatch(), generator(hashOps));
          Integer v = hp.addedComponents().get(raw);
          if (v != null) addedHash = v;
        }
        lines.append("EXTRA\t").append(label).append('\t').append(numId).append('\t').append(name).append('\t')
            .append(valueHex).append('\t').append(hash).append('\t').append(stackHex).append('\t')
            .append(untrustedHex).append('\t').append(hashedHex).append('\t').append(addedHash).append('\n');
      } catch (Throwable t) {
        lines.append("EXTRAERR\t").append(label).append('\t').append(t.getClass().getSimpleName() + ": " + String.valueOf(t.getMessage()).replace('\t',' ').replace('\n',' ')).append('\n');
      }
    }
    // Inline direct painting variant (wire-only holder form; persistent codec is registry-fixed).
    try {
      var pv = new net.minecraft.world.entity.decoration.painting.PaintingVariant(1, 1, Identifier.parse("minecraft:test"), java.util.Optional.of(net.minecraft.network.chat.Component.literal("T")), java.util.Optional.of(net.minecraft.network.chat.Component.literal("A")));
      Holder<net.minecraft.world.entity.decoration.painting.PaintingVariant> holder = Holder.direct(pv);
      @SuppressWarnings("unchecked") DataComponentType<Object> type = (DataComponentType<Object>) (DataComponentType<?>) DataComponents.PAINTING_VARIANT;
      @SuppressWarnings("unchecked") Object value = (Object) holder;
      RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), access);
      type.streamCodec().encode(buf, value);
      String valueHex = ByteBufUtil.hexDump(buf);
      ItemStack stack = new ItemStack(Items.STONE, 1);
      stack.set(type, value);
      buf.clear(); ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, stack); String stackHex = ByteBufUtil.hexDump(buf);
      buf.clear(); ItemStack.OPTIONAL_UNTRUSTED_STREAM_CODEC.encode(buf, stack); String untrustedHex = ByteBufUtil.hexDump(buf);
      lines.append("EXTRA\tpainting_variant_inline\t110\tminecraft:painting/variant\t").append(valueHex)
          .append("\t").append(Integer.MIN_VALUE).append('\t').append(stackHex).append('\t').append(untrustedHex).append("\t-\t").append(Integer.MIN_VALUE).append('\n');
    } catch (Throwable t) {
      lines.append("EXTRAERR\tpainting_variant_inline\t").append(t.getClass().getSimpleName() + ": " + String.valueOf(t.getMessage()).replace('\n',' ')).append('\n');
    }
    // Inline direct jukebox song holder (wire-only holder form; persistent codec is registry-fixed).
    try {
      var sound = net.minecraft.sounds.SoundEvent.createFixedRangeEvent(Identifier.parse("minecraft:test.song"), 16.0f);
      var song = new net.minecraft.world.item.JukeboxSong(Holder.direct(sound), net.minecraft.network.chat.Component.literal("Song"), 1.0f, 5);
      var jp = new net.minecraft.world.item.JukeboxPlayable(Holder.direct(song));
      RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), access);
      DataComponents.JUKEBOX_PLAYABLE.streamCodec().encode(buf, jp);
      String valueHex = ByteBufUtil.hexDump(buf);
      ItemStack stack = new ItemStack(Items.STONE, 1);
      stack.set(DataComponents.JUKEBOX_PLAYABLE, jp);
      buf.clear(); ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, stack); String stackHex = ByteBufUtil.hexDump(buf);
      buf.clear(); ItemStack.OPTIONAL_UNTRUSTED_STREAM_CODEC.encode(buf, stack); String untrustedHex = ByteBufUtil.hexDump(buf);
      lines.append("EXTRA\tjukebox_playable_inline\t67\tminecraft:jukebox_playable\t").append(valueHex)
          .append("\t").append(Integer.MIN_VALUE).append('\t').append(stackHex).append('\t').append(untrustedHex).append("\t-\t").append(Integer.MIN_VALUE).append('\n');
    } catch (Throwable t) {
      lines.append("EXTRAERR\tjukebox_playable_inline\t").append(t.getClass().getSimpleName() + ": " + String.valueOf(t.getMessage()).replace('\n',' ')).append('\n');
    }
    // Trade item cost (ItemCost.STREAM_CODEC).
    {
      ItemCost cost = new ItemCost(Items.STICK, 2).withComponents(b -> b.expect(DataComponents.DAMAGE, 5));
      RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), access);
      ItemCost.STREAM_CODEC.encode(buf, cost);
      lines.append("COST\t").append(ByteBufUtil.hexDump(buf)).append('\n');
    }
    // Plain stack fixtures.
    for (int count : new int[]{0, 1, 64}) {
      RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), access);
      ItemStack st = count == 0 ? ItemStack.EMPTY : new ItemStack(Items.STONE, count);
      ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, st);
      String hex = ByteBufUtil.hexDump(buf);
      buf.clear();
      ItemStack.OPTIONAL_UNTRUSTED_STREAM_CODEC.encode(buf, st);
      String uhex = ByteBufUtil.hexDump(buf);
      lines.append("STACK\t").append(count).append("\t").append(hex).append('\t').append(uhex).append('\n');
    }
    // Multi-component stack with a removal and length-prefixed untrusted encoding.
    {
      DataComponentType<Object> damage = (DataComponentType<Object>)(DataComponentType<?>) BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(Identifier.parse("minecraft:damage"));
      DataComponentType<Object> name = (DataComponentType<Object>)(DataComponentType<?>) BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(Identifier.parse("minecraft:custom_name"));
      Object damageVal = damage.codec().parse(ops, parser.parseFully("7")).getOrThrow();
      Object nameVal = name.codec().parse(ops, parser.parseFully("{text:\"Sword\"}")).getOrThrow();
      ItemStack st = new ItemStack(Items.DIAMOND_SWORD, 1);
      st.set(damage, damageVal);
      st.set(name, nameVal);
      st.remove((DataComponentType<?>) BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(Identifier.parse("minecraft:repair_cost")));
      RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), access);
      ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, st);
      String hex = ByteBufUtil.hexDump(buf);
      buf.clear();
      ItemStack.OPTIONAL_UNTRUSTED_STREAM_CODEC.encode(buf, st);
      String uhex = ByteBufUtil.hexDump(buf);
      buf.clear();
      HashedStack hs = HashedStack.create(st, generator(hashOps));
      HashedStack.STREAM_CODEC.encode(buf, hs);
      lines.append("MULTI\t").append(hex).append('\t').append(uhex).append('\t').append(ByteBufUtil.hexDump(buf)).append('\n');
    }
    String[] regNames = {
      "sound_event", "mob_effect", "potion", "block", "entity_type", "item", "block_entity_type",
      "attribute", "villager_type", "consume_effect_type", "data_component_type", "damage_type",
      "block_transformer", "wolf_variant", "wolf_sound_variant", "pig_variant", "pig_sound_variant",
      "cow_variant", "cow_sound_variant", "chicken_variant", "chicken_sound_variant",
      "zombie_nautilus_variant", "frog_variant", "cat_variant", "cat_sound_variant",
      "painting_variant", "trim_material", "trim_pattern", "instrument", "jukebox_song",
      "banner_pattern", "enchantment", "decorated_pot_pattern", "map_decoration_type"
    };
    for (String regName : regNames) {
      try {
        var reg = access.lookupOrThrow(net.minecraft.resources.ResourceKey.createRegistryKey(Identifier.parse("minecraft:" + regName)));
        java.util.TreeMap<Integer, String> byId = new java.util.TreeMap<>();
        for (Identifier key : reg.keySet()) {
          @SuppressWarnings("unchecked") Object val = reg.getValue(key);
          int rid = reg.getId(val);
          byId.put(rid, key.toString());
        }
        StringBuilder sb = new StringBuilder();
        sb.append("REG\t").append(regName).append('\t').append(byId.size()).append('\t');
        boolean first = true;
        for (String nm : byId.values()) {
          if (!first) sb.append(',');
          first = false;
          sb.append(nm);
        }
        sb.append('\n');
        lines.append(sb);
        java.util.TreeSet<String> tags = new java.util.TreeSet<>();
        for (var tag : reg.getTags().toList()) { tags.add(tag.key().location().toString()); }
        StringBuilder tb = new StringBuilder();
        tb.append("TAGS\t").append(regName).append('\t').append(tags.size()).append('\t');
        boolean tf = true;
        for (String tn : tags) { if (!tf) tb.append(','); tf = false; tb.append(tn); }
        tb.append('\n');
        lines.append(tb);
      } catch (Throwable th) {
        lines.append("REGERR\t").append(regName).append('\t').append(th.getClass().getSimpleName()).append('\n');
      }
    }
    lines.append("TOTAL\t").append(ok).append('\n');
    Files.writeString(outPath, lines.toString(), StandardCharsets.UTF_8);
  }
}
