# Only drops code nobody reaches. Names and bodies stay, so a stack trace reads as before.
-dontobfuscate
-dontoptimize
-dontwarn **
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,Exceptions,SourceFile,LineNumberTable
-keep class com.monkopedia.ralkalest.** { *; }
-keep class com.rousecontext.** { *; }
# Looked up by name: the coroutines' main thread, and the messages' serializers.
-keep class kotlinx.coroutines.android.** { *; }
-keep class io.modelcontextprotocol.kotlin.sdk.types.** { *; }
-keep class kotlin.Metadata { *; }
