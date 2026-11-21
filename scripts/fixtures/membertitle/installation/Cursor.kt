package android.database

interface Cursor : AutoCloseable {
    fun moveToFirst(): Boolean
    fun isNull(column: Int): Boolean
    fun getString(column: Int): String?
    fun getBlob(column: Int): ByteArray
    fun getLong(column: Int): Long
    fun getType(column: Int): Int
    companion object { const val FIELD_TYPE_STRING = 3; const val FIELD_TYPE_BLOB = 4 }
}
