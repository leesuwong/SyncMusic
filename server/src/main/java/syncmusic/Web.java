package syncmusic;

import java.io.*;
import java.nio.file.*;
import java.net.URI;
import java.util.*;
import jakarta.servlet.http.*;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import syncmusic.online.AudiusClient;

@SpringBootApplication
@RestController
@RequestMapping("/api")
public class Web {
    public static void main(String[] args){ SpringApplication.run(Web.class,args); }
    private final RoomHub rooms; private final AudioStore audio; private final Accounts accounts; public Web(RoomHub rooms,AudioStore audio,Accounts accounts){this.rooms=rooms;this.audio=audio;this.accounts=accounts;} private final AudiusClient client = new AudiusClient();

    @GetMapping("/search")
    List<AudiusClient.Result> search(@RequestParam String q,HttpSession session) throws IOException {
        var rows=client.results(q); CollectionApi.cache(session,rows);rooms.register(rows); return rows;
    }

    @PostMapping("/room-track/{id}")
    void prepare(@PathVariable String id) throws IOException {
        if(!rooms.known("/api/stream/"+id)){
            var song=client.track(id);
            if(!id.equals(song.externalId())) throw new IllegalArgumentException();
            rooms.registerSaved(song);
        }
    }

    @GetMapping("/stream/{id}")
    ResponseEntity<Void> play(@PathVariable String id) throws IOException {
        client.track(id);
        return ResponseEntity.status(302).cacheControl(CacheControl.noStore())
            .location(URI.create("https://api.audius.co/v1/tracks/"+id+"/stream?app_name=SyncMusic")).build();
    }
    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    void bad(){}
    @ExceptionHandler(IOException.class)
    @ResponseStatus(HttpStatus.BAD_GATEWAY)
    void unavailable(){}

    record Entry(Path path,String type){}
    static class Library implements HttpSessionBindingListener {
        final Map<UUID,Entry> files=new HashMap<>();
        long total;
        public synchronized void valueUnbound(HttpSessionBindingEvent event){
            for(Entry entry:files.values()) entry.path().toFile().delete();
            files.clear();
        }
    }
    static synchronized Library library(HttpSession session){
        if(session.getAttribute("library")==null) session.setAttribute("library",new Library());
        return (Library)session.getAttribute("library");
    }
    @PostMapping("/uploads")
    Map<String,String> upload(HttpServletRequest req,HttpSession session,@RequestParam MultipartFile file,
                            @RequestHeader("X-SyncMusic") String marker) throws IOException {
        String name=Objects.toString(file.getOriginalFilename(),"").toLowerCase(Locale.ROOT);
        String type=switch(name.substring(name.lastIndexOf('.')+1)){
            case "mp3" -> "audio/mpeg"; case "wav" -> "audio/wav";
            case "m4a","mp4" -> "audio/mp4"; case "ogg","opus" -> "audio/ogg";
            case "flac" -> "audio/flac"; case "webm" -> "audio/webm";
            case "aac" -> "audio/aac"; default -> throw new IllegalArgumentException();
        };
        if(file.isEmpty()||!marker.equals("web"))throw new IllegalArgumentException();
        AudioStore.verify(file,type);String title=AudioStore.title(file);
        var member=accounts.current(req);
        if(member!=null)return audio.save(member.user().id(),file,type);
        Library lib=library(session);
        synchronized(lib){
            if(lib.total+file.getSize()>300L*1024*1024||lib.files.size()>=100)
                throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE);
            Path path=Files.createTempFile("syncmusic-",".audio");
            path.toFile().deleteOnExit();
            try {file.transferTo(path);} catch(IOException e){Files.deleteIfExists(path);throw e;}
            UUID id=UUID.randomUUID();
            lib.files.put(id,new Entry(path,type));lib.total+=file.getSize();
            String url="/api/uploads/"+id; var sources=CollectionApi.sources(session); synchronized(sources){sources.put(url,new CollectionApi.Track(url,title,"세션 업로드",null,0));} return Map.of("id",id.toString(),"url",url,"artist","세션 업로드");
        }
    }
    @GetMapping("/audio")
    List<AudioStore.Asset> mine(HttpServletRequest req){return audio.list(req);}
    @GetMapping({"/audio/{id}","/legacy/{id}"})
    void asset(HttpServletRequest req,HttpServletResponse res)throws IOException{audio.write(req,res,req.getRequestURI());}
    @GetMapping("/uploads/{id}")
    ResponseEntity<FileSystemResource> read(@PathVariable UUID id,HttpSession session){
        Library lib=library(session);
        synchronized(lib){
            Entry entry=lib.files.get(id);
            if(entry==null)throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            return ResponseEntity.ok().contentType(MediaType.parseMediaType(entry.type()))
                .header("X-Content-Type-Options","nosniff").cacheControl(CacheControl.noStore())
                .body(new FileSystemResource(entry.path()));
        }
    }
}
