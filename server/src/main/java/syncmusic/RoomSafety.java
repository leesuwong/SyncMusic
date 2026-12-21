package syncmusic;

import java.util.*;
import org.springframework.http.server.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;
import jakarta.servlet.http.Cookie;

@Service
class RoomSafety implements HandshakeInterceptor {
    record Identity(String key,Long account){}
    record Report(long id,String title,String name,String account,String reason,String evidence,long at,boolean reviewed){}
    private final Accounts accounts;
    private final JdbcTemplate db;
    RoomSafety(Accounts accounts,JdbcTemplate db){this.accounts=accounts;this.db=db;}

    @Override public boolean beforeHandshake(ServerHttpRequest request,ServerHttpResponse response,
            WebSocketHandler handler,Map<String,Object> attributes){
        var req=((ServletServerHttpRequest)request).getServletRequest();
        var user=accounts.current(req);
        Long id=user==null?null:user.user().id();
        String key;
        if(id!=null) key=CollectionApi.key("member:"+id);
        else {
            String guest=null;
            if(req.getCookies()!=null)for(Cookie c:req.getCookies())
                if(c.getName().equals("sm4") && c.getValue().matches("[a-f0-9-]{36}"))guest=c.getValue();
            if(guest==null){
                guest=UUID.randomUUID().toString();
                Cookie c=new Cookie("sm4",guest);
                c.setPath("/api");c.setHttpOnly(true);c.setSecure(req.isSecure());
                c.setMaxAge(90*86400);c.setAttribute("SameSite","Strict");
                ((ServletServerHttpResponse)response).getServletResponse().addCookie(c);
            }
            key=Privacy.guest(db,CollectionApi.key(guest));
        }
        attributes.put("identity",new Identity(key,id));
        return true;
    }
    @Override public void afterHandshake(ServerHttpRequest req,ServerHttpResponse res,WebSocketHandler h,Exception e){}

    Set<String> blocks(String viewer){
        return new HashSet<>(db.queryForList("SELECT target FROM sm10_blocks WHERE viewer=?",String.class,viewer));
    }
    void block(String viewer,String target,boolean enabled){
        if(enabled){
            try{db.update("INSERT INTO sm10_blocks(viewer,target) VALUES(?,?)",viewer,target);}
            catch(org.springframework.dao.DuplicateKeyException ignored){}
        }else db.update("DELETE FROM sm10_blocks WHERE viewer=? AND target=?",viewer,target);
    }
    void report(RoomHub.Room room,String from,Identity target,String name,String reason,String text){
        RoomHub.check(Set.of("욕설·괴롭힘","스팸·광고","부적절한 콘텐츠","기타").contains(reason),"신고 사유를 선택하세요.");
        long now=System.currentTimeMillis();
        RoomHub.check(db.queryForObject("SELECT COUNT(*) FROM sm10_reports WHERE reporter=? AND created_ms>?",
            Long.class,from,now-3600000)<10,"한 시간에 최대 10건까지 신고할 수 있어요.");
        RoomHub.check(db.queryForObject("SELECT COUNT(*) FROM sm10_reports WHERE reporter=? AND target=? AND room_id=? AND created_ms>?",
            Long.class,from,target.key(),room.id,now-60000)==0,"이미 신고한 참여자예요. 1분 후 다시 시도하세요.");
        db.update("INSERT INTO sm10_reports(room_id,room_title,reporter,target,target_user,target_name,reason,evidence,created_ms) VALUES(?,?,?,?,?,?,?,?,?)",
            room.id,room.title,from,target.key(),target.account(),name,reason,text,now);
    }
    List<Report> reports(int page,boolean reviewed){
        if(page<0||page>100000)throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST);
        return db.query("""
            SELECT r.id,r.room_title,r.target_name,u.username,r.reason,r.evidence,r.created_ms,r.reviewed
            FROM sm10_reports r LEFT JOIN users u ON r.target_user=u.id
            WHERE r.reviewed=? ORDER BY r.id DESC LIMIT 11 OFFSET ?
            """,(rs,i)->new Report(rs.getLong(1),rs.getString(2),rs.getString(3),rs.getString(4),rs.getString(5),
                rs.getString(6),rs.getLong(7),rs.getBoolean(8)),reviewed,page*10);
    }
}
