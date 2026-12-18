package org.luajvm.android;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.util.AttributeSet;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
import androidx.test.filters.SdkSuppress;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.luajvm.android.engine.LuaEngine;
import org.luajvm.android.lib.task;
import org.luajvm.android.runtime.LuaScheduler;
import org.luajvm.android.widget.LuaAdapter;
import org.luajvm.android.widget.LuaBitmapDrawable;
import org.luajvm.android.widget.LuaLayout;
import org.luajvm.android.widget.LuaWebView;
import org.luajvm.bind.Coercion;
import org.luajvm.bind.JavaLib;
import org.luajvm.core.Globals;
import org.luajvm.core.LuaFunction;
import org.luajvm.core.LuaTable;
import org.luajvm.core.LuaThread;
import org.luajvm.core.LuaValue;
import org.luajvm.core.Varargs;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

@RunWith(AndroidJUnit4.class)
public class EngineInstrumentedTest {
    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final File dir = new File(context.getCacheDir(), "engine-" + System.nanoTime());
    private final File main = new File(dir, "main.lua");
    private final File init = new File(dir, "init.lua");
    private LuaEngine engine;

    public static final class StyledView extends View {
        final int attribute;

        public StyledView(Context context, AttributeSet attrs, int attr) {
            super(context, attrs, attr);
            attribute = attr;
        }
    }

    @Test
    public void layoutResolvesRelativePaddingInBothDirections() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            LuaLayout loader = new LuaLayout(context);
            LuaTable layout = new LuaTable();
            layout.set(1, Coercion.toLua(engine.getLuaState(), View.class));
            layout.set("padding", LuaValue.valueOf(7));
            layout.set("paddingTop", LuaValue.valueOf(11));
            layout.set("paddingStart", LuaValue.valueOf(19));
            View partial = (View) loader.load(layout).checkuserdata();
            assertTrue(partial.isPaddingRelative());
            assertEquals(19, partial.getPaddingStart());
            assertEquals(7, partial.getPaddingEnd());
            assertEquals(11, partial.getPaddingTop());
            assertEquals(7, partial.getPaddingBottom());

            layout.set("paddingEnd", LuaValue.valueOf(3));
            layout.set("paddingLeft", LuaValue.valueOf(5));
            View view = (View) loader.load(layout).checkuserdata();
            view.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            assertEquals(19, view.getPaddingLeft());
            assertEquals(3, view.getPaddingRight());
            view.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            assertEquals(3, view.getPaddingLeft());
            assertEquals(19, view.getPaddingRight());

            layout.set("paddingStart", LuaValue.NIL);
            layout.set("paddingEnd", LuaValue.NIL);
            View physical = (View) loader.load(layout).checkuserdata();
            physical.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            assertEquals(5, physical.getPaddingLeft());
            assertEquals(7, physical.getPaddingRight());
        });
    }

    @Test
    public void layoutResolvesFrameworkAttributeAndEmptyStyle() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            LuaLayout loader = new LuaLayout(context);
            LuaTable layout = new LuaTable();
            layout.set(1, Coercion.toLua(engine.getLuaState(), StyledView.class));
            layout.set("styleAttr", LuaValue.valueOf("?android:attr/buttonStyle"));
            StyledView view = (StyledView) loader.load(layout).checkuserdata();
            assertEquals(android.R.attr.buttonStyle, view.attribute);
            LuaTable label = new LuaTable();
            label.set(1, Coercion.toLua(engine.getLuaState(), TextView.class));
            label.set("style", LuaValue.valueOf(""));
            label.set("text", LuaValue.valueOf("@android:string/ok"));
            label.set("hint", LuaValue.valueOf("@string/luajvm_adapter_error"));
            TextView text = (TextView) loader.load(label).checkuserdata();
            assertEquals(context.getString(android.R.string.ok), text.getText().toString());
            assertEquals(context.getString(R.string.luajvm_adapter_error), text.getHint().toString());
            label.set("text", LuaValue.valueOf("12dp"));
            label.set("hint", LuaValue.valueOf("@string/luajvm_absent_resource"));
            TextView literal = (TextView) loader.load(label).checkuserdata();
            assertEquals("12dp", literal.getText().toString());
            assertEquals("@string/luajvm_absent_resource", literal.getHint().toString());
        });
    }

    @Test
    @SdkSuppress(minSdkVersion = 26)
    public void defaultWebClientReleasesOnlyAffectedView() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            FrameLayout parent = new FrameLayout(context);
            LuaWebView web = new LuaWebView(context);
            View sibling = new View(context);
            parent.addView(web);
            parent.addView(sibling);
            try {
                web.setWebViewClient((LuaWebView.Creator) null);
                assertTrue(web.getWebViewClient().onRenderProcessGone(web, null));
                assertTrue(web.isGc());
                assertNull(web.getParent());
                assertSame(sibling, parent.getChildAt(0));
            } finally {
                parent.removeView(web);
                web.gc();
            }
        });
    }

    @Test
    public void centerCropClipsAndCentersInsideBounds() {
        Bitmap source = Bitmap.createBitmap(4, 2, Bitmap.Config.ARGB_8888);
        source.setDensity(Bitmap.DENSITY_NONE);
        for (int y = 0; y < 2; y++) {
            source.setPixel(0, y, Color.RED);
            source.setPixel(1, y, Color.GREEN);
            source.setPixel(2, y, Color.BLUE);
            source.setPixel(3, y, Color.YELLOW);
        }
        LuaBitmapDrawable drawable = new LuaBitmapDrawable(engine, "",
                new BitmapDrawable(context.getResources(), source));
        drawable.setScaleType(LuaBitmapDrawable.CENTER_CROP);
        drawable.setBounds(1, 1, 3, 3);
        drawable.setFillColor(Color.WHITE);
        Bitmap out = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888);
        drawable.draw(new Canvas(out));
        assertEquals(Color.TRANSPARENT, out.getPixel(0, 0));
        assertEquals(Color.GREEN, out.getPixel(1, 1));
        assertEquals(Color.BLUE, out.getPixel(2, 2));
        assertEquals(Color.TRANSPARENT, out.getPixel(3, 2));
    }

    @Test
    public void filterPublishesLuaResultsAndCount() throws Exception {
        Globals g = engine.getLuaState();
        g.execute("""
                data = {'alpha', 'beta'}
                layout = {luajava.bindClass('android.widget.TextView')}
                function applyFilter(src, dst, prefix)
                  for _, v in ipairs(src) do
                    if string.sub(v, 1, #prefix) == prefix then dst[#dst+1] = v end
                  end
                end
                """);
        var adapter = new AtomicReference<LuaAdapter>();
        var count = new AtomicInteger(-1);
        var finished = new CountDownLatch(1);
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            LuaAdapter list = new LuaAdapter(engine, g.get("data").checktable(), g.get("layout").checktable());
            adapter.set(list);
            list.setFilter(g.get("applyFilter").checkfunction());
            list.getFilter().filter("b", n -> {
                count.set(n);
                finished.countDown();
            });
        });
        assertTrue(finished.await(5, TimeUnit.SECONDS));
        assertEquals(1, count.get());
        assertEquals(1, adapter.get().getCount());
        assertEquals("beta", adapter.get().getData().get(1).toJavaString());
    }

    @Before
    public void start() throws IOException {
        assertTrue(dir.mkdir());
        write(init, "initValue = 123");
        write(main, "result = initValue; destroyed = 0; function onDestroy() destroyed = destroyed + 1 end");
        engine = newEngine();
    }

    private LuaEngine newEngine() {
        Context wrapper = new ContextWrapper(context);
        LuaEngine instance = new LuaEngine(wrapper, wrapper, "host");
        instance.init(main.getAbsolutePath());
        return instance;
    }

    private static void write(File file, String source) throws IOException {
        try (FileOutputStream stream = new FileOutputStream(file)) {
            stream.write(source.getBytes(StandardCharsets.UTF_8));
        }
    }

    @After
    public void stop() {
        if (engine != null) engine.destroy();
        init.delete();
        main.delete();
        dir.delete();
    }

    @Test
    public void initRunsBeforePage() {
        assertEquals(123, engine.getLuaState().get("result").toint());
    }

    @Test
    public void destroyClosesSuspendedCoroutineOnce() {
        Globals g = engine.getLuaState();
        g.execute("co=coroutine.create(function() coroutine.yield() end) assert(coroutine.resume(co))");
        LuaThread co = g.get("co").checkthread();
        assertSame(g, co.l_G);
        try {
            engine.destroy();
            engine.destroy();
            assertEquals(1, g.get("destroyed").toint());
            assertNull(engine.getLuaState());
            assertNull(co.l_G);
        } finally {
            g.close();
        }
    }

    @Test
    public void proxiesUseTheirOwningContext() {
        LuaEngine second = newEngine();
        try {
            JavaLib lib = JavaLib.forGlobals(engine.getLuaState());
            assertNotNull(lib);
            Object proxy = lib.override(ClassProxyInstrumentedTest.ContextTarget.class, new LuaTable()).touserdata();
            assertSame(engine.getContext(), ((ClassProxyInstrumentedTest.ContextTarget) proxy).context);
        } finally {
            second.destroy();
        }
    }

    @Test
    public void taskPassesAllArgumentsAndCancelsQueuedCallbacks() throws Exception {
        task worker = new task(engine);
        Globals g = engine.getLuaState();
        g.set("task", worker);
        CountDownLatch done = new CountDownLatch(1);
        g.set("done", new LuaFunction() {
            @Override
            public Varargs call(Varargs args) {
                done.countDown();
                return LuaValue.NONE;
            }
        });
        g.execute("task(function(a,b) return a,b end, 7, 8, function(a,b) x=a y=b done() end)");
        assertTrue(done.await(5, TimeUnit.SECONDS));
        assertEquals(7, g.get("x").toint());
        assertEquals(8, g.get("y").toint());
        engine.destroy();
        assertTrue(worker.isGc());
    }

    @Test
    public void failingConsumerRunsOnlyOnce() throws Exception {
        AtomicInteger deliveries = new AtomicInteger();
        Future<?> result = LuaScheduler.getInstance().runOnIoDirect(() -> 42, value -> {
            if (deliveries.incrementAndGet() == 1) throw new IllegalStateException("consumer failure");
        });
        try {
            result.get(5, TimeUnit.SECONDS);
        } catch (ExecutionException expected) {
            assertTrue(expected.getCause() instanceof IllegalStateException);
        }
        assertEquals(1, deliveries.get());
    }
}
