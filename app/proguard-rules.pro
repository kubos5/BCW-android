# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.bcw.classeviva.**$$serializer { *; }
-keepclassmembers class com.bcw.classeviva.** { *** Companion; }
-keepclasseswithmembers class com.bcw.classeviva.** { kotlinx.serialization.KSerializer serializer(...); }
# OkHttp
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
# LiteRT-LM: `EmbeddingBridge` e la parte nativa cercano le classi per nome. Di ciò che non si usa (strumenti, gson) mancano le dipendenze.
-keep class com.google.ai.edge.litertlm.** { *; }
-dontwarn com.google.ai.edge.litertlm.**
-dontwarn com.google.gson.**
-dontwarn org.tensorflow.lite.**
-dontwarn kotlin.reflect.**
