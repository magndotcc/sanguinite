import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** A minute of a player's life, in a generated and in a flat world. */
final class Life {
  /** Parts to run, all when empty (option --parts). */
  static final java.util.Set<String> only = new java.util.HashSet<>();
  final Main m;
  final Client a;
  final Client b;
  Server server;

  Life(Main m) {
    this.m = m;
    a = m.client("Anna");
    b = new Client("Bert", m.report);
  }

  static void run(Main m, boolean flat, String threshold) throws Exception {
    Life l = new Life(m);
    Map<String, String> p = new HashMap<>(Map.of("network-compression-threshold", threshold, "gamemode", "survival"));
    if (!flat) p.put("level-type", "minecraft:normal");
    try (Server s = new Server(m.program, m.work.resolve(flat ? "life-flat" : "life"), true, p, List.of(l.a, l.b), List.of())) {
      l.server = s;
      l.enter(l.a);
      l.part("menu and crafting", l::craft);
      l.part("dig and place", l::digAndPlace);
      l.part("fly", l::fly);
      l.part("second player", l::together);
      l.part("commands", l::commands);
      l.part("things and menus", l::things);
      l.part("mounts and mobs", l::mounts);
      l.part("two near each other", l::near);
      l.part("rarely sent", l::rare);
      l.part("every entity", l::entities);
      l.part("every block entity", l::tiles);
      l.part("the Nether and back", l::nether);
      l.part("death", l::death);
      l.part("leave and return", l::again);
      l.part("sent elsewhere", l::sent);
      String bad = s.stop();
      if (bad != null) m.report.add(Report.Level.ERROR, "session", "stops cleanly", bad, null);
    }
  }

  interface Step {
    void run() throws Exception;
  }

  /** One part of the session; when it can't go on, the next one still runs, as long as the player is there. */
  void part(String name, Step s) throws Exception {
    if (!only.isEmpty() && !only.contains(name)) return;
    long t = System.nanoTime();
    String end = "ok";
    var before = server.threads();
    if (a.disconnected != null) {
      a.report.add(Report.Level.ERROR, "session", "Anna was thrown out", "before " + name + ": " + a.disconnected, null);
      m.clients.remove(a);
      a.close();
      throw new Main.Failed("thrown out before " + name + ": " + a.disconnected);
    }
    try {
      s.run();
    } catch (Main.Failed e) {
      end = "did not get past: " + e.getMessage();
    }
    Main.out.printf("    %-22s %5.1f s  %s   [server: %s]%n", name, (System.nanoTime() - t) / 1e9, end, server.busy(before));
  }

  void enter(Client c) throws Exception {
    c.trace = new java.io.PrintWriter(server.dir.resolve("trace-" + c.name + ".txt").toFile());
    c.connect("127.0.0.1", server.port);
    if (!m.clients.contains(c)) m.clients.add(c);
    m.need(c.name + " joins", 30, () -> c.state == Client.State.PLAY && c.world != null);
    m.need(c.name + " gets a position and its chunk", 30, () -> c.loaded);
  }

  /** Runs a command and waits until its answer or its effect has had time to arrive. */
  String command(Client c, String text) throws Exception {
    int n = c.messages.size();
    c.command(text);
    m.until(1, () -> c.messages.size() > n);
    java.nio.file.Files.writeString(server.dir.resolve("commands.txt"), "/" + text + "\n    " + String.join(" | ", c.messages.subList(n, c.messages.size())) + "\n", java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
    return c.messages.size() > n ? c.messages.get(c.messages.size() - 1) : "";
  }

  void fallDown(Client c) throws Exception {
    for (int i = 0; i < 100 && !(c.onGround && i > 3); i++) step(c, 0, 0, 0);
  }

  void step(Client c, double dx, double dz, double up) throws Exception {
    c.move(dx, dz, up);
    int t = c.ticks;
    m.until(2, () -> c.ticks > t || c.disconnected != null);
  }

  BlockPos feet(Client c) {
    return BlockPos.containing(c.pos);
  }

  /** Whether a click does something else than placing what one holds. */
  static boolean answersClicks(BlockState s) {
    for (Class<?> c = s.getBlock().getClass(); c != net.minecraft.world.level.block.state.BlockBehaviour.class; c = c.getSuperclass())
      for (var m : c.getDeclaredMethods()) if (m.getName().equals("useWithoutItem") || m.getName().equals("useItemOn")) return true;
    return false;
  }

  /** A full block near Anna with room above it, to place something on: in a village there may be anything beside them. */
  BlockPos ground() throws Exception {
    BlockPos f = feet(a);
    for (int far = 2; far <= 3; far++)
      for (int y = 0; y >= -3; y--)
        for (int x = -far; x <= far; x++)
          for (int z = -far; z <= far; z++) {
            BlockPos q = f.offset(x, y, z);
            BlockState s = a.world.getBlockState(q);
            if (Math.max(Math.abs(x), Math.abs(z)) == far && !answersClicks(s) && s.isCollisionShapeFullBlock(a.world, q) && a.world.getBlockState(q.above()).isAir()) return q;
          }
    throw new Main.Failed("no block to place something on near " + f);
  }

  void digAndPlace() throws Exception {
    fallDown(a);
    m.expect("Anna stands on the ground", 1, () -> a.onGround);
    for (int i = 0; i < 30; i++) step(a, 0.15, 0.1, 0);
    // Dig the block beside the feet, one below, as long as the hand takes.
    BlockPos q = feet(a).offset(1, -1, 0);
    a.look(Vec3.atCenterOf(q));
    BlockState was = a.world.getBlockState(q);
    if (!was.isAir()) {
      a.dig(q, ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK);
      float hard = was.getDestroySpeed(a.world, q);
      m.run(Math.min(8, hard * 1.5 / 20 * 20 + 0.3));
      a.dig(q, ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK);
      m.expect("a dug block is gone", 2, () -> a.world.getBlockState(q).isAir() || !a.world.getFluidState(q).isEmpty());
      m.expect("digging is acknowledged", 2, () -> a.acked == a.sequence);
      m.run(1);
    }
    command(a, "gamemode creative");
    m.expect("creative mode arrives", 2, () -> a.gameMode == 1 && a.abilities.instabuild);
    a.send(new ServerboundSetCreativeModeSlotPacket(36, new ItemStack(Items.STONE, 64)));
    a.send(new ServerboundSetCarriedItemPacket(0));
    a.heldSlot = 0;
    BlockPos on = ground();
    a.use(on, Direction.UP);
    BlockState before = a.world.getBlockState(on);
    if (!before.isAir()) m.expect("a placed block appears", 2, () -> a.world.getBlockState(on.above()).is(Blocks.STONE) || a.world.getBlockState(on).is(Blocks.STONE));
    m.expect("placing is acknowledged", 2, () -> a.acked == a.sequence);
    BlockPos s = a.world.getBlockState(on.above()).is(Blocks.STONE) ? on.above() : on;
    a.dig(s, ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK);
    m.expect("creative breaks at once", 2, () -> !a.world.getBlockState(s).is(Blocks.STONE));
  }

  void click(Client c, int slot, int button) {
    ItemStack[] at = c.menu == 0 ? c.inventory : c.menuItems;
    ItemStack was = at[slot];
    ItemStack held = c.cursor;
    var changed = new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<net.minecraft.network.HashedStack>();
    boolean result = slot == 0;
    if (held.isEmpty()) {
      c.cursor = was;
      at[slot] = ItemStack.EMPTY;
    } else if (was.isEmpty() && !result) {
      at[slot] = button == 1 ? held.copyWithCount(1) : held;
      c.cursor = button == 1 ? held.copyWithCount(held.getCount() - 1) : ItemStack.EMPTY;
    }
    changed.put(slot, c.hashed(at[slot]));
    if (result && held.isEmpty())
      for (int i = 1; i <= (c.menu == 0 ? 4 : 9); i++)
        if (!at[i].isEmpty()) {
          at[i] = at[i].copyWithCount(at[i].getCount() - 1);
          changed.put(i, c.hashed(at[i]));
        }
    c.send(new ServerboundContainerClickPacket(c.menu, c.menu == 0 ? c.inventoryState : c.menuState, (short) slot, (byte) button, ContainerInput.PICKUP, changed, c.hashed(c.cursor)));
  }

  void craft() throws Exception {
    fallDown(a);
    command(a, "give @s minecraft:oak_planks 8");
    m.need("given items arrive in the inventory", 2, () -> a.inventory[36].is(Items.OAK_PLANKS) && a.inventory[36].getCount() == 8);
    // The two by two field of the inventory: a crafting table out of four planks.
    click(a, 36, 0);
    for (int i = 1; i <= 4; i++) click(a, i, 1);
    m.need("four planks show a crafting table", 2, () -> a.inventory[0].is(Items.CRAFTING_TABLE));
    click(a, 37, 0);
    m.run(0.2);
    click(a, 0, 0);
    m.run(0.3);
    click(a, 38, 0);
    m.run(0.3);
    m.expect("the crafted table lies where it was put", 1, () -> a.inventory[38].is(Items.CRAFTING_TABLE) && a.inventory[37].getCount() == 4 && a.inventory[1].isEmpty() && a.cursor.isEmpty());
    a.send(new ServerboundContainerClosePacket(0));
    BlockPos t = feet(a).offset(1, 0, 1);
    command(a, "setblock " + t.getX() + " " + t.getY() + " " + t.getZ() + " minecraft:crafting_table");
    m.need("the crafting table stands", 2, () -> a.world.getBlockState(t).is(Blocks.CRAFTING_TABLE));
    a.use(t, Direction.UP);
    m.need("its menu opens", 2, () -> a.menuType == MenuType.CRAFTING && a.menuState > 0);
    m.run(0.2);
    click(a, 38, 0);
    click(a, 5, 1);
    click(a, 2, 1);
    m.need("two planks show sticks", 2, () -> a.menuItems[0].is(Items.STICK) && a.menuItems[0].getCount() == 4);
    int id = a.menu;
    a.send(new ServerboundContainerClosePacket(id));
    a.menu = 0;
    a.menuType = null;
    m.run(0.3);
    // A chest, twice: the second time with things in it.
    command(a, "setblock " + t.getX() + " " + t.getY() + " " + t.getZ() + " minecraft:chest{Items:[{Slot:3b,id:\"minecraft:diamond\",count:5}]}");
    a.use(t, Direction.UP);
    m.expect("a chest opens with its contents", 2, () -> a.menuType == MenuType.GENERIC_9x3 && a.menuItems[3].is(Items.DIAMOND));
    a.send(new ServerboundContainerClosePacket(a.menu));
    a.menu = 0;
    a.menuType = null;
  }

  void fly() throws Exception {
    command(a, "gamemode creative");
    m.need("may fly", 2, () -> a.abilities.mayfly);
    a.abilities.flying = true;
    a.send(new ServerboundPlayerAbilitiesPacket(a.abilities));
    int seen = a.chunksSeen;
    int respawned = a.world.centerX;
    double startX = a.pos.x;
    for (int i = 0; i < 60 && a.pos.y < 150; i++) step(a, 0, 0, 1.6);
    // Under a roof.
    if (a.pos.y < 150) {
      command(a, "tp Anna ~ 150 ~");
      m.need("above the roofs", 2, () -> a.pos.y >= 149);
    }
    double way = 16 * 20;
    for (int i = 0; i < 400 && a.pos.x < startX + way && a.disconnected == null; i++) step(a, 1.09, 0, 0);
    m.expect("the server follows the flight", 3, () -> a.world.centerX - respawned >= 19);
    m.expect("all chunks in view after the flight", 20, () -> missing(a) == 0);
    m.expect("200 new chunks on the way", 0, () -> a.chunksSeen - seen >= 200);
  }

  /** Chunks within the view distance that the client does not have. */
  static int missing(Client c) {
    int n = 0;
    int r = c.world.radius;
    for (int x = -r; x <= r; x++)
      for (int z = -r; z <= r; z++)
        if (Math.hypot(Math.max(0, Math.abs(x) - 1), Math.max(0, Math.abs(z) - 1)) < r && !c.world.chunks.containsKey(World.key(c.world.centerX + x, c.world.centerZ + z))) n++;
    return n;
  }

  void together() throws Exception {
    enter(b);
    command(a, "gamemode creative Bert");
    m.need("Bert may fly", 2, () -> b.abilities.mayfly);
    b.abilities.flying = true;
    b.send(new ServerboundPlayerAbilitiesPacket(b.abilities));
    command(a, "tp Bert Anna");
    m.need("they see each other", 5, () -> a.world.entities.containsKey(b.me) && b.world.entities.containsKey(a.me));
    for (int i = 0; i < 40; i++) {
      double t = i * 0.3;
      a.yaw = i * 9;
      step(a, Math.cos(t) * 0.4, Math.sin(t) * 0.4, i % 10 == 0 ? 0.5 : 0);
    }
    m.expect("Bert sees Anna where she is", 3, () -> b.world.entities.get(a.me).pos.distanceTo(a.pos) < 0.001);
    a.say("Hello Bert");
    m.expect("chat arrives", 2, () -> has(b, "<Anna> Hello Bert") && has(a, "<Anna> Hello Bert"));
    command(a, "tell Bert psst");
    m.expect("a whisper arrives", 2, () -> has(b, "psst"));
    a.send(new ServerboundCommandSuggestionPacket(7, "/gamem"));
    m.expect("suggestions come", 2, () -> a.received.containsKey("play minecraft:command_suggestions"));
  }

  static boolean has(Client c, String text) {
    for (String s : c.messages) if (s.contains(text)) return true;
    return false;
  }

  static final String[] COMMANDS = {
    "time set noon", "weather rain", "weather thunder", "weather clear", "difficulty hard", "gamerule keep_inventory true",
    "xp add @s 30 levels", "effect give @a minecraft:speed 5 1", "effect give @s minecraft:absorption 5", "effect clear @a",
    "scoreboard objectives add points dummy \"Points\"", "scoreboard objectives setdisplay sidebar points",
    "scoreboard players set @a points 5", "scoreboard players display name Anna points \"Queen\"", "scoreboard players display numberformat Anna points blank",
    "scoreboard players reset Bert points", "scoreboard objectives modify points displayname \"More\"",
    "scoreboard objectives add life health", "scoreboard objectives setdisplay list life", "scoreboard objectives remove points",
    "team add red \"Reds\"", "team join red @a", "team modify red color red", "team modify red collisionRule never", "team leave Bert", "team remove red",
    "bossbar add test:bar \"Bar\"", "bossbar set test:bar players @a", "bossbar set test:bar value 40", "bossbar set test:bar color red",
    "bossbar set test:bar style notched_6", "bossbar set test:bar name \"New\"", "bossbar set test:bar visible false", "bossbar remove test:bar",
    "title @a times 5 10 5", "title @a title \"Title\"", "title @a subtitle \"Sub\"", "title @a actionbar \"Bar\"", "title @a clear", "title @a reset",
    "tellraw @a [{\"text\":\"click\",\"color\":\"#ff8800\",\"click_event\":{\"action\":\"run_command\",\"command\":\"help\"},\"hover_event\":{\"action\":\"show_item\",\"id\":\"minecraft:diamond_sword\",\"components\":{\"minecraft:damage\":3}}},{\"keybind\":\"key.jump\"},{\"selector\":\"@s\"},{\"score\":{\"name\":\"Anna\",\"objective\":\"life\"}}]",
    "playsound minecraft:entity.pig.ambient master @a", "playsound test:own master @a", "stopsound @a", "stopsound @a master minecraft:entity.pig.ambient",
    "particle minecraft:flame ~ ~1 ~ 0.5 0.5 0.5 0.1 20", "particle minecraft:dust{color:[1.0,0.2,0.1],scale:1.5} ~ ~ ~", "particle minecraft:block{block_state:\"minecraft:stone\"} ~ ~ ~",
    "particle minecraft:item{item:\"minecraft:apple\"} ~ ~ ~", "particle minecraft:vibration{destination:{type:\"minecraft:block\",pos:[0,64,0]},arrival_in_ticks:20} ~ ~ ~",
    "worldborder add 100", "worldborder set 5000", "worldborder set 6000 5", "worldborder center 10 10", "worldborder warning distance 7", "worldborder warning time 9",
    "attribute @s minecraft:max_health base set 30", "attribute @s minecraft:scale modifier add test:big 0.1 add_value", "attribute @s minecraft:scale modifier remove test:big",
    "advancement grant @s only minecraft:story/mine_stone", "advancement grant @s everything", "advancement revoke @s everything",
    "recipe give @s *", "recipe take @s *", "recipe give @s minecraft:stick",
    "give @s minecraft:diamond_sword[enchantments={\"minecraft:sharpness\":5},custom_name=\"Edge\",lore=[\"one\",\"two\"],unbreakable={}]",
    "give @s minecraft:written_book[written_book_content={title:\"T\",author:\"A\",pages:[\"p1\",\"p2\"]}]",
    "give @s minecraft:potion[potion_contents={potion:\"minecraft:swiftness\"}]", "give @s minecraft:bundle[bundle_contents=[{id:\"minecraft:stone\",count:3}]]",
    "give @s minecraft:shulker_box[container=[{slot:2,item:{id:\"minecraft:apple\",count:2}}]]", "give @s minecraft:player_head[profile=\"Anna\"]",
    "give @s minecraft:filled_map", "give @s minecraft:firework_rocket[fireworks={flight_duration:1,explosions:[{shape:\"star\",colors:[I;255]}]}]",
    "give @s minecraft:leather_chestplate[dyed_color=255,trim={pattern:\"minecraft:coast\",material:\"minecraft:gold\"}]", "enchant @s minecraft:unbreaking",
    "item replace entity @s armor.head with minecraft:golden_helmet", "item replace entity @s weapon.offhand with minecraft:shield",
    "tick rate 30", "tick rate 20", "tick freeze", "tick step 5", "tick unfreeze", "setworldspawn ~ ~ ~", "spawnpoint @s ~ ~ ~",
    "locate biome minecraft:plains", "seed", "list", "me waves", "say all", "teammsg x", "random roll 1..6", "forceload add ~ ~", "forceload remove all",
    "swing @s", "rotate @s 10 20", "damage @s 1", "posteffect", "dialog show @s {type:\"minecraft:notice\",title:\"N\"}", "dialog clear @s", "waypoint list",
    "waypoint modify @s color red", "fetchprofile name Anna", "version", "compute", "stopwatch create test:watch", "gamemode adventure", "gamemode spectator", "gamemode creative", "reload",
  };

  void commands() throws Exception {
    StringBuilder all = new StringBuilder();
    for (String c : COMMANDS) {
      if (a.disconnected != null) throw new Main.Failed("thrown out: " + a.disconnected);
      int n = a.messages.size();
      a.command(c);
      m.until(0.25, () -> a.messages.size() > n);
      all.append("/").append(c).append("\n    ").append(String.join(" | ", a.messages.subList(n, a.messages.size()))).append('\n');
    }
    java.nio.file.Files.writeString(server.dir.resolve("commands.txt"), all.toString(), java.nio.file.StandardOpenOption.APPEND);
    a.send(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.REQUEST_STATS));
    a.send(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.REQUEST_GAMERULE_VALUES));
    m.expect("statistics come", 2, () -> a.received.containsKey("play minecraft:award_stats"));
    m.run(1);
  }

  /** A platform in the air, so that nothing else is near. */
  BlockPos platform(String block) throws Exception {
    BlockPos p = feet(a).atY(200);
    command(a, "gamemode creative");
    a.abilities.flying = true;
    a.send(new ServerboundPlayerAbilitiesPacket(a.abilities));
    command(a, String.format("fill %d 199 %d %d 199 %d %s", p.getX() - 20, p.getZ() - 20, p.getX() + 20, p.getZ() + 20, block));
    command(a, String.format("tp @a %d 203 %d", p.getX(), p.getZ()));
    m.run(0.5);
    return p;
  }

  /** Whether this kind of packet comes within two seconds of doing something. */
  void brings(Client c, String type, Step s) throws Exception {
    int n = c.received.getOrDefault("play minecraft:" + type, 0);
    s.run();
    m.expect(type + " comes", 2, () -> c.received.getOrDefault("play minecraft:" + type, 0) > n);
  }

  /** Puts a thing into the empty hand. */
  void hold(Client c, String item) throws Exception {
    command(a, "item replace entity " + c.name + " weapon.mainhand with " + item);
    m.run(0.15);
  }

  void useItem(Client c) {
    c.send(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, ++c.sequence, c.yaw, c.pitch));
  }

  void interact(Client c, int entity, boolean sneaking) {
    c.send(new ServerboundInteractPacket(entity, InteractionHand.MAIN_HAND, new Vec3(0, 0.5, 0), sneaking));
  }

  /** Summons something beside Anna and gives its number. */
  int summon(String what, String where, String nbt) throws Exception {
    var before = new java.util.HashSet<>(a.world.entities.keySet());
    a.command("summon " + what + " " + where + " " + nbt);
    m.need(what + " is there", 3, () -> one(before, what) != 0);
    return one(before, what);
  }

  int one(java.util.Set<Integer> before, String what) {
    for (var e : a.world.entities.entrySet())
      if (!before.contains(e.getKey()) && BuiltInRegistries.ENTITY_TYPE.getKey(e.getValue().type).toString().equals(what)) return e.getKey();
    return 0;
  }

  /** What one does alone: items in the hand, blocks with a menu, questions to the server. */
  void things() throws Exception {
    BlockPos p = platform("minecraft:stone");
    command(a, "tp Anna " + p.getX() + " 200 " + p.getZ());
    command(a, "clear Anna");
    m.run(0.3);
    brings(a, "game_rule_values", () -> a.send(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.REQUEST_GAMERULE_VALUES)));
    brings(a, "pong_response", () -> a.send(new net.minecraft.network.protocol.ping.ServerboundPingRequestPacket(77)));
    brings(a, "select_advancements_tab", () -> a.send(new ServerboundSeenAdvancementsPacket(ServerboundSeenAdvancementsPacket.Action.OPENED_TAB, net.minecraft.resources.Identifier.parse("minecraft:story/root"))));
    a.command("gamemode survival");
    a.command("recipe give Anna *");
    m.need("recipes are known", 2, () -> !a.recipeIds.isEmpty());
    int recipe = a.recipeIds.iterator().next();
    brings(a, "place_ghost_recipe", () -> a.send(new ServerboundPlaceRecipePacket(0, new net.minecraft.world.item.crafting.display.RecipeDisplayId(recipe), false)));
    BlockPos q = new BlockPos(p.getX() + 2, 200, p.getZ());
    command(a, String.format("setblock %d 200 %d minecraft:chest", q.getX(), q.getZ()));
    brings(a, "open_screen", () -> a.use(q, Direction.WEST));
    brings(a, "container_close", () -> a.command(String.format("setblock %d 200 %d minecraft:air", q.getX(), q.getZ())));
    command(a, String.format("setblock %d 200 %d minecraft:furnace{Items:[{Slot:0b,id:\"minecraft:porkchop\",count:5},{Slot:1b,id:\"minecraft:coal\",count:2}]}", q.getX(), q.getZ()));
    brings(a, "container_set_data", () -> a.use(q, Direction.WEST));
    a.send(new ServerboundContainerClosePacket(a.menu));
    a.menu = 0;
    command(a, String.format("setblock %d 200 %d minecraft:oak_sign", q.getX(), q.getZ()));
    brings(a, "open_sign_editor", () -> a.use(q, Direction.WEST));
    brings(a, "block_entity_data", () -> a.send(new ServerboundSignUpdatePacket(q, List.of("one", "two", "", "four"), net.minecraft.world.level.block.entity.SignTextSlot.FRONT)));
    brings(a, "tag_query", () -> a.send(new ServerboundBlockEntityTagQueryPacket(5, q)));
    hold(a, "minecraft:written_book[written_book_content={title:\"T\",author:\"A\",pages:[\"page\"]}]");
    brings(a, "open_book", () -> useItem(a));
    hold(a, "minecraft:map");
    brings(a, "map_item_data", () -> useItem(a));
    hold(a, "minecraft:ender_pearl");
    brings(a, "cooldown", () -> useItem(a));
    m.run(1);
    brings(a, "chunks_biomes", () -> a.command(String.format("fillbiome %d 199 %d %d 205 %d minecraft:desert", p.getX(), p.getZ(), p.getX() + 8, p.getZ() + 8)));
    brings(a, "player_look_at", () -> a.command("tp Anna ~ ~ ~ facing " + p.getX() + " 210 " + p.getZ()));
    brings(a, "player_look_at", () -> a.command("rotate Anna facing " + p.getX() + " 200 " + p.getZ()));
    command(a, "gamemode creative");
    command(a, String.format("setblock %d 200 %d minecraft:test_instance_block", q.getX(), q.getZ()));
    brings(a, "test_instance_block_status", () -> a.send(new ServerboundTestInstanceBlockActionPacket(q, ServerboundTestInstanceBlockActionPacket.Action.INIT, new net.minecraft.world.level.block.entity.TestInstanceBlockEntity.Data(java.util.Optional.empty(), net.minecraft.core.Vec3i.ZERO, net.minecraft.world.level.block.Rotation.NONE, false, net.minecraft.world.level.block.entity.TestInstanceBlockEntity.Status.CLEARED, java.util.Optional.empty()))));
    command(a, String.format("setblock %d 200 %d minecraft:air", q.getX(), q.getZ()));
  }

  void mounts() throws Exception {
    BlockPos p = platform("minecraft:stone");
    command(a, "tp Anna " + p.getX() + " 200 " + p.getZ());
    command(a, "clear Anna");
    int villager = summon("minecraft:villager", "~2 ~ ~", "{NoAI:1b,VillagerData:{profession:\"minecraft:farmer\",level:2,type:\"minecraft:plains\"},Offers:{Recipes:[{buy:{id:\"minecraft:emerald\",count:1},sell:{id:\"minecraft:bread\",count:3},maxUses:9}]}}");
    brings(a, "merchant_offers", () -> interact(a, villager, false));
    a.send(new ServerboundContainerClosePacket(a.menu));
    a.menu = 0;
    int horse = summon("minecraft:horse", "~ ~ ~2", "{Tags:[\"mine\"],Tame:1b,NoAI:1b,equipment:{saddle:{id:\"minecraft:saddle\",count:1}}}");
    brings(a, "tag_query", () -> a.send(new ServerboundEntityTagQueryPacket(6, horse)));
    hold(a, "minecraft:lead");
    brings(a, "set_entity_link", () -> interact(a, horse, false));
    hold(a, "minecraft:diamond_sword[enchantments={\"minecraft:sharpness\":5}]");
    brings(a, "animate", () -> a.send(new ServerboundAttackPacket(horse)));
    hold(a, "minecraft:air");
    a.command("ride Anna mount @e[tag=mine,limit=1]");
    m.need("sits on the horse", 2, () -> a.world.entities.get(a.me).vehicle == horse);
    var self = net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket.Action.OPEN_INVENTORY;
    brings(a, "mount_screen_open", () -> a.send(playerCommand(a, self)));
    a.send(new ServerboundContainerClosePacket(a.menu));
    a.menu = 0;
    brings(a, "teleport_entity", () -> a.command("tp @e[tag=mine,limit=1] ~3 ~ ~"));
    a.command("ride Anna dismount");
    m.run(0.3);
    int boat = summon("minecraft:oak_boat", "~ ~ ~-2", "{Tags:[\"boat\"]}");
    a.command("ride Anna mount @e[tag=boat,limit=1]");
    m.need("sits in the boat", 2, () -> a.world.entities.get(a.me).vehicle == boat);
    Vec3 at = a.world.entities.get(boat).pos;
    // Farther than anything may go at once: the server puts it back.
    brings(a, "move_vehicle", () -> a.send(new ServerboundMoveVehiclePacket(net.minecraft.core.PositionAndRotation.of(at.add(150, 0, 0), 0, 0), true)));
    a.command("ride Anna dismount");
    a.command("gamemode spectator");
    m.run(0.3);
    brings(a, "set_camera", () -> a.command("spectate @e[tag=mine,limit=1] Anna"));
    brings(a, "set_camera", () -> a.command("spectate"));
    a.command("gamemode creative");
    command(a, "tp Anna " + p.getX() + " 200 " + p.getZ());
    brings(a, "projectile_power", () -> a.command("summon minecraft:fireball ~ ~20 ~ {acceleration_power:0.05d,Motion:[0.0,0.3,0.0]}"));
    brings(a, "add_transient_block", () -> a.command("summon minecraft:falling_block ~4 ~3 ~ {BlockState:{Name:\"minecraft:sand\"}}"));
    a.command("gamemode survival");
    // Far enough to live through it.
    brings(a, "add_entity_motion", () -> a.command("summon minecraft:tnt ~5 ~ ~ {fuse:3}"));
    a.command("effect give Anna minecraft:instant_health 1 5");
    m.run(1.2);
    brings(a, "player_combat_enter", () -> a.command("damage Anna 1 minecraft:mob_attack by @e[tag=mine,limit=1]"));
    m.run(1);
    brings(a, "hurt_animation", () -> a.command("damage Anna 1 minecraft:mob_attack by @e[tag=mine,limit=1]"));
    a.command("gamemode creative");
    a.command("kill @e[type=!player]");
    m.run(1.5);
  }

  static ServerboundPlayerCommandPacket playerCommand(Client c, ServerboundPlayerCommandPacket.Action what) throws Exception {
    // It takes the number from an entity, and there is none here.
    var b = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
    b.writeVarInt(c.me);
    b.writeEnum(what);
    b.writeVarInt(0);
    return ServerboundPlayerCommandPacket.STREAM_CODEC.decode(b);
  }

  /** What one only sees of others. */
  void near() throws Exception {
    BlockPos p = platform("minecraft:dirt");
    command(a, "tp Anna " + p.getX() + " 200 " + p.getZ());
    command(a, "tp Bert " + (p.getX() + 3) + " 200 " + p.getZ());
    command(a, "gamemode survival Bert");
    command(a, "clear Bert");
    m.need("Bert is near", 3, () -> a.world.entities.containsKey(b.me) && b.gameMode == 0 && b.pos.distanceTo(a.pos) < 5);
    BlockPos q = feet(b).offset(1, -1, 0);
    brings(a, "block_destruction", () -> b.dig(q, ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK));
    b.dig(q, ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK);
    hold(b, "minecraft:goat_horn[instrument=\"minecraft:ponder_goat_horn\"]");
    brings(a, "sound_entity", () -> useItem(b));
    // The bar that shows where the others are.
    command(a, "tp Bert ~60 ~ ~");
    command(a, "gamemode creative Bert");
    m.expect("waypoint comes", 2, () -> a.received.containsKey("play minecraft:waypoint"));
    command(a, "tp Bert Anna");
  }

  /** What a server sends only when asked for, or when a client is wrong. */
  void rare() throws Exception {
    BlockPos p = platform("minecraft:stone");
    command(a, "tp Bert ~15 200 ~15");
    command(a, "clear Anna");
    command(a, String.format("tp Anna %.1f 200 %.1f", p.getX() + 0.5, p.getZ() + 0.5));
    command(a, "gamemode survival Anna");
    brings(a, "take_item_entity", () -> a.command("summon minecraft:item ~ ~ ~ {Item:{id:\"minecraft:stick\",count:3}}"));
    m.expect("the item is in the inventory", 1, () -> a.inventory[36].is(Items.STICK) && a.inventory[36].getCount() == 3);
    // The client says that its hand stays empty: the server must tell it what it holds.
    var none = new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<net.minecraft.network.HashedStack>();
    brings(a, "set_cursor_item", () -> a.send(new ServerboundContainerClickPacket(0, a.inventoryState, (short) 36, (byte) 0, ContainerInput.PICKUP, none, a.hashed(ItemStack.EMPTY))));
    m.expect("the cursor holds what was picked up", 1, () -> a.cursor.is(Items.STICK) && a.cursor.getCount() == 3 && a.inventory[36].isEmpty());
    a.send(new ServerboundContainerClosePacket(0));
    m.run(0.3);
    brings(a, "debug_sample", () -> a.send(new ServerboundDebugSubscriptionRequestPacket(java.util.Set.of(net.minecraft.util.debug.DebugSubscriptions.DEDICATED_SERVER_TICK_TIME))));
    a.send(new ServerboundDebugSubscriptionRequestPacket(java.util.Set.of()));
    command(a, "gamemode creative Anna");
    String made = command(a, "test create minecraft:realclient 3 3 3");
    m.expect("a test is made", 0, () -> made.contains("realclient"));
    m.run(0.5);
    BlockPos t = a.world.find(Blocks.TEST_INSTANCE_BLOCK);
    if (t == null) throw new Main.Failed("the test instance block can't be seen");
    // Looks down at the floor of the test, which begins one block behind its block.
    a.abilities.flying = true;
    a.send(new ServerboundPlayerAbilitiesPacket(a.abilities));
    command(a, String.format("tp Anna %.1f %d %.1f 0 90", t.getX() + 1.5, t.getY() + 3, t.getZ() + 2.5));
    m.run(0.3);
    brings(a, "game_test_highlight_pos", () -> command(a, "test pos here"));
    command(a, "test clearall 50");
    m.run(0.3);
    m.expect("no test is left", 1, () -> a.world.find(Blocks.TEST_INSTANCE_BLOCK) == null);
  }

  void entities() throws Exception {
    BlockPos p = platform("minecraft:stone");
    List<EntityType<?>> made = new ArrayList<>();
    int i = 0;
    for (EntityType<?> t : BuiltInRegistries.ENTITY_TYPE) {
      String id = BuiltInRegistries.ENTITY_TYPE.getKey(t).toString();
      if (id.endsWith(":player") || id.endsWith("fishing_bobber") || id.endsWith("ender_dragon") || id.endsWith(":wither") || id.endsWith("lightning_bolt") || id.endsWith("tnt")) continue;
      a.command(String.format("summon %s %d 200 %d {NoAI:1b,Invulnerable:1b}", id, p.getX() - 18 + i % 13 * 3, p.getZ() - 18 + i / 13 * 3));
      made.add(t);
      i++;
      if (i % 10 == 0) m.run(0.15);
    }
    m.run(2);
    List<String> never = new ArrayList<>();
    // What vanilla never tells of has no range.
    for (EntityType<?> t : made) if (t.clientTrackingRange() != 0 && !a.shown.contains(t)) never.add(BuiltInRegistries.ENTITY_TYPE.getKey(t).getPath());
    if (!never.isEmpty()) m.report.add(Report.Level.ODD, "session", "summoned entities that were not seen", never.toString(), null);
    same("after the entities");
    a.command("kill @e[type=!player]");
    a.command("summon minecraft:lightning_bolt ~5 ~ ~");
    a.command("summon minecraft:tnt ~8 ~-2 ~ {fuse:10}");
    int horse = summon("minecraft:horse", "~2 ~-3 ~", "{Tame:1b,Tags:[\"mine\"]}");
    m.run(1.5);
    if (a.world.entities.containsKey(horse)) {
      a.command("ride @s mount @e[tag=mine,limit=1]");
      m.expect("sits on the horse", 2, () -> a.world.entities.get(a.me).vehicle == horse);
      a.command("ride @s dismount");
      m.run(0.3);
      a.send(new ServerboundAttackPacket(horse));
      a.command("damage @e[tag=mine,limit=1] 3");
      m.run(0.5);
    }
    a.command("kill @e[type=!player]");
    m.expect("killed entities go away", 4, () -> a.world.entities.values().stream().noneMatch(e -> net.minecraft.world.entity.LivingEntity.class.isAssignableFrom(Game.entityClass.get(e.type)) && !BuiltInRegistries.ENTITY_TYPE.getKey(e.type).getPath().equals("player")));
  }

  void tiles() throws Exception {
    BlockPos p = platform("minecraft:stone");
    int i = 0;
    List<BlockPos> at = new ArrayList<>();
    List<Block> want = new ArrayList<>();
    for (Block k : BuiltInRegistries.BLOCK) {
      if (!(k instanceof EntityBlock) || k == Blocks.MOVING_PISTON || k == Blocks.END_PORTAL || k == Blocks.END_GATEWAY) continue;
      String id = BuiltInRegistries.BLOCK.getKey(k).toString();
      if (k == Blocks.CONDUIT) id += "[waterlogged=false]"; // its water would wash the others away
      BlockPos q = new BlockPos(p.getX() - 19 + i % 20 * 2, 200, p.getZ() - 19 + i / 20 * 2);
      a.command(String.format("setblock %d %d %d %s", q.getX(), q.getY(), q.getZ(), id));
      at.add(q);
      want.add(k);
      if (++i % 20 == 0) m.run(0.15);
    }
    m.run(1);
    List<String> not = new ArrayList<>();
    for (int j = 0; j < at.size(); j++) if (!a.world.getBlockState(at.get(j)).is(want.get(j))) not.add(BuiltInRegistries.BLOCK.getKey(want.get(j)).getPath());
    if (!not.isEmpty()) m.report.add(Report.Level.ODD, "session", "block entities that did not stay", not.toString(), null);
    same("after the block entities");
  }

  /** Vanilla changes these at random ticks with flags 260 (or 4) and never tells the clients who are there: their age or stage may differ. */
  static boolean quiet(Block k) {
    return k instanceof net.minecraft.world.level.block.SugarCaneBlock || k instanceof net.minecraft.world.level.block.CactusBlock
        || k instanceof net.minecraft.world.level.block.SaplingBlock || k instanceof net.minecraft.world.level.block.FireBlock;
  }

  /** What Anna saw change step by step has to be what a player gets who comes now. */
  void same(String when) throws Exception {
    Client c = new Client("Cleo", m.report);
    enter(c);
    a.command("gamemode spectator Cleo");
    a.command("tp Cleo Anna");
    if (!m.until(15, () -> c.world.name.equals(a.world.name) && c.pos.distanceTo(a.pos) < 40 && missing(c) == 0)) m.report.add(Report.Level.ERROR, "session", "a third player gets all chunks", when + ": " + missing(c) + " missing", null);
    a.command("tick freeze");
    m.run(1);
    int blocks = 0;
    String first = "";
    for (var e : c.world.chunks.entrySet()) {
      World.Chunk mine = a.world.chunks.get(e.getKey());
      if (mine == null) continue;
      for (int s = 0; s < mine.sections.length; s++)
        for (int k = 0; k < 4096; k++) {
          BlockState x = mine.sections[s].getBlockState(k & 15, k >> 8, k >> 4 & 15);
          BlockState y = e.getValue().sections[s].getBlockState(k & 15, k >> 8, k >> 4 & 15);
          if (x != y && !(quiet(x.getBlock()) && x.getBlock() == y.getBlock()) && blocks++ == 0)
            first = (net.minecraft.world.level.ChunkPos.getX(e.getKey()) * 16 + (k & 15)) + " " + (a.world.getMinY() + s * 16 + (k >> 8)) + " " + (net.minecraft.world.level.ChunkPos.getZ(e.getKey()) * 16 + (k >> 4 & 15)) + ": Anna has " + x + ", a newcomer " + y;
        }
      if (!mine.tiles.equals(e.getValue().tiles)) {
        Map<BlockPos, Object> x = new HashMap<>(mine.tiles);
        Map<BlockPos, Object> y = new HashMap<>(e.getValue().tiles);
        x.entrySet().removeAll(e.getValue().tiles.entrySet());
        y.entrySet().removeAll(mine.tiles.entrySet());
        x.keySet().removeIf(q -> !(a.world.getBlockState(q).getBlock() instanceof EntityBlock));
        // The client makes these itself when the block appears; only what a newcomer lacks is wrong.
        if (!x.isEmpty()) m.report.add(Report.Level.ERROR, "session", "a newcomer lacks block entities", when + ": " + x, null);
      }
    }
    if (blocks > 0) m.report.add(Report.Level.ERROR, "session", "a newcomer sees other blocks", when + ": " + blocks + ", first at " + first, null);
    for (var e : c.world.entities.entrySet()) {
      World.Seen x = a.world.entities.get(e.getKey());
      if (e.getKey() == c.me || e.getKey() == a.me) continue;
      if (x == null) {
        if (e.getValue().pos.distanceTo(a.pos) < 40 && !BuiltInRegistries.ENTITY_TYPE.getKey(e.getValue().type).getPath().equals("player"))
          m.report.add(Report.Level.ERROR, "session", "a newcomer sees an entity Anna does not", when + ": " + e.getValue().type, null);
        continue;
      }
      e.getValue().data.forEach((k, v) -> {
        Object mine = x.data.get(k);
        if (mine == null || !text(mine).equals(text(v))) m.report.add(Report.Level.ERROR, "session", "a newcomer sees other entity data", when + ": " + x.type + " field " + k + " Anna has " + mine + ", a newcomer " + v, null);
      });
      if (x.pos.distanceTo(e.getValue().pos) > 0.01)
        m.report.add(Report.Level.ERROR, "session", "a newcomer sees an entity elsewhere", when + ": " + x.type + " Anna has " + x.pos + ", a newcomer " + e.getValue().pos, null);
    }
    a.command("tick unfreeze");
    c.close();
    m.clients.remove(c);
    m.expect("a player who left goes away", 5, () -> !a.world.entities.containsKey(c.me) && !a.players.containsKey(c.id));
  }

  static String text(Object o) {
    if (o instanceof ItemStack s) return s + " " + s.getComponentsPatch();
    // Some particles have no words of their own.
    if (o instanceof net.minecraft.core.particles.ParticleOptions p)
      return net.minecraft.core.particles.ParticleTypes.CODEC.encodeStart(Game.vanilla.createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE), p).toString();
    if (o instanceof List<?> l) return l.stream().map(Life::text).toList().toString();
    return String.valueOf(o);
  }

  void nether() throws Exception {
    Vec3 home = a.pos;
    BlockPos p = feet(a).atY(200);
    command(a, String.format("fill %d 200 %d %d 204 %d minecraft:air", p.getX() - 19, p.getZ() - 19, p.getX() + 20, p.getZ() + 20));
    command(a, String.format("fill %d 200 %d %d 204 %d minecraft:obsidian", p.getX(), p.getZ() + 3, p.getX() + 3, p.getZ() + 3));
    command(a, String.format("fill %d 201 %d %d 203 %d minecraft:nether_portal", p.getX() + 1, p.getZ() + 3, p.getX() + 2, p.getZ() + 3));
    command(a, "gamemode creative");
    a.abilities.flying = true;
    a.send(new ServerboundPlayerAbilitiesPacket(a.abilities));
    command(a, String.format("tp @s %f 201 %f", p.getX() + 2.0, p.getZ() + 2.0));
    m.run(0.3);
    for (int i = 0; i < 10 && a.world.name.endsWith("overworld"); i++) step(a, 0, 0.15, 0);
    m.need("the portal leads to the Nether", 20, () -> a.world.name.equals("minecraft:the_nether"));
    m.need("the Nether loads", 20, () -> a.loaded);
    m.run(1);
    command(a, "execute in minecraft:overworld run tp @s " + home.x + " " + home.y + " " + home.z);
    m.need("back in the overworld", 10, () -> a.world.name.equals("minecraft:overworld") && a.loaded);
    command(a, "execute in minecraft:the_end run tp @s 100 60 0");
    m.need("the End loads", 20, () -> a.world.name.equals("minecraft:the_end") && a.loaded);
    m.run(1);
    command(a, "execute in minecraft:overworld run tp @s " + home.x + " " + home.y + " " + home.z);
    m.need("back again", 10, () -> a.world.name.equals("minecraft:overworld") && a.loaded);
  }

  void death() throws Exception {
    int n = a.respawns;
    command(a, "gamemode survival");
    // A fight begins only with somebody who lives.
    command(a, "damage Anna 1 minecraft:mob_attack by Bert");
    brings(a, "player_combat_end", () -> a.command("kill @s"));
    m.need("dies", 3, () -> a.dead);
    m.run(0.5);
    a.send(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
    m.need("comes back to life", 10, () -> a.respawns > n && a.health > 0 && a.positioned);
    m.run(1);
  }

  void sent() throws Exception {
    if (b.disconnected != null || !m.clients.contains(b)) return;
    b.command("transfer localhost 1");
    m.expect("transfer comes", 2, () -> b.received.containsKey("play minecraft:transfer"));
  }

  void again() throws Exception {
    java.nio.file.Files.copy(server.dir.resolve("trace-Anna.txt"), server.dir.resolve("trace-Anna-before.txt"));
    command(a, "gamemode creative");
    command(a, "clear @s");
    command(a, "give @s minecraft:diamond 7");
    m.run(1);
    Vec3 was = a.pos;
    a.close();
    m.clients.remove(a);
    m.run(1);
    Client c = m.client("Anna");
    enter(c);
    m.expect("returns to the same place", 2, () -> c.pos.distanceTo(was) < 0.5);
    m.expect("has the same things", 2, () -> java.util.Arrays.stream(c.inventory).anyMatch(s -> s.is(Items.DIAMOND) && s.getCount() == 7));
    m.expect("is in the same game mode", 2, () -> c.gameMode == 1);
    m.run(1);
  }
}
