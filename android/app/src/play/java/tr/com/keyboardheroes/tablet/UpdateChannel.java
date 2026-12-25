package tr.com.keyboardheroes.tablet;

import android.app.Activity;
import android.webkit.WebView;

/** Google Play build: only Google Play may update the app. */
final class UpdateChannel {
    static final boolean SELF_UPDATING = false;
    /** Lets the web launcher leave out notes about the website APK. */
    static final String USER_AGENT = " KeyboardHeroesPlay/" + BuildConfig.VERSION_NAME;

    UpdateChannel(Activity activity, WebView webView) { }

    void check(boolean forced) { }
    void onResume() { }
    void close() { }
}
