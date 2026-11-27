package ph.tttbe.review

import org.json.JSONArray

class ReviewImport(private val bank: Bank) {
    private val fields = "id,version,source,location,category,originEvidence,scenario,groupId,groupOrder,stem,choices,answer,rationale,rationaleSource,topic,subtopic,bloom,examArea,tags".split(',')

    fun stageJson(text: String): Int {
        val array = JSONArray(text.removePrefix("\uFEFF"))
        val items = (0 until array.length()).map { position ->
            parse(position+1) {
                val obj=array.getJSONObject(position)
                val values=fields.associateWith { key -> if (obj.isNull(key)) "" else obj.get(key).toString() }
                record(values)
            }
        }
        bank.stage(items)
        return items.size
    }

    fun stageCsv(text: String): Int {
        val rows = csv(text.removePrefix("\uFEFF")); require(rows.isNotEmpty()) { "Missing CSV header" }
        val header = rows.first(); require(header.size==header.distinct().size && header.containsAll(fields)) { "Use the supplied CSV template; missing or duplicated column" }
        val items=rows.drop(1).filterNot { it==listOf("") }.mapIndexed { index, columns -> parse(index+2) {
            require(columns.size==header.size) { "Wrong column count" }; record(header.zip(columns).toMap())
        } }
        bank.stage(items)
        return items.size
    }

    private inline fun parse(row: Int, block: () -> Question): Question = try { block().also { it.validate() } }
    catch (failure: Exception) { throw IllegalArgumentException("Record $row: ${failure.message}",failure) }

    private fun record(data: Map<String,String>): Question {
        fun value(key: String) = data.getValue(key)
        val options=JSONArray(value("choices"))
        val labels=(0 until options.length()).map { index -> (options.get(index) as? String) ?: throw IllegalArgumentException("Expected a string for choice ${index+1}") }
        val key=value("answer").toIntOrNull() ?: throw IllegalArgumentException("Verified numeric answer required (1 = first choice)")
        return Question(value("id"),value("version").toInt(),value("source"),value("location"),value("category"),value("originEvidence"),value("scenario"),value("groupId"),value("groupOrder").ifEmpty { "0" }.toInt(),value("stem"),labels,key-1,value("rationale"),value("rationaleSource"),value("topic"),value("subtopic"),value("bloom"),value("examArea"),value("tags"))
    }

    private fun csv(input: String): List<List<String>> {
        val rows=mutableListOf<List<String>>(); var row=mutableListOf<String>(); val cell=StringBuilder()
        var quoted=false; var closed=false; var index=0
        fun endCell() { row.add(cell.toString()); cell.clear(); closed=false }
        fun endRow() { endCell(); rows.add(row); row=mutableListOf() }
        while (index<input.length) {
            val token=input[index++]
            if (quoted) {
                if (token!='"') cell.append(token)
                else if (index<input.length && input[index]=='"') { cell.append('"'); index++ }
                else { quoted=false; closed=true }
            } else when(token) {
                '"' -> { require(cell.isEmpty() && !closed) { "Unexpected quote" }; quoted=true }
                ',' -> endCell()
                '\r','\n' -> { if (token=='\r' && index<input.length && input[index]=='\n') index++; endRow() }
                else -> { require(!closed) { "Unexpected text after closing quote" }; cell.append(token) }
            }
        }
        require(!quoted) { "Unclosed quoted field" }
        if (row.isNotEmpty() || cell.isNotEmpty() || closed) endRow()
        return rows
    }
}
