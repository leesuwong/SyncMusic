package syncmusic;

import jakarta.servlet.http.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
import com.fasterxml.jackson.databind.*;
import syncmusic.db.UserDAO;

@RestController
@RequestMapping("/api/settings")
public class Preferences {
    private final Accounts accounts;
    private final JdbcTemplate db;
    private final ObjectMapper mapper;
    public Preferences(Accounts accounts, JdbcTemplate db,ObjectMapper mapper){
        this.accounts=accounts;this.db=db;this.mapper=mapper;
    }
    private long member(HttpServletRequest req){
        var a=accounts.current(req);
        if(a==null)throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        return a.user().id();
    }
    private static final Set<String> FLAGS=Set.of("animations","rememberVolume","autoNext","shuffle","membership","chat","doNotDisturb","rememberSong","rememberPosition");
    private static void ensure(boolean yes){if(!yes)throw new ResponseStatusException(HttpStatus.BAD_REQUEST);}
    @GetMapping
    JsonNode read(HttpServletRequest req,HttpServletResponse res)throws Exception{
        res.setHeader("Cache-Control","no-store");
        var rows=db.queryForList("SELECT prefs FROM sm7_settings WHERE user_id=?",String.class,member(req));
        var data=rows.isEmpty()?mapper.createObjectNode():(com.fasterxml.jackson.databind.node.ObjectNode)mapper.readTree(rows.get(0));
 if(data.path("lastSong").asText().startsWith("demo:")){data.put("lastSong","");data.put("lastPosition",0);}
 return data;
    }
    @PostMapping(headers="X-SyncMusic=web")
    @Transactional
    public Map<String,Boolean> update(@RequestBody JsonNode input,HttpServletRequest req)throws Exception{
        long id=member(req);
        ensure(input.isObject()&&input.size()>0);
        db.queryForObject("SELECT id FROM users WHERE id=? FOR UPDATE",Long.class,id);
        input.fields().forEachRemaining(e->{
            String name=e.getKey();JsonNode v=e.getValue();
            if(FLAGS.contains(name))ensure(v.isBoolean());
            else switch(name){
                case "theme" -> ensure(Set.of("Midnight","Lavender","Ocean","Sunset","Pearl","Aurora").contains(v.asText()));
                case "repeat" -> ensure(v.isIntegralNumber()&&v.canConvertToInt()&&v.asInt()>=0&&v.asInt()<=2);
                case "defaultVolume","lastVolume" -> ensure(v.isNumber()&&v.asDouble()>=0&&v.asDouble()<=1);
                case "lastPosition" -> ensure(v.isNumber()&&v.asDouble()>=0&&v.asDouble()<=86400);
                case "lastSong" -> ensure(v.isTextual()&&v.asText().matches("(|/api/stream/[A-Za-z0-9]{1,32})"));
                default -> ensure(false);
            }
        });
        var old=db.queryForList("SELECT prefs FROM sm7_settings WHERE user_id=?",String.class,id);
        var merged=mapper.createObjectNode();
        if(!old.isEmpty())merged.setAll((com.fasterxml.jackson.databind.node.ObjectNode)mapper.readTree(old.get(0)));
        merged.setAll((com.fasterxml.jackson.databind.node.ObjectNode)input);
        String data=merged.toString();ensure(data.length()<=2000);
        if(old.isEmpty())
            db.update("INSERT INTO sm7_settings(user_id,prefs) VALUES(?,?)",id,data);
        else db.update("UPDATE sm7_settings SET prefs=? WHERE user_id=?",data,id);
        return Map.of("saved",true);
    }
}
