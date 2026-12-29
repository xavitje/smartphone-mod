package nl.smartphonemod.platform;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** A list of listeners. The mod registers, the loader fires. */
public final class Event<L> {
    private final List<L> listeners = new CopyOnWriteArrayList<>();

    public void register(L listener) {
        listeners.add(listener);
    }

    public void fire(Consumer<L> call) {
        for (L l : listeners) call.accept(l);
    }

    /** True when every listener agrees; all of them are asked only until the first "no". */
    public boolean all(Predicate<L> call) {
        for (L l : listeners) if (!call.test(l)) return false;
        return true;
    }

    public List<L> listeners() {
        return listeners;
    }
}
