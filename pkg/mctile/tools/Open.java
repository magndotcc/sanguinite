// Writes a copy of a class of the game whose constructors can be called, for the compiler only: Open OUT_DIR CLASS...
import java.lang.classfile.*;
import java.nio.file.*;

public class Open {
    public static void main(String[] a) throws Exception {
        for (int i = 1; i < a.length; i++) {
            String path = a[i].replace('.', '/') + ".class";
            byte[] old = Open.class.getClassLoader().getResourceAsStream(path).readAllBytes();
            byte[] now = ClassFile.of().transformClass(ClassFile.of().parse(old), (b, e) -> {
                if (e instanceof MethodModel m && m.methodName().equalsString("<init>"))
                    b.withMethod(m.methodName(), m.methodType(), ClassFile.ACC_PROTECTED, x -> m.forEach(y -> { if (!(y instanceof AccessFlags)) x.with(y); }));
                else b.with(e);
            });
            Path to = Path.of(a[0], path);
            Files.createDirectories(to.getParent());
            Files.write(to, now);
        }
    }
}
