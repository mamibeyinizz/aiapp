# QR Servis — R8 kuralları

# Stack trace'ler mapping.txt ile çözülebilsin (Play Console'a yüklenir).
-keepattributes SourceFile,LineNumberTable,Signature,*Annotation*,InnerClasses,EnclosingMethod
-renamesourcefileattribute SourceFile

# Kotlin metadata (reflection / data class bileşenleri)
-keep class kotlin.Metadata { *; }
-keepattributes RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations,KotlinMetadata

# Firestore modelleri. Bugün toObject/@PropertyName kullanılmıyor (belgeler elle okunuyor),
# ama ileride toObject eklenirse alan adları korunmalı: sınıf + üye adları sabit.
-keep class com.example.data.** { *; }
-keepclassmembers class com.example.data.** {
    <init>(...);
    @com.google.firebase.firestore.PropertyName <methods>;
    @com.google.firebase.firestore.PropertyName <fields>;
}
-keepclassmembers class * {
    @com.google.firebase.firestore.PropertyName <methods>;
    @com.google.firebase.firestore.PropertyName <fields>;
    @com.google.firebase.firestore.DocumentId <fields>;
    @com.google.firebase.firestore.ServerTimestamp <fields>;
}

# Firebase / Play Services kendi consumer kurallarını getirir; ek güvence:
-keep class com.google.firebase.** { *; }
-dontwarn com.google.firebase.**
-keep class com.google.android.gms.** { *; }
-dontwarn com.google.android.gms.**

# Manifest'te adıyla geçen bileşenler (R8 zaten korur; açık olsun)
-keep class com.example.service.** { *; }
-keep class com.example.QrServisApp { *; }

# MapLibre (JNI ile native koddan çağrılan sınıflar)
-keep class org.maplibre.** { *; }
-dontwarn org.maplibre.**
-keep class com.mapbox.** { *; }
-dontwarn com.mapbox.**

# OkHttp/Okio (MapLibre bağımlılığı)
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Release'de Log çağrıları tamamen kaldırılsın (kütüphaneler dahil değil, yalnızca kod)
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
