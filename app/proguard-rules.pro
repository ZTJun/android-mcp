# R8 收缩规则（开启 minify 后生效）
# 原则：仅 keep 反射/序列化必需面，其余交给 R8 裁剪

# kotlinx.serialization（MCP SDK 与内部 @Serializable 模型）
-keepattributes *Annotation*, InnerClasses, Signature, Exceptions, EnclosingMethod
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class io.androidmcp.**$$serializer { *; }
-keepclasseswithmembers class io.androidmcp.** { kotlinx.serialization.KSerializer serializer(...); }
-keepclassmembers class io.androidmcp.** { *** Companion; }
-dontnote kotlinx.serialization.**

# MCP Kotlin SDK（协议类型经反射注册）
-keep class io.modelcontextprotocol.kotlin.sdk.** { *; }

# Netty + Ktor（引擎反射加载）
-keep class io.netty.** { *; }
-keep class io.ktor.** { *; }
-dontwarn io.netty.**
-dontwarn io.ktor.**

# Conscrypt（native 方法绑定）
-keep class org.conscrypt.** { *; }
-dontwarn org.conscrypt.**

# BouncyCastle：仅自签证书生成链路（cert/operator/asn1.x500/asn1.x509/jcajce）
-keep class org.bouncycastle.cert.** { *; }
-keep class org.bouncycastle.operator.** { *; }
-keep class org.bouncycastle.asn1.x500.** { *; }
-keep class org.bouncycastle.asn1.x509.** { *; }
-keep class org.bouncycastle.jcajce.provider.asymmetric.x509.** { *; }
-keep class org.bouncycastle.jce.provider.BouncyCastleProvider { *; }
-dontwarn org.bouncycastle.**

# Shizuku API（AIDL/反射）
-keep class rikka.shizuku.** { *; }

# Kotlin 冗余检查消除（安全：仅空检查副作用移除）
-assumenosideeffects class kotlin.jvm.internal.Intrinsics {
    static void checkNotNullParameter(java.lang.Object, java.lang.String);
    static void checkExpressionValueIsNotNull(java.lang.Object, java.lang.String);
    static void checkNotNullExpressionValue(java.lang.Object, java.lang.String);
}
