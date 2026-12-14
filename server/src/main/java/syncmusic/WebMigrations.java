package syncmusic;

import java.sql.*;
import java.util.*;
import org.springframework.boot.autoconfigure.flyway.FlywayMigrationStrategy;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods=false)
public class WebMigrations {
    @Bean
    FlywayMigrationStrategy webHistory(){
        return flyway->{
            try(Connection c=flyway.getConfiguration().getDataSource().getConnection()){
                Map<String,String> tables=new HashMap<>();
                try(var rows=c.getMetaData().getTables(c.getCatalog(),c.getSchema(),null,new String[]{"TABLE","BASE TABLE"})){
                    while(rows.next())tables.put(rows.getString("TABLE_NAME").toLowerCase(Locale.ROOT),rows.getString("TABLE_NAME"));
                }
                if(!tables.isEmpty()){
                    if(!tables.containsKey("users")&&!tables.containsKey("sm_web_history"))
                        throw new IllegalStateException("Use an empty web database or a compatible SyncMusic schema.");
                    if(tables.containsKey("users")){
                        try(var st=c.prepareStatement("SELECT id,username,nickname,password_hash,email,email_verified_at FROM users WHERE 1=0");var ignored=st.executeQuery()){}
                        boolean legacy=tables.keySet().containsAll(Set.of("songs","song_files","playlists","playlist_items","play_history","user_uploads","auth_sessions"));
                        if(!legacy&&!tables.containsKey("sm4_song")&&!tables.containsKey("sm_web_history"))
                            throw new IllegalStateException("Unrecognized SyncMusic schema. No automatic legacy upgrade.");
                    }
                }
            }catch(SQLException e){throw new IllegalStateException("Check the database and SyncMusic V4 email columns before migration.",e);}
            flyway.migrate();
        };
    }
}
