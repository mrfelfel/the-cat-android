-keep public class com.google.android.gms.* { public *; }
-keepnames @com.google.android.gms.common.annotation.KeepName class *
-keepclassmembernames class * {
    @com.google.android.gms.common.annotation.KeepName *;
}
-keep class org.webrtc.* { *; }
-keep class org.webrtc.audio.* { *; }
-keep class org.webrtc.voiceengine.* { *; }
-keep class org.telegram.messenger.* { *; }
-keep class org.telegram.messenger.camera.* { *; }
-keep class org.telegram.messenger.secretmedia.* { *; }
-keep class org.telegram.messenger.support.* { *; }
-keep class org.telegram.messenger.support.* { *; }
-keep class org.telegram.messenger.time.* { *; }
-keep class org.telegram.messenger.video.* { *; }
-keep class org.telegram.messenger.voip.* { *; }
-keep class org.telegram.SQLite.** { *; }
-keep class org.telegram.tgnet.ConnectionsManager { *; }
-keep class org.telegram.tgnet.NativeByteBuffer { *; }
-keep class org.telegram.tgnet.RequestTimeDelegate { *; }
-keep class org.telegram.tgnet.RequestDelegate { *; }
-keep class com.google.android.exoplayer2.ext.** { *; }
-keep class com.google.android.exoplayer2.extractor.FlacStreamMetadata { *; }
-keep class com.google.android.exoplayer2.metadata.flac.PictureFrame { *; }
-keep class com.google.android.exoplayer2.decoder.SimpleDecoderOutputBuffer { *; }
-keep class org.telegram.ui.Stories.recorder.FfmpegAudioWaveformLoader { *; }
-keep class androidx.mediarouter.app.MediaRouteButton { *; }
-keepclassmembers class ** {
    @android.webkit.JavascriptInterface <methods>;
}

# https://developers.google.com/ml-kit/known-issues#android_issues
-keep class com.google.mlkit.nl.languageid.internal.LanguageIdentificationJni { *; }

# Constant folding for resource integers may mean that a resource passed to this method appears to be unused. Keep the method to prevent this from happening.
-keep class com.google.android.exoplayer2.upstream.RawResourceDataSource {
  public static android.net.Uri buildRawResourceUri(int);
}

# Methods accessed via reflection in DefaultExtractorsFactory
-dontnote com.google.android.exoplayer2.ext.flac.FlacLibrary
-keepclassmembers class com.google.android.exoplayer2.ext.flac.FlacLibrary {

}

# Some members of this class are being accessed from native methods. Keep them unobfuscated.
-keep class com.google.android.exoplayer2.decoder.VideoDecoderOutputBuffer {
  *;
}

-dontnote com.google.android.exoplayer2.ext.opus.LibopusAudioRenderer
-keepclassmembers class com.google.android.exoplayer2.ext.opus.LibopusAudioRenderer {
  <init>(android.os.Handler, com.google.android.exoplayer2.audio.AudioRendererEventListener, com.google.android.exoplayer2.audio.AudioProcessor[]);
}
-dontnote com.google.android.exoplayer2.ext.flac.LibflacAudioRenderer
-keepclassmembers class com.google.android.exoplayer2.ext.flac.LibflacAudioRenderer {
  <init>(android.os.Handler, com.google.android.exoplayer2.audio.AudioRendererEventListener, com.google.android.exoplayer2.audio.AudioProcessor[]);
}
-dontnote com.google.android.exoplayer2.ext.ffmpeg.FfmpegAudioRenderer
-keepclassmembers class com.google.android.exoplayer2.ext.ffmpeg.FfmpegAudioRenderer {
  <init>(android.os.Handler, com.google.android.exoplayer2.audio.AudioRendererEventListener, com.google.android.exoplayer2.audio.AudioProcessor[]);
}

# Constructors accessed via reflection in DefaultExtractorsFactory
-dontnote com.google.android.exoplayer2.ext.flac.FlacExtractor
-keepclassmembers class com.google.android.exoplayer2.ext.flac.FlacExtractor {
  <init>();
}

# Constructors accessed via reflection in DefaultDownloaderFactory
-dontnote com.google.android.exoplayer2.source.dash.offline.DashDownloader
-keepclassmembers class com.google.android.exoplayer2.source.dash.offline.DashDownloader {
  <init>(android.net.Uri, java.util.List, com.google.android.exoplayer2.offline.DownloaderConstructorHelper);
}
-dontnote com.google.android.exoplayer2.source.hls.offline.HlsDownloader
-keepclassmembers class com.google.android.exoplayer2.source.hls.offline.HlsDownloader {
  <init>(android.net.Uri, java.util.List, com.google.android.exoplayer2.offline.DownloaderConstructorHelper);
}
-dontnote com.google.android.exoplayer2.source.smoothstreaming.offline.SsDownloader
-keepclassmembers class com.google.android.exoplayer2.source.smoothstreaming.offline.SsDownloader {
  <init>(android.net.Uri, java.util.List, com.google.android.exoplayer2.offline.DownloaderConstructorHelper);
}

# Constructors accessed via reflection in DownloadHelper
-dontnote com.google.android.exoplayer2.source.dash.DashMediaSource$Factory
-keepclasseswithmembers class com.google.android.exoplayer2.source.dash.DashMediaSource$Factory {
  <init>(com.google.android.exoplayer2.upstream.DataSource$Factory);
}
-dontnote com.google.android.exoplayer2.source.hls.HlsMediaSource$Factory
-keepclasseswithmembers class com.google.android.exoplayer2.source.hls.HlsMediaSource$Factory {
  <init>(com.google.android.exoplayer2.upstream.DataSource$Factory);
}
-dontnote com.google.android.exoplayer2.source.smoothstreaming.SsMediaSource$Factory
-keepclasseswithmembers class com.google.android.exoplayer2.source.smoothstreaming.SsMediaSource$Factory {
  <init>(com.google.android.exoplayer2.upstream.DataSource$Factory);
}

# Huawei Services
-keep class com.huawei.hianalytics.**{ *; }
-keep class com.huawei.updatesdk.**{ *; }
-keep class com.huawei.hms.**{ *; }

# Don't warn about checkerframework and Kotlin annotations
-dontwarn org.checkerframework.**
-dontwarn javax.annotation.**

-keep class io.nano.tex.** {*;}

# JLatexMath: macro/atom classes are loaded reflectively by Class.forName
-keep class org.scilab.forge.jlatexmath.** { *; }
-keep class ru.noties.jlatexmath.** { *; }
-dontwarn org.scilab.forge.jlatexmath.**

# Use -keep to explicitly keep any other classes shrinking would remove
-dontoptimize
-dontobfuscate

# Store billing bridge (Cafe Bazaar). CRITICAL: the library is minified by its
# OWN R8 pass (minifyReleaseWithR8) BEFORE the app module is seen, and app-module
# keep rules never reach that pass. Without the rules below, library R8 sees only
# the base ApplicationLoader (getStoreBillingBridge() returns null, no Bazaar
# subclass visible), constant-folds StoreBilling.get()/isAvailable() to
# null/false, and every store purchase silently falls through to the invoice
# WebView. isBazaarBuild() survives only because its result flows straight into
# an ireturn — do not rely on such accidents. Keeps here are load-bearing for
# payment correctness; verified via javap on shrunkClasses.jar.
-keep class org.telegram.messenger.billing.** { *; }
-keepclassmembers class org.telegram.messenger.ApplicationLoader {
    public org.telegram.messenger.billing.StoreBillingBridge getStoreBillingBridge();
}

# The Bazaar receipt RPC. Same trap as the bridge above, one layer down: this TL
# class is DEFINED in the library but instantiated only by the Bazaar app module's
# BazaarReceiptQueue / BazaarBillingBridge, so the library's own R8 pass sees no
# reference at all and strips it. The app module then fails at runtime with
# NoClassDefFoundError the moment a purchase receipt is sent -- i.e. after the
# user has already paid. The app-module `-dontwarn` for this class was hiding
# R8's missing-class warning rather than fixing it; that rule is now gone.
# Verified by grepping the class name out of the shipped classes.dex.
-keep class org.telegram.tgnet.TLRPC$TL_payments_assignBazaarTransaction { *; }

# Dev-server flavor flag. Same failure mode as the store bridge above: the
# library's own R8 pass sees only the base ApplicationLoader (returns false),
# so anything the base folds from it is baked to the STORE value and the dev
# APK ships compiled against :30001. Verified via javap on shrunkClasses.jar --
# the first attempt read a BuildConfig boolean directly and came out as
# `sipush 30001` in the dev APK.
-keepclassmembers class org.telegram.messenger.ApplicationLoader {
    public boolean isDevServerBuild();
}
-keepclassmembers class * extends org.telegram.messenger.ApplicationLoader {
    public boolean isDevServerBuild();
}

# Direct-payment flag. Identical trap to isDevServerBuild above, and it matters
# more: the Play build overrides this to true so its purchase buttons reach our
# own checkout. The library's own R8 pass sees only the base (returns false) and
# would fold every caller to "no direct payments" -- the Play build would then
# bill through nothing at all, since Play Billing is unavailable to an Iranian
# merchant. Silent at build time; only visible as dead purchase buttons, or as
# the invoice WebView never opening.
-keepclassmembers class org.telegram.messenger.ApplicationLoader {
    public boolean usesDirectPayments();
}
-keepclassmembers class * extends org.telegram.messenger.ApplicationLoader {
    public boolean usesDirectPayments();
}

# Cat panel push hook. The TL update dispatcher calls
# ApplicationLoader.parseTLUpdate/processUpdate virtually; the library's own R8
# pass sees only the base (null / no-op) and the app-module override that
# constructs cat.marketUpdate is invisible to it. Same trap as the store bridge:
# without these, release builds drop every market push before the panel sees it.
-keepclassmembers class org.telegram.messenger.ApplicationLoader {
    public org.telegram.tgnet.TLRPC$Update parseTLUpdate(int);
    public void processUpdate(int, org.telegram.tgnet.TLRPC$Update);
}
-keepclassmembers class * extends org.telegram.messenger.ApplicationLoader {
    public org.telegram.tgnet.TLRPC$Update parseTLUpdate(int);
    public void processUpdate(int, org.telegram.tgnet.TLRPC$Update);
}
# The panel's bridge entry points and the pushed update type are referenced from
# the app module (WebView bridge, update hook), so the library pass must not
# strip them.
-keep class org.telegram.thecat.CatApi { *; }
-keep class org.telegram.tgnet.tl.TL_cat$TL_marketUpdate { *; }

# The wallet TL types. CatApi reads them by name out of TL_wallet_transactions,
# but the wallet classes are named without the TL_ prefix, so the library's own
# R8 pass sees no reference to WalletTransaction from anything it keeps and
# strips it -- then fails the build on the dangling reference rather than
# shipping a NoClassDefFoundError. Keep the whole namespace: the nested types
# are deserialized by constructor id at runtime, which no static reference
# reveals.
-keep class org.telegram.tgnet.tl.TL_wallet { *; }
-keep class org.telegram.tgnet.tl.TL_wallet$* { *; }

# gomobile address-resolver (catnet.aar). The native side binds these by name via
# JNI (Java_org_thegram_thecat_catnet_mobile_Mobile_new_ etc.), so R8 must not
# rename or strip them. Mirrors the AAR's consumer rules for the library's own pass.
-keep class go.** { *; }
-keep class org.telegram.thecat.catnet.mobile.** { *; }

# canalyze SDK. The public entry points are called from the app modules and
# from a crash handler, and the crash handler is installed by name on a thread
# that R8 cannot see. Without these, a release build would strip the handler
# and every crash would go unreported while the debug build looked fine.
-keep class io.canalyze.sdk.** { *; }
-keepclassmembers class io.canalyze.sdk.** { *; }
-dontwarn io.canalyze.sdk.**

# Brand text rebrand. Called from LocaleController (same library, so R8 sees the
# call), but the brand name is read from a resource the app module overrides and
# the rebrand runs only when a brand is installed. Keeping the entry point makes
# a release build behave exactly like a debug one: the same strings get rewritten
# or not, with no inlining difference between the two.
-keep class org.telegram.thecat.Brand { *; }
