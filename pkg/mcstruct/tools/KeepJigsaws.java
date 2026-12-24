// KeepJigsaws JAR: writes a copy of the server's classes in which PoolElementStructurePiece.postProcess asks for jigsaw
// blocks to be kept. All of them, since the jar is signed and one class of another jar would be refused.
import java.lang.classfile.*;
import java.lang.classfile.instruction.ConstantInstruction;
import java.net.JarURLConnection;
import java.nio.file.*;
import java.util.zip.*;

public class KeepJigsaws {
  public static void main(String[] a) throws Exception {
    String name = "net/minecraft/world/level/levelgen/structure/PoolElementStructurePiece.class";
    ClassLoader loader = KeepJigsaws.class.getClassLoader();
    ClassFile f = ClassFile.of(ClassFile.ClassHierarchyResolverOption.of(ClassHierarchyResolver.ofResourceParsing(loader)));
    int[] changed = {0};
    Path to = Path.of(a[0]), part = Path.of(a[0] + ".part"); Files.createDirectories(to.getParent());
    try (ZipFile in = new ZipFile(Path.of(((JarURLConnection) loader.getResource(name).openConnection()).getJarFileURL().toURI()).toFile());
        ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(part))) {
      out.setLevel(1);
      for (ZipEntry e : (Iterable<ZipEntry>) in.stream().map(x -> (ZipEntry) x)::iterator) {
        if (e.isDirectory() || !e.getName().endsWith(".class")) continue;
        byte[] b = in.getInputStream(e).readAllBytes();
        if (e.getName().equals(name)) b = f.transformClass(f.parse(b), ClassTransform.transformingMethodBodies(m -> m.methodName().equalsString("postProcess"), (c, i) -> {
          if (i instanceof ConstantInstruction k && k.opcode() == Opcode.ICONST_0) { c.iconst_1(); changed[0]++; } else c.with(i);
        }));
        out.putNextEntry(new ZipEntry(e.getName())); out.write(b); out.closeEntry();
      }
    }
    if (changed[0] != 1) throw new IllegalStateException(changed[0] + " constants");
    Files.move(part, to, StandardCopyOption.REPLACE_EXISTING);
  }
}
