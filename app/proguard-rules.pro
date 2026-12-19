# Keep kmpai's JNI entry points reachable.
-keep class io.github.fadizg.kmpai.** { *; }

# LiteRT-LM talks to its native runtime through JNI; keep its classes.
-keep class com.google.ai.edge.litertlm.** { *; }

-keepclasseswithmembernames class * {
    native <methods>;
}
