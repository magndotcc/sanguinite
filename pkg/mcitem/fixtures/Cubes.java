// Records what vanilla 26.4.1's sulfur cube does with the `location_based_effects` of its block's archetypes.
//
// Compile together with Vanilla.java, Loot.java and Effects.java; run: Cubes OUT_DIR. Writes cubes.tsv:
//   list  snbt                    the effects of one archetype, in their order; the third is empty
//   cube  situation steps         -> per step: events # modifiers on the two attributes ; next ints
// A step is `kind,ground,block it stands on,archetypes,new ones,block under it`: 0 the cube came to another block, 1 it has another block.
import java.io.PrintWriter;
import java.lang.reflect.Method;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.monster.cubemob.SulfurCube;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.*;
import net.minecraft.world.item.enchantment.effects.EnchantmentLocationBasedEffect;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

public class Cubes extends Effects {
  static final List<SulfurCubeArchetype> KINDS_OF = new ArrayList<>();
  /** The item with number `m` has the archetypes with the bits of `m`; the first is air. */
  static final List<Item> BLOCKS = List.of(Items.AIR, Items.STONE, Items.DIRT, Items.COBBLESTONE, Items.OAK_PLANKS, Items.SAND, Items.GRAVEL, Items.GLASS,
      Items.BRICKS, Items.ICE, Items.CLAY, Items.PUMPKIN, Items.OBSIDIAN, Items.GOLD_BLOCK, Items.IRON_BLOCK, Items.MELON, Items.GRANITE, Items.DIORITE,
      Items.ANDESITE, Items.BASALT, Items.TUFF, Items.CALCITE, Items.BLACKSTONE, Items.END_STONE, Items.NETHERRACK, Items.SOUL_SAND, Items.MUD, Items.PRISMARINE,
      Items.SEA_LANTERN, Items.GLOWSTONE, Items.BOOKSHELF, Items.HAY_BLOCK);

  static class Cube extends SulfurCube {
    Cube() { super(EntityTypes.SULFUR_CUBE, arena); }
    @Override protected void registerGoals() {}
    @Override public List<SulfurCubeArchetype> matchingArchetypes(ItemStack s) {
      List<SulfurCubeArchetype> out = new ArrayList<>();
      int mask = Math.max(BLOCKS.indexOf(s.getItem()), 0);
      for (int k = 0; k < KINDS_OF.size(); k++) if ((mask >> k & 1) != 0) out.add(KINDS_OF.get(k));
      return out;
    }
  }

  static List<ConditionalEffect<EnchantmentLocationBasedEffect>> of(String enchantment) {
    return access.lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(ResourceKey.create(Registries.ENCHANTMENT, Identifier.withDefaultNamespace(enchantment)))
        .value().getEffects(EnchantmentEffectComponents.LOCATION_CHANGED);
  }

  static void kind(List<ConditionalEffect<EnchantmentLocationBasedEffect>> list) {
    SulfurCubeArchetype a = access.lookupOrThrow(Registries.SULFUR_CUBE_ARCHETYPE).getOrThrow(ResourceKey.create(Registries.SULFUR_CUBE_ARCHETYPE, Identifier.withDefaultNamespace("cold"))).value();
    a = new SulfurCubeArchetype(a.items(), List.of(), false, Optional.empty(), Optional.empty(), a.knockbackModifiers(), a.soundSettings(), list);
    KINDS_OF.add(a);
    Tag t = SulfurCubeArchetype.DIRECT_CODEC.encodeStart(access.createSerializationContext(NbtOps.INSTANCE), a).getOrThrow();
    Tag of = ((CompoundTag) t).get("location_based_effects");
    line("list", of == null ? "" : of.toString());
  }

  public static void main(String[] args) throws Exception {
    load();
    world = World.make();
    Vanilla.set(world, "environmentAttributes", net.minecraft.world.attribute.EnvironmentAttributeSystem.builder().build());
    arena = Arena.of(world);
    arena.biome = access.lookupOrThrow(Registries.BIOME).getOrThrow(net.minecraft.world.level.biome.Biomes.PLAINS);
    arena.block = arena.up = arena.down = Blocks.AIR.defaultBlockState();
    other = Cube::new;
    Method moved = SulfurCube.class.getDeclaredMethod("onChangedBlock", net.minecraft.server.level.ServerLevel.class, net.minecraft.core.BlockPos.class);
    Method changed = SulfurCube.class.getDeclaredMethod("collectEquipmentChanges", Map.class);
    moved.setAccessible(true);
    changed.setAccessible(true);
    try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(Path.of(args[0], "cubes.tsv")))) {
      out = w;
      List<ConditionalEffect<EnchantmentLocationBasedEffect>> cold =
          access.lookupOrThrow(Registries.SULFUR_CUBE_ARCHETYPE).getOrThrow(ResourceKey.create(Registries.SULFUR_CUBE_ARCHETYPE, Identifier.withDefaultNamespace("cold"))).value().locationBasedEffects();
      List<ConditionalEffect<EnchantmentLocationBasedEffect>> both = new ArrayList<>(of("soul_speed"));
      both.addAll(cold);
      kind(cold);
      kind(of("soul_speed"));
      kind(List.of());
      kind(of("frost_walker"));
      // Its effects are equal to those of the first two.
      kind(both);
      for (int n = 0; n < 600; n++) {
        StringBuilder o = new StringBuilder();
        weather(o);
        self = thing("this", o, 6, 0);
        attacker = direct = null;
        LivingEntity e = (LivingEntity) self;
        EntityEquipment worn = (EntityEquipment) Vanilla.get(e, "equipment");
        StringBuilder steps = new StringBuilder(), res = new StringBuilder();
        int mask = 0;
        for (int k = 0; k < 12; k++) {
          boolean ground = r.nextInt(4) != 0, swap = k == 0 || r.nextInt(4) == 0;
          BlockState floor = pick(List.of(Blocks.STONE, Blocks.SOUL_SAND, Blocks.SOUL_SAND, Blocks.WATER, Blocks.WATER)).defaultBlockState();
          land(e, ground);
          arena.down = floor;
          int fresh = 0;
          events.setLength(0);
          if (swap) {
            int next = r.nextInt(32);
            if (next == mask) next = (next + 1) % 32;
            fresh = next & ~mask;
            Map<EquipmentSlot, ItemStack> last = new EnumMap<>(EquipmentSlot.class);
            for (EquipmentSlot s : EquipmentSlot.values()) last.put(s, ItemStack.EMPTY);
            last.put(EquipmentSlot.BODY, new ItemStack(BLOCKS.get(mask)));
            worn.set(EquipmentSlot.BODY, new ItemStack(BLOCKS.get(next)));
            changed.invoke(e, last);
            mask = next;
          } else moved.invoke(e, arena, AT);
          steps.append(k > 0 ? "|" : "").append(swap ? 1 : 0).append(',').append(ground ? 1 : 0).append(',').append(Block.getId(arena.getBlockState(e.getBlockPosBelowThatAffectsMyMovement())))
              .append(',').append(mask).append(',').append(fresh).append(',').append(Block.getId(floor));
          res.append(k > 0 ? "/" : "").append(events).append('#').append(modifiers(e));
        }
        line("cube", o, steps, res, after());
      }
    }
    System.err.println("done");
  }
}
