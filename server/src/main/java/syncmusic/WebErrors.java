package syncmusic;

import java.util.Map;
import org.springframework.dao.DataAccessException;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

@RestControllerAdvice
public class WebErrors {
    @ExceptionHandler(DataAccessException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    Map<String,String> unavailable(){return Map.of("message","저장소를 사용할 수 없습니다. 잠시 후 다시 시도하세요.");}
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    @ResponseStatus(HttpStatus.PAYLOAD_TOO_LARGE)
    Map<String,String> size(){return Map.of("message","파일당 80MB까지 업로드할 수 있습니다.");}
}
