# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

# ---------------------------------------------------------------------------
# Below: needed so a release build (minifyEnabled = true) doesn't strip or
# rename anything Retrofit/OkHttp/Moshi rely on at runtime (reflection over
# annotations, generic signatures, and the Moshi-generated JSON adapters).
# These are the rules each library's own documentation recommends; without
# them a release build can compile fine but crash or silently fail to
# parse network responses.
# ---------------------------------------------------------------------------

# Retrofit does reflection on generic parameters and annotations.
-keepattributes Signature, InnerClasses, EnclosingMethod
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations
-keepattributes AnnotationDefault
-keep,allowobfuscation,allowshrinking interface retrofit2.Call
-keep,allowobfuscation,allowshrinking class retrofit2.Response
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation
-if interface * { @retrofit2.http.* <methods>; }
-keep,allowobfuscation,allowshrinking interface <1>

# OkHttp / okio reference some classes only present on certain platforms;
# these warnings are expected and safe to ignore.
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Moshi uses reflection to find each @JsonClass model's generated adapter and
# its constructor, so both the model and the codegen'd adapter must survive
# with their names, fields, and constructor signatures intact.
-keepclasseswithmembers class * {
    @com.squareup.moshi.* <methods>;
}
-keep @com.squareup.moshi.JsonClass class * { *; }
-keep class **JsonAdapter { *; }
-keepnames class kotlin.Metadata
-keepclassmembers class * extends com.squareup.moshi.JsonAdapter {
    <init>(...);
}

# Our own network request/response model classes (Retrofit bodies / Moshi
# targets) — keep them intact by package rather than listing each one.
-keep class com.example.data.api.** { *; }

# Room entities/DAOs are handled by KSP-generated code, not reflection, so no
# extra rules are needed for them.

