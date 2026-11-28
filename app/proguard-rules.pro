# Projektspezifische R8-Regeln. Room, Hilt und Compose bringen ihre eigenen Consumer-Regeln mit.
# Später nötig: TagLib-JNI (native Methoden), Dropbox-SDK, kotlinx.serialization.

# Lesbarere Stacktraces in Release-Builds
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
