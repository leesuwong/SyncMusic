package syncmusic;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.*;

/** Length-prefixed UTF-8 JSON; bounds allocation before decoding untrusted input. */
public final class Wire {
    private static final ObjectMapper JSON = new ObjectMapper();
    public static final int MAX_FRAME = 524_288;

    private Wire() {}

    public static Message read(DataInputStream in) throws IOException {
        int length = in.readInt();
        if (length < 1 || length > MAX_FRAME) throw new IOException("Invalid frame length");
        byte[] data = new byte[length];
        in.readFully(data);
        syncmusic.network.Envelope envelope =
                JSON.readValue(data, syncmusic.network.Envelope.class);
        if (envelope == null || envelope.protocolVersion() != syncmusic.network.Envelope.VERSION)
            throw new IOException("Unsupported protocol version");
        Message message = envelope.payload();
        if (message == null || message.type() == null)
            throw new IOException("Missing message type");
        if (!java.util.Objects.equals(envelope.requestId(), message.requestId())
                || envelope.revision() != message.revision())
            throw new IOException("Inconsistent envelope");
        return message;
    }

    public static void write(DataOutputStream out, Message message) throws IOException {
        byte[] data = JSON.writeValueAsBytes(syncmusic.network.Envelope.of(message));
        if (data.length > MAX_FRAME) throw new IOException("Frame too large");
        out.writeInt(data.length);
        out.write(data);
        out.flush();
    }
}
