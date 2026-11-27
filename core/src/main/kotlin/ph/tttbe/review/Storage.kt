package ph.tttbe.review

interface Store {
    fun exec(sql: String, vararg values: String)
    fun rows(sql: String, vararg values: String): List<List<String>>
    fun <T> transaction(block: () -> T): T
}

object Schema {
    val annotated = listOf(
        "CREATE TABLE alarmOccurrence(day TEXT PRIMARY KEY,due INTEGER NOT NULL,phase TEXT NOT NULL,reason TEXT NOT NULL DEFAULT '',sessionId TEXT NOT NULL DEFAULT '')",
        "CREATE TABLE alarmCredential(slot TEXT PRIMARY KEY,salt TEXT NOT NULL,digest TEXT NOT NULL)"
    )
    val statements = listOf(
        "CREATE TABLE item(id TEXT NOT NULL, version INTEGER NOT NULL CHECK(version>0), source TEXT NOT NULL, location TEXT NOT NULL, category TEXT NOT NULL, originEvidence TEXT NOT NULL, scenario TEXT NOT NULL, groupId TEXT NOT NULL, groupOrder INTEGER NOT NULL, stem TEXT NOT NULL, answer INTEGER NOT NULL, rationale TEXT NOT NULL, rationaleSource TEXT NOT NULL, topic TEXT NOT NULL, subtopic TEXT NOT NULL, bloom TEXT NOT NULL, examArea TEXT NOT NULL, tags TEXT NOT NULL, PRIMARY KEY(id,version))",
        "CREATE TABLE choice(id TEXT NOT NULL, version INTEGER NOT NULL, position INTEGER NOT NULL, label TEXT NOT NULL, PRIMARY KEY(id,version,position), FOREIGN KEY(id,version) REFERENCES item(id,version))",
        "CREATE TABLE approved(id TEXT PRIMARY KEY, version INTEGER NOT NULL, FOREIGN KEY(id,version) REFERENCES item(id,version))",
        "CREATE TABLE session(id TEXT PRIMARY KEY, day TEXT NOT NULL, status TEXT NOT NULL CHECK(status IN ('active','completed','paused')), position INTEGER NOT NULL DEFAULT 0, feedback INTEGER NOT NULL DEFAULT 0, reason TEXT NOT NULL DEFAULT '')",
        "CREATE UNIQUE INDEX one_active ON session(status) WHERE status='active'",
        "CREATE TABLE assignment(sessionId TEXT NOT NULL REFERENCES session(id), position INTEGER NOT NULL, id TEXT NOT NULL, version INTEGER NOT NULL, PRIMARY KEY(sessionId,position), UNIQUE(sessionId,id), FOREIGN KEY(id,version) REFERENCES item(id,version))",
        "CREATE TABLE attempt(sessionId TEXT NOT NULL, position INTEGER NOT NULL, picked INTEGER NOT NULL, correct INTEGER NOT NULL, at INTEGER NOT NULL, PRIMARY KEY(sessionId,position), FOREIGN KEY(sessionId,position) REFERENCES assignment(sessionId,position))",
        "CREATE TABLE firstExposure(id TEXT PRIMARY KEY, sessionId TEXT NOT NULL, position INTEGER NOT NULL, FOREIGN KEY(sessionId,position) REFERENCES attempt(sessionId,position))",
        "CREATE TABLE retry(id TEXT NOT NULL, version INTEGER NOT NULL, picked INTEGER NOT NULL, correct INTEGER NOT NULL, at INTEGER NOT NULL, FOREIGN KEY(id,version) REFERENCES item(id,version))",
        "CREATE TABLE credited(day TEXT PRIMARY KEY, sessionId TEXT NOT NULL REFERENCES session(id))",
        "CREATE TABLE bedtime(singleton INTEGER PRIMARY KEY CHECK(singleton=1), kind TEXT NOT NULL CHECK(kind IN ('unset','confirmed','remind')), at INTEGER NOT NULL, sawLock INTEGER NOT NULL CHECK(sawLock IN (0,1)))",
        "INSERT INTO bedtime VALUES(1,'unset',0,0)",
        "CREATE TABLE weekday(day INTEGER PRIMARY KEY CHECK(day BETWEEN 1 AND 7), minute INTEGER NOT NULL CHECK(minute BETWEEN 0 AND 1439))"
    ) + annotated
}
