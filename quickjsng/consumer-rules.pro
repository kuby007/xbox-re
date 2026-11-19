# New-generation QuickJS engine: the bundled wrapper API (com.fongmi.quickjs),
# the app host interface and this module's bridge classes are all reached from
# JS/native code reflectively, so keep the whole tree.
-keep class com.fongmi.quickjs.** { *; }
