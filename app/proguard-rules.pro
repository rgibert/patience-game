# JNI entry points are looked up by name from Rust.
-keep class io.github.rgibert.patience.engine.NativeEngine { *; }
-keepclasseswithmembernames class * { native <methods>; }
