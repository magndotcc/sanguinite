// Makes nbt_ops.tsv: what vanilla's NBT paths, `compareNbt`, `equals` and pretty printer answer for random
// tags. Run: tools/java -Xmx1g -cp "$(cat /tmp/mc-oracle/classpath.txt)" TagOps.java COUNT SEED OUT
// A row: operation, path, root tag, argument tag, answer, root tag afterwards.
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.serialization.JsonOps;
import java.io.PrintWriter;
import java.nio.file.*;
import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.commands.arguments.NbtPathArgument;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.*;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.Bootstrap;

public class TagOps {
    static Random r;
    static final String[] KEYS = {"a", "b", "c", "Items", "d e", "\"q", "x.y"};

    static Tag number() {
        int v = r.nextInt(4) == 0 ? r.nextInt() : r.nextInt(4) - 1;
        return switch (r.nextInt(8)) {
            case 0 -> ByteTag.valueOf((byte) v);
            case 1 -> ShortTag.valueOf((short) v);
            case 2, 3 -> IntTag.valueOf(v);
            case 4 -> LongTag.valueOf(r.nextInt(3) == 0 ? r.nextLong() : v);
            case 5 -> FloatTag.valueOf(r.nextInt(3) == 0 ? v * 1.7f : v);
            case 6 -> DoubleTag.valueOf(r.nextInt(3) == 0 ? r.nextDouble() * v : r.nextInt(9) == 0 ? -0.0 : v);
            default -> IntTag.valueOf(v);
        };
    }

    static Tag tag(int depth) {
        int k = r.nextInt(depth <= 0 ? 6 : 14);
        if (k < 4) return number();
        if (k == 4) return StringTag.valueOf(new String[]{"", "hi", "it's", "\"both' \\", "tab\tand\nline", "é\u0001"}[r.nextInt(6)]);
        if (k == 5) {
            int n = r.nextInt(4);
            switch (r.nextInt(3)) {
                case 0: { byte[] a = new byte[n]; for (int i = 0; i < n; i++) a[i] = (byte) (r.nextInt(4) - 1); return new ByteArrayTag(a); }
                case 1: { int[] a = new int[n]; for (int i = 0; i < n; i++) a[i] = r.nextInt(4) - 1; return new IntArrayTag(a); }
                default: { long[] a = new long[n]; for (int i = 0; i < n; i++) a[i] = r.nextInt(4) - 1; return new LongArrayTag(a); }
            }
        }
        if (k < 9) {
            ListTag l = new ListTag();
            int n = r.nextInt(5);
            boolean same = r.nextBoolean();
            for (int i = 0; i < n; i++) l.add(same ? compound(depth - 1) : tag(depth - 1));
            return l;
        }
        return compound(depth - 1);
    }

    static CompoundTag compound(int depth) {
        CompoundTag c = new CompoundTag();
        int n = r.nextInt(5);
        for (int i = 0; i < n; i++) c.put(KEYS[r.nextInt(r.nextInt(3) == 0 ? KEYS.length : 4)], tag(depth));
        return c;
    }

    // A path that often fits: steps are taken from what is there.
    static String path(Tag t) {
        StringBuilder b = new StringBuilder();
        int n = 1 + r.nextInt(4);
        for (int i = 0; i < n; i++) {
            Tag next = null;
            boolean wild = r.nextInt(4) == 0;
            boolean list = t instanceof CollectionTag ? !wild : t instanceof CompoundTag ? wild && r.nextBoolean() : r.nextBoolean();
            if (i == 0 && r.nextInt(12) == 0) {
                b.append(like(t instanceof CompoundTag c ? c : new CompoundTag()));
                next = t;
            } else if (list) {
                CollectionTag l = t instanceof CollectionTag x ? x : new ListTag();
                int k = r.nextInt(3);
                if (k == 0) {
                    b.append("[]");
                    if (!l.isEmpty()) next = l.get(0);
                } else if (k == 1) {
                    int at = r.nextInt(l.size() + 2);
                    b.append("[").append(r.nextInt(3) == 0 ? at - l.size() - 1 : at).append("]");
                    if (at < l.size()) next = l.get(at);
                } else {
                    Tag e = l.isEmpty() ? null : l.get(r.nextInt(l.size()));
                    b.append("[").append(like(e instanceof CompoundTag c ? c : new CompoundTag())).append("]");
                    next = e;
                }
            } else {
                if (i > 0) b.append(".");
                CompoundTag c = t instanceof CompoundTag x ? x : new CompoundTag();
                String key = KEYS[r.nextInt(4)];
                if (!c.isEmpty() && !wild) key = new ArrayList<>(c.keySet()).get(r.nextInt(c.size()));
                b.append(key.matches("[a-zA-Z]+") ? key : StringTag.quoteAndEscape(key));
                next = c.get(key);
                if (r.nextInt(5) == 0) b.append(like(next instanceof CompoundTag x ? x : new CompoundTag()));
            }
            t = next;
        }
        return b.toString();
    }

    static String like(CompoundTag c) {
        CompoundTag out = new CompoundTag();
        for (String k : c.keySet()) if (r.nextInt(3) == 0) out.put(k, r.nextInt(6) == 0 ? number() : c.get(k).copy());
        return out.toString();
    }

    static String error(CommandSyntaxException e) {
        TranslatableContents t = (TranslatableContents) ((Component) e.getRawMessage()).getContents();
        StringBuilder b = new StringBuilder("error ").append(t.getKey());
        for (Object a : t.getArgs()) b.append(" | ").append(a instanceof Component c ? c.getString() : a.toString());
        return b.toString();
    }

    static String list(Collection<Tag> l) {
        ListTag out = new ListTag();
        out.addAll(l);
        return out.toString();
    }

    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        int count = Integer.parseInt(args[0]);
        r = new Random(Long.parseLong(args[1]));
        PrintWriter out = new PrintWriter(Files.newBufferedWriter(Path.of(args[2])));
        String[] ops = {"get", "count", "set", "remove", "insert", "merge", "like", "equal", "pretty"};
        for (int i = 0; i < count; i++) {
            Tag root = r.nextInt(10) == 0 ? tag(3) : compound(4);
            String before = root.toString();
            // Read back, so that keys went in in the order of the text, and copied as commands do: the parser shares empty compounds.
            root = TagParser.create(NbtOps.INSTANCE).parseFully(before).copy();
            String op = ops[i % ops.length];
            String path = path(root);
            Tag arg = r.nextInt(3) == 0 ? number() : tag(2);
            if (op.equals("merge") && r.nextInt(4) != 0) arg = compound(2);
            if (op.equals("like") || op.equals("equal")) {
                arg = root.copy();
                if (arg instanceof CompoundTag c && r.nextInt(3) != 0) arg = op.equals("like") ? TagParser.parseCompoundFully(like(c)) : c.merge(compound(1));
            }
            String argText = arg.toString();
            String answer;
            NbtPathArgument.NbtPath p = NbtPathArgument.nbtPath().parse(new StringReader(path));
            int index = r.nextInt(6) - 3;
            try {
                answer = switch (op) {
                    case "get" -> list(p.get(root));
                    case "count" -> "" + p.countMatching(root);
                    case "set" -> "" + p.set(root, arg);
                    case "remove" -> "" + p.remove(root);
                    case "insert" -> "" + p.insert(index, (CompoundTag) (root instanceof CompoundTag ? root : (root = new CompoundTag())), arg instanceof ListTag l ? new ArrayList<>(l) : List.of(arg));
                    case "merge" -> {
                        if (!(root instanceof CompoundTag)) root = new CompoundTag();
                        // The body of `data modify .. merge`.
                        if (!(arg instanceof CompoundTag from)) yield "skip";
                        CompoundTag all = new CompoundTag();
                        all.merge(from);
                        int changed = 0;
                        String bad = null;
                        for (Tag t : p.getOrCreate(root, CompoundTag::new)) {
                            if (!(t instanceof CompoundTag c)) { bad = "error commands.data.modify.expected_object | " + t; break; }
                            CompoundTag old = c.copy();
                            c.merge(all);
                            changed += old.equals(c) ? 0 : 1;
                        }
                        yield bad != null ? bad : "" + changed;
                    }
                    case "like" -> "" + NbtUtils.compareNbt(arg, root, true);
                    case "equal" -> "" + root.equals(arg);
                    default -> ComponentSerialization.CODEC.encodeStart(JsonOps.INSTANCE, NbtUtils.toPrettyComponent(root)).getOrThrow().toString();
                };
            } catch (CommandSyntaxException e) {
                answer = error(e);
            }
            if (answer.equals("skip")) continue;
            if (op.equals("insert") || op.equals("merge")) { if (!before.startsWith("{")) before = "{}"; }
            out.println(String.join("\t", op + (op.equals("insert") ? " " + index : ""), path, before, argText, answer, root.toString()));
        }
        out.close();
        System.exit(0);
    }
}
