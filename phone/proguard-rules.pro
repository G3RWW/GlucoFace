# Release build (R8). LibADB finds Conscrypt by reflection (TLS 1.3 + key export for pairing),
# and BouncyCastle looks up algorithms by name: keep them whole.
-keep class org.conscrypt.** { *; }
-keep class io.github.muntashirakon.adb.** { *; }
-keep class org.bouncycastle.** { *; }
-dontwarn org.conscrypt.**
-dontwarn com.android.org.conscrypt.**
-dontwarn org.apache.harmony.xnet.provider.jsse.**
-dontwarn org.bouncycastle.**
-dontwarn javax.naming.**

# Watch face with your photo (sync/FacePhotoBuilder): apksig and Google's Watch Face Push
# validator (schemas and checks loaded by name). Keep them whole.
-keep class com.android.apksig.** { *; }
-keep class com.google.android.wearable.watchface.validator.** { *; }
-dontwarn com.android.apksig.**
-dontwarn com.google.android.wearable.watchface.validator.**
# The validator's XML schema checks use Xerces, found by name: keep it. Its dependencies also
# bring an annotation processor (AutoValue) the app never runs.
-keep class org.apache.xerces.** { *; }
-dontwarn org.apache.xerces.**
-dontwarn javax.lang.model.**
-dontwarn autovalue.shaded.**
-dontwarn com.google.auto.value.**

# 2.9: the whole validator stack, kept as is. Parts of it load classes and data by name
# (XPath 2 for schema assertions, ICU, protobuf messages, Gson): on 2.8.7 a class R8 renamed or
# dropped raised an Error while building the face with your photo, which closed the app.
-keep class org.eclipse.wst.** { *; }
-keep class com.ibm.icu.** { *; }
-keep class java_cup.** { *; }
-keep class com.google.protobuf.** { *; }
-keep class com.android.aapt.** { *; }
-keep class android.aapt.pb.** { *; }
-keep class com.google.devrel.** { *; }
-keep class fr.xgouchet.axml.** { *; }
-keep class com.google.gson.** { *; }
-keep class org.apache.commons.cli.** { *; }
-keep class com.bumptech.glide.integration.webp.** { *; }
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*
-dontwarn com.ibm.icu.**
-dontwarn java_cup.**
-dontwarn com.google.protobuf.**
-dontwarn com.google.devrel.**
-dontwarn fr.xgouchet.axml.**
