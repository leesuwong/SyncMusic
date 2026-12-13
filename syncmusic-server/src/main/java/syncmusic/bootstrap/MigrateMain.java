package syncmusic.bootstrap;

import syncmusic.db.DBConnection;
import syncmusic.infrastructure.database.Migrations;

public final class MigrateMain {
    public static void main(String[] args) throws Exception {
        try (var db = DBConnection.fromEnvironment()) {
            Migrations.migrate(db, java.util.Arrays.asList(args).contains("--baseline-existing"));
        }
        org.slf4j.LoggerFactory.getLogger(MigrateMain.class)
                .info("DB migration and validation completed");
    }
}
