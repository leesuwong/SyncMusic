package syncmusic;

import org.springframework.dao.DataAccessException;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class Health {
    private final JdbcTemplate db;
    Health(JdbcTemplate db) { this.db = db; }

    @GetMapping("/healthz")
    ResponseEntity<Void> health() {
        try {
            db.queryForObject("SELECT 1", Integer.class);
            return ResponseEntity.ok().build();
        } catch (DataAccessException unavailable) {
            return ResponseEntity.status(503).build();
        }
    }
}
