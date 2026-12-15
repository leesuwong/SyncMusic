CREATE TABLE IF NOT EXISTS sm9_operations (
 id INT PRIMARY KEY, notice VARCHAR(300) NOT NULL, maintenance BOOLEAN NOT NULL
);
INSERT INTO sm9_operations(id,notice,maintenance) VALUES(1,'',FALSE);
CREATE TABLE IF NOT EXISTS sm9_suspended (
 user_id BIGINT PRIMARY KEY, FOREIGN KEY(user_id) REFERENCES users(id) ON DELETE CASCADE
);
