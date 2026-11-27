package ph.tttbe.review

data class Question(
    val id: String, val version: Int, val source: String, val location: String, val category: String,
    val originEvidence: String = "", val scenario: String = "", val groupId: String = "", val groupOrder: Int = 0,
    val stem: String, val choices: List<String>, val answer: Int, val rationale: String, val rationaleSource: String,
    val topic: String, val subtopic: String = "", val bloom: String, val examArea: String = "", val tags: String = ""
) {
    fun validate() {
        require(listOf(id, source, location, stem, rationale, rationaleSource, topic).all { it.isNotBlank() }) { "Missing ID, text, topic, citation or rationale" }
        require(version > 0 && choices.size >= 2 && choices.none { it.isBlank() } && choices.map { it.trim().lowercase() }.distinct().size == choices.size && answer in choices.indices) { "Invalid version, choices or key" }
        require(bloom in setOf("Remember", "Understand", "Apply", "Analyze", "Evaluate", "Create")) { "Unknown Bloom level" }
        require(category in setOf("Publisher practice", "Verified past PNLE item", "Other authorized material", "Nonclinical test fixture")) { "Unknown source category" }
        require(category != "Verified past PNLE item" || originEvidence.isNotBlank()) { "Origin evidence required" }
        require(if (groupId.isEmpty()) groupOrder == 0 else scenario.isNotBlank() && groupOrder > 0) { "Invalid shared situation" }
    }
}

class Bank(private val db: Store) {
    fun question(id: String, version: Int): Question? {
        val row = db.rows("SELECT * FROM item WHERE id=? AND version=?", id, version.toString()).singleOrNull() ?: return null
        return Question(row[0],row[1].toInt(),row[2],row[3],row[4],row[5],row[6],row[7],row[8].toInt(),row[9],
            db.rows("SELECT label FROM choice WHERE id=? AND version=? ORDER BY position", id, version.toString()).map { it.single() },
            row[10].toInt(),row[11],row[12],row[13],row[14],row[15],row[16],row[17])
    }

    fun stage(items: List<Question>) = db.transaction {
        items.forEach { item ->
            item.validate()
            val existing = question(item.id, item.version)
            if (existing != null) require(existing == item) { "Conflicting content for ${item.id} v${item.version}; use a new version" }
            else {
                db.exec("INSERT INTO item VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", item.id,item.version.toString(),item.source,item.location,item.category,item.originEvidence,item.scenario,item.groupId,item.groupOrder.toString(),item.stem,item.answer.toString(),item.rationale,item.rationaleSource,item.topic,item.subtopic,item.bloom,item.examArea,item.tags)
                item.choices.forEachIndexed { position, label -> db.exec("INSERT INTO choice VALUES(?,?,?,?)",item.id,item.version.toString(),position.toString(),label) }
            }
        }
    }

    fun approve(id: String, version: Int) = db.transaction {
        val item = requireNotNull(question(id, version)) { "Stage the item first" }
        item.validate()
        if (item.groupId.isNotEmpty()) {
            require(db.rows("SELECT other.id FROM approved a JOIN item other USING(id,version) WHERE other.groupId=? AND other.id<>? AND (other.groupOrder=? OR other.scenario<>?)", item.groupId,id,item.groupOrder.toString(),item.scenario).isEmpty()) { "Shared situation order or text conflicts" }
        }
        db.exec("INSERT OR REPLACE INTO approved VALUES(?,?)", id, version.toString())
    }

    fun retire(id: String) = db.exec("DELETE FROM approved WHERE id=?", id)

    internal fun select(limit: Int): List<List<String>> {
        val rows = db.rows("SELECT i.id,i.version,i.groupId,i.groupOrder FROM approved a JOIN item i USING(id,version) ORDER BY EXISTS(SELECT 1 FROM firstExposure f WHERE f.id=i.id), i.id")
        val bundles = rows.groupBy { if (it[2].isEmpty()) "item:"+it[0] else "group:"+it[2] }.values
        val packs = mutableMapOf<Int, List<List<String>>>(0 to emptyList())
        for (bundle in bundles) {
            val ordered = bundle.sortedBy { it[3].toInt() }
            for (size in limit - ordered.size downTo 0) {
                val prefix = packs[size] ?: continue
                packs.putIfAbsent(size + ordered.size, prefix + ordered)
            }
            if (limit in packs) break
        }
        return packs.getValue(packs.keys.max())
    }
}
