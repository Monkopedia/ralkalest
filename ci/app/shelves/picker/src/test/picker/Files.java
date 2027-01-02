package test.picker;
import android.content.ContentValues; import android.database.Cursor; import android.database.MatrixCursor; import android.net.Uri; import android.os.ParcelFileDescriptor; import java.io.*;
public class Files extends android.content.ContentProvider {
    static final byte[] TEXT = "picked by hand".getBytes();
    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri u) { return "text/plain"; }
    @Override public Cursor query(Uri u, String[] columns, String s, String[] a, String o) {
        String[] c = columns != null ? columns : new String[] {"_display_name", "_size"}; Object[] row = new Object[c.length];
        for (int i = 0; i < c.length; i++) row[i] = c[i].equals("_display_name") ? "ralk.txt" : c[i].equals("_size") ? (Object) TEXT.length : c[i].equals("mime_type") ? "text/plain" : null;
        MatrixCursor m = new MatrixCursor(c); m.addRow(row); return m;
    }
    @Override public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
        File f = new File(getContext().getCacheDir(), "ralk.txt");
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(TEXT); } catch (IOException e) { throw new FileNotFoundException(e.toString()); }
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
