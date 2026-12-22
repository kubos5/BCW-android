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
# jsoup: motore di espressioni regolari facoltativo, non usato
-dontwarn com.google.re2j.**
