-- the testers' group a Premium account may enter, and who came in that way
CREATE TABLE settings (key TEXT PRIMARY KEY, value TEXT NOT NULL);
CREATE TABLE testers_joined (user_id INTEGER PRIMARY KEY, joined_at INTEGER NOT NULL);
