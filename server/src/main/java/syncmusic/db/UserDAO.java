package syncmusic.db;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.dao.DuplicateKeyException;
import syncmusic.model.UserInfo;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.security.*;

@Repository
public class UserDAO {
    private final JdbcTemplate db;
    private final String dummy=PasswordHash.create(UUID.randomUUID().toString());
    public UserDAO(JdbcTemplate db){this.db=db;}
    public record Account(UserInfo user,String hash,boolean verified){
        @Override public String toString(){return "[private]";}
    }
    public static String tag(String s){
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));}
        catch(GeneralSecurityException e){throw new IllegalStateException(e);}
    }
    public Account authenticate(String name,String password){
        var rows=db.query("SELECT id,username,nickname,password_hash,email_verified_at FROM users WHERE username=?",
            (r,i)->new Account(new UserInfo(r.getLong(1),r.getString(2),r.getString(3)),r.getString(4),r.getTimestamp(5)!=null),name);
        Account a=rows.isEmpty()?null:rows.get(0);
        if(!PasswordHash.verify(password,a==null?dummy:a.hash)||a==null)
            throw new IllegalArgumentException("아이디 또는 비밀번호를 확인하세요.");
        return a;
    }
    public UserInfo login(String name,String password){return authenticate(name,password).user;}
    public long verifiedUser(String username,String email){
        return db.queryForList("SELECT id FROM users WHERE username=? AND email=? AND email_verified_at IS NOT NULL",
            Long.class,username,email).stream().findFirst().orElse(0L);
    }
    @Transactional
    public void registerVerified(String username,String password,String nickname,String email){
        registerVerified(username,password,nickname,email,null);
    }
    @Transactional
    public void registerVerified(String username,String password,String nickname,String email,String version){
        try{
            db.update("INSERT INTO users(username,password_hash,nickname,email,email_verified_at) VALUES(?,?,?,?,CURRENT_TIMESTAMP)",
                username,PasswordHash.create(password),nickname.strip(),email);
            if(version!=null) db.update("INSERT INTO sm11_terms(user_id,version,accepted_ms) VALUES(?,?,?)",verifiedUser(username,email),version,System.currentTimeMillis());
            if(table("playlists")){
                long id=verifiedUser(username,email);
                for(String name:List.of("내 음악","좋아하는 곡"))db.update("INSERT INTO playlists(user_id,name) VALUES(?,?)",id,name);
            }
        }catch(DuplicateKeyException e){throw new IllegalArgumentException("등록할 수 없는 아이디입니다.");}
    }
    public void verifyEmail(long id,String email){
        if(db.update("UPDATE users SET email=?,email_verified_at=CURRENT_TIMESTAMP WHERE id=?",email,id)!=1)
            throw new IllegalArgumentException("계정 정보를 확인하세요.");
    }
    @Transactional
    public void resetPassword(long id,String email,String password){
        if(db.update("UPDATE users SET password_hash=? WHERE id=? AND email=? AND email_verified_at IS NOT NULL",
            PasswordHash.create(password),id,email)!=1)throw new IllegalArgumentException("인증을 다시 진행하세요.");
        db.update("DELETE FROM sm6_sessions WHERE user_id=?",id);
        if(table("auth_sessions"))db.update("DELETE FROM auth_sessions WHERE user_id=?",id);
    }
    public void rename(long id,String name){
        if(name==null||name.isBlank()||!name.matches("[^\\p{Cntrl}]{1,24}"))
            throw new IllegalArgumentException("닉네임은 1~24자로 입력하세요.");
        db.update("UPDATE users SET nickname=? WHERE id=?",name.strip(),id);
    }
    @Transactional
    public void replacePassword(Account account,String current,String next,String newToken,long expires){
        if(!PasswordHash.verify(current,account.hash()))throw new IllegalArgumentException("현재 비밀번호를 확인하세요.");
        if(current.equals(next))throw new IllegalArgumentException("현재 비밀번호와 다른 비밀번호를 입력하세요.");
        String hash=PasswordHash.create(next);
        if(db.update("UPDATE users SET password_hash=? WHERE id=? AND password_hash=?",hash,account.user().id(),account.hash())!=1)
            throw new IllegalArgumentException("다시 로그인하세요.");
        db.update("DELETE FROM sm6_sessions WHERE user_id=?",account.user().id());
        if(table("auth_sessions"))db.update("DELETE FROM auth_sessions WHERE user_id=?",account.user().id());
        issue(newToken,new Account(account.user(),hash,account.verified()),expires);
    }
    private boolean table(String name){
        return Boolean.TRUE.equals(db.execute((org.springframework.jdbc.core.ConnectionCallback<Boolean>)c->{
            try(var rs=c.getMetaData().getTables(c.getCatalog(),null,name,new String[]{"TABLE","BASE TABLE"})){
                while(rs.next())if(name.equalsIgnoreCase(rs.getString("TABLE_NAME")))return true;
                return false;
            }
        }));
    }
    @Transactional
    public void issue(String token,Account a,long expires){
        db.queryForObject("SELECT id FROM users WHERE id=? FOR UPDATE",Long.class,a.user.id());
        if(db.queryForObject("SELECT COUNT(*) FROM sm9_suspended WHERE user_id=?",Long.class,a.user.id())>0)
            throw new IllegalArgumentException("이용이 정지된 계정입니다.");
        db.update("INSERT INTO sm6_sessions(session_key,user_id,credential_tag,expires_ms) VALUES(?,?,?,?)",tag(token),a.user.id(),tag(a.hash),expires);
    }
    public Account resolve(String token){
        if(token==null||token.length()!=43)return null;
        var result=db.query("SELECT u.id,u.username,u.nickname,u.password_hash,u.email_verified_at,s.credential_tag FROM sm6_sessions s JOIN users u ON u.id=s.user_id WHERE s.session_key=? AND s.expires_ms>? AND NOT EXISTS (SELECT 1 FROM sm9_suspended b WHERE b.user_id=u.id)",
            (rs,i)->tag(rs.getString(4)).equals(rs.getString(6))?
              new Account(new UserInfo(rs.getLong(1),rs.getString(2),rs.getString(3)),rs.getString(4),rs.getTimestamp(5)!=null):null,
              tag(token),System.currentTimeMillis());
        return result.isEmpty()?null:result.get(0);
    }
    public void revoke(String token){if(token!=null)db.update("DELETE FROM sm6_sessions WHERE session_key=?",tag(token));}
    public void cleanup(){db.update("DELETE FROM sm6_sessions WHERE expires_ms<=?",System.currentTimeMillis());}
}
