// java-only: Java 数组、List 与 Map 的索引和迭代协议
package org.luajvm.bind;

import org.luajvm.core.Globals;
import org.luajvm.core.LuaErrors;
import org.luajvm.core.LuaFunction;
import org.luajvm.core.LuaTable;
import org.luajvm.core.LuaUserdata;
import org.luajvm.core.LuaValue;
import org.luajvm.core.Varargs;

import java.lang.reflect.Array;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

class JavaCollection extends JavaObject {

    static final LuaValue LENGTH = valueOf("length");
    static final LuaValue CLASS = valueOf("class");
    static LuaTable newCollectionMetatable() {
        LuaTable t = new LuaTable();
        t.setEntry(LEN, new LenFunction());
        t.setEntry(IPAIRS, new IPairsFunction());
        t.setEntry(PAIRS, new PairsFunction());
        t.setEntry(INDEX, new IndexFunction());
        t.setEntry(NEWINDEX, new NewIndexFunction());
        return t;
    }

    JavaCollection(Object instance) {
        super(instance);
        // java diff: 集合默认元表由所属状态持有。
    }

    @Override
    public LuaValue getmetatable() {
        return metatable != null ? metatable : defaultMetatable(true);
    }

    static JavaCollection wrap(Object instance) {
        return new JavaCollection(instance);
    }

    static int arrayLength(long length) {
        if (length < 0 || length > Integer.MAX_VALUE)
            throw LuaErrors.errorObject("array size out of range");
        return (int) length;
    }

    private static int index(LuaValue key, int size, int base) {
        long value = key.checklong();
        if (value < base || value >= (long) size + base) return -1;
        return (int) (value - base);
    }

    static LuaValue getList(Globals owner, List<?> list, LuaValue key, int base) {
        int i = index(key, list.size(), base);
        return i < 0 ? NIL : Coercion.toLua(owner, list.get(i));
    }

    static void setList(List<Object> list, LuaValue key, LuaValue value, int base) {
        int i = index(key, list.size(), base);
        if (i < 0) throw LuaErrors.errorObject("list index out of bounds");
        list.set(i, Coercion.toJava(value, Object.class));
    }

    @Override
    public Varargs next(LuaValue previous) {
        return nextElement(this, previous, indexBase(this));
    }

    static int indexBase(LuaValue self) {
        return self instanceof JavaCollection && self.touserdata() instanceof List<?> ? 1 : 0;
    }

    // java-only: 保留回转为 Object 时会改变装箱类型的键。
    static LuaValue mapKey(Globals owner, Object key) {
        if (key instanceof Byte || key instanceof Short || key instanceof Character || key instanceof Float
                || key instanceof Long n && n == n.intValue()
                || key instanceof Double d && (d.isNaN() || d == 0.0 && Double.compare(d, 0.0) != 0)) {
            JavaObject boxed = new JavaObject(key);
            if (owner != null) LuaTable.bindValue(owner, boxed);
            return boxed;
        }
        return Coercion.toLua(owner, key);
    }

    static Varargs nextElement(LuaValue self, LuaValue previous, int base) {
        Object data = self.checkuserdata();
        Globals owner = LuaValue.ownerOf(self);
        if (data instanceof Map<?, ?> map) {
            boolean found = previous.isnil();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (entry.getKey() == null) continue;
                LuaValue key = mapKey(owner, entry.getKey());
                if (found) return varargsOf(key, Coercion.toLua(owner, entry.getValue()));
                found = key.raweq(previous);
            }
            return NIL;
        }
        int size = data instanceof Collection<?> items ? items.size() : Array.getLength(data);
        int i = 0;
        if (!previous.isnil()) {
            i = index(previous, size, base);
            if (i < 0) return NIL;
            i++;
        }
        if (i >= size) return NIL;
        Object value;
        if (data instanceof List<?> list) value = list.get(i);
        else if (data instanceof Collection<?> items) value = items.toArray()[i];
        else value = Array.get(data, i);
        return varargsOf(valueOf(i + base), Coercion.toLua(owner, value));
    }

    @Override
    public LuaValue get(LuaValue key) {
        if (key.equals(LENGTH)) return sizeOf(udatamem);
        if (udatamem instanceof Map<?, ?> map) {
            Object javaKey = Coercion.toJava(key, Object.class);
            if (map.containsKey(javaKey)) return Coercion.toLua(owner(), map.get(javaKey));
        } else if (udatamem instanceof List<?> list) {
            if (key.isinteger()) return getList(owner(), list, key, 1);
        } else if (key.equals(CLASS)) {
            return Coercion.toLua(owner(), udatamem.getClass());
        } else if (key.isinteger()) {
            int i = index(key, Array.getLength(udatamem), 0);
            return i < 0 ? NIL : Coercion.toLua(owner(), Array.get(udatamem, i));
        }
        return super.get(key);
    }

    @SuppressWarnings("unchecked")
    @Override
    public void set(LuaValue key, LuaValue value) {
        if (udatamem instanceof Map<?, ?>) {
            if (key.equals(LENGTH)) throw LuaErrors.errorObject("cannot set length");
            ((Map<Object, Object>) udatamem).put(Coercion.toJava(key, Object.class),
                    Coercion.toJava(value, Object.class));
        } else if (!key.isinteger()) {
            super.set(key, value);
        } else if (udatamem instanceof List<?>) {
            setList((List<Object>) udatamem, key, value, 1);
        } else {
            int i = index(key, Array.getLength(udatamem), 0);
            if (i < 0) throw LuaErrors.errorObject("array index out of bounds");
            Array.set(udatamem, i, Coercion.toJava(value, udatamem.getClass().getComponentType()));
        }
    }

    private static LuaValue sizeOf(Object data) {
        if (data instanceof Map<?, ?> map) return valueOf(map.size());
        if (data instanceof Collection<?> items) return valueOf(items.size());
        return valueOf(Array.getLength(data));
    }

    private static final class IndexFunction extends LuaFunction {
        @Override
        public Varargs call(Varargs args) {
            return args.arg1().get(args.arg(2));
        }
    }

    private static final class NewIndexFunction extends LuaFunction {
        @Override
        public Varargs call(Varargs args) {
            args.arg1().set(args.arg(2), args.arg(3));
            return NIL;
        }
    }

    static final class LenFunction extends LuaFunction {
        @Override
        public Varargs call(Varargs args) {
            return sizeOf(args.arg1().checkuserdata());
        }
    }

    private static final class IPairsFunction extends LuaFunction {
        @Override
        public Varargs call(Varargs args) {
            Object data = args.arg1().checkuserdata();
            if (data instanceof Map<?, ?>) return NIL;
            int base = indexBase(args.arg1());
            return varargsOf(new SequenceIterator(base), args.arg1(), valueOf(base - 1));
        }
    }

    private static final class SequenceIterator extends LuaFunction {
        private final int base;

        SequenceIterator(int base) {
            this.base = base;
        }

        @Override
        public Varargs call(Varargs args) {
            LuaValue previous = args.arg(2);
            if (previous.isinteger() && previous.tolong() == base - 1) previous = NIL;
            return nextElement(args.arg1(), previous, base);
        }
    }

    static final class PairsFunction extends LuaFunction {
        @Override
        public Varargs call(Varargs args) {
            LuaValue self = args.arg1();
            Object data = self.checkuserdata();
            if (data instanceof Map<?, ?> map)
                return varargsOf(new MapIterator(map), self, NIL);
            int base = indexBase(self);
            return varargsOf(new SequenceIterator(base), self, NIL);
        }
    }

    private static final class MapIterator extends LuaFunction {
        private final Iterator<? extends Map.Entry<?, ?>> entries;

        MapIterator(Map<?, ?> map) {
            entries = map.entrySet().iterator();
        }

        @Override
        public Varargs call(Varargs args) {
            while (entries.hasNext()) {
                Map.Entry<?, ?> entry = entries.next();
                if (entry.getKey() == null) continue;
                Globals owner = LuaValue.ownerOf(args.arg1());
                return varargsOf(mapKey(owner, entry.getKey()), Coercion.toLua(owner, entry.getValue()));
            }
            return NIL;
        }
    }
}
