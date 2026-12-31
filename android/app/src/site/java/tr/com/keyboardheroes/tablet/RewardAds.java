package tr.com.keyboardheroes.tablet;
import java.util.function.BooleanSupplier;
final class RewardAds {
    static final boolean ENABLED = false;
    interface Reply { void send(String state, long until, boolean demo); }
    RewardAds(MainActivity owner, Reply reply, BooleanSupplier eligible) {}
    void command(String action) {}
    void close() {}
}
