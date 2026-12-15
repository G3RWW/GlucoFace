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
# bring an annotation processor (AutoValue) and an XPath 2 helper the app never runs.
-keep class org.apache.xerces.** { *; }
-dontwarn org.apache.xerces.**
-dontwarn javax.lang.model.**
-dontwarn org.eclipse.wst.xml.xpath2.**
-dontwarn autovalue.shaded.**
-dontwarn com.google.auto.value.**
