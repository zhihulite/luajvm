package org.luajvm.sample;

import android.app.Activity;
import android.os.Bundle;
import android.widget.ScrollView;
import android.widget.TextView;

import org.luajvm.bind.JavaCall;
import org.luajvm.bind.Platform;
import org.luajvm.core.Globals;
import org.luajvm.core.LuaFunction;
import org.luajvm.core.LuaValue;
import org.luajvm.core.Varargs;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * 示例页：在 Android 上用 luajvm 执行 assets/hello.lua，屏幕上显示脚本的 print 输出。
 */
public class MainActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        TextView view = new TextView(this);
        int padding = Math.round(16 * getResources().getDisplayMetrics().density);
        view.setPadding(padding, padding, padding, padding);
        view.setText(runScript());
        ScrollView scroll = new ScrollView(this);
        scroll.addView(view);
        setContentView(scroll);
    }

    private String runScript() {
        StringBuilder out = new StringBuilder();
        Globals g = Platform.standardGlobals();
        try {
            // print 的实参按 Lua 语义转成文本后攒进 out，分隔符是 4 个空格
            g.set("print", new LuaFunction() {
                @Override
                public Varargs call(Varargs args) {
                    for (int i = 1, n = args.narg(); i <= n; i++) {
                        if (i > 1) out.append("    ");
                        out.append(args.arg(i).toJavaString());
                    }
                    out.append('\n');
                    return LuaValue.NONE;
                }
            });
            JavaCall.call(g.load(readAsset("hello.lua"), "hello.lua"));
        } catch (Exception e) {
            out.append("error: ").append(e);
        } finally {
            g.close();
        }
        return out.toString();
    }

    private String readAsset(String name) throws Exception {
        try (InputStream in = getAssets().open(name);
             ByteArrayOutputStream buf = new ByteArrayOutputStream()) {
            byte[] chunk = new byte[4096];
            int n;
            while ((n = in.read(chunk)) != -1) buf.write(chunk, 0, n);
            return buf.toString(StandardCharsets.UTF_8.name());
        }
    }
}
