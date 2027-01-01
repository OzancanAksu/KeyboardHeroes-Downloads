package tr.com.keyboardheroes.tablet;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.ApplicationExitInfo;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Point;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.TextView;
import android.widget.Toast;
import android.window.OnBackInvokedDispatcher;

import org.json.JSONObject;

public final class MainActivity extends Activity {
    private static final String BASE = "https://keyboardheroes.com.tr";
    private static final String HOST = "keyboardheroes.com.tr";
    private static final String APP_VERSION = BuildConfig.VERSION_NAME;
    private static final String LAUNCHER = BASE + "/android-launcher";
    private WebView browser;
    private Store store;
    private RewardAds rewardAds;
    private boolean foreground;
    private View root;
    private View status;
    private boolean loadFailed;
    private boolean inGame;
    private boolean inCombat;
    private boolean pageKeepsClear;
    private volatile String edges = "0,0,0,0";
    private String googleAnswer;

    private static boolean isTrusted(Uri uri) {
        return uri != null && "https".equalsIgnoreCase(uri.getScheme())
                && HOST.equalsIgnoreCase(uri.getHost())
                && uri.getPort() == -1;
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        turnForScreen();
        setContentView(R.layout.activity_main);
        root = findViewById(R.id.root);
        status = findViewById(R.id.status);
        findViewById(R.id.status_retry).setOnClickListener(view -> openLauncher());
        keepClearOfSystemBars();
        if (Build.VERSION.SDK_INT >= 33) {
            // Android 16 no longer calls onBackPressed for apps that target it.
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::handleBack);
        }
        browser = findViewById(R.id.browser);
        browser.setBackgroundColor(Color.rgb(18, 23, 39));
        browser.setOverScrollMode(View.OVER_SCROLL_NEVER);
        // Only invalidate previously cached HTML/JS after an APK upgrade.
        // Login cookies and server-saved accounts/builds are not erased.
        android.content.SharedPreferences versions =
                getSharedPreferences("kh_native_cache_version", MODE_PRIVATE);
        final boolean nativeVersionChanged = !APP_VERSION.equals(versions.getString("version", ""));
        if (nativeVersionChanged) {
            browser.clearCache(true);
            versions.edit().putString("version", APP_VERSION).apply();
        }

        WebSettings settings = browser.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setUserAgentString(settings.getUserAgentString()
                + " KeyboardHeroesAndroid/" + APP_VERSION + " KeyboardHeroesPlay/" + APP_VERSION);
        if (Build.VERSION.SDK_INT >= 26) settings.setSafeBrowsingEnabled(true);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(browser, false);
        browser.addJavascriptInterface(new Commands(), "KeyboardHeroesAndroid");
        browser.setWebChromeClient(new WebChromeClient());
        store = new Store(this, this::tellStore);
        rewardAds = new RewardAds(this, this::tellAds, () -> foreground && !inCombat && onGamePage());
        browser.setWebViewClient(new WebViewClient() {
            @Override public void onPageStarted(WebView view, String url, android.graphics.Bitmap icon) {
                setPageKeepsClear(false);
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (isTrusted(uri)) return false;
                if (request.isForMainFrame() && "https".equalsIgnoreCase(uri.getScheme())) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, uri)); }
                    catch (ActivityNotFoundException ignored) { }
                }
                return true;
            }
            @Override public void onPageFinished(WebView view, String url) {
                Uri uri = Uri.parse(url);
                if (loadFailed || !isTrusted(uri)) return;
                status.setVisibility(View.GONE);
                String path = uri.getPath();
                deliverGoogleAnswer();
                // Settles the order if the page asked before its start was reported here.
                view.evaluateJavascript("!!window.khEdges", answer -> {
                    if (!isFinishing() && !isDestroyed()) setPageKeepsClear("true".equals(answer));
                });
                if ("/play".equals(path)) {
                    inGame = true;
                    inCombat = false;
                    applyImmersive(false);
                } else if ("/android-launcher".equals(path) || "/android-launcher.html".equals(path)) {
                    inGame = false;
                    inCombat = false;
                    applyImmersive(false);
                    launcherReady();
                }
            }
            // Android ends the whole app when this is not handled. Page memory is
            // lost either way, but the player lands on the launcher, not outside.
            @Override public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                restartAfterRendererLoss(view, detail.didCrash());
                return true;
            }
            @Override public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse response) {
                if (request.isForMainFrame() && response.getStatusCode() == 401
                        && "/play".equals(request.getUrl().getPath())) {
                    runOnUiThread(() -> {
                        Toast.makeText(MainActivity.this, R.string.sign_in_first, Toast.LENGTH_SHORT).show();
                        openLauncher();
                    });
                } else if (request.isForMainFrame() && response.getStatusCode() >= 500) {
                    showOffline();
                }
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) showOffline();
            }
        });
        if (state == null) rememberGoogleAnswer(getIntent());
        reportLastExit();
        // A restored pre-upgrade WebView snapshot would resurrect obsolete menus.
        if (state != null && !nativeVersionChanged) {
            browser.restoreState(state);
        } else {
            openLauncher();
        }
    }

    /**
     * Android 15 and later draw the app over the whole display. The picture may reach under a camera
     * hole beside it when the page asked for its width and keeps its own buttons clear (Commands.edges);
     * every other page stays beside the hole. Bars that the system does not let us hide, and the
     * keyboard, always keep their room.
     */
    private void keepClearOfSystemBars() {
        if (Build.VERSION.SDK_INT < 35) return;
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            Insets hole = insets.getInsets(WindowInsets.Type.displayCutout());
            Insets bars = insets.getInsets(inCombat ? WindowInsets.Type.systemBars()
                    : WindowInsets.Type.systemBars() | WindowInsets.Type.ime());
            boolean wide = pageKeepsClear;
            view.setPadding(wide ? bars.left : Math.max(bars.left, hole.left), Math.max(bars.top, hole.top),
                    wide ? bars.right : Math.max(bars.right, hole.right), Math.max(bars.bottom, hole.bottom));
            float density = getResources().getDisplayMetrics().density;
            tellEdges(Math.round(Math.max(0, hole.left - bars.left) / density) + ",0,"
                    + Math.round(Math.max(0, hole.right - bars.right) / density) + ",0");
            // Zeroed, not consumed: a WebView (139 and later) that is told nothing keeps the old
            // keyboard and bar sizes, and the page can then be dragged up over an empty area.
            int all = WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime();
            // The cutout is a value of its own: left in, the browser reports the hole to pages beside it too.
            return new WindowInsets.Builder(insets).setInsets(all, Insets.NONE).setDisplayCutout(null).build();
        });
    }

    private void tellEdges(String now) {
        if (now.equals(edges)) return;
        edges = now;
        if (pageKeepsClear && browser != null)
            browser.evaluateJavascript("window.khEdges&&window.khEdges('" + now + "')", null);
    }

    private void setPageKeepsClear(boolean clear) {
        if (pageKeepsClear == clear) return;
        pageKeepsClear = clear;
        root.requestApplyInsets();
    }

    private void showStatus(boolean offline) {
        loadFailed = offline;
        ((TextView) findViewById(R.id.status_title))
                .setText(offline ? R.string.offline_title : R.string.loading);
        findViewById(R.id.status_message).setVisibility(offline ? View.VISIBLE : View.GONE);
        findViewById(R.id.status_retry).setVisibility(offline ? View.VISIBLE : View.GONE);
        findViewById(R.id.status_progress).setVisibility(offline ? View.GONE : View.VISIBLE);
        status.setVisibility(View.VISIBLE);
    }

    private void showOffline() {
        inGame = false;
        inCombat = false;
        applyImmersive(false);
        showStatus(true);
    }

    private void restartAfterRendererLoss(WebView view, boolean crashed) {
        if (view != browser) return;
        // A dead WebView may only be removed and destroyed.
        browser = null;
        if (view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view);
        view.destroy();
        Toast.makeText(getApplicationContext(), crashed
                ? R.string.page_crashed
                : R.string.page_out_of_memory, Toast.LENGTH_LONG).show();
        if (isFinishing() || isDestroyed()) return;
        finish();
        startActivity(new Intent(this, MainActivity.class));
    }

    // Says once why Android closed the app last time. Nothing is sent anywhere.
    private void reportLastExit() {
        if (Build.VERSION.SDK_INT < 30) return;
        try {
            ActivityManager manager = getSystemService(ActivityManager.class);
            java.util.List<ApplicationExitInfo> exits =
                    manager.getHistoricalProcessExitReasons(getPackageName(), 0, 5);
            android.content.SharedPreferences seen = getSharedPreferences("kh_exit", MODE_PRIVATE);
            boolean firstStart = !seen.contains("time");
            long before = seen.getLong("time", 0), newest = before;
            ApplicationExitInfo shown = null;
            for (ApplicationExitInfo exit : exits) {
                newest = Math.max(newest, exit.getTimestamp());
                if (shown == null && exit.getTimestamp() > before && exitText(exit.getReason()) != 0
                        && getPackageName().equals(exit.getProcessName())) shown = exit;
            }
            seen.edit().putLong("time", newest).apply();
            // The first start of this version only remembers older exits.
            if (shown == null || firstStart) return;
            new AlertDialog.Builder(this).setTitle(R.string.last_exit_title)
                    .setMessage(getString(R.string.last_exit_message, getString(exitText(shown.getReason())),
                            shown.getReason() + "/" + shown.getStatus(), shown.getRss() / 1024))
                    .setPositiveButton(R.string.ok, null).show();
        } catch (RuntimeException ignored) {
            // Diagnostics must never stop the game from opening.
        }
    }

    private static int exitText(int reason) {
        switch (reason) {
            case ApplicationExitInfo.REASON_LOW_MEMORY: return R.string.exit_low_memory;
            case ApplicationExitInfo.REASON_CRASH_NATIVE: return R.string.exit_native_crash;
            case ApplicationExitInfo.REASON_CRASH: return R.string.exit_app_error;
            case ApplicationExitInfo.REASON_ANR: return R.string.exit_not_responding;
            default: return 0;
        }
    }

    private void launcherReady() {
        if (browser == null) return;
        browser.evaluateJavascript("(function(){if(window.khLauncher){"
                + "window.khLauncher.setNativeVersion('" + APP_VERSION + "');"
                + "window.khLauncher.setUpdate('ready',100);}})()", null);
    }

    /** The screen stays on in a fight. The game draws about 60 frames, so a faster display only costs battery. */
    private void keepCombatSmooth(boolean fighting) {
        WindowManager.LayoutParams window = getWindow().getAttributes();
        float rate = fighting ? 60f : 0f;
        boolean awake = (window.flags & WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0;
        if (awake == fighting && window.preferredRefreshRate == rate) return;
        if (fighting) window.flags |= WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
        else window.flags &= ~WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
        window.preferredRefreshRate = rate;
        getWindow().setAttributes(window);
    }

    private void applyImmersive(boolean enabled) {
        keepCombatSmooth(enabled);
        root.requestApplyInsets();
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController bars = getWindow().getInsetsController();
            if (bars == null) return;
            // The whole game fills the display; a swipe from the edge shows the bars for a moment.
            bars.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            bars.hide(WindowInsets.Type.systemBars());
        } else {
            // There the keyboard would cover the menus without the bars.
            hideBarsBeforeAndroid11(enabled);
        }
    }

    /** Android 8 to 10 know no other way to hide the system bars. */
    @SuppressWarnings("deprecation")
    private void hideBarsBeforeAndroid11(boolean hide) {
        getWindow().getDecorView().setSystemUiVisibility(hide
                ? View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                : View.SYSTEM_UI_FLAG_VISIBLE);
    }

    /**
     * Phones play sideways. Tablets, unfolded foldables and desktop windows turn and
     * resize freely, so the manifest holds no orientation. The whole display counts, not
     * the window: a small window on a tablet must not turn the tablet.
     */
    private void turnForScreen() {
        int shortSide;
        if (Build.VERSION.SDK_INT >= 30) {
            Rect display = getWindowManager().getMaximumWindowMetrics().getBounds();
            shortSide = Math.min(display.width(), display.height());
        } else {
            shortSide = shortSideBeforeAndroid11();
        }
        boolean phone = shortSide < 600 * getResources().getDisplayMetrics().density;
        int wanted = phone ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                : ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED;
        if (getRequestedOrientation() != wanted) setRequestedOrientation(wanted);
    }

    @SuppressWarnings("deprecation")
    private int shortSideBeforeAndroid11() {
        Point display = new Point();
        getWindowManager().getDefaultDisplay().getRealSize(display);
        return Math.min(display.x, display.y);
    }

    private void openLauncher() {
        if (browser == null) return;
        inGame = false;
        inCombat = false;
        applyImmersive(false);
        showStatus(false);
        browser.loadUrl(LAUNCHER + "?apk=" + APP_VERSION);
    }

    private void launchGame() {
        if (inGame || browser == null) return;
        // Fetch updated competitive/reconnect game entry on each native release.
        browser.loadUrl(BASE + "/play?apk=" + APP_VERSION);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        rememberGoogleAnswer(intent);
        deliverGoogleAnswer();
    }

    /** Google refuses its sign-in page in a WebView, so the player's browser shows it and comes back. */
    private void rememberGoogleAnswer(Intent intent) {
        Uri uri = intent == null ? null : intent.getData();
        if (uri == null || !uri.isHierarchical() || !getPackageName().equals(uri.getScheme())
                || !"/google".equals(uri.getPath())) return;
        String code = uri.getQueryParameter("code");
        String error = uri.getQueryParameter("error");
        if (code != null && code.matches("[A-Za-z0-9_.-]{1,2000}")) {
            googleAnswer = "{code:'" + code + "',error:''}";
        } else {
            googleAnswer = "{code:'',error:'" + (error != null && error.matches("[a-z_]{1,30}") ? error : "failed") + "'}";
        }
    }

    private void deliverGoogleAnswer() {
        if (googleAnswer == null || browser == null || browser.getProgress() < 100) return;
        Uri page = browser.getUrl() == null ? null : Uri.parse(browser.getUrl());
        if (!isTrusted(page) || "/play".equals(page.getPath())) return;
        browser.evaluateJavascript("window.khGoogle&&window.khGoogle.receive(" + googleAnswer + ")", null);
        googleAnswer = null;
    }

    private final class Commands {
        /** How far a camera hole reaches into the picture: left,top,right,bottom in CSS pixels. */
        @JavascriptInterface public String edges() {
            if (Build.VERSION.SDK_INT < 35) return "";
            runOnUiThread(() -> {
                if (browser != null && browser.getUrl() != null && isTrusted(Uri.parse(browser.getUrl())))
                    setPageKeepsClear(true);
            });
            return edges;
        }
        @JavascriptInterface public void googleSignIn(String challenge, String language) {
            if (challenge == null || !challenge.matches("[A-Za-z0-9_-]{43}")
                    || language == null || !language.matches("tr|en|de")) return;
            runOnUiThread(() -> {
                if (browser == null || browser.getUrl() == null || !isTrusted(Uri.parse(browser.getUrl()))) return;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(BASE + "/auth/google?to=android&c="
                            + challenge + "&lang=" + language)));
                } catch (ActivityNotFoundException missing) {
                    googleAnswer = "{code:'',error:'browser'}";
                    deliverGoogleAnswer();
                }
            });
        }
        /** True in the Google Play version: the game page may then sell outfits. */
        @JavascriptInterface public boolean hasRewards() { return RewardAds.ENABLED; }
        @JavascriptInterface public void reward(String action) {
            if (action == null || action.length() > 20) return;
            runOnUiThread(() -> {
                if (rewardAds != null && onGamePage() && (!inCombat || "cancel".equals(action))) rewardAds.command(action);
            });
        }
        /** The same ad for a draw of the game server, named by its ticket. */
        @JavascriptInterface public void rewardFor(String ticket) {
            if (ticket == null || !ticket.matches("[A-Za-z0-9_-]{16,64}")) return;
            runOnUiThread(() -> {
                if (rewardAds != null && onGamePage() && !inCombat) rewardAds.prepare(ticket);
            });
        }
        @JavascriptInterface public boolean hasStore() { return Store.AVAILABLE; }
        @JavascriptInterface public void store(String message) {
            if (message == null || message.length() > 4000) return;
            runOnUiThread(() -> { if (store != null && onGamePage()) store.handle(message); });
        }
        @JavascriptInterface public void postMessage(String value) {
            if (value == null || value.length() > 100) return;
            runOnUiThread(() -> {
                if (browser == null || !isTrusted(Uri.parse(browser.getUrl()))) return;
                String path = Uri.parse(browser.getUrl()).getPath();
                if ("launcher-ready".equals(value) || "launcher-retry".equals(value)) {
                    if ("/android-launcher".equals(path)) launcherReady();
                } else if ("launcher-play".equals(value)) {
                    if ("/android-launcher".equals(path)) launchGame();
                } else if ("game-landscape".equals(value)) {
                    if ("/play".equals(path) && !inCombat) {
                        inCombat = true;
                        applyImmersive(true);
                    }
                } else if ("game-menu".equals(value)) {
                    if ("/play".equals(path) && inCombat) {
                        inCombat = false;
                        applyImmersive(false);
                    }
                } else if ("back-to-launcher".equals(value)) {
                    if ("/play".equals(path)) confirmExit();
                }
            });
        }
    }

    private boolean onGamePage() {
        String url = browser == null ? null : browser.getUrl();
        return url != null && isTrusted(Uri.parse(url)) && "/play".equals(Uri.parse(url).getPath());
    }

    /** Answers of the store reach the game page alone. JSON is valid JavaScript here. */
    private void tellAds(String state, long until, boolean demo) {
        if (isFinishing() || isDestroyed() || !onGamePage()) return;
        browser.evaluateJavascript("window.dispatchEvent(new CustomEvent('kh-reward',{detail:{state:"
            + JSONObject.quote(state) + ",until:" + until + ",demo:" + demo + "}}))", null);
    }
    private void tellStore(JSONObject answer) {
        if (isFinishing() || isDestroyed() || !onGamePage()) return;
        browser.evaluateJavascript("window.dispatchEvent(new CustomEvent('kh-store',{detail:" + answer + "}))", null);
    }

    private void confirmExit() {
        new AlertDialog.Builder(this).setTitle(R.string.leave_title)
                .setMessage(R.string.leave_message)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.exit, (dialog, which) -> openLauncher()).show();
    }
    /** Used by the system up to Android 12; later versions call handleBack directly. */
    @SuppressLint("GestureBackNavigation") // onCreate registers the replacement on Android 13+.
    @Override public void onBackPressed() { handleBack(); }

    private void handleBack() {
        if (inGame) {
            // The first system Back press leaves weapon details, the next
            // closes the inventory. Only if the game cannot handle it do we
            // show the arena exit confirmation.
            String current = browser == null ? null : browser.getUrl();
            if (current != null && isTrusted(Uri.parse(current))) {
                browser.evaluateJavascript(
                        "(function(){return !!(window.khAndroidBack&&window.khAndroidBack());})()",
                        handled -> {
                            if (!"true".equals(handled) && !isFinishing() && !isDestroyed())
                                confirmExit();
                        });
            } else confirmExit();
            return;
        }
        // Privacy and account pages lead back to the launcher, not out of the app.
        String page = browser == null ? null : browser.getUrl();
        if (!loadFailed && page != null && isTrusted(Uri.parse(page))
                && !String.valueOf(Uri.parse(page).getPath()).startsWith("/android-launcher")) {
            openLauncher();
            return;
        }
        new AlertDialog.Builder(this).setTitle(R.string.app_name)
                .setMessage(R.string.exit_message)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.exit, (d, w) -> finish()).show();
    }
    @Override public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        turnForScreen(); // Folding or unfolding changes the display under the open app.
        applyImmersive(inCombat);
    }
    /** Dialogs, ads and other apps can leave the bars on the screen. */
    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused && root != null) applyImmersive(inCombat);
    }
    @Override protected void onSaveInstanceState(Bundle bundle) {
        if (browser != null) browser.saveState(bundle);
        super.onSaveInstanceState(bundle);
    }
    @Override protected void onResume() {
        super.onResume();
        foreground = true;
        if (store != null) store.onResume();
    }
    @Override protected void onPause() {
        foreground = false;
        super.onPause();
    }
    @Override protected void onDestroy() {
        if (rewardAds != null) rewardAds.close();
        rewardAds = null;
        if (store != null) store.close();
        store = null;
        if (browser != null) {
            browser.removeJavascriptInterface("KeyboardHeroesAndroid");
            browser.destroy();
        }
        super.onDestroy();
    }
}
