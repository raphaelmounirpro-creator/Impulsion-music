# Room and Media3 provide their own consumer rules. Backup JSON uses explicit fields,
# not reflection, so no broad application keep rule is necessary.

# youtubedl-android unpacks Python/FFmpeg with commons-compress, whose ZIP extra fields are created by reflection,
# and reads yt-dlp's JSON with Jackson into its own classes. R8 must keep them, or the engine fails at start-up.
-keep class com.yausername.** { *; }
-keep class org.apache.commons.compress.archivers.zip.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-dontwarn com.fasterxml.jackson.databind.**
