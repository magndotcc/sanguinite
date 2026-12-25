// Worlds full of what older versions knew, and whether our server's upgrade loses any of it (old_content.sh).
//   make WORLDS WORLD...  writes worlds as those versions saved them: every block state, item, block entity and entity its schema has,
//                        books, maps, banners, shulker boxes, a player, scores, statistics, advancements. The content is written by hand
//                        in the form of 1.12.2, 1.20.1 or 1.21.4; vanilla's own fixers lift it to a version in between.
//   compare WORLDS NEW WORLD...  what vanilla's fixers make of OLD, next to NEW, the same world after our server had it. Both sides are loaded and
//                        written by vanilla's classes first, so that only what a player would miss counts.
// Old names and numbers are read from vanilla's tables while this runs. No server is started: the level is mctile's TickLevel.
import com.google.gson.*;
import com.mojang.datafixers.DataFixUtils;
import com.mojang.serialization.*;
import java.io.*;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.util.datafix.*;
import net.minecraft.util.datafix.fixes.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.storage.*;
import net.minecraft.world.level.storage.*;

final class OldContent {
    static int NOW;
    static final String NAME = "Anna";
    static final UUID ANNA = UUID.nameUUIDFromBytes(("OfflinePlayer:" + NAME).getBytes(StandardCharsets.UTF_8));

    static CompoundTag n(String s) { try { return TagParser.parseCompoundFully(s); } catch (Exception e) { throw new IllegalStateException(s, e); } }
    static ListTag list(Collection<? extends Tag> all) { ListTag l = new ListTag(); l.addAll(all); return l; }
    @SuppressWarnings("unchecked") static <T> T table(Class<?> c, String name) throws Exception { Field f = c.getDeclaredField(name); f.setAccessible(true); return (T) f.get(null); }
    static Set<String> kinds(com.mojang.datafixers.DSL.TypeReference of, int version) {
        Set<String> out = new TreeSet<>();
        for (Object o : DataFixers.getDataFixer().getSchema(DataFixUtils.makeKey(version)).findChoiceType(of).types().keySet()) out.add(o.toString());
        return out;
    }
    static int seed = 1;
    static UUID uuid() { return new UUID(0x1111_2222_3333_4000L | 0, 0x8000_0000_0000_0000L | seed++); }

    // ---- the content of 1.12.2 ----
    static List<CompoundTag> oldItems() throws Exception {
        List<CompoundTag> out = new ArrayList<>();
        Set<String> done = new TreeSet<>();
        Map<Integer, String> names = table(ItemIdFix.class, "ITEM_NAMES");
        for (String name : new TreeSet<>(names.values())) if (!name.equals("minecraft:air") && done.add(name + ".0")) out.add(n("{id:\"" + name + "\",Count:1b,Damage:0s}"));
        Map<String, String> flat = table(ItemStackTheFlatteningFix.class, "MAP");
        for (String key : new TreeSet<>(flat.keySet())) { int dot = key.lastIndexOf('.'); if (!key.startsWith("minecraft:air") && done.add(key)) out.add(n("{id:\"" + key.substring(0, dot) + "\",Count:3b,Damage:" + key.substring(dot + 1) + "s}")); }
        for (String tool : List.of("bow", "diamond_sword", "iron_pickaxe", "shears", "elytra", "fishing_rod", "shield", "golden_boots", "carrot_on_a_stick", "flint_and_steel")) out.add(n("{id:\"minecraft:" + tool + "\",Count:1b,Damage:7s}"));
        for (int e = 0; e < 72; e++) for (int form = 0; form < 2; form++) if (e < 11 || e >= 16 && e < 23 || e >= 32 && e < 36 || e >= 48 && e < 52 || e == 61 || e == 62 || e == 70 || e == 71)
            out.add(n(form == 0 ? "{id:\"minecraft:enchanted_book\",Count:1b,Damage:0s,tag:{StoredEnchantments:[{id:" + e + "s,lvl:" + (1 + e % 3) + "s}]}}" : "{id:\"minecraft:diamond_axe\",Count:1b,Damage:30s,tag:{RepairCost:3,ench:[{id:" + e + "s,lvl:2s},{id:34s,lvl:3s}]}}"));
        for (Object p : net.minecraft.core.registries.BuiltInRegistries.POTION.keySet()) for (String kind : List.of("potion", "splash_potion", "lingering_potion", "tipped_arrow")) out.add(n("{id:\"minecraft:" + kind + "\",Count:1b,Damage:0s,tag:{Potion:\"" + p + "\"}}"));
        for (String mob : kinds(References.ENTITY, 1343)) out.add(n("{id:\"minecraft:spawn_egg\",Count:2b,Damage:0s,tag:{EntityTag:{id:\"" + mob + "\"}}}"));
        for (String s : SPECIAL.strip().split("\n")) if (!s.isBlank()) out.add(n(s.strip()));
        return out;
    }
    static final String SPECIAL = """
        {id:"minecraft:written_book",Count:1b,Damage:0s,tag:{title:"My Life",author:"Anna",generation:1,resolved:1b,pages:['{"text":"Page one","color":"red","bold":true}','{"text":"","extra":[{"text":"click","clickEvent":{"action":"open_url","value":"https://example.com"},"hoverEvent":{"action":"show_text","value":"tip"}}]}','"plain"','{"translate":"item.apple.name"}']}}
        {id:"minecraft:written_book",Count:1b,Damage:0s,tag:{title:"No generation",author:"Bert",pages:['{"text":"x"}']}}
        {id:"minecraft:writable_book",Count:1b,Damage:0s,tag:{pages:["first page","second\\npage","{\\"text\\":\\"not json\\"}",""]}}
        {id:"minecraft:diamond_sword",Count:1b,Damage:100s,tag:{ench:[{id:16s,lvl:5s},{id:19s,lvl:2s},{id:20s,lvl:2s}],display:{Name:"Old Friend",Lore:["line one","§aline two"]},Unbreakable:1b,HideFlags:7,CanDestroy:["minecraft:stone","minecraft:log"],AttributeModifiers:[{AttributeName:"generic.attackDamage",Name:"x",Amount:9.5d,Operation:0,UUIDMost:5L,UUIDLeast:6L,Slot:"mainhand"},{AttributeName:"generic.movementSpeed",Name:"y",Amount:0.2d,Operation:2,UUIDMost:7L,UUIDLeast:8L}]}}
        {id:"minecraft:stone",Count:64b,Damage:3s,tag:{CanPlaceOn:["minecraft:grass","minecraft:wool"],display:{LocName:"tile.bed.name"}}}
        {id:"minecraft:leather_chestplate",Count:1b,Damage:2s,tag:{display:{color:3949738,Name:"Dyed"}}}
        {id:"minecraft:banner",Count:4b,Damage:1s,tag:{BlockEntityTag:{Patterns:[{Pattern:"cs",Color:4},{Pattern:"mc",Color:15},{Pattern:"flo",Color:0}]},display:{Name:"§6Flag"}}}
        {id:"minecraft:shield",Count:1b,Damage:9s,tag:{BlockEntityTag:{Base:1,Patterns:[{Pattern:"bo",Color:3}]}}}
        {id:"minecraft:shield",Count:1b,Damage:0s,tag:{BlockEntityTag:{Base:0}}}
        {id:"minecraft:red_shulker_box",Count:1b,Damage:0s,tag:{BlockEntityTag:{id:"minecraft:shulker_box",Items:[{Slot:0b,id:"minecraft:dye",Count:9b,Damage:4s},{Slot:26b,id:"minecraft:written_book",Count:1b,Damage:0s,tag:{title:"In a box",author:"A",pages:['{"text":"deep"}']}},{Slot:5b,id:"minecraft:banner",Count:1b,Damage:14s,tag:{BlockEntityTag:{Patterns:[{Pattern:"cre",Color:1}]}}}]},display:{Name:"Box"}}}
        {id:"minecraft:chest",Count:1b,Damage:0s,tag:{BlockEntityTag:{Items:[{Slot:3b,id:"minecraft:spawn_egg",Count:1b,Damage:0s,tag:{EntityTag:{id:"minecraft:cow",Age:-9}}}],Lock:"key"},display:{Lore:["(+NBT)"]}}}
        {id:"minecraft:chest",Count:1b,Damage:0s,tag:{BlockEntityTag:{LootTable:"minecraft:chests/simple_dungeon",LootTableSeed:77L}}}
        {id:"minecraft:mob_spawner",Count:1b,Damage:0s,tag:{BlockEntityTag:{SpawnData:{id:"minecraft:blaze"},Delay:20s,SpawnPotentials:[{Entity:{id:"minecraft:blaze"},Weight:2}]}}}
        {id:"minecraft:sign",Count:1b,Damage:0s,tag:{BlockEntityTag:{Text1:'{"text":"one"}',Text2:'{"text":"two","color":"blue"}',Text3:'""',Text4:'""'}}}
        {id:"minecraft:skull",Count:1b,Damage:3s,tag:{SkullOwner:{Id:"069a79f4-44e9-4726-a5be-fca90e38aaf5",Name:"Somebody",Properties:{textures:[{Value:"e30="}]}}}}
        {id:"minecraft:skull",Count:1b,Damage:3s,tag:{SkullOwner:"Somebody"}}
        {id:"minecraft:fireworks",Count:1b,Damage:0s,tag:{Fireworks:{Flight:2b,Explosions:[{Type:4b,Colors:[I;11743532,2437522],FadeColors:[I;15790320],Trail:1b,Flicker:1b},{Type:0b,Colors:[I;1973019]}]}}}
        {id:"minecraft:firework_charge",Count:1b,Damage:0s,tag:{Explosion:{Type:1b,Colors:[I;14188952],FadeColors:[I;4408131]}}}
        {id:"minecraft:filled_map",Count:1b,Damage:0s,tag:{Decorations:[{id:"+",type:26b,x:100.0d,z:200.0d,rot:180.0d}],display:{MapColor:3830373,LocName:"filled_map.monument"}}}
        {id:"minecraft:filled_map",Count:2b,Damage:1s,tag:{display:{Name:"Home"}}}
        {id:"minecraft:potion",Count:1b,Damage:0s,tag:{CustomPotionEffects:[{Id:1b,Amplifier:2b,Duration:3600,Ambient:1b,ShowParticles:0b},{Id:21b,Amplifier:4b,Duration:99}],CustomPotionColor:255,Potion:"minecraft:awkward"}}
        {id:"minecraft:knowledge_book",Count:1b,Damage:0s,tag:{Recipes:["minecraft:stick","minecraft:red_bed"]}}
        {id:"minecraft:armor_stand",Count:1b,Damage:0s,tag:{EntityTag:{ShowArms:1b,Small:1b}}}
        {id:"minecraft:item_frame",Count:1b,Damage:0s,tag:{EntityTag:{Item:{id:"minecraft:dye",Count:1b,Damage:2s}}}}
        {id:"minecraft:spawn_egg",Count:1b,Damage:0s,tag:{EntityTag:{id:"minecraft:villager",Profession:3}}}
        {id:"minecraft:command_block",Count:1b,Damage:0s,tag:{BlockEntityTag:{Command:"say hi",auto:1b,CustomName:"@"}}}
        {id:"minecraft:stick",Count:1b,Damage:0s,tag:{myPlugin:{a:1,b:"two",c:[1,2,3],d:[L;1L]},display:{Name:"Custom"}}}
        {id:"minecraft:golden_apple",Count:5b,Damage:1s}
        {id:"minecraft:bow",Count:1b,Damage:3s,tag:{ench:[{id:51s,lvl:1s},{id:48s,lvl:300s}]}}
        {id:"minecraft:diamond_pickaxe",Count:1b,Damage:3s,tag:{ench:[]}}
        """;

    /** Fields by kind of entity as 1.12.2 had them; what is common to all is added. */
    static final String MOBS = """
        area_effect_cloud Age:1,Duration:600,Radius:3f,RadiusPerTick:-0.005f,WaitTime:10,Potion:"minecraft:long_swiftness",Particle:"spell",Effects:[{Id:1b,Amplifier:1b,Duration:50}]
        armor_stand ShowArms:1b,NoBasePlate:1b,DisabledSlots:3,Pose:{Head:[10f,0f,0f],LeftArm:[0f,20f,0f]},Marker:0b
        arrow pickup:1b,damage:3.5d,inTile:"minecraft:log",inData:2b,inGround:1b,life:5s,Potion:"minecraft:poison",xTile:1,yTile:70,zTile:1,shake:0b,crit:1b
        spectral_arrow pickup:1b,Duration:200,damage:2d,inTile:"minecraft:stone"
        boat Type:"dark_oak"
        cat CatType:2
        chest_minecart Items:[{Slot:4b,id:"minecraft:wool",Count:3b,Damage:14s},{Slot:5b,id:"minecraft:bed",Count:1b,Damage:11s}],CustomDisplayTile:1b,DisplayTile:"minecraft:log2",DisplayData:1,DisplayOffset:6
        chicken IsChickenJockey:0b,EggLayTime:4000
        commandblock_minecart Command:"say x",LastOutput:'{"text":"[12] x"}',TrackOutput:1b,SuccessCount:1
        cow Age:-500,InLove:0,Leash:{X:2,Y:70,Z:2}
        creeper powered:1b,ExplosionRadius:4b,Fuse:20s,ignited:0b
        donkey ChestedHorse:1b,Tame:1b,Temper:50,Items:[{Slot:2b,id:"minecraft:dye",Count:2b,Damage:3s}],SaddleItem:{id:"minecraft:saddle",Count:1b,Damage:0s},OwnerUUID:"%ANNA%"
        mule ChestedHorse:1b,Tame:1b,Items:[{Slot:3b,id:"minecraft:apple",Count:7b,Damage:0s}],SaddleItem:{id:"minecraft:saddle",Count:1b,Damage:0s}
        horse Variant:515,Tame:1b,ArmorItem:{id:"minecraft:diamond_horse_armor",Count:1b,Damage:0s},SaddleItem:{id:"minecraft:saddle",Count:1b,Damage:0s},OwnerUUID:"%ANNA%",EatingHaystack:0b
        skeleton_horse SkeletonTrap:0b,Tame:1b,SaddleItem:{id:"minecraft:saddle",Count:1b,Damage:0s}
        zombie_horse Tame:1b
        llama Variant:2,Strength:4,ChestedHorse:1b,Tame:1b,DecorItem:{id:"minecraft:carpet",Count:1b,Damage:5s},Items:[{Slot:2b,id:"minecraft:planks",Count:3b,Damage:4s}]
        enderman carried:35s,carriedData:4s
        ender_crystal ShowBottom:0b,BeamTarget:{X:1,Y:2,Z:3}
        ender_dragon DragonPhase:3
        evocation_illager SpellTicks:0
        falling_block Block:"minecraft:chest",Data:3b,Time:5,DropItem:1b,HurtEntities:0b,TileEntityData:{id:"minecraft:chest",Items:[{Slot:0b,id:"minecraft:wool",Count:1b,Damage:3s}]}
        fireworks_rocket Life:1,LifeTime:20,FireworksItem:{id:"minecraft:fireworks",Count:1b,Damage:0s,tag:{Fireworks:{Flight:1b}}}
        furnace_minecart Fuel:300s,PushX:1d,PushZ:0d
        guardian Elder:0b
        hopper_minecart Enabled:0b,TransferCooldown:3,Items:[{Slot:1b,id:"minecraft:sapling",Count:2b,Damage:5s}]
        item Age:-32768s,PickupDelay:32767s,Health:5s,Item:{id:"minecraft:stained_glass",Count:12b,Damage:9s},Owner:"Anna",Thrower:"Bert"
        item_frame TileX:%X%,TileY:%Y%,TileZ:%Z%,Facing:1b,ItemRotation:3b,ItemDropChance:0.5f,Item:{id:"minecraft:filled_map",Count:1b,Damage:1s}
        painting TileX:%X%,TileY:%Y%,TileZ:%Z%,Facing:2b,Motive:"SkullAndRoses"
        leash_knot TileX:%X%,TileY:%Y%,TileZ:%Z%
        magma_cube Size:2
        slime Size:3,wasOnGround:1b
        ocelot CatType:2,OwnerUUID:"%ANNA%",Sitting:1b
        parrot Variant:3,OwnerUUID:"%ANNA%",Sitting:1b
        pig Saddle:1b,Age:6000
        polar_bear Age:0
        potion Potion:{id:"minecraft:splash_potion",Count:1b,Damage:0s,tag:{Potion:"minecraft:strong_harming"}}
        rabbit RabbitType:99,MoreCarrotTicks:3
        sheep Color:6b,Sheared:0b
        shulker Color:5b,AttachFace:0b,Peek:0b,APX:%X%,APY:%Y%,APZ:%Z%
        snowman Pumpkin:0b
        spawner_minecart SpawnData:{id:"minecraft:zombie",HandItems:[{id:"minecraft:iron_sword",Count:1b,Damage:0s},{}]},Delay:50s,SpawnCount:4s,SpawnRange:4s,MinSpawnDelay:200s,MaxSpawnDelay:800s,MaxNearbyEntities:6s,RequiredPlayerRange:16s,SpawnPotentials:[{Entity:{id:"minecraft:zombie"},Weight:1},{Entity:{id:"minecraft:pig",Saddle:1b},Weight:3}]
        tnt Fuse:80s
        tnt_minecart TNTFuse:-1
        vex LifeTicks:900,BoundX:1,BoundY:70,BoundZ:1
        villager Profession:3,Career:2,CareerLevel:4,Riches:12,Willing:1b,Inventory:[{id:"minecraft:wheat_seeds",Count:3b,Damage:0s},{id:"minecraft:potato",Count:9b,Damage:0s}],Offers:{Recipes:[{buy:{id:"minecraft:coal",Count:16b,Damage:0s},sell:{id:"minecraft:emerald",Count:1b,Damage:0s},uses:3,maxUses:12,rewardExp:1b},{buy:{id:"minecraft:emerald",Count:7b,Damage:0s},buyB:{id:"minecraft:dye",Count:2b,Damage:4s},sell:{id:"minecraft:diamond_sword",Count:1b,Damage:0s,tag:{ench:[{id:16s,lvl:3s}]}},uses:0,maxUses:3,rewardExp:0b}]}
        vindication_illager Johnny:1b
        wither Invul:100
        wolf OwnerUUID:"%ANNA%",CollarColor:11b,Sitting:1b,Angry:0b
        xp_orb Age:5s,Health:5b,Value:37s
        zombie CanBreakDoors:1b,IsBaby:1b,DrownedConversionTime:-1
        zombie_pigman Anger:200s,HurtBy:"%ANNA%"
        zombie_villager Profession:4,ConversionTime:900,ConversionPlayer:"%ANNA%"
        illusion_illager SpellTicks:0
        """;
    static final String TILES = """
        banner 176:5 Base:1,CustomName:"Flag",Patterns:[{Pattern:"cs",Color:4},{Pattern:"gru",Color:15}]
        banner 177:3 Base:14,Patterns:[]
        beacon 138:0 Levels:2,Primary:1,Secondary:10,Lock:"k"
        bed 26:8 color:3
        bed 26:0 color:3
        brewing_stand 117:3 BrewTime:200s,Fuel:12b,Items:[{Slot:0b,id:"minecraft:potion",Count:1b,Damage:0s,tag:{Potion:"minecraft:awkward"}},{Slot:3b,id:"minecraft:nether_wart",Count:4b,Damage:0s},{Slot:4b,id:"minecraft:blaze_powder",Count:2b,Damage:0s}]
        chest 54:3 CustomName:"Loot",LootTable:"minecraft:chests/stronghold_library",LootTableSeed:5L
        chest 54:3 Lock:"secret",Items:[{Slot:9b,id:"minecraft:apple",Count:4b,Damage:0s}]
        chest 146:5 CustomName:"Trap",Items:[{Slot:9b,id:"minecraft:tnt",Count:4b,Damage:0s}]
        command_block 137:3 Command:"say hi",CustomName:"Bot",SuccessCount:2,LastOutput:'{"text":"[1] hi"}',TrackOutput:1b,powered:0b,auto:1b,conditionMet:1b,UpdateLastExecution:0b
        command_block 210:9 Command:"testfor @p",auto:0b
        comparator 150:5 OutputSignal:9
        daylight_detector 151:7
        dispenser 23:4 Items:[{Slot:8b,id:"minecraft:arrow",Count:33b,Damage:0s}]
        dropper 158:2 Items:[{Slot:1b,id:"minecraft:fish",Count:3b,Damage:2s}],CustomName:"Drop"
        enchanting_table 116:0 CustomName:"Table"
        end_gateway 209:0 Age:300L,ExactTeleport:1b,ExitPortal:{X:1,Y:70,Z:2}
        end_portal 119:0
        ender_chest 130:4
        flower_pot 140:0 Item:"minecraft:red_flower",Data:4
        flower_pot 140:0 Item:"minecraft:sapling",Data:3
        flower_pot 140:0 Item:"",Data:0
        furnace 62:3 BurnTime:300s,CookTime:50s,CookTimeTotal:200s,Items:[{Slot:0b,id:"minecraft:iron_ore",Count:5b,Damage:0s},{Slot:1b,id:"minecraft:coal",Count:3b,Damage:1s},{Slot:2b,id:"minecraft:iron_ingot",Count:2b,Damage:0s}],CustomName:"Oven"
        hopper 154:2 TransferCooldown:4,Items:[{Slot:0b,id:"minecraft:hopper",Count:1b,Damage:0s}]
        jukebox 84:1 Record:2258,RecordItem:{id:"minecraft:record_blocks",Count:1b,Damage:0s}
        mob_spawner 52:0 SpawnData:{id:"minecraft:cave_spider"},Delay:50s,SpawnCount:4s,SpawnRange:4s,MinSpawnDelay:200s,MaxSpawnDelay:800s,MaxNearbyEntities:6s,RequiredPlayerRange:16s,SpawnPotentials:[{Entity:{id:"minecraft:cave_spider"},Weight:1}]
        noteblock 25:0 note:12b,powered:1b
        piston 36:1 blockId:35,blockData:4,facing:1,progress:0.5f,extending:1b,source:0b
        shulker_box 233:1 Items:[{Slot:0b,id:"minecraft:shulker_shell",Count:2b,Damage:0s},{Slot:20b,id:"minecraft:written_book",Count:1b,Damage:0s,tag:{title:"t",author:"a",pages:['{"text":"p"}']}}],CustomName:"Purple"
        sign 63:8 Text1:'{"text":"Hello","color":"red"}',Text2:'{"text":"","extra":[{"text":"old"},{"text":" world","bold":true}]}',Text3:'"quoted"',Text4:'{"text":"run","clickEvent":{"action":"run_command","value":"/say x"}}'
        sign 68:4 Text1:'plain words',Text2:'null',Text3:'',Text4:'{"text":""}'
        skull 144:1 SkullType:3b,Rot:6b,Owner:{Id:"069a79f4-44e9-4726-a5be-fca90e38aaf5",Name:"Somebody",Properties:{textures:[{Value:"e30="}]}}
        skull 144:3 SkullType:1b,Rot:0b
        skull 144:1 SkullType:5b,Rot:9b
        structure_block 255:0 name:"house",author:"Anna",mode:"SAVE",posX:1,posY:1,posZ:1,sizeX:5,sizeY:6,sizeZ:7,rotation:"CLOCKWISE_90",mirror:"LEFT_RIGHT",ignoreEntities:0b,integrity:0.5f,seed:9L,showboundingbox:1b,showair:0b,powered:0b,metadata:""
        """;

    static final class Old {
        final int x, z;
        final byte[][] blocks = new byte[16][], data = new byte[16][];
        final ListTag entities = new ListTag(), tiles = new ListTag(), ticks = new ListTag();
        Old(int x, int z) { this.x = x; this.z = z; }
        void set(int bx, int by, int bz, int id, int meta) {
            int s = by >> 4, i = (by & 15) << 8 | bz << 4 | bx;
            if (blocks[s] == null) { blocks[s] = new byte[4096]; data[s] = new byte[2048]; }
            blocks[s][i] = (byte) id;
            data[s][i >> 1] = (byte) (i % 2 == 0 ? data[s][i >> 1] & 0xf0 | meta : data[s][i >> 1] & 15 | meta << 4);
        }
        void tile(int bx, int by, int bz, int id, int meta, CompoundTag t) { set(bx, by, bz, id, meta); t.putInt("x", x * 16 + bx); t.putInt("y", by); t.putInt("z", z * 16 + bz); tiles.add(t); }
        CompoundTag tag() {
            for (int i = 0; i < 256; i++) set(i & 15, 0, i >> 4, 7, 0);
            CompoundTag level = n("{xPos:" + x + ",zPos:" + z + ",LastUpdate:1L,InhabitedTime:777L,TerrainPopulated:1b,LightPopulated:1b,V:1b}");
            byte[] biomes = new byte[256]; Arrays.fill(biomes, (byte) (x == 0 ? 1 : x == 1 ? 2 : 4)); level.putByteArray("Biomes", biomes); level.putIntArray("HeightMap", new int[256]);
            ListTag sections = new ListTag();
            for (int s = 0; s < 16; s++) if (blocks[s] != null) { CompoundTag c = new CompoundTag(); c.putByte("Y", (byte) s); c.putByteArray("Blocks", blocks[s]); c.putByteArray("Data", data[s]); c.putByteArray("BlockLight", new byte[2048]); c.putByteArray("SkyLight", new byte[2048]); sections.add(c); }
            level.put("Sections", sections); level.put("Entities", entities); level.put("TileEntities", tiles); if (!ticks.isEmpty()) level.put("TileTicks", ticks);
            CompoundTag out = n("{DataVersion:1343}"); out.put("Level", level); return out;
        }
    }

    static CompoundTag mob(String id, String more, double x, double y, double z) {
        UUID u = uuid(); String key = id.replace("minecraft:", "");
        more = more.replace("%ANNA%", ANNA.toString()).replace("%X%", "" + (int) Math.floor(x)).replace("%Y%", "" + (int) y).replace("%Z%", "" + (int) Math.floor(z));
        CompoundTag t = n("{id:\"" + id + "\",Pos:[" + x + "d," + y + "d," + z + "d],Motion:[0d,0d,0d],Rotation:[90f,0f],UUIDMost:" + u.getMostSignificantBits() + "L,UUIDLeast:" + u.getLeastSignificantBits() + "L,FallDistance:0f,Fire:-1s,Air:300s,OnGround:1b,Dimension:0,Invulnerable:1b,PortalCooldown:0,NoGravity:1b,Tags:[\"kept\"],CustomName:\"The " + key + "\",CustomNameVisible:1b" + (more.isEmpty() ? "" : "," + more) + "}");
        if (!THINGS.contains(key)) t.merge(n("{Health:9f,HurtTime:0s,DeathTime:0s,AbsorptionAmount:2f,NoAI:1b,PersistenceRequired:1b,CanPickUpLoot:1b,LeftHanded:1b,ArmorItems:[{id:\"minecraft:leather_boots\",Count:1b,Damage:3s,tag:{display:{color:255}}},{},{},{id:\"minecraft:pumpkin\",Count:1b,Damage:0s}],HandItems:[{id:\"minecraft:stone_sword\",Count:1b,Damage:5s,tag:{ench:[{id:17s,lvl:2s}]}},{id:\"minecraft:banner\",Count:1b,Damage:3s}],ArmorDropChances:[1f,0.085f,0.085f,2f],HandDropChances:[0.5f,0.085f],ActiveEffects:[{Id:5b,Amplifier:1b,Duration:9999,Ambient:0b,ShowParticles:1b}],Attributes:[{Name:\"generic.maxHealth\",Base:44d},{Name:\"generic.movementSpeed\",Base:0.3d,Modifiers:[{Name:\"m\",Amount:0.1d,Operation:1,UUIDMost:3L,UUIDLeast:4L}]}]}"));
        return t;
    }
    static final Set<String> THINGS = Set.of("area_effect_cloud", "arrow", "boat", "chest_minecart", "commandblock_minecart", "dragon_fireball", "egg", "ender_crystal", "ender_pearl", "evocation_fangs", "eye_of_ender_signal", "falling_block", "fireball", "fireworks_rocket", "furnace_minecart", "hopper_minecart", "item", "item_frame", "leash_knot", "llama_spit", "minecart", "painting", "potion", "shulker_bullet", "small_fireball", "snowball", "spawner_minecart", "spectral_arrow", "tnt", "tnt_minecart", "tipped_arrow", "wither_skull", "xp_bottle", "xp_orb", "armor_stand");

    static List<CompoundTag> oldChunks() throws Exception {
        List<CompoundTag> out = new ArrayList<>();
        // Every number and its data, none beside another.
        Old a = new Old(0, 0);
        for (int i = 16; i < 4096; i++) { int k = i, id = i >> 4; a.set(k % 8 * 2, 16 + k / 64 * 2, k / 8 % 8 * 2, id, i & 15); }
        out.add(a.tag());
        // The same in a heap, so that each has neighbours.
        Random random = new Random(5); int k0; int[] heap = random.ints(400, 16, 4080).toArray(); Old h = new Old(0, 1);
        for (int y = 64; y < 96; y++) for (int i = 0; i < 256; i++) h.set(i & 15, y, i >> 4, heap[k0 = random.nextInt(400)] >> 4, heap[k0] & 15);
        for (int i = 0; i < 20; i++) h.ticks.add(n("{i:\"minecraft:" + List.of("unpowered_repeater", "flowing_water", "stone_button", "lit_redstone_lamp").get(i % 4) + "\",p:" + (i % 3 - 1) + ",t:" + i + ",x:" + i % 16 + ",y:70,z:" + (16 + i / 16) + "}"));
        out.add(h.tag());
        List<CompoundTag> items = oldItems(); int at = 0;
        for (int cx = 1; at < items.size(); cx++) {
            Old c = new Old(cx, 0);
            for (int k = 0; k < 16 && at < items.size(); k++) { ListTag in = new ListTag(); for (int s = 0; s < 27 && at < items.size(); s++) { CompoundTag i = items.get(at++).copy(); i.putByte("Slot", (byte) s); in.add(i); } CompoundTag t = n("{id:\"minecraft:chest\"}"); t.put("Items", in); c.tile(k % 4 * 3, 64, k / 4 * 3, 54, 2, t); }
            out.add(c.tag());
        }
        Old t = new Old(1, 1); int k = 0, lastX = 0, lastZ = 0;
        for (String line : TILES.strip().split("\n")) {
            String[] w = line.strip().split(" ", 3); String[] b = w[1].split(":");
            int x = k % 5 * 3, z = k / 5 % 5 * 3, y = 64 + k / 25 * 3; k++;
            t.set(x, y - 1, z, 1, 0); if (b[0].equals("177")) t.set(x, y, z - 1 < 0 ? z + 1 : z - 1, 1, 0); if (b[0].equals("68")) t.set(x + 1, y, z, 1, 0); if (b[0].equals("119")) t.set(x, y, z, 119, 0);
            if (w[0].equals("bed") && b[1].equals("0")) { x = lastX; z = 15 & lastZ - 1; t.set(x, y - 1, z, 1, 0); } lastX = x; lastZ = z;
            t.tile(x, y, z, Integer.parseInt(b[0]), Integer.parseInt(b[1]), n("{id:\"minecraft:" + w[0] + "\"" + (w.length > 2 ? "," + w[2] : "") + "}"));
        }
        out.add(t.tag());
        Map<String, String> more = new HashMap<>(); for (String l : MOBS.strip().split("\n")) { String[] w = l.strip().split(" ", 2); more.put(w[0], w[1]); }
        Old m = null; int c = 0;
        for (String id : kinds(References.ENTITY, 1343)) {
            if (m == null) m = new Old(2 + c / 25, 1);
            m.entities.add(mob(id, more.getOrDefault(id.replace("minecraft:", ""), ""), m.x * 16 + 1.5 + c % 5 * 3, 100, 17.5 + c / 5 % 5 * 3));
            if (++c % 25 == 0) { out.add(m.tag()); m = null; }
        }
        if (m == null) m = new Old(2 + c / 25, 1);
        // Riders, and the older way to say it.
        CompoundTag spider = mob("minecraft:spider", "", m.x * 16 + 8.5, 120, 24.5); spider.put("Passengers", list(List.of(mob("minecraft:skeleton", "", m.x * 16 + 8.5, 121, 24.5)))); m.entities.add(spider);
        CompoundTag cart = mob("minecraft:minecart", "", m.x * 16 + 12.5, 120, 24.5); cart.put("Passengers", list(List.of(mob("minecraft:villager", more.get("villager"), m.x * 16 + 12.5, 121, 24.5)))); m.entities.add(cart);
        out.add(m.tag());
        return out;
    }

    static CompoundTag oldPlayer() throws Exception {
        CompoundTag p = n("{DataVersion:1343,UUIDMost:" + ANNA.getMostSignificantBits() + "L,UUIDLeast:" + ANNA.getLeastSignificantBits() + "L,Pos:[8.5d,150d,8.5d],Motion:[0d,0d,0d],Rotation:[90f,10f],Dimension:0,Health:13f,HurtTime:0s,DeathTime:0s,Fire:-20s,Air:300s,OnGround:1b,FallDistance:0f,foodLevel:15,foodSaturationLevel:2f,foodExhaustionLevel:1f,foodTickTimer:0,XpLevel:12,XpTotal:200,XpP:0.5f,XpSeed:99,Score:400,playerGameType:1,SelectedItemSlot:2,SpawnX:9,SpawnY:64,SpawnZ:9,SpawnForced:1b,seenCredits:1b,abilities:{invulnerable:1b,flying:1b,mayfly:1b,instabuild:1b,mayBuild:1b,flySpeed:0.05f,walkSpeed:0.1f},recipeBook:{recipes:[\"minecraft:stick\",\"minecraft:wooden_pickaxe\",\"minecraft:red_bed\"],toBeDisplayed:[\"minecraft:stick\"],isFilteringCraftable:1b,isGuiOpen:1b},ActiveEffects:[{Id:16b,Amplifier:0b,Duration:99999,Ambient:0b,ShowParticles:0b}],Attributes:[{Name:\"generic.maxHealth\",Base:20d},{Name:\"generic.luck\",Base:3d}],ShoulderEntityLeft:{id:\"minecraft:parrot\",Variant:2,OwnerUUID:\"" + ANNA + "\",Health:6f}}");
        ListTag inv = new ListTag(), ender = new ListTag(); String[] s = SPECIAL.strip().split("\n");
        for (int i = 0; i < s.length; i++) { CompoundTag t = n(s[i].strip()); boolean first = i < 32; t.putByte("Slot", (byte) (first ? i : i - 32)); (first ? inv : ender).add(t); }
        inv.add(n("{Slot:100b,id:\"minecraft:leather_boots\",Count:1b,Damage:3s,tag:{display:{color:255}}}")); inv.add(n("{Slot:103b,id:\"minecraft:skull\",Count:1b,Damage:4s}")); inv.add(n("{Slot:-106b,id:\"minecraft:shield\",Count:1b,Damage:9s,tag:{BlockEntityTag:{Base:1,Patterns:[{Pattern:\"bo\",Color:3}]}}}"));
        ender.add(n("{Slot:26b,id:\"minecraft:lime_shulker_box\",Count:1b,Damage:0s,tag:{BlockEntityTag:{Items:[{Slot:1b,id:\"minecraft:wool\",Count:5b,Damage:7s}]}}}"));
        p.put("Inventory", inv); p.put("EnderItems", ender);
        return p;
    }

    static CompoundTag oldScores() {
        StringBuilder o = new StringBuilder(), v = new StringBuilder(); int i = 0;
        for (String c : List.of("dummy", "trigger", "deathCount", "playerKillCount", "health", "xp", "level", "food", "air", "armor", "teamkill.red", "killedByTeam.blue", "stat.jump", "stat.mineBlock.minecraft.stone", "stat.mineBlock.minecraft.wool", "stat.craftItem.minecraft.stick", "stat.useItem.minecraft.dye", "stat.breakItem.minecraft.bow", "stat.pickup.minecraft.log", "stat.drop.minecraft.dirt", "stat.killEntity.Zombie", "stat.entityKilledBy.Skeleton", "stat.walkOneCm", "stat.damageDealt", "achievement.openInventory")) {
            o.append(i == 0 ? "" : ",").append("{Name:\"o").append(i).append("\",DisplayName:\"§cShown ").append(i).append("\",CriteriaName:\"").append(c).append("\",RenderType:\"").append(c.equals("health") ? "hearts" : "integer").append("\"}");
            for (String who : List.of(NAME, "#fake", "Bert")) v.append(v.length() == 0 ? "" : ",").append("{Name:\"").append(who).append("\",Objective:\"o").append(i).append("\",Score:").append(i * 7 - 3).append(",Locked:").append(i % 2).append("b}"); i++;
        }
        return n("{data:{Objectives:[" + o + "],PlayerScores:[" + v + "],Teams:[{Name:\"red\",DisplayName:\"Reds\",Prefix:\"§c[R] \",Suffix:\" §lx\",TeamColor:\"red\",Players:[\"Anna\",\"Bert\"],AllowFriendlyFire:0b,SeeFriendlyInvisibles:1b,NameTagVisibility:\"hideForOtherTeams\",DeathMessageVisibility:\"never\",CollisionRule:\"pushOwnTeam\"},{Name:\"blue\",DisplayName:\"Blue\",Prefix:\"\",Suffix:\"\",Players:[],AllowFriendlyFire:1b,SeeFriendlyInvisibles:0b}],DisplaySlots:{slot_0:\"o4\",slot_1:\"o0\",slot_2:\"o4\",slot_3:\"o0\",slot_7:\"o1\"}}}");
    }
    static CompoundTag oldMap(int i) { byte[] colors = new byte[16384]; for (int k = 0; k < colors.length; k++) colors[k] = (byte) (k * (i + 3) % 208); CompoundTag d = n("{scale:" + i + "b,dimension:" + (i == 2 ? -1 : 0) + "b,trackingPosition:1b,unlimitedTracking:0b,width:128s,height:128s,xCenter:" + 64 * i + ",zCenter:-64}"); d.putByteArray("colors", colors); CompoundTag t = new CompoundTag(); t.put("data", d); return t; }

    static final String[] STATS = { "{\"stat.jump\":5,\"stat.walkOneCm\":12345,\"stat.playOneMinute\":9999,\"stat.leaveGame\":3,\"stat.deaths\":2,\"stat.mineBlock.minecraft.stone\":64,\"stat.mineBlock.minecraft.wool\":3,\"stat.mineBlock.minecraft.grass\":9,\"stat.craftItem.minecraft.stick\":16,\"stat.useItem.minecraft.dye\":4,\"stat.useItem.minecraft.fish\":2,\"stat.breakItem.minecraft.bow\":1,\"stat.pickup.minecraft.log\":7,\"stat.drop.minecraft.dirt\":8,\"stat.killEntity.Zombie\":11,\"stat.killEntity.PigZombie\":2,\"stat.entityKilledBy.Skeleton\":1,\"stat.drop\":4,\"stat.damageDealt\":700,\"stat.crouchOneCm\":50,\"achievement.exploreAllBiomes\":{\"value\":0,\"progress\":[]}}",
        "{\"minecraft:recipes/decorations/crafting_table\":{\"criteria\":{\"unlock_right_away\":\"2017-10-01 12:00:00 +0200\"},\"done\":true},\"minecraft:story/root\":{\"criteria\":{\"crafting_table\":\"2017-10-01 12:00:01 +0200\"},\"done\":true},\"minecraft:recipes/building_blocks/light_blue_wool\":{\"criteria\":{\"has_the_recipe\":\"2017-10-01 12:00:01 +0200\"},\"done\":true},\"minecraft:adventure/adventuring_time\":{\"criteria\":{\"minecraft:plains\":\"2017-10-02 12:00:00 +0000\",\"minecraft:mesa\":\"2017-10-02 12:01:00 +0000\"},\"done\":false},\"minecraft:husbandry/balanced_diet\":{\"criteria\":{\"apple\":\"2017-10-02 12:00:00 +0000\",\"fish\":\"2017-10-02 12:00:00 +0000\"},\"done\":false},\"minecraft:husbandry/bred_all_animals\":{\"criteria\":{\"minecraft:cow\":\"2017-10-02 12:00:00 +0000\",\"minecraft:ocelot\":\"2017-10-02 12:00:00 +0000\"},\"done\":false},\"minecraft:adventure/kill_all_mobs\":{\"criteria\":{\"minecraft:zombie\":\"2017-10-02 12:00:00 +0000\",\"minecraft:zombie_pigman\":\"2017-10-02 12:00:00 +0000\"},\"done\":false},\"DataVersion\":1343}" };

    static final String LEVEL = "{Data:{DataVersion:1343,Version:{Id:1343,Name:\"1.12.2\",Snapshot:0b},version:19133,LevelName:\"old\",generatorName:\"default\",generatorVersion:1,generatorOptions:\"\",RandomSeed:1234L,MapFeatures:0b,initialized:1b,GameType:1,hardcore:0b,allowCommands:1b,Difficulty:2b,DifficultyLocked:0b,SpawnX:8,SpawnY:150,SpawnZ:8,Time:5000L,DayTime:6000L,LastPlayed:1500000000000L,SizeOnDisk:0L,raining:0b,thundering:0b,rainTime:90000,thunderTime:90000,clearWeatherTime:0,BorderCenterX:4d,BorderCenterZ:5d,BorderSize:5000d,BorderSizeLerpTarget:5000d,BorderSizeLerpTime:0L,BorderDamagePerBlock:0.2d,BorderSafeZone:5d,BorderWarningBlocks:7d,BorderWarningTime:15d,GameRules:{keepInventory:\"true\",doMobSpawning:\"false\",randomTickSpeed:\"0\",doFireTick:\"false\",doDaylightCycle:\"false\",mobGriefing:\"false\",doTileDrops:\"false\"},DimensionData:{\"1\":{DragonFight:{DragonKilled:1b,PreviouslyKilled:1b,Gateways:[1,2,3],ExitPortalLocation:{X:0,Y:60,Z:0}}}}}}";

    // ---- files ----
    static void write(Path file, CompoundTag t) throws Exception { Files.createDirectories(file.getParent()); NbtIo.writeCompressed(t, file); }
    static CompoundTag fix(DataFixTypes type, CompoundTag t, int from, int to) { return fix(type, t, from, to, ""); }
    /** `dim` is the old folder of a chunk's dimension. */
    static CompoundTag fix(DataFixTypes type, CompoundTag t, int from, int to, String dim) {
        if (from >= to) return t.copy();
        t = t.copy();
        if (type == DataFixTypes.CHUNK) SimpleRegionStorage.injectDatafixingContext(t, n("{dimension:\"minecraft:" + (dim.equals("DIM-1") ? "the_nether" : dim.equals("DIM1") ? "the_end" : "overworld") + "\",generator:\"minecraft:noise\"}"));
        t = type.update(DataFixers.getDataFixer(), t, from, to); t.remove("__context"); NbtUtils.addDataVersion(t, to); return t;
    }
    static void region(Path dir, Map<ChunkPos, CompoundTag> all) throws Exception {
        Files.createDirectories(dir); Map<Path, RegionFile> open = new HashMap<>();
        for (var e : all.entrySet()) {
            Path f = dir.resolve("r." + (e.getKey().x() >> 5) + "." + (e.getKey().z() >> 5) + ".mca");
            if (!open.containsKey(f)) open.put(f, new RegionFile(new RegionStorageInfo("w", Level.OVERWORLD, "chunk"), f, dir, false));
            try (DataOutputStream o = open.get(f).getChunkDataOutputStream(e.getKey())) { NbtIo.write(e.getValue(), o); }
        }
        for (RegionFile r : open.values()) r.close();
    }
    static Map<ChunkPos, CompoundTag> chunks(Path dir) throws Exception {
        Map<ChunkPos, CompoundTag> out = new LinkedHashMap<>(); if (!Files.exists(dir)) return out;
        for (Path f : VanillaPlayed.files(dir, ".mca")) {
            String[] w = f.getFileName().toString().split("\\."); int rx = Integer.parseInt(w[1]), rz = Integer.parseInt(w[2]);
            try (RegionFile r = new RegionFile(new RegionStorageInfo("w", Level.OVERWORLD, "chunk"), f, dir, false)) { for (int z = rz * 32; z < rz * 32 + 32; z++) for (int x = rx * 32; x < rx * 32 + 32; x++) { CompoundTag t = VanillaPlayed.read(r, x, z); if (t != null) out.put(new ChunkPos(x, z), t); } }
        }
        return out;
    }

    /** Whether vanilla's fixers can lift a chunk of 1.12.2 with only this in it. */
    static String throwing(String where, CompoundTag t, int to) {
        CompoundTag c = n("{DataVersion:1343,Level:{xPos:0,zPos:0,Sections:[],Entities:[],TileEntities:[]}}"); c.getCompoundOrEmpty("Level").getListOrEmpty(where).add(t.copy());
        try { fix(DataFixTypes.CHUNK, c, 1343, to); return null; } catch (Throwable x) { return x.toString().lines().findFirst().orElse(""); }
    }
    /** Says what of the content vanilla itself can't lift. */
    static void probe(int to) throws Exception {
        for (CompoundTag c : oldChunks()) for (String w : List.of("Entities", "TileEntities")) for (Tag t : c.getCompoundOrEmpty("Level").getListOrEmpty(w)) {
            CompoundTag one = (CompoundTag) t; if (one.toString().contains("flower_pot\"")) continue; String why = throwing(w, one, to); if (why == null) continue;
            ListTag items = one.getListOrEmpty("Items"); if (items.size() < 3) { System.err.println("THROWS " + why + " :: " + one); continue; }
            for (Tag i : items) { CompoundTag d = one.copy(); d.put("Items", list(List.of(i.copy()))); String y = throwing(w, d, to); if (y != null) System.err.println("THROWS " + y + " :: ITEM " + i); }
        }
        System.err.println("made probe " + to);
    }

    static void make(int version, Path world) throws Exception {
        Map<ChunkPos, CompoundTag> land = new LinkedHashMap<>(), folk = new LinkedHashMap<>();
        for (CompoundTag c : oldChunks()) {
            CompoundTag level = c.getCompoundOrEmpty("Level"); ChunkPos p = new ChunkPos(level.getIntOr("xPos", 0), level.getIntOr("zPos", 0));
            // From 1.17 on entities have files of their own: vanilla's game took them out of a chunk of 1.16's form.
            if (version >= 2730) {
                CompoundTag mid = fix(DataFixTypes.CHUNK, c, 1343, 2586); ListTag e = mid.getCompoundOrEmpty("Level").getListOrEmpty("Entities");
                if (!e.isEmpty()) { CompoundTag own = new CompoundTag(); own.putInt("DataVersion", 2586); own.put("Entities", e.copy()); own.putIntArray("Position", new int[] { p.x(), p.z() }); folk.put(p, fix(DataFixTypes.ENTITY_CHUNK, own, 2586, version)); }
                mid.getCompoundOrEmpty("Level").put("Entities", new ListTag()); land.put(p, fix(DataFixTypes.CHUNK, mid, 2586, version));
            } else land.put(p, fix(DataFixTypes.CHUNK, c, 1343, version));
        }
        region(world.resolve("region"), land); if (!folk.isEmpty()) region(world.resolve("entities"), folk);
        CompoundTag level = n(LEVEL), data = version == 1343 ? level.getCompoundOrEmpty("Data") : DataFixTypes.LEVEL.update(DataFixers.getDataFixer(), level.getCompoundOrEmpty("Data"), 1343, version);
        settled(data, version); data.putInt("DataVersion", version); data.put("Version", n("{Id:" + version + ",Name:\"old\",Series:\"main\",Snapshot:0b}")); level.put("Data", data); write(world.resolve("level.dat"), level);
        write(world.resolve("playerdata/" + ANNA + ".dat"), fix(DataFixTypes.PLAYER, oldPlayer(), 1343, version));
        CompoundTag scores = fix(DataFixTypes.SAVED_DATA_SCOREBOARD, oldScores(), 1343, version); write(world.resolve("data/scoreboard.dat"), scores);
        for (int i = 0; i < 3; i++) write(world.resolve("data/map_" + i + ".dat"), fix(DataFixTypes.SAVED_DATA_MAP_DATA, oldMap(i), 1343, version));
        write(world.resolve("data/idcounts.dat"), version < 1484 ? n("{map:2s}") : fix(DataFixTypes.SAVED_DATA_MAP_INDEX, n("{data:{map:2}}"), 1484, version));
        for (int i = 0; i < 2; i++) { Path f = world.resolve((i == 0 ? "stats/" : "advancements/") + ANNA + ".json"); Files.createDirectories(f.getParent()); Files.writeString(f, json(i, STATS[i], 1343, version).toString()); }
        System.err.println("made " + version + ": " + land.size() + " chunks, " + folk.size() + " with entities of their own");
    }
    /** 1.16 and later keep how land is made in a part of level.dat with fixers of its own. */
    static void settled(CompoundTag data, int version) { if (data.get("WorldGenSettings") instanceof CompoundTag g && !g.contains("seed")) data.put("WorldGenSettings", DataFixTypes.WORLD_GEN_SETTINGS.update(DataFixers.getDataFixer(), g, 1343, version)); }
    /** Newer content: that of 1.20.1, or of 1.21.4 from there on. A world of 4772 or later has its files where 26.1 put them. */
    static void makeNewer(int version, Path world) throws Exception {
        OldContentNewer from = new OldContentNewer(version < 4189 ? 3465 : 4189); int files = Math.min(version, 4671); Map<ChunkPos, CompoundTag> land = new LinkedHashMap<>(), folk = new LinkedHashMap<>();
        for (var l : from.over()) {
            ChunkPos p = new ChunkPos(l.x, l.z); land.put(p, fix(DataFixTypes.CHUNK, l.tag(), from.version, version)); if (l.folk.isEmpty()) continue;
            CompoundTag own = new CompoundTag(); own.putInt("DataVersion", from.version); own.put("Entities", l.folk); own.putIntArray("Position", new int[] { p.x(), p.z() }); folk.put(p, fix(DataFixTypes.ENTITY_CHUNK, own, from.version, version));
        }
        region(world.resolve("region"), land); region(world.resolve("entities"), folk); from.beside(world, files);
        CompoundTag level = new CompoundTag(), data = DataFixTypes.LEVEL.update(DataFixers.getDataFixer(), n(OldContentNewer.LEVEL), 3465, files); data.putInt("DataVersion", files); data.put("Version", n("{Id:" + files + ",Name:\"old\",Series:\"main\",Snapshot:0b}")); level.put("Data", data); write(world.resolve("level.dat"), level);
        write(world.resolve("playerdata/" + ANNA + ".dat"), fix(DataFixTypes.PLAYER, from.player(), from.version, version)); write(world.resolve("data/scoreboard.dat"), fix(DataFixTypes.SAVED_DATA_SCOREBOARD, oldScores(), 1343, files));
        for (int i = 0; i < 3; i++) write(world.resolve("data/map_" + i + ".dat"), fix(DataFixTypes.SAVED_DATA_MAP_DATA, oldMap(i), 1343, files)); write(world.resolve("data/idcounts.dat"), fix(DataFixTypes.SAVED_DATA_MAP_INDEX, n("{data:{map:2}}"), 1484, files));
        for (int i = 0; i < 2; i++) { Path f = world.resolve((i == 0 ? "stats/" : "advancements/") + ANNA + ".json"); Files.createDirectories(f.getParent()); Files.writeString(f, json(i, STATS[i], 1343, version).toString()); }
        if (version > files) fileFixed(world, version);
        System.err.println("made newer " + version + ": " + land.size() + " chunks, " + folk.size() + " with entities");
    }
    /** Vanilla's own upgrade of a world's files, without a server. */
    static void fileFixed(Path world, int to) throws Exception {
        try (var access = LevelStorageSource.createDefault(world.toAbsolutePath().getParent()).createAccess(world.getFileName().toString())) {
            Dynamic<?> data = DataFixers.getFileFixer().fix(access, access.getUnfixedDataTag(false), new net.minecraft.util.worldupdate.UpgradeProgress(), to); CompoundTag level = new CompoundTag(); level.put("Data", (Tag) data.convert(NbtOps.INSTANCE).getValue()); write(world.resolve("level.dat"), level);
        }
    }
    /** The same land of 1.12.2 again and again, `times` by `times` pieces of 8 by 2 chunks: a large world. Nobody in it has another's UUID. */
    static void large(int times, Path world) throws Exception {
        make(1343, world); List<CompoundTag> piece = oldChunks(); Random r = new Random(9); int n = 0;
        for (int rx = 0; rx * 32 < times * 8; rx++) for (int rz = 0; rz * 32 < times * 2; rz++) {
            Map<ChunkPos, CompoundTag> land = new LinkedHashMap<>();
            for (int a = rx * 4; a < Math.min(times, rx * 4 + 4); a++) for (int b = rz * 16; b < Math.min(times, rz * 16 + 16); b++) for (CompoundTag from : piece) {
                CompoundTag c = from.copy(), l = c.getCompoundOrEmpty("Level"); int x = l.getIntOr("xPos", 0) + a * 8, z = l.getIntOr("zPos", 0) + b * 2; if (l.getIntOr("xPos", 0) > 7) continue; l.putInt("xPos", x); l.putInt("zPos", z);
                for (Tag t : l.getListOrEmpty("TileEntities")) { CompoundTag q = (CompoundTag) t; q.putInt("x", q.getIntOr("x", 0) + a * 128); q.putInt("z", q.getIntOr("z", 0) + b * 32); }
                for (Tag t : l.getListOrEmpty("Entities")) moved((CompoundTag) t, a * 128, b * 32, r);
                land.put(new ChunkPos(x, z), c); n++;
            }
            region(world.resolve("region"), land);
        }
        System.err.println("made large: " + n + " chunks");
    }
    static void moved(CompoundTag e, int x, int z, Random r) {
        ListTag p = e.getListOrEmpty("Pos"); if (p.size() == 3) { p.set(0, DoubleTag.valueOf(p.getDoubleOr(0, 0) + x)); p.set(2, DoubleTag.valueOf(p.getDoubleOr(2, 0) + z)); } e.putLong("UUIDMost", r.nextLong()); e.putLong("UUIDLeast", r.nextLong());
        if (e.contains("TileX")) { e.putInt("TileX", e.getIntOr("TileX", 0) + x); e.putInt("TileZ", e.getIntOr("TileZ", 0) + z); } for (Tag t : e.getListOrEmpty("Passengers")) moved((CompoundTag) t, x, z, r);
    }
    static JsonObject json(int i, String text, int from, int to) {
        JsonObject o = JsonParser.parseString(text).getAsJsonObject(); if (o.has("DataVersion")) { from = o.get("DataVersion").getAsInt(); if (i == 1) o.remove("DataVersion"); }
        if (from < to) o = (i == 0 ? DataFixTypes.STATS : DataFixTypes.ADVANCEMENTS).update(DataFixers.getDataFixer(), new Dynamic<>(JsonOps.INSTANCE, o), from, to).getValue().getAsJsonObject();
        if (i == 1 || to > 1343) o.addProperty("DataVersion", to); return o;
    }

    // ---- comparing ----
    static VanillaPlayed.Played level; static PalettedContainerFactory containers;
    static boolean played;
    static final TreeMap<String, Integer> count = new TreeMap<>(), same = new TreeMap<>(); static final Map<String, String> first = new HashMap<>();
    static void bad(String what, String example) {
        if (what.contains(".EggLayTime:") || what.contains(".scute_time:") || what.contains(".anger_end_time:") || what.startsWith("game_rules.dat.") && what.endsWith(": more")) return; if (what.startsWith("advancements.") && (what.endsWith(": more") || what.contains(".criteria.")) && !what.endsWith(": lost") || what.startsWith("stats.") && what.contains("minecraft:custom")) return; count.merge(what, 1, Integer::sum); first.putIfAbsent(what, example.length() > 700 ? example.substring(0, 700) : example); }
    /** What moves on while a world is open, or tells of the visit only. */
    static final Set<String> MOVES = Set.of("LastUpdate", "InhabitedTime", "keepPacked", "last_seen_time", "Age", "PortalCooldown");
    static void compare(String kind, String path, Tag want, Tag have) {
        if (Objects.equals(want, have)) return;
        if (want instanceof CompoundTag a && have instanceof CompoundTag b) {
            for (String k : a.keySet()) if (!MOVES.contains(k)) { if (!b.contains(k)) bad(kind + path + "." + k + ": lost", k + " = " + a.get(k) + "  in " + a); else compare(kind, path + "." + k, a.get(k), b.get(k)); }
            for (String k : b.keySet()) if (!MOVES.contains(k) && !a.contains(k)) bad(kind + path + "." + k + ": more", k + " = " + b.get(k));
            return;
        }
        if (want instanceof ListTag a && have instanceof ListTag b && a.size() == b.size()) {
            List<Tag> x = new ArrayList<>(a), y = new ArrayList<>(b); x.sort(Comparator.comparing(Tag::toString)); y.sort(Comparator.comparing(Tag::toString)); if (x.equals(y)) return;
            for (int i = 0; i < a.size(); i++) compare(kind, path + "[]", a.get(i), b.get(i)); return;
        }
        bad(kind + path + ": changed", want + " -> " + have);
    }
    static CompoundTag entity(CompoundTag t) {
        try { Entity e = EntityType.loadEntityRecursive(TagValueInput.create(VanillaPlayed.reporter(), Vanilla.access, t), level, EntitySpawnReason.LOAD, x -> x); if (e == null) return null; TagValueOutput o = TagValueOutput.createWithContext(VanillaPlayed.reporter(), Vanilla.access); return e.save(o) ? o.buildResult() : null; }
        catch (Throwable x) { return n("{threw:\"" + x.getClass().getSimpleName() + "\"}"); }
    }
    static void entities(ListTag want, ListTag have, String what) {
        Map<String, CompoundTag> b = new LinkedHashMap<>(); for (Tag t : have) b.put(String.valueOf(((CompoundTag) t).get("UUID")), (CompoundTag) t);
        for (Tag t : want) {
            CompoundTag a = (CompoundTag) t, x = entity(a); String kind = what + "entity " + a.getStringOr("id", "?").replace("minecraft:", ""); if (x == null) { same.merge("vanilla drops " + kind, 1, Integer::sum); b.remove(String.valueOf(a.get("UUID"))); continue; }
            CompoundTag y = b.remove(String.valueOf(a.get("UUID"))); if (y == null) { bad(kind + ": lost", x.toString()); continue; }
            CompoundTag z = entity(y); same.merge(what + "entity", 1, Integer::sum); if (z == null) bad(kind + ": vanilla refuses ours", y.toString()); else compare(kind, "", x, z);
        }
        for (CompoundTag y : b.values()) bad(what + "entity " + y.getStringOr("id", "?") + ": more", y.toString());
    }
    static SerializableChunkData parsed(LevelHeightAccessor h, CompoundTag t, String whose) {
        try { return SerializableChunkData.parse(h, containers, t); }
        catch (Throwable x) {
            StringBuilder b = new StringBuilder(); for (Tag q : t.getListOrEmpty("sections")) { CompoundTag c = ((CompoundTag) q).getCompoundOrEmpty("block_states"); b.append(((CompoundTag) q).getIntOr("Y", 99)).append(": ").append(c.getListOrEmpty("palette").size()).append(" states in ").append(c.getLongArray("data").map(l -> l.length).orElse(0)).append(" longs, "); }
            bad("chunk: vanilla throws", whose + " " + x + " " + b); return null;
        }
    }
    static LevelHeightAccessor height = LevelHeightAccessor.create(-64, 384);
    static void chunk(ChunkPos p, CompoundTag want, CompoundTag have, Map<ChunkPos, CompoundTag> folkWant, Map<ChunkPos, CompoundTag> folkHave) {
        LevelHeightAccessor h = height; SerializableChunkData a = parsed(h, want, p + " its own"), b = parsed(h, have, p + " ours");
        if (a == null || b == null) { bad("chunk: refused by vanilla", p + (a == null ? " its own" : " ours")); return; }
        same.merge("chunk", 1, Integer::sum);
        Map<Integer, SerializableChunkData.SectionData> x = new TreeMap<>(), y = new TreeMap<>(); for (var s : a.sectionData()) x.put(s.y(), s); for (var s : b.sectionData()) y.put(s.y(), s);
        // A world somebody played in: what hung on nothing has fallen, and land older than 1.18 has got its depths.
        boolean deep = want.contains("below_zero_retrogen") || want.contains("UpgradeData") && played;
        if (!(played && p.x() == 0 && height.getMinY() < 0)) for (var e : x.entrySet()) {
            if (played && deep && e.getKey() < 0) continue;
            var s = e.getValue().chunkSection(); if (s == null) continue; var o = y.get(e.getKey()); var t = o == null ? null : o.chunkSection();
            for (int i = 0; i < 4096; i++) {
                BlockState u = s.getBlockState(i & 15, i >> 8, i >> 4 & 15), v = t == null ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState() : t.getBlockState(i & 15, i >> 8, i >> 4 & 15); same.merge("block", 1, Integer::sum);
                if (u != v && !(played && deep && e.getKey() == 0 && i < 5 * 256)) bad("block " + BuiltIn.name(u) + (u.getBlock() == v.getBlock() ? ": another state" : " -> " + BuiltIn.name(v)), p + " " + (i & 15) + " " + (e.getKey() * 16 + (i >> 8)) + " " + (i >> 4 & 15) + ": " + u + " -> " + v);
            }
            if (t != null) biomes(p, e.getKey(), a.noiseBiomeChunk(), b.noiseBiomeChunk(), t, deep);
        }
        Map<BlockPos, CompoundTag> tiles = new LinkedHashMap<>(); for (Tag t : have.getListOrEmpty("block_entities")) tiles.put(pos((CompoundTag) t), (CompoundTag) t);
        for (Tag t : want.getListOrEmpty("block_entities")) {
            CompoundTag c = (CompoundTag) t, d = tiles.remove(pos(c)); String kind = "block entity " + c.getStringOr("id", "?").replace("minecraft:", ""); var s = x.get(SectionPos.blockToSectionCoord(pos(c).getY()));
            BlockState state = s == null || s.chunkSection() == null ? null : s.chunkSection().getBlockState(pos(c).getX() & 15, pos(c).getY() & 15, pos(c).getZ() & 15);
            CompoundTag u = tile(state, c); if (u == null) { same.merge("vanilla drops " + kind, 1, Integer::sum); continue; }
            if (d == null) { bad(kind + ": lost", state + " " + c); continue; }
            same.merge("block entity", 1, Integer::sum); CompoundTag v = tile(state, d); if (v == null) bad(kind + ": vanilla refuses ours", state + " " + d); else compare(kind, "", u, v);
        }
        for (CompoundTag d : tiles.values()) if (!d.getStringOr("id", "").equals("DUMMY")) bad("block entity " + d.getStringOr("id", "?") + ": more", d.toString());
        ListTag e = want.getListOrEmpty("entities").copy(), f = have.getListOrEmpty("entities").copy(); if (folkWant.containsKey(p)) e.addAll(folkWant.get(p).getListOrEmpty("Entities")); if (folkHave.containsKey(p)) f.addAll(folkHave.get(p).getListOrEmpty("Entities")); entities(e, f, "");
        if (!played) for (String k : List.of("block_ticks", "fluid_ticks", "UpgradeData", "status", "below_zero_retrogen", "blending_data")) { Tag u = want.get(k), v = have.get(k); if (!Objects.equals(u, v)) { if (u == null) bad("chunk." + k + ": more", p + " " + v); else if (v == null) { if (!(u instanceof ListTag l && l.isEmpty())) bad("chunk." + k + ": lost", p + " " + u); } else compare("chunk." + k, "", u, v); } }
    }
    /**
     * The upgrade leaves a chunk's biomes by quarter, and whoever loads it makes those by block of them and of its neighbours'.
     * Each block's then is one of the eight quarters' around it; those that reach into the next chunk or into new depths are left out.
     */
    static void biomes(ChunkPos p, int row, net.minecraft.world.level.biome.NoiseBiomeChunk want, net.minecraft.world.level.biome.NoiseBiomeChunk have, net.minecraft.world.level.chunk.LevelChunkSection now, boolean deep) {
        int x = p.x() * 4, y = row * 4, z = p.z() * 4;
        if (have != null) {
            for (int i = 0; i < 64; i++) { var u = want.getNoiseBiome(x + (i & 3), y + (i >> 4), z + (i >> 2 & 3)); var v = have.getNoiseBiome(x + (i & 3), y + (i >> 4), z + (i >> 2 & 3)); same.merge("quarter biome", 1, Integer::sum); if (!u.equals(v)) bad("quarter biome", p + " section " + row + ": " + u.getRegisteredName() + " -> " + v.getRegisteredName()); }
            return;
        }
        for (int i = 0; i < 4096; i++) {
            int a = (i & 15) - 2 >> 2, b = (row * 16 + (i >> 8)) - 2 >> 2, c = (i >> 4 & 15) - 2 >> 2; if (a < 0 || a > 2 || c < 0 || c > 2 || b < (deep ? 0 : -16) || b > 78) continue;
            var v = now.getBiomes().get(i & 15, i >> 8, i >> 4 & 15); boolean found = false; for (int k = 0; k < 8; k++) found |= want.getNoiseBiome(x + a + (k & 1), b + (k >> 1 & 1), z + c + (k >> 2)).equals(v);
            same.merge("block's biome", 1, Integer::sum); if (!found) bad("block's biome", p + " section " + row + ": " + want.getNoiseBiome(x + a, b, z + c).getRegisteredName() + " -> " + v.getRegisteredName());
        }
    }
    /** Beds, places of work, bells and the like, by which villagers live: all in a chunk that was loaded are known, and no others. */
    static void points(ChunkPos p, CompoundTag have, CompoundTag known) {
        Map<BlockPos, String> want = new HashMap<>(), got = new HashMap<>(); SerializableChunkData a = parsed(height, have, p + " ours"); if (a == null) return;
        for (var s : a.sectionData()) if (s.chunkSection() != null && s.chunkSection().maybeHas(net.minecraft.world.entity.ai.village.poi.PoiTypes::hasPoi)) for (int i = 0; i < 4096; i++) { var type = net.minecraft.world.entity.ai.village.poi.PoiTypes.forState(s.chunkSection().getBlockState(i & 15, i >> 8, i >> 4 & 15)); if (type.isPresent()) want.put(new BlockPos(p.x() * 16 + (i & 15), s.y() * 16 + (i >> 8), p.z() * 16 + (i >> 4 & 15)), type.get().getRegisteredName()); }
        if (known != null) { CompoundTag sections = known.getCompoundOrEmpty("Sections"); for (String k : sections.keySet()) for (Tag r : sections.getCompoundOrEmpty(k).getListOrEmpty("Records")) { int[] at = ((CompoundTag) r).getIntArray("pos").orElse(new int[3]); got.put(new BlockPos(at[0], at[1], at[2]), ((CompoundTag) r).getStringOr("type", "?")); } }
        same.merge("point of interest", want.size(), Integer::sum); for (var e : want.entrySet()) if (!e.getValue().equals(got.get(e.getKey()))) bad("point " + e.getValue() + ": lost", e.getKey() + " " + got.get(e.getKey())); for (var e : got.entrySet()) if (!want.containsKey(e.getKey())) bad("point " + e.getValue() + ": more", e.getKey().toString());
    }
    static BlockPos pos(CompoundTag t) { return new BlockPos(t.getIntOr("x", 0), t.getIntOr("y", 0), t.getIntOr("z", 0)); }
    static CompoundTag tile(BlockState s, CompoundTag t) { if (s == null) return null; try { BlockEntity b = BlockEntity.loadStatic(pos(t), s, t, Vanilla.access); return b == null ? null : b.saveWithFullMetadata(Vanilla.access); } catch (Throwable x) { return null; } }
    static final class BuiltIn { static String name(BlockState s) { return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath(); } }
    static CompoundTag player(CompoundTag t) {
        try { var p = new net.minecraft.server.level.ServerPlayer(TickLevel.make(VanillaPlayed.Host.class), level, new com.mojang.authlib.GameProfile(ANNA, NAME), net.minecraft.server.level.ClientInformation.createDefault()); p.load(TagValueInput.create(VanillaPlayed.reporter(), Vanilla.access, t)); TagValueOutput o = TagValueOutput.createWithContext(VanillaPlayed.reporter(), Vanilla.access); p.saveWithoutId(o); return o.buildResult(); }
        catch (Throwable x) { x.printStackTrace(); return n("{threw:\"" + x.getClass().getSimpleName() + "\"}"); }
    }
    static Tag nbt(JsonElement j) { return new Dynamic<>(JsonOps.INSTANCE, j).convert(NbtOps.INSTANCE).getValue(); }
    static CompoundTag dat(Path f) throws Exception { return Files.exists(f) ? NbtIo.readCompressed(f, NbtAccounter.unlimitedHeap()) : null; }
    /** Saved data as vanilla's own classes read and write it. */
    static Tag again(String what, CompoundTag t) {
        return what.equals("map") ? again(net.minecraft.world.level.saveddata.maps.MapItemSavedData.type(new net.minecraft.world.level.saveddata.maps.MapId(0)), t) : again(net.minecraft.world.scores.ScoreboardSaveData.TYPE, t);
    }
    static <T extends net.minecraft.world.level.saveddata.SavedData> Tag again(net.minecraft.world.level.saveddata.SavedDataType<T> type, CompoundTag t) {
        var ops = Vanilla.access.createSerializationContext(NbtOps.INSTANCE); return type.codec().encodeStart(ops, type.codec().parse(ops, t).getOrThrow()).getOrThrow();
    }
    /** The scores stand in the order of a hash map. */
    static Tag sorted(Tag t) {
        if (t instanceof CompoundTag c && c.get("PlayerScores") instanceof ListTag l) { var rows = new ArrayList<Tag>(l); rows.sort(Comparator.comparing(r -> ((CompoundTag) r).getStringOr("Name", "") + " " + ((CompoundTag) r).getStringOr("Objective", ""))); ListTag s = new ListTag(); s.addAll(rows); c.put("PlayerScores", s); }
        return t;
    }
    /** A map nobody looked at stays as it was, in its own version. */
    static void saved(String name, Path old, Path now) throws Exception {
        String what = name.replaceAll(".*minecraft/", "").replaceAll("\\d+\\.dat", "N.dat"); CompoundTag a = dat(old), b = dat(now); if (b == null) { bad(what + ": lost", a.toString()); return; } same.merge(what, 1, Integer::sum);
        DataFixTypes type = what.startsWith("maps/N") ? DataFixTypes.SAVED_DATA_MAP_DATA : what.equals("scoreboard.dat") ? DataFixTypes.SAVED_DATA_SCOREBOARD : what.equals("maps/last_id.dat") ? DataFixTypes.SAVED_DATA_MAP_INDEX : what.equals("random_sequences.dat") ? DataFixTypes.SAVED_DATA_RANDOM_SEQUENCES : what.equals("chunk_tickets.dat") ? DataFixTypes.SAVED_DATA_FORCED_CHUNKS : what.equals("raids.dat") ? DataFixTypes.SAVED_DATA_RAIDS : what.contains("command_storage") ? DataFixTypes.SAVED_DATA_COMMAND_STORAGE : null;
        if (type != null) { a = fix(type, a, NbtUtils.getDataVersion(a, 1343), NOW); b = fix(type, b, NbtUtils.getDataVersion(b, 1343), NOW); }
        Tag x = a.getCompoundOrEmpty("data"), y = b.getCompoundOrEmpty("data"); if (type == DataFixTypes.SAVED_DATA_MAP_DATA) { x = again("map", (CompoundTag) x); y = again("map", (CompoundTag) y); } if (type == DataFixTypes.SAVED_DATA_SCOREBOARD) { x = sorted(again("scores", (CompoundTag) x)); y = sorted(again("scores", (CompoundTag) y)); }
        compare(what, "", x, y);
    }

    static void compareWorlds(Path old, Path now, Path out) throws Exception {
        level = TickLevel.create(VanillaPlayed.Played.class, 1, 1000); level.attributes = net.minecraft.world.attribute.EnvironmentAttributeSystem.builder().build(); level.raids = new net.minecraft.world.entity.raid.Raids(); containers = PalettedContainerFactory.create(Vanilla.access);
        Path over = now.resolve("dimensions/minecraft/overworld"); Map<ChunkPos, CompoundTag> land = chunks(over.resolve("region")), folk = chunks(over.resolve("entities")), was = new HashMap<>(), folkWas = new HashMap<>();
        Path oldOver = Files.exists(old.resolve("region")) ? old : old.resolve("dimensions/minecraft/overworld"); chunks(oldOver.resolve("entities")).forEach((p, t) -> folkWas.put(p, fix(DataFixTypes.ENTITY_CHUNK, t, NbtUtils.getDataVersion(t, -1), NOW)));
        for (var e : chunks(oldOver.resolve("region")).entrySet()) { CompoundTag t = fix(DataFixTypes.CHUNK, e.getValue(), NbtUtils.getDataVersion(e.getValue(), -1), NOW), mine = land.get(e.getKey()); if (mine == null) bad("chunk: lost", e.getKey().toString()); else chunk(e.getKey(), t, mine, folkWas, folk); }
        if (played) { var points = chunks(over.resolve("poi")); for (var e : land.entrySet()) if (Math.abs(e.getKey().x() - 4) < 5 && e.getKey().z() >= 0 && e.getKey().z() < 4) points(e.getKey(), e.getValue(), points.get(e.getKey())); }
        CompoundTag p = dat(Files.exists(old.resolve("playerdata")) ? old.resolve("playerdata/" + ANNA + ".dat") : old.resolve("players/data/" + ANNA + ".dat")), q = dat(now.resolve("players/data/" + ANNA + ".dat")); if (q == null) bad("player: lost", ""); else compare("player", "", player(fix(DataFixTypes.PLAYER, p, NbtUtils.getDataVersion(p, -1), NOW)), player(q));
        for (String dim : List.of("the_nether", "the_end")) {
            String was_ = dim.equals("the_end") ? "DIM1" : "DIM-1"; Path from = old.resolve(was_); if (!Files.exists(from)) from = old.resolve("dimensions/minecraft/" + dim); if (!Files.exists(from.resolve("region"))) continue;
            height = LevelHeightAccessor.create(0, 256); Path there = now.resolve("dimensions/minecraft/" + dim); land = chunks(there.resolve("region")); folk = chunks(there.resolve("entities")); folkWas.clear();
            // Where nobody went the files are still those of the old version.
            land.replaceAll((q_, t) -> fix(DataFixTypes.CHUNK, t, NbtUtils.getDataVersion(t, -1), NOW, was_)); folk.replaceAll((q_, t) -> fix(DataFixTypes.ENTITY_CHUNK, t, NbtUtils.getDataVersion(t, -1), NOW));
            for (var e : chunks(from.resolve("entities")).entrySet()) folkWas.put(e.getKey(), fix(DataFixTypes.ENTITY_CHUNK, e.getValue(), NbtUtils.getDataVersion(e.getValue(), -1), NOW));
            for (var e : chunks(from.resolve("region")).entrySet()) { CompoundTag t = fix(DataFixTypes.CHUNK, e.getValue(), NbtUtils.getDataVersion(e.getValue(), -1), NOW, was_), mine = land.get(e.getKey()); if (mine == null) bad(dim + " chunk: lost", e.getKey().toString()); else chunk(e.getKey(), t, mine, folkWas, folk); }
            height = LevelHeightAccessor.create(-64, 384);
        }
        // Everything a world keeps beside its land, where vanilla's own upgrade of the files puts it.
        Path copy = out.resolveSibling(old.getFileName() + ".vanilla"); if (Files.exists(copy)) try (var all = Files.walk(copy)) { for (Path f : all.sorted(Comparator.reverseOrder()).toList()) Files.delete(f); }
        try (var all = Files.walk(old)) { for (Path f : all.toList()) { Path to = copy.resolve(old.relativize(f)); if (Files.isDirectory(f)) Files.createDirectories(to); else if (!f.toString().endsWith(".mca")) Files.copy(f, to); } }
        if (NbtUtils.getDataVersion(dat(copy.resolve("level.dat")).getCompoundOrEmpty("Data"), 1343) < NOW) fileFixed(copy, NOW);
        compare("level.dat", "", dat(copy.resolve("level.dat")), dat(now.resolve("level.dat")));
        for (Path f : VanillaPlayed.files(copy, ".dat")) { String name = copy.relativize(f).toString(); if (name.contains("data/minecraft") || name.startsWith("data/")) saved(name, f, now.resolve(name)); }
        for (int i = 0; i < 2; i++) { String what = i == 0 ? "stats" : "advancements"; Path f = now.resolve("players/" + what + "/" + ANNA + ".json"); if (!Files.exists(f)) bad(what + ": lost", ""); else { same.merge(what, 1, Integer::sum); compare(what, "", nbt(json(i, Files.readString(Files.exists(old.resolve(what)) ? old.resolve(what + "/" + ANNA + ".json") : old.resolve("players/" + what + "/" + ANNA + ".json")), 1343, NOW)), nbt(JsonParser.parseString(Files.readString(f)))); } }
        StringBuilder text = new StringBuilder(); for (var e : count.entrySet()) text.append(e.getValue()).append(" x ").append(e.getKey()).append("  e.g. ").append(first.get(e.getKey())).append('\n');
        text.append("compared ").append(same).append(", ").append(count.size()).append(" kinds of differences\n"); Files.writeString(out, text);
    }

    public static void main(String[] args) throws Exception {
        played = args.length > 2 && args[2].endsWith("played"); Vanilla.load(); NOW = SharedConstants.getCurrentVersion().dataVersion().version();
        // How long vanilla's fixers take for a chunk of a world, the first rounds left out.
        if (args[0].equals("time")) { var all = chunks(Path.of(args[1], "region")).values().stream().limit(10).toList(); for (int k = 0; k < 6; k++) { long t = System.nanoTime(); for (int r = 0; r < 10; r++) for (CompoundTag c : all) fix(DataFixTypes.CHUNK, c, NbtUtils.getDataVersion(c, -1), NOW); System.err.println("made a chunk in " + (System.nanoTime() - t) / 1e6 / 10 / all.size() + " ms"); } }
        else if (args[0].equals("probe")) for (int i = 1; i < args.length; i++) probe(Integer.parseInt(args[i]));
        else if (args[0].equals("make")) for (int i = 2; i < args.length; i++) { if (args[i].startsWith("large")) large(Integer.parseInt(args[i].substring(5)), Path.of(args[1], args[i])); else if (args[i].startsWith("l")) OldLife.make(Integer.parseInt(args[i].substring(1)), Path.of(args[1], args[i])); else if (args[i].startsWith("n")) makeNewer(Integer.parseInt(args[i].substring(1)), Path.of(args[1], args[i])); else { String v = args[i].replace("v", ""); make(Integer.parseInt(v), Path.of(args[1], "v" + v)); } }
        else for (int i = 3; i < args.length; i++) { count.clear(); same.clear(); first.clear(); compareWorlds(Path.of(args[1], args[i]), Path.of(args[2], args[i]), Path.of(args[2], args[i] + ".txt")); }
        System.exit(0);
    }
}
