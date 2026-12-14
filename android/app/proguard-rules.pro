# El cliente no usa reflexión sobre modelos: JSON se lee con org.json.
-keepattributes SourceFile,LineNumberTable

# Eliminar logs de depuración en compilaciones release para no filtrar trazas ni cabeceras.
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# OkHttp y Conscrypt opcionales
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
