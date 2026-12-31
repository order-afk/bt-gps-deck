# Passed across processes via MediaSession extras by enum name (RadioService.kt / Player.kt).
-keep class app.btgpsdeck.core.OwnRadio$Trouble { *; }

# Instantiated reflectively by Media3 DefaultMediaSourceFactory for HLS streams (ExoStream.kt).
-keep class androidx.media3.exoplayer.hls.HlsMediaSource$Factory { <init>(...); }
