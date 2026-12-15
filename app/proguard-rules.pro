# LiteRT-LM usa JNI: conservar sus clases
-keep class com.google.ai.edge.litertlm.** { *; }
# WorkManager (dependencia transitiva) crea su base de datos Room por reflexión
-keep class * extends androidx.room.RoomDatabase { <init>(); }
# Las herramientas del teléfono se descubren por reflexión (kotlin-reflect): conservar nombres, parámetros y anotaciones
-keep class app.kylqex.PhoneTools { *; }
-keep class kotlin.Metadata { *; }
-keepattributes RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations,MethodParameters,Signature,InnerClasses,EnclosingMethod
