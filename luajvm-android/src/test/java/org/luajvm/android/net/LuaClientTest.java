package org.luajvm.android.net;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

public class LuaClientTest {
    @Test(timeout = 15000)
    public void disconnectAndReconnectAfterEof() throws Exception {
        LuaClient client = new LuaClient();
        var received = new LinkedBlockingQueue<String>();
        client.setOnReadLineListener(received::offer);
        InetAddress local = InetAddress.getLoopbackAddress();
        try (ServerSocket server = new ServerSocket(0, 1, local)) {
            server.setSoTimeout(3000);
            for (String text : new String[]{"first", "second"}) {
                assertTrue(client.start(local.getHostAddress(), server.getLocalPort()));
                try (Socket peer = server.accept()) {
                    peer.getOutputStream().write((text + "\n").getBytes(StandardCharsets.UTF_8));
                    assertEquals(text, received.poll(3, TimeUnit.SECONDS));
                    if (text.equals("second")) assertTrue(client.stop());
                }
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
                while (client.isConnected() && System.nanoTime() < deadline) Thread.sleep(5);
                assertFalse(client.isConnected());
                assertFalse(client.write("late"));
                if (text.equals("first")) assertEquals("closed by peer", client.getLastError());
            }
        } finally {
            client.gc();
        }
    }
}
