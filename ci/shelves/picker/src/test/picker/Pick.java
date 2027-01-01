package test.picker;
/** Stands in for Android's file picker, which the container lacks: gives the one file there is, at once. */
public class Pick extends android.app.Activity {
    @Override protected void onCreate(android.os.Bundle state) {
        super.onCreate(state);
        setResult(RESULT_OK, new android.content.Intent().setData(android.net.Uri.parse("content://test.picker/ralk.txt")).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION));
        finish();
    }
}
