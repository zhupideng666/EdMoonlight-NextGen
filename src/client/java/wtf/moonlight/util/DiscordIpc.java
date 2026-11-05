package wtf.moonlight.util;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Minimal Discord RPC client over the local IPC pipe (Windows named pipe {@code \\.\pipe\discord-ipc-N}).
 * Replaces the discord-rpc native library, which bundled an old JNA that conflicts with the game's.
 * Frames are {@code int32 opcode, int32 length} (little endian) followed by JSON.
 */
public final class DiscordIpc implements AutoCloseable {
    private static final int OP_HANDSHAKE = 0;
    private static final int OP_FRAME = 1;
    private static final int OP_CLOSE = 2;

    private final RandomAccessFile pipe;

    private DiscordIpc(RandomAccessFile pipe) {
        this.pipe = pipe;
    }

    /** Opens the first available pipe and performs the handshake; returns the READY payload's {@code data.user}, or throws. */
    public static DiscordIpc connect(String clientId, JsonObject[] userOut) throws IOException {
        IOException last = null;
        for (int i = 0; i < 10; i++) {
            try {
                RandomAccessFile file = new RandomAccessFile("\\\\.\\pipe\\discord-ipc-" + i, "rw");
                DiscordIpc ipc = new DiscordIpc(file);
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
        this.pipe.write(buffer.array());
    }

    private JsonObject read() throws IOException {
        byte[] header = new byte[8];
        this.pipe.readFully(header);
        ByteBuffer h = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
        int op = h.getInt();
        int length = h.getInt();
        if (length < 0 || length > 1 << 20) {
            throw new IOException("bad Discord frame length " + length);
        }
        byte[] payload = new byte[length];
        this.pipe.readFully(payload);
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
            this.pipe.close();
        } catch (IOException ignored) {
        }
    }
}
