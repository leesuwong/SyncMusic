package syncmusic.bootstrap;

public final class HealthProbe {
    public static void main(String[] args) throws Exception {
        var connection =
                (java.net.HttpURLConnection)
                        new java.net.URL(
                                        "http://127.0.0.1:"
                                                + (args.length == 0 ? "9090" : args[0])
                                                + "/health")
                                .openConnection();
        connection.setConnectTimeout(2000);
        connection.setReadTimeout(2000);
        try {
            if (connection.getResponseCode() != 200) System.exit(1);
        } finally {
            connection.disconnect();
        }
    }
}
