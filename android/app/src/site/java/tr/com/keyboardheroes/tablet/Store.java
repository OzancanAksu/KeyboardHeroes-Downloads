package tr.com.keyboardheroes.tablet;

import android.app.Activity;

import org.json.JSONObject;

import java.util.function.Consumer;

/** The website APK sells nothing: outfits are bought in the Google Play version. */
final class Store {
    static final boolean AVAILABLE = false;

    Store(Activity activity, Consumer<JSONObject> page) { }

    void handle(String message) { }
    void onResume() { }
    void close() { }
}
