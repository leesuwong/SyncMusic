package syncmusic.auth;

import syncmusic.*;
import syncmusic.network.Transport;

import java.io.*;

/** One bounded, verified TLS exchange; callers run off the JavaFX thread. */
public final class AuthGateway {
    public static Message exchange(String host, int port, Message request) throws IOException {
        try (var socket = Transport.connect(host, port, 8000)) {
            socket.setSoTimeout(12000);
            Wire.write(new DataOutputStream(socket.getOutputStream()), request);
            return Wire.read(new DataInputStream(socket.getInputStream()));
        }
    }
}
