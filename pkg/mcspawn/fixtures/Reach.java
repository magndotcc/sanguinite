package mcspawnfixtures;

import java.lang.reflect.Field;

/** Private fields, and objects without their constructors. */
final class Reach {
    static Object get(Class<?> c, String name, Object on) {
        try { Field f = c.getDeclaredField(name); f.setAccessible(true); return f.get(on); } catch (Exception e) { throw new IllegalStateException(name, e); }
    }
    static void put(Class<?> c, String name, Object on, Object v) {
        try { Field f = c.getDeclaredField(name); f.setAccessible(true); f.set(on, v); } catch (Exception e) { throw new IllegalStateException(name, e); }
    }
    static Object allocate(Class<?> t) {
        try { return mcentityfixtures.FakeLevel.allocate(t); } catch (Exception e) { throw new IllegalStateException(e); }
    }
}
