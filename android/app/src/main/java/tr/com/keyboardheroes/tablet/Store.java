package tr.com.keyboardheroes.tablet;

import android.app.Activity;

import com.android.billingclient.api.BillingClient;
import com.android.billingclient.api.BillingClientStateListener;
import com.android.billingclient.api.BillingFlowParams;
import com.android.billingclient.api.BillingResult;
import com.android.billingclient.api.PendingPurchasesParams;
import com.android.billingclient.api.ProductDetails;
import com.android.billingclient.api.Purchase;
import com.android.billingclient.api.QueryProductDetailsParams;
import com.android.billingclient.api.QueryPurchasesParams;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Google Play purchases. The app only opens Google's own purchase window and hands the
 * proof of purchase to the game page; the game server asks Google whether it is real,
 * gives the outfit to the signed-in game account and acknowledges the purchase.
 */
final class Store {
    static final boolean AVAILABLE = true;

    private final Activity activity;
    private final Consumer<JSONObject> page;
    private final BillingClient billing;
    private final Map<String, ProductDetails> products = new HashMap<>();
    private boolean connecting, opened;
    private final List<Runnable> waiting = new ArrayList<>();

    /** `page` receives every answer on the main thread. */
    Store(Activity activity, Consumer<JSONObject> page) {
        this.activity = activity;
        this.page = page;
        billing = BillingClient.newBuilder(activity)
                .setListener(this::purchasesUpdated)
                .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
                .enableAutoServiceReconnection()
                .build();
    }

    /** {op:'open', products:[id…]} or {op:'buy', product:id, buyer:hash of the game account}. */
    void handle(String message) {
        try {
            JSONObject order = new JSONObject(message);
            String op = order.getString("op");
            if ("open".equals(op)) {
                JSONArray wanted = order.getJSONArray("products");
                List<String> ids = new ArrayList<>();
                for (int i = 0; i < wanted.length() && i < 100; i++) {
                    String id = wanted.getString(i);
                    if (id.matches("[a-z0-9_.]{1,60}")) ids.add(id);
                }
                opened = true;
                connected(() -> { showProducts(ids); showPurchases(); });
            } else if ("buy".equals(op)) {
                String product = order.getString("product"), buyer = order.getString("buyer");
                if (buyer.matches("[a-f0-9]{40}")) connected(() -> buy(product, buyer));
            }
        } catch (JSONException ignored) {
            // Not an order this version knows.
        }
    }

    /** A payment can finish while the app is in the background and its answer be missed. */
    void onResume() { if (opened) connected(this::showPurchases); }
    void close() { billing.endConnection(); }

    private void connected(Runnable work) {
        if (billing.isReady()) { work.run(); return; }
        waiting.add(work);
        if (connecting) return;
        connecting = true;
        billing.startConnection(new BillingClientStateListener() {
            @Override public void onBillingSetupFinished(BillingResult result) {
                activity.runOnUiThread(() -> {
                    connecting = false;
                    List<Runnable> work = new ArrayList<>(waiting);
                    waiting.clear();
                    if (ok(result)) for (Runnable next : work) next.run();
                    else ended("unavailable", result);
                });
            }
            @Override public void onBillingServiceDisconnected() {
                activity.runOnUiThread(() -> { connecting = false; });
            }
        });
    }

    private void showProducts(List<String> ids) {
        if (ids.isEmpty()) return;
        List<QueryProductDetailsParams.Product> wanted = new ArrayList<>();
        for (String id : ids) wanted.add(QueryProductDetailsParams.Product.newBuilder()
                .setProductId(id).setProductType(BillingClient.ProductType.INAPP).build());
        billing.queryProductDetailsAsync(
                QueryProductDetailsParams.newBuilder().setProductList(wanted).build(),
                (result, found) -> activity.runOnUiThread(() -> {
                    if (!ok(result)) { ended("unavailable", result); return; }
                    JSONArray list = new JSONArray();
                    for (ProductDetails details : found.getProductDetailsList()) {
                        ProductDetails.OneTimePurchaseOfferDetails offer = offer(details);
                        if (offer == null) continue;
                        products.put(details.getProductId(), details);
                        list.put(json("id", details.getProductId(), "price", offer.getFormattedPrice()));
                    }
                    page.accept(json("type", "products", "products", list));
                }));
    }

    private static ProductDetails.OneTimePurchaseOfferDetails offer(ProductDetails details) {
        List<ProductDetails.OneTimePurchaseOfferDetails> offers = details.getOneTimePurchaseOfferDetailsList();
        return offers != null && !offers.isEmpty() ? offers.get(0) : details.getOneTimePurchaseOfferDetails();
    }

    /** What this Google account has bought before, also when an answer got lost on the way. */
    private void showPurchases() {
        billing.queryPurchasesAsync(
                QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build(),
                (result, purchases) -> activity.runOnUiThread(() -> {
                    if (ok(result)) for (Purchase purchase : purchases) tell(purchase, false);
                }));
    }

    private void buy(String product, String buyer) {
        ProductDetails details = products.get(product);
        ProductDetails.OneTimePurchaseOfferDetails offer = details == null ? null : offer(details);
        if (offer == null) { page.accept(json("type", "ended", "reason", "missing")); return; }
        BillingFlowParams.ProductDetailsParams.Builder item =
                BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(details);
        if (offer.getOfferToken() != null) item.setOfferToken(offer.getOfferToken());
        BillingResult result = billing.launchBillingFlow(activity, BillingFlowParams.newBuilder()
                .setProductDetailsParamsList(Collections.singletonList(item.build()))
                .setObfuscatedAccountId(buyer)
                .build());
        if (!ok(result)) refused(result);
    }

    private void purchasesUpdated(BillingResult result, List<Purchase> purchases) {
        activity.runOnUiThread(() -> {
            if (ok(result) && purchases != null) for (Purchase purchase : purchases) tell(purchase, true);
            else refused(result);
        });
    }

    private void refused(BillingResult result) {
        int code = result.getResponseCode();
        if (code == BillingClient.BillingResponseCode.USER_CANCELED) ended("cancelled", result);
        else if (code == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED) {
            // Bought before: the page gets the proof again and asks the server once more.
            ended("owned", result);
            showPurchases();
        } else ended("failed", result);
    }

    private void tell(Purchase purchase, boolean now) {
        boolean paid = purchase.getPurchaseState() == Purchase.PurchaseState.PURCHASED;
        for (String id : purchase.getProducts())
            page.accept(json("type", "purchase", "id", id, "token", purchase.getPurchaseToken(),
                    "paid", paid, "confirmed", purchase.isAcknowledged(), "now", now));
    }

    private void ended(String reason, BillingResult result) {
        page.accept(json("type", "ended", "reason", reason, "code", result.getResponseCode()));
    }

    private static boolean ok(BillingResult result) {
        return result.getResponseCode() == BillingClient.BillingResponseCode.OK;
    }

    private static JSONObject json(Object... pairs) {
        JSONObject object = new JSONObject();
        try {
            for (int i = 0; i < pairs.length; i += 2) object.put((String) pairs[i], pairs[i + 1]);
        } catch (JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
        return object;
    }
}
