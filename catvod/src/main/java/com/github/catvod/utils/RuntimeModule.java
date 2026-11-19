package com.github.catvod.utils;

import com.github.catvod.Init;
import com.github.catvod.runtime.QuickJsRuntime;
import com.github.catvod.runtime.RuntimePlugin;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

// Embedded-runtime shim for the ported FongMi TV support classes.
// TV's RuntimeModule (743 lines) implements its downloadable module catalog:
// remote catalog lookup, module APK validation, DexClassLoader plugin loading
// and restart bookkeeping. This fork deliberately does NOT adopt remote module
// loading; the QuickJS runtime is bundled in the APK (module quickjsng), so
// this shim implements only the four members the ported code calls, with
// bundled-asset semantics:
//   load()              -> System.loadLibrary("quickjs-wrapper")
//   readAsset(path)     -> read the merged app asset (library assets merge
//                          into the app APK), accepting TV's "assets/"/"assets://"
//                          path spellings
//   getCompatibilityId()-> constant cache identity for the bundled runtime;
//                          bump it whenever the bundled runtime is refreshed
//   entry(QuickJsRuntime.class) -> the bundled RuntimeEntry, created reflectively
//                          (catvod must not depend on the quickjsng module)
public enum RuntimeModule {

    QUICKJS;

    private static final String COMPATIBILITY_ID = "xbox-quickjs-ng-1";
    private static final String ENTRY_CLASS = "com.fongmi.quickjs.ng.RuntimeEntry";

    private volatile RuntimePlugin entry;

    public synchronized void load() {
        load(null);
    }

    public synchronized void load(Consumer<String> loader) {
        System.loadLibrary("quickjs-wrapper");
    }

    public synchronized String readAsset(String path) {
        String asset = path.replace("assets://", "");
        if (asset.startsWith("assets/")) asset = asset.substring("assets/".length());
        try (InputStream input = Init.context().getAssets().open(asset); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) != -1) output.write(buffer, 0, read);
            return output.toString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Unable to read QuickJS runtime asset " + path, e);
        }
    }

    public String getCompatibilityId() {
        return COMPATIBILITY_ID;
    }

    public synchronized <T extends RuntimePlugin> T entry(Class<T> type) {
        if (type != QuickJsRuntime.class) throw new IllegalArgumentException("Unsupported runtime entry: " + type);
        RuntimePlugin runtime = entry;
        if (runtime == null) {
            try {
                runtime = (RuntimePlugin) Class.forName(ENTRY_CLASS).getDeclaredConstructor().newInstance();
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("QuickJS runtime entry unavailable", e);
            }
            entry = runtime;
        }
        return type.cast(runtime);
    }
}
