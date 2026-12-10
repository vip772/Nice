package im;
import android.database.Cursor;
import java.util.function.Function;
/** Recording cursor conversion; never claims to implement the native protocol decoder. */
public class o3 {
    public static Function<byte[], Object> favorite, tags;
    public static int converted;
    public String field_xml, field_fromUser, field_sourceId;
    public Object field_favProto, field_tagProto;
    public void convertFrom(Cursor cursor) {
        converted++;
        String[] columns = cursor.getColumnNames();
        for (int i = 0; i < columns.length; i++) {
            switch (columns[i]) {
                case "xml" -> field_xml = cursor.getString(i);
                case "fromUser" -> field_fromUser = cursor.getString(i);
                case "sourceId" -> field_sourceId = cursor.getString(i);
                case "favProto" -> field_favProto = favorite.apply(cursor.getBlob(i));
                case "tagProto" -> field_tagProto = tags.apply(cursor.getBlob(i));
                default -> { }
            }
        }
    }
}
