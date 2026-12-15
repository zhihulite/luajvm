// java-only: 逐文件预编译 x.lua 到同目录 x.luac，供 require 按模块加载。
// -Dluajvm.luac=true 时 BaseLib.loadFile 优先加载同名 .luac。
package org.luajvm.tools;

import org.luajvm.compiler.Parser;
import org.luajvm.core.Prototype;
import org.luajvm.vm.LuaChunk;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

public final class LuacCompiler {
    private LuacCompiler() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 1) {
            System.err.println("用法: LuacCompiler <目录或文件> [--strip] [--keep-going]");
            System.err.println("  为每个 x.lua 生成同目录 x.luac。");
            System.err.println("  --strip 移除调试信息，traceback 会丢失行号和局部变量名。");
            System.err.println("  --keep-going 清理失败项的旧字节码，继续编译其他文件。");
            System.exit(2);
        }
        boolean strip = false, keepGoing = false;
        Path root = null;
        for (String a : args) {
            if ("--strip".equals(a)) strip = true;
            else if ("--keep-going".equals(a)) keepGoing = true;
            else if (root == null) root = Paths.get(a);
        }
        if (root == null || !Files.exists(root)) {
            System.err.println("路径不存在: " + root);
            System.exit(2);
        }

        List<Path> files = new ArrayList<>();
        if (Files.isDirectory(root)) {
            try (var s = Files.walk(root)) {
                s.filter(LuacCompiler::isSource).sorted().forEach(files::add);
            }
        } else if (isSource(root)) {
            files.add(root);
        } else {
            System.err.println("需要 .lua 文件或目录: " + root);
            System.exit(2);
        }

        int ok = 0, failed = 0;
        long srcTotal = 0, outTotal = 0;
        for (Path f : files) {
            Path dst = f.resolveSibling(f.getFileName() + "c");
            try {
                byte[] src = Files.readAllBytes(f);
                // lobject.c: luaO_chunkid 通过 @ 前缀识别文件名。
                Prototype p = Parser.parse(new InputStreamReader(
                        new ByteArrayInputStream(src), StandardCharsets.ISO_8859_1),
                        "@" + f.getFileName());
                byte[] out = LuaChunk.dump(p, strip);
                // 自检：产物必须能 undump 回来，否则宁可不写（避免运行期静默回落掩盖问题）
                LuaChunk.undump(out);
                writeChunk(dst, out);
                srcTotal += src.length;
                outTotal += out.length;
                ok++;
            } catch (Exception t) {
                failed++;
                System.err.println("编译失败 " + f + ": " + t);
                // Release 打包按后缀收集产物，失败项的旧 chunk 必须失效。
                if (Files.isRegularFile(dst)) Files.deleteIfExists(dst);
                if (!keepGoing) {
                    System.err.println("（加 --keep-going 可跳过失败项继续）");
                    System.exit(1);
                }
            }
        }
        System.out.printf("预编译完成: %d 成功, %d 失败%s%n", ok, failed, strip ? "（strip）" : "");
        if (srcTotal > 0) {
            System.out.printf("源码 %.1f KB -> 字节码 %.1f KB (%.2fx)%n",
                    srcTotal / 1024.0, outTotal / 1024.0, (double) outTotal / srcTotal);
        }
    }

    private static boolean isSource(Path path) {
        return path.toString().endsWith(".lua") && Files.isRegularFile(path);
    }

    private static void writeChunk(Path dst, byte[] out) throws IOException {
        Path tmp = Files.createTempFile(dst.toAbsolutePath().getParent(), "luajvm-", ".tmp");
        try {
            Files.write(tmp, out);
            try {
                Files.move(tmp, dst, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, dst, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(tmp);
        }
    }
}
