// java-only: luajvm_tests/interop.lua 用的互操作测试 Bean - public 字段验证 Field 访问路径
package org.luajvm.test;

public class InteropTestBean {
    public static final int MAGIC = 42;  // final 静态 -> cachedStaticFinals 路径
    public static int total;   // 非 final 静态字段 -> 静态 setter spreader 路径
    public int count;          // 非 final 实例字段 -> getter/setter spreader 路径
    public String name;        // 非 final 实例 String 字段
    public char letter;

    public static class RejectTable {
        public RejectTable(Object[] values) {
            throw new IllegalArgumentException("rejected table");
        }
    }

    public static class RequiredArgs {
        public final int size;

        public RequiredArgs(int count, String... names) {
            size = count + names.length;
        }
    }

    public static String pack(int count, String... names) {
        return count + ":" + names.length;
    }

    public static String pick(int value) {
        return "int:" + value;
    }

    public static String pick(long value) {
        return "long:" + value;
    }

    public static String pick(int[] values) {
        return "int[]";
    }

    public static String pick(String[] values) {
        return "String[]";
    }

    public static String floating(float value) {
        return "float";
    }

    public static String floating(double value) {
        return "double";
    }

    public static int code(char letter) {
        return letter;
    }

    public static int staticAdd(int a, int b) {
        return a + b;
    }

    public int add(int a, int b) {
        return a + b;
    }

    public String concat(String a, String b) {
        return a + b;
    }
}
