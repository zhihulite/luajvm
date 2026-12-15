package org.luajvm.android.net;

import org.luajvm.android.api.LuaContext;
import org.luajvm.android.api.LuaGcable;
import org.luajvm.android.runtime.LuaConfig;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.Socket;

/**
 * Lua TCP 客户端
 * 供 Lua 脚本做 Socket 网络通信
 */
@SuppressWarnings("unused")
public class LuaClient implements LuaGcable {
    private volatile OnReadLineListener mOnReadLineListener;
    // volatile：start/stop/gc 可能来自 Lua 线程或宿主销毁线程，读循环在自己的线程上读这些字段
    private volatile Socket mSocket;
    private volatile BufferedWriter mWriter;
    private volatile boolean mGc;
    // 读循环的结束原因：isConnected() 在对端 reset 后仍为 true，Lua 只能靠它发现链路已死
    private volatile String mLastError;

    public LuaClient(LuaContext context) {
        if (context != null) {
            context.regGc(this);
        }
    }

    public LuaClient() {
    }

    public boolean start(String host, int port) {
        if (mGc || isConnected()) return false;
        Socket socket = null;
        try {
            socket = new Socket(host, port);
            Socket connected = socket;
            BufferedReader reader = new BufferedReader(new InputStreamReader(connected.getInputStream()));
            BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(connected.getOutputStream()));
            synchronized (this) {
                if (mGc || isConnected()) {
                    closeQuietly(connected);
                    return false;
                }
                mLastError = null;
                mWriter = writer;
                mSocket = connected;
                new Thread(() -> readLoop(connected, reader), "LuaClient-read").start();
            }
            return true;
        } catch (IOException e) {
            closeQuietly(socket);
            LuaConfig.logError("LuaClient", e);
            return false;
        }
    }

    public boolean stop() {
        final Socket socket;
        final BufferedWriter writer;
        synchronized (this) {
            socket = mSocket;
            if (socket == null) return false;
            writer = mWriter;
            mWriter = null;
            mSocket = null;
        }
        // 先 flush：BufferedWriter 里未 flush 的内容会随 socket.close() 一起丢
        if (writer != null) {
            try {
                writer.flush();
            } catch (IOException e) {
                LuaConfig.logError("LuaClient", e);
            }
        }
        try {
            socket.close();
            return true;
        } catch (IOException e) {
            LuaConfig.logError("LuaClient", e);
            return false;
        }
    }

    private static void closeQuietly(Socket socket) {
        if (socket == null) return;
        try {
            socket.close();
        } catch (IOException ignored) {
        }
    }

    public void setOnReadLineListener(OnReadLineListener listener) {
        mOnReadLineListener = listener;
    }

    @Override
    public void gc() {
        mGc = true;
        stop();
    }

    @Override
    public boolean isGc() {
        return mGc;
    }

    public boolean write(String text) {
        final BufferedWriter writer = mWriter;
        if (writer == null) return false;
        try {
            writer.write(text);
            return true;
        } catch (Exception e) {
            LuaConfig.logError("LuaClient", e);
            return false;
        }
    }

    public boolean flush() {
        final BufferedWriter writer = mWriter;
        if (writer == null) return false;
        try {
            writer.flush();
            return true;
        } catch (Exception e) {
            LuaConfig.logError("LuaClient", e);
            return false;
        }
    }

    public boolean newLine() {
        final BufferedWriter writer = mWriter;
        if (writer == null) return false;
        try {
            writer.newLine();
            writer.flush();
            return true;
        } catch (Exception e) {
            LuaConfig.logError("LuaClient", e);
            return false;
        }
    }

    public boolean isConnected() {
        final Socket socket = mSocket;
        return socket != null && socket.isConnected() && !socket.isClosed();
    }

    // Lua 侧靠 createProxy 把 Lua 函数转成本接口，单抽象方法是硬前提，交给 javac 守住
    @FunctionalInterface
    public interface OnReadLineListener {
        void onReadLine(String line);
    }

    /**
     * 读循环：跑在 LuaClient-read 线程上，逐行 readLine 并回调 Lua。
     */
    private void readLoop(Socket socket, BufferedReader reader) {
        String reason = "closed by peer";
        try {
            String line;
            while ((line = reader.readLine()) != null) {
                if (mSocket != socket || mGc) return;
                final OnReadLineListener listener = mOnReadLineListener;
                if (listener != null)
                    listener.onReadLine(line);
            }
        } catch (Exception e) {
            if (mGc || mSocket != socket) return;
            reason = e.getMessage() != null ? e.getMessage() : e.toString();
            LuaConfig.logError("LuaClient", e);
        } finally {
            synchronized (this) {
                if (mSocket == socket) {
                    mLastError = reason;
                    mWriter = null;
                    mSocket = null;
                }
            }
            closeQuietly(socket);
        }
    }

    /**
     * 最近一次读循环的结束原因，Lua 侧据此判断链路是否已死。
     * 无异常结束返回 {@code "closed by peer"}，从未断开返回 nil。
     */
    public String getLastError() {
        return mLastError;
    }
}
