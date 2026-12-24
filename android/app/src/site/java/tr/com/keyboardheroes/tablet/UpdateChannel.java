package tr.com.keyboardheroes.tablet;

import android.app.Activity;
import android.webkit.WebView;

/** Website APK: new versions come from the official GitHub releases. */
final class UpdateChannel {
    static final boolean SELF_UPDATING = true;
    static final String USER_AGENT = "";
    private final ApkUpdater updater;

    UpdateChannel(Activity activity, WebView webView) {
        updater = new ApkUpdater(activity, webView);
    }

    void check(boolean forced) { updater.checkOnLauncher(forced); }
    void onResume() { updater.onResume(); }
    void close() { updater.close(); }
}
