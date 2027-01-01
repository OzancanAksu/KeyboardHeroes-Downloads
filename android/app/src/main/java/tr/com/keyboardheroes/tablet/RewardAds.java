package tr.com.keyboardheroes.tablet;

import android.content.SharedPreferences;
import android.os.SystemClock;
import com.google.android.gms.ads.*;
import com.google.android.gms.ads.rewarded.*;
import com.google.android.ump.*;
import java.util.function.BooleanSupplier;

// The game server draws and keeps the prize. The ticket names the draw, so that Google can
// tell the server which one an ad was watched for. Without a ticket the menu theme is the reward.
final class RewardAds {
    static final boolean ENABLED = true;
    interface Reply { void send(String state, long until, boolean demo); }
    private final MainActivity owner;
    private final Reply reply;
    private final BooleanSupplier eligible;
    private final SharedPreferences prefs;
    private final ConsentInformation consent;
    private RewardedAd loaded;
    private boolean showing, closed, busy, initialized;
    private long readyAt;
    private int epoch;
    private String ticket;

    RewardAds(MainActivity owner, Reply reply, BooleanSupplier eligible) {
        this.owner = owner;
        this.reply = reply;
        this.eligible = eligible;
        prefs = owner.getSharedPreferences("kh-menu-rewards", 0);
        consent = UserMessagingPlatform.getConsentInformation(owner);
    }
    private void send(String state) {
        if (!closed) reply.send(state, prefs.getLong("until", 0), BuildConfig.KH_DEMO_ADS);
    }
    private boolean current(int id) { return !closed && id == epoch; }
    private void stop(int id) {
        if (!current(id)) return;
        loaded = null;
        busy = false;
        send("unavailable");
    }
    void prepare(String forTicket) {
        if (closed || showing) return;
        epoch++; loaded = null; busy = false;
        ticket = forTicket;
        begin();
    }
    void command(String action) {
        if (closed) return;
        if ("status".equals(action)) { send("status"); return; }
        if (showing) return;
        if ("cancel".equals(action)) { epoch++; loaded = null; busy = false; return; }
        if (!eligible.getAsBoolean()) { stop(epoch); return; }
        if ("privacy".equals(action) && !busy) {
            if (consent.getPrivacyOptionsRequirementStatus() == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED)
                UserMessagingPlatform.showPrivacyOptionsForm(owner, error -> send(error == null ? "status" : "unavailable"));
            else send("noform");
            return;
        }
        if ("show".equals(action)) { show(); return; }
        if (!"prepare".equals(action) || busy || loaded != null) return;
        ticket = null;
        begin();
    }
    private void begin() {
        if (!eligible.getAsBoolean()) { stop(epoch); return; }
        if (ticket == null && prefs.getLong("until", 0) > System.currentTimeMillis()) { send("status"); return; }
        final int id = ++epoch;
        busy = true;
        // Restrictive treatment for the whole audience. Do not infer age from a game account.
        ConsentRequestParameters params = new ConsentRequestParameters.Builder()
                .setTagForUnderAgeOfConsent(true).build();
        consent.requestConsentInfoUpdate(owner, params, () -> {
            if (!current(id) || !eligible.getAsBoolean()) { stop(id); return; }
            UserMessagingPlatform.loadAndShowConsentFormIfRequired(owner, error -> {
                if (!current(id) || error != null || !consent.canRequestAds() || !eligible.getAsBoolean()) {
                    stop(id); return;
                }
                if (initialized) { load(id); return; }
                MobileAds.setRequestConfiguration(new RequestConfiguration.Builder()
                    .setTagForUnderAgeOfConsent(RequestConfiguration.TAG_FOR_UNDER_AGE_OF_CONSENT_TRUE)
                    .setMaxAdContentRating(RequestConfiguration.MAX_AD_CONTENT_RATING_PG).build());
                MobileAds.initialize(owner, status -> owner.runOnUiThread(() -> {
                    initialized = true;
                    load(id);
                }));
            });
        }, error -> stop(id));
    }
    private void load(int id) {
        if (!current(id) || !eligible.getAsBoolean() || !consent.canRequestAds()) { stop(id); return; }
        final String unit = BuildConfig.DEBUG ? "ca-app-pub-3940256099942544/5224354917" : BuildConfig.KH_REWARD_UNIT;
        RewardedAd.load(owner, unit, new AdRequest.Builder().build(), new RewardedAdLoadCallback() {
            @Override public void onAdFailedToLoad(LoadAdError error) { stop(id); }
            @Override public void onAdLoaded(RewardedAd ad) {
                if (!current(id) || !eligible.getAsBoolean()) { stop(id); return; }
                if (ticket != null) ad.setServerSideVerificationOptions(
                    new ServerSideVerificationOptions.Builder().setCustomData(ticket).build());
                loaded = ad;
                busy = false;
                readyAt = SystemClock.elapsedRealtime();
                send("ready");
            }
        });
    }
    private void show() {
        if (loaded == null || !consent.canRequestAds() || SystemClock.elapsedRealtime() - readyAt > 60000) {
            stop(epoch); return;
        }
        RewardedAd ad = loaded;
        loaded = null;
        showing = true;
        final boolean themed = ticket == null;
        ad.setFullScreenContentCallback(new FullScreenContentCallback() {
            @Override public void onAdDismissedFullScreenContent() { showing = false; send("closed"); }
            @Override public void onAdFailedToShowFullScreenContent(AdError error) { showing = false; send("unavailable"); }
        });
        ad.show(owner, reward -> {
            long now = System.currentTimeMillis();
            if (themed && prefs.getLong("until", 0) <= now) prefs.edit().putLong("until", now + 3600000L).apply();
            send("earned");
        });
    }
    void close() { closed = true; epoch++; loaded = null; }
}
