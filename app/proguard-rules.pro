# ════════════════════════════════════════════════════════════════════════
# ZeroHaus — reglas R8/ProGuard
# ════════════════════════════════════════════════════════════════════════
# isMinifyEnabled = true en buildType release. Sin estas reglas R8 destruye
# campos de los data classes que Firestore deserializa por reflexión y la
# app crashea al primer toObject() en producción.

# ── Preserva números de línea para stack traces legibles ────────────────
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# ── Modelos que Firestore (de)serializa por reflexión ───────────────────
# Solo las clases que se leen con toObject() o se escriben con set(objeto);
# las que se escriben como mapas (mapOf) no necesitan nada. De cada una se
# conservan por nombre: constructor sin argumentos, campos (los data class
# de Kotlin los guardan privados, y Firestore los lee y escribe), getters/
# setters y, con -keepattributes, las anotaciones @Exclude/@PropertyName/
# @IgnoreExtraProperties y las firmas genéricas (List<String>, Map<String,Int>).
# La clase en sí puede seguir ofuscándose: Firestore no usa su nombre.
# Si se añade un modelo nuevo que se lea con toObject() o se guarde con
# set(objeto), hay que añadirlo aquí.
-keepattributes Signature,*Annotation*,InnerClasses,EnclosingMethod
# Sin un keep de la clase (aunque sea ofuscable) R8 quita las anotaciones de la
# propia clase: Tecnico lleva @IgnoreExtraProperties. Si otro modelo lleva
# anotaciones de clase, hay que añadirlo aquí.
-keep,allowobfuscation class com.example.zerohaus.Modelos.Tecnico
-keepclassmembers class com.example.zerohaus.Modelos.Usuario,
                        com.example.zerohaus.Modelos.Tecnico,
                        com.example.zerohaus.Modelos.Chat,
                        com.example.zerohaus.Modelos.MensajeChat,
                        com.example.zerohaus.Modelos.InformeEnergetico,
                        com.example.zerohaus.Modelos.Recomendacion,
                        com.example.zerohaus.Modelos.Vivienda,
                        com.example.zerohaus.Modelos.Resena,
                        com.example.zerohaus.Modelos.Suscripcion,
                        com.example.zerohaus.Modelos.Notificacion,
                        com.example.zerohaus.Modelos.AjustesUsuario {
    <init>();
    <fields>;
    public *** get*();
    public boolean is*();
    public void set*(***);
}

# Los SDK de Google (Firebase, Play Billing, Maps, Play Services) y Stripe
# traen sus propias reglas de consumidor: no hace falta -keep de sus paquetes.
-dontwarn com.google.firebase.firestore.**

# ── Google Play Billing ──────────────────────────────────────────────────
-dontwarn com.android.billingclient.**

# ── Coil: usa kotlin reflection en algunos módulos ───────────────────────
-dontwarn coil.**

# ── Google Maps Compose ──────────────────────────────────────────────────
-dontwarn com.google.android.gms.**

# ── Coroutines: evita warnings de DebugProbesKt ──────────────────────────
-dontwarn kotlinx.coroutines.debug.**

# ── Compose runtime / lifecycle: defaults seguros ────────────────────────
-keepclassmembers class * {
    @androidx.compose.runtime.Composable <methods>;
}

# ── Kotlin metadata: reflexión y data class copy()/toString() ────────────
-keep class kotlin.Metadata { *; }
-keepclassmembers class **$WhenMappings { <fields>; }
-keepclassmembers class kotlinx.** { volatile <fields>; }

# ── Enums: values()/valueOf() ──────────────────────────────────────────
-keepclassmembers,allowoptimization enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# ── Elimina todas las llamadas a Log en release ─────────────────────────
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
    public static int wtf(...);
}

# ── Ofuscación agresiva ──────────────────────────────────────────────────
# repackageclasses '' mueve TODAS las clases al paquete raíz (nombres a→a.a).
# allowaccessmodification permite a R8 romper private/protected para inlinear
# y ofuscar mejor. NO usamos -overloadaggressively: rompe la reflexión de
# Firestore en casos límite y el beneficio es marginal.
-repackageclasses ''
-allowaccessmodification
-optimizationpasses 5

# ── Elimina los checks de null de Kotlin en release ──────────────────────
# Reducen la información que un reverser ve en el bytecode (nombres de
# parámetros, mensajes de "parameter X must not be null").
-assumenosideeffects class kotlin.jvm.internal.Intrinsics {
    public static void checkNotNullParameter(...);
    public static void checkNotNullExpressionValue(...);
    public static void checkParameterIsNotNull(...);
    public static void checkExpressionValueIsNotNull(...);
    public static void checkFieldIsNotNull(...);
    public static void checkReturnedValueIsNotNull(...);
}

# NOTA: SecurityUtil se ofusca a propósito (NO lleva -keep). Así sus métodos
# esRooteado()/fridaDetectada()/… no aparecen con nombre legible en el APK
# decompilado y son mucho más difíciles de localizar y hookear.

# ── Activities/Receivers/Services del manifest ya los protege R8 ─────────
# (com.example.zerohaus.ServicioNotificaciones, MainActivity)
