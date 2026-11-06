package wtf.moonlight.util;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.EOFException;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Minimal Discord RPC client over the local IPC channel: Windows named pipe {@code \\.\pipe\discord-ipc-N},
 * Linux / macOS unix socket {@code <XDG_RUNTIME_DIR|TMPDIR|TMP|TEMP|/tmp>/discord-ipc-N} (the places the discord-rpc library looked).
 * Replaces the discord-rpc native library, which bundled an old JNA that conflicts with the game's.
 * Frames are {@code int32 opcode, int32 length} (little endian) followed by JSON.
 */
public final class DiscordIpc implements AutoCloseable {
    private static final int OP_HANDSHAKE = 0;
    private static final int OP_FRAME = 1;
    private static final int OP_CLOSE = 2;
    private static final boolean WINDOWS = System.getProperty("os.name", "").toLowerCase().contains("win");

    /** Windows named pipe, or null on unix. */
    private final RandomAccessFile pipe;
    /** Unix domain socket, or null on Windows. */
    private final SocketChannel socket;

    private DiscordIpc(RandomAccessFile pipe, SocketChannel socket) {
        this.pipe = pipe;
        this.socket = socket;
    }

    /** Opens the first available pipe and performs the handshake; returns the READY payload's {@code data.user}, or throws. */
    public static DiscordIpc connect(String clientId, JsonObject[] userOut) throws IOException {
        IOException last = null;
        for (int i = 0; i < 10; i++) {
            try {
                DiscordIpc ipc = open(i);
                JsonObject handshake = new JsonObject();
                handshake.addProperty("v", 1);
                handshake.addProperty("client_id", clientId);
                ipc.write(OP_HANDSHAKE, handshake);
                JsonObject ready = ipc.read();
                if (ready == null || !"READY".equals(ready.has("evt") && !ready.get("evt").isJsonNull() ? ready.get("evt").getAsString() : null)) {
                    ipc.close();
                    throw new IOException("Discord handshake failed: " + ready);
                }
                if (userOut != null && userOut.length > 0 && ready.has("data")) {
                    JsonObject data = ready.getAsJsonObject("data");
                    userOut[0] = data.has("user") ? data.getAsJsonObject("user") : null;
                }
                return ipc;
            } catch (IOException e) {
                last = e;
            }
        }
        throw last != null ? last : new IOException("Discord is not running");
    }

    private static DiscordIpc open(int index) throws IOException {
        if (WINDOWS) {
            return new DiscordIpc(new RandomAccessFile("\\\\.\\pipe\\discord-ipc-" + index, "rw"), null);
        }

        IOException last = null;
        for (Path dir : unixDirs()) {
            SocketChannel channel = SocketChannel.open(StandardProtocolFamily.UNIX);
            try {
                channel.connect(UnixDomainSocketAddress.of(dir.resolve("discord-ipc-" + index)));
                return new DiscordIpc(null, channel);
            } catch (IOException e) {
                channel.close();
                last = e;
            }
        }
        throw last != null ? last : new IOException("no discord-ipc-" + index);
    }

    private static List<Path> unixDirs() {
        List<Path> dirs = new ArrayList<>();
        for (String env : new String[]{"XDG_RUNTIME_DIR", "TMPDIR", "TMP", "TEMP"}) {
            String value = System.getenv(env);
            if (value != null && !value.isEmpty()) {
                dirs.add(Path.of(value));
            }
        }
        dirs.add(Path.of("/tmp"));
        return dirs;
    }

    /** SET_ACTIVITY; {@code activity} null clears the presence. Reads and discards the response. */
    public void setActivity(JsonObject activity) throws IOException {
        JsonObject args = new JsonObject();
        args.addProperty("pid", ProcessHandle.current().pid());
        args.add("activity", activity);
        JsonObject frame = new JsonObject();
        frame.addProperty("cmd", "SET_ACTIVITY");
        frame.add("args", args);
        frame.addProperty("nonce", UUID.randomUUID().toString());
        this.write(OP_FRAME, frame);
        this.read();
    }

    private synchronized void write(int op, JsonObject json) throws IOException {
        byte[] payload = json.toString().getBytes(StandardCharsets.UTF_8);
        ByteBuffer buffer = ByteBuffer.allocate(8 + payload.length).order(ByteOrder.LITTLE_ENDIAN);
        buffer.putInt(op).putInt(payload.length).put(payload);
        if (this.pipe != null) {
            this.pipe.write(buffer.array());
        } else {
            buffer.flip();
            while (buffer.hasRemaining()) {
                this.socket.write(buffer);
            }
        }
    }

    private void readFully(byte[] bytes) throws IOException {
        if (this.pipe != null) {
            this.pipe.readFully(bytes);
            return;
        }
        ByteBuffer buffer = ByteBuffer.wrap(bytes);
        while (buffer.hasRemaining()) {
            if (this.socket.read(buffer) < 0) {
                throw new EOFException("Discord closed the socket");
            }
        }
    }

    private JsonObject read() throws IOException {
        byte[] header = new byte[8];
        this.readFully(header);
        ByteBuffer h = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
        int op = h.getInt();
        int length = h.getInt();
        if (length < 0 || length > 1 << 20) {
            throw new IOException("bad Discord frame length " + length);
        }
        byte[] payload = new byte[length];
        this.readFully(payload);
        if (op == OP_CLOSE) {
            throw new IOException("Discord closed the connection: " + new String(payload, StandardCharsets.UTF_8));
        }
        return JsonParser.parseString(new String(payload, StandardCharsets.UTF_8)).getAsJsonObject();
    }

    @Override
    public void close() {
        try {
            this.write(OP_CLOSE, new JsonObject());
        } catch (IOException ignored) {
        }
        try {
            if (this.pipe != null) {
                this.pipe.close();
            } else {
                this.socket.close();
            }
        } catch (IOException ignored) {
        }
    }
}
