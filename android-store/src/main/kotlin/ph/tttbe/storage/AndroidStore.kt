package ph.tttbe.storage

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import ph.tttbe.review.Schema
import ph.tttbe.review.Store

class AndroidStore(context: Context) : SQLiteOpenHelper(context.applicationContext,"private-review.db",null,2), Store {
    override fun onConfigure(db: SQLiteDatabase) = db.setForeignKeyConstraintsEnabled(true)
    override fun onCreate(db: SQLiteDatabase) = Schema.statements.forEach(db::execSQL)
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) { require(oldVersion==1 && newVersion==2); Schema.annotated.forEach(db::execSQL) }

    override fun exec(sql: String, vararg values: String) {
        if (values.isEmpty()) writableDatabase.execSQL(sql) else writableDatabase.execSQL(sql,values)
    }

    override fun rows(sql: String, vararg values: String): List<List<String>> = readableDatabase.rawQuery(sql,values).use { cursor ->
        buildList { while (cursor.moveToNext()) add(List(cursor.columnCount) { index -> cursor.getString(index) }) }
    }

    override fun <T> transaction(block: () -> T): T {
        val db = writableDatabase
        db.beginTransaction()
        try { return block().also { db.setTransactionSuccessful() } }
        finally { db.endTransaction() }
    }
}
