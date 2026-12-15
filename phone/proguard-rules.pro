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
