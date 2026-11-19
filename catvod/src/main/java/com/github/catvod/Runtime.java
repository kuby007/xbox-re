package com.github.catvod;

import android.content.Context;

// Embedded-runtime shim for the ported FongMi TV support classes.
// TV's Runtime is the service hub of its downloadable module system; the
// ported classes only ever call context(), which this fork already
// exposes as Init.context().
public final class Runtime {

    private Runtime() {
    }

    public static Context context() {
        return Init.context();
    }
}
