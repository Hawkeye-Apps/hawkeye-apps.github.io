# Shrink and rename for the PX5 (no bytecode optimising: little gain, more risk). The mapping for each build is saved as build/mapping.txt
# (kept in the source zip) so crash lines in a log can be turned back into real names.
-dontpreverify
-dontoptimize
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute E51
-keep public class * extends android.app.Activity { public <init>(); }
-keep public class * extends android.app.Service { public <init>(); }
-keep public class * extends android.content.BroadcastReceiver { public <init>(); }
-dontnote
