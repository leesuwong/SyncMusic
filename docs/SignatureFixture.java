package syncmusic;
import org.springframework.boot.SpringApplication;
import org.springframework.jdbc.core.JdbcTemplate;
import syncmusic.online.AudiusClient;
import syncmusic.model.Song;
import java.util.List;
public class SignatureFixture {
 public static void main(String[] args) throws Exception {
 var ctx=SpringApplication.run(Web.class,"--server.address=127.0.0.1","--server.port=18786",
 "--spring.datasource.url=jdbc:h2:mem:signature;MODE=MySQL;DATABASE_TO_LOWER=TRUE","--spring.datasource.username=sa","--spring.datasource.password=",
 "--spring.web.resources.static-locations=file:./web/dist/");
 var db=ctx.getBean(JdbcTemplate.class);
 String[] names={"Late Evening","Blue Hour","Wildflower","Afterglow","Moonlit","Tangerine","Still Water","매우 긴 제목으로 노래를 듣는 밤 끝없이 이어지는 아름다운 음악을 들으며 걷는 거리"};
 String[] artists={"Haerim","Yunseo","Mina Park","Owen Lee","Dawn Club","Lumi","Noah Kim","SyncMusic"};
 for(int i=0;i<names.length;i++){
 String id="demo"+i, url="/api/stream/"+id, art="https://art.example.invalid/"+i+".png";
 db.update("INSERT INTO sm4_song(src,title,artist,art,public_track) VALUES(?,?,?,?,TRUE)",url,names[i],artists[i],art);
 ctx.getBean(RoomHub.class).register(List.of(new AudiusClient.Result(new Song(0,names[i],artists[i],"","",261000,0,"audio/wav","AUDIUS",id),art)));
 }
 System.out.println("SIGNATURE_READY");
 while(System.in.read()!=-1)ctx.getBean(RoomHub.class).disconnectAll();
 }
}