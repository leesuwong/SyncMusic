package syncmusic;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import jakarta.servlet.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.http.*;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AudioStore {
    static final int CHUNK=512*1024;
    private final JdbcTemplate db;
    private final Accounts accounts;
    public AudioStore(JdbcTemplate db,Accounts accounts){this.db=db;this.accounts=accounts;}
    record Asset(String url,String name,String artist,String cover){}
    record Source(String id,boolean legacy,long user,String mime,long size){}
    private static ResponseStatusException missing(){return new ResponseStatusException(HttpStatus.NOT_FOUND);}
    private boolean legacy(){
        return Boolean.TRUE.equals(db.execute((org.springframework.jdbc.core.ConnectionCallback<Boolean>)c->{
            try(var rs=c.getMetaData().getTables(c.getCatalog(),c.getSchema(),"user_uploads",new String[]{"TABLE","BASE TABLE"})){
                while(rs.next())if("user_uploads".equalsIgnoreCase(rs.getString("TABLE_NAME")))return true;
                return false;
            }
        }));
    }
    static void verify(MultipartFile file,String mime)throws IOException{
        if(file.getSize()<12||file.getSize()>80L*1024*1024)throw new IllegalArgumentException();
        byte[] data;try(var in=file.getInputStream()){data=in.readNBytes(32);}
        String header=new String(data,StandardCharsets.ISO_8859_1);
        boolean valid=switch(mime){
            case "audio/wav" -> header.startsWith("RIFF")&&header.startsWith("WAVE",8);
            case "audio/mpeg" -> header.startsWith("ID3")||((data[0]&255)==255&&(data[1]&224)==224);
            case "audio/aac" -> header.startsWith("ID3")||((data[0]&255)==255&&(data[1]&246)==240);
            case "audio/mp4" -> header.startsWith("ftyp",4);
            case "audio/ogg" -> header.startsWith("OggS");
            case "audio/flac" -> header.startsWith("fLaC");
            case "audio/webm" -> header.startsWith("\u001a\u0045\u00df\u00a3");
            default -> false;
        };
        if(!valid)throw new IllegalArgumentException();
    }
    static String title(MultipartFile file){
        String name=Objects.toString(file.getOriginalFilename(),"").replace('\\','/');
        name=name.substring(name.lastIndexOf('/')+1).replaceFirst("[.][^.]+$","").strip();
        if(name.isBlank()||name.length()>240||name.chars().anyMatch(Character::isISOControl))throw new IllegalArgumentException();
        return name;
    }
    private long member(HttpServletRequest req){
        var a=accounts.current(req);if(a==null)throw missing();return a.user().id();
    }
    @Transactional(rollbackFor=Exception.class)
    public Map<String,String> save(long user,MultipartFile file,String type)throws IOException{
        db.queryForObject("SELECT id FROM users WHERE id=? FOR UPDATE",Long.class,user);
        long size=db.queryForObject("SELECT COALESCE(SUM(bytes_total),0) FROM sm8_audio WHERE user_id=?",Long.class,user);
        if(size+file.getSize()>300L*1024*1024||db.queryForObject("SELECT COUNT(*) FROM sm8_audio WHERE user_id=?",Long.class,user)>=100)
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE);
        String id=UUID.randomUUID().toString(),url="/api/audio/"+id,name=title(file);
        db.update("INSERT INTO sm8_audio(id,user_id,title,mime,bytes_total,created_ms) VALUES(?,?,?,?,?,?)",id,user,name,type,file.getSize(),System.currentTimeMillis());
        try(var input=file.getInputStream()){
            int part=0;long read=0;
            while(read<file.getSize()){
                byte[] chunk=input.readNBytes(CHUNK);
                if(chunk.length==0)throw new EOFException();
                db.update("INSERT INTO sm8_part VALUES(?,?,?)",id,part++,chunk);
                read+=chunk.length;
            }
        }
        db.update("INSERT INTO sm4_song(src,title,artist,public_track) VALUES(?,?,?,FALSE)",url,name,"내 업로드");
        return Map.of("id",id,"url",url,"artist","내 업로드");
    }
    public List<Asset> list(HttpServletRequest req){
        var a=accounts.current(req);if(a==null)return List.of();
        long user=a.user().id();
        List<Asset> result=db.query("SELECT id,title FROM sm8_audio WHERE user_id=? ORDER BY created_ms DESC",
            (rs,i)->new Asset("/api/audio/"+rs.getString(1),rs.getString(2),"내 업로드",null),user);
        if(legacy())result.addAll(db.query("SELECT s.id,s.title,s.artist FROM songs s JOIN user_uploads u ON s.id=u.song_id JOIN song_files f ON s.id=f.song_id WHERE u.user_id=? AND s.source='LOCAL' ORDER BY u.uploaded_at DESC",
            (rs,i)->new Asset("/api/legacy/"+rs.getLong(1),rs.getString(2),Objects.toString(rs.getString(3),"JavaFX"),null),user));
        return result;
    }
    Source source(HttpServletRequest req,String url){
        long user=member(req);
        if(url.startsWith("/api/legacy/")&&url.matches("/api/legacy/[0-9]{1,18}")&&legacy()){
            String id=url.substring(url.lastIndexOf('/')+1);
            return db.query("SELECT s.mime_type,OCTET_LENGTH(f.file_data) FROM songs s JOIN user_uploads u ON s.id=u.song_id JOIN song_files f ON s.id=f.song_id WHERE s.id=? AND u.user_id=? AND s.source='LOCAL'",
              (rs,i)->new Source(id,true,user,rs.getString(1),rs.getLong(2)),id,user).stream().findFirst().orElseThrow(AudioStore::missing);
        }
        if(!url.matches("/api/audio/[a-f0-9-]{36}"))throw missing();
        String id=url.substring(url.lastIndexOf('/')+1);
        return db.query("SELECT mime,bytes_total FROM sm8_audio WHERE id=? AND user_id=?",
            (rs,i)->new Source(id,false,user,rs.getString(1),rs.getLong(2)),id,user).stream().findFirst().orElseThrow(AudioStore::missing);
    }
    void authorize(HttpServletRequest req,String url){
        if(url==null)return;
        if(url.startsWith("/api/uploads/")){
            Web.Library lib=Web.library(req.getSession());
            synchronized(lib){if(!lib.files.containsKey(UUID.fromString(url.substring(13))))throw missing();}
        }else if(url.startsWith("/api/audio/")||url.startsWith("/api/legacy/")){
            Source asset=source(req,url);
            if(asset.legacy){
                try{db.update("INSERT INTO sm4_song(src,title,artist,public_track) SELECT ?,title,COALESCE(artist,'JavaFX'),FALSE FROM songs WHERE id=? AND NOT EXISTS (SELECT 1 FROM sm4_song WHERE src=?)",url,asset.id,url);}
                catch(org.springframework.dao.DuplicateKeyException ignored){}
            }
        }
    }
    public void write(HttpServletRequest req,HttpServletResponse res,String url)throws IOException{
        Source audio=source(req,url);long n=audio.size,start=0,end=n-1;
        String mime=Objects.toString(audio.mime,"").toLowerCase(Locale.ROOT);
        if(!mime.matches("audio/[a-z0-9.+-]+"))mime="application/octet-stream";
        res.setContentType(mime);res.setHeader("Accept-Ranges","bytes");res.setHeader("Cache-Control","private, no-store");
        String range=req.getHeader("Range");
        if(range!=null){
            try{
                var ranges=HttpRange.parseRanges(range);
                if(ranges.size()!=1)throw new IllegalArgumentException();
                start=ranges.get(0).getRangeStart(n);end=ranges.get(0).getRangeEnd(n);
                if(start<0||end<start||start>=n)throw new IllegalArgumentException();
            }catch(IllegalArgumentException ex){res.setStatus(416);res.setHeader("Content-Range","bytes */"+n);return;}
            res.setStatus(206);res.setHeader("Content-Range","bytes "+start+"-"+end+"/"+n);
        }
        res.setContentLengthLong(end-start+1);
        if(req.getMethod().equals("HEAD"))return;
        OutputStream out=res.getOutputStream();
        while(start<=end){
            int offset=audio.legacy?0:(int)(start%CHUNK),take=(int)Math.min(CHUNK-offset,end-start+1);
            byte[] part=audio.legacy?
                db.queryForObject("SELECT SUBSTRING(f.file_data,?,?) FROM song_files f JOIN user_uploads u ON u.song_id=f.song_id WHERE f.song_id=? AND u.user_id=?",byte[].class,start+1,take,audio.id,audio.user):
                db.queryForObject("SELECT chunk_data FROM sm8_part WHERE audio_id=? AND part_no=?",byte[].class,audio.id,start/CHUNK);
            if(part==null||part.length<offset+take)throw new EOFException();
            out.write(part,offset,take);start+=take;
        }
    }
}
