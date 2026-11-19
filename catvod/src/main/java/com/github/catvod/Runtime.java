package com.github.catvod;

import android.app.Activity;
import android.content.Context;

import com.github.catvod.utils.Task;

import java.util.concurrent.CompletableFuture;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;

// Embedded-runtime shim for the ported FongMi TV support classes.
// TV's Runtime is the service hub of its downloadable module system; this
// fork keeps only the surface the ported classes and spiders call:
// context() (backed by Init), activity() and dialog(), whose providers
// the App registers at startup (App.onCreate mirrors TV's wiring).
public final class Runtime {

    private static volatile Supplier<Activity> activity;
    private static volatile BiFunction<String, Function<String, CompletableFuture<String>>, CompletableFuture<String>> dialog;

    private Runtime() {
    }

    public static Context context() {
        return Init.context();
    }

    public static void setActivity(Supplier<Activity> activity) {
        Runtime.activity = activity;
    }

    // TV semantics: the foreground Activity, or null when none is usable.
    // Used by SpiderDialog (needs a FragmentActivity) and by the Python
    // base class's getActivity() helper.
    public static Activity activity() {
        Supplier<Activity> supplier = activity;
        Activity current = supplier == null ? null : supplier.get();
        return current == null || current.isFinishing() || current.isDestroyed() ? null : current;
    }

    public static void setDialog(BiFunction<String, Function<String, CompletableFuture<String>>, CompletableFuture<String>> dialog) {
        Runtime.dialog = dialog;
    }

    public static CompletableFuture<String> dialog(String options, Function<String, CompletableFuture<String>> callback) {
        BiFunction<String, Function<String, CompletableFuture<String>>, CompletableFuture<String>> host = dialog;
        if (host == null) return Task.failedFuture(new UnsupportedOperationException("Dialog requires a compatible App"));
        return host.apply(options, callback);
    }
}
