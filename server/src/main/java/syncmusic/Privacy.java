package syncmusic;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.beans.factory.annotation.Value;
import syncmusic.db.UserDAO;

@Service
public class Privacy {
    private final JdbcTemplate db;
    private final Operations ops;
    @Value("${SYNC_PURGE_ENABLED:false}") boolean enabled;
    public Privacy(JdbcTemplate db,Operations ops){this.db=db;this.ops=ops;}

    static String guest(JdbcTemplate db,String key){
        long now=System.currentTimeMillis();
        db.update("INSERT INTO sm11_guest(owner_key,seen_ms) VALUES(?,?) ON DUPLICATE KEY UPDATE seen_ms=GREATEST(seen_ms,?)",key,now,now);
        return key;
    }
    private void library(String key){
        for(String table:List.of("sm4_list","sm4_play","sm4_heart"))
            db.update("DELETE FROM "+table+" WHERE owner_key=?",key);
        db.update("DELETE FROM sm10_blocks WHERE viewer=? OR target=?",key,key);
    }

    @Transactional
    public void erase(UserDAO.Account account){
        long id=account.user().id();
        if(db.queryForList("SELECT id FROM users WHERE id=? AND password_hash=? FOR UPDATE",Long.class,id,account.hash()).isEmpty())
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        String key=CollectionApi.key("member:"+id);
        for(String audio:db.queryForList("SELECT id FROM sm8_audio WHERE user_id=?",String.class,id))
            ops.deleteUpload(UUID.fromString(audio));
        library(key);
        db.update("DELETE FROM sm10_reports WHERE reporter=? OR target=? OR target_user=?",key,key,id);
        db.update("DELETE FROM users WHERE id=?",id);
    }

    @Scheduled(fixedDelay=3600000)
    @Transactional
    public void cleanup(){
        if(!enabled)return;
        long now=System.currentTimeMillis(), cutoff=now-90L*86400000;
        db.update("UPDATE sm10_reports SET reviewed_ms=? WHERE reviewed=TRUE AND reviewed_ms IS NULL",now);
        db.update("DELETE FROM sm10_reports WHERE reviewed=TRUE AND reviewed_ms<?",now-30L*86400000);
        for(String key:db.queryForList("SELECT owner_key FROM sm11_guest WHERE seen_ms<? ORDER BY seen_ms LIMIT 100 FOR UPDATE",String.class,cutoff)){
            library(key);
            db.update("DELETE FROM sm11_guest WHERE owner_key=?",key);
        }
    }
}
