# Room entities / DAOs are handled by Room's own consumer rules.

# Anthropic Java SDK: Jackson serializes request/response models reflectively.
-keep class com.anthropic.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-keepattributes Signature,*Annotation*,InnerClasses,EnclosingMethod
-dontwarn com.fasterxml.jackson.**
-dontwarn com.anthropic.**
-dontwarn org.slf4j.**
-dontwarn kotlin.reflect.jvm.internal.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn java.beans.**
-dontwarn com.google.errorprone.annotations.**
-dontwarn com.github.victools.**

# Structured-output records for the vision check are read by Jackson.
-keep class com.studylock.app.verification.** { *; }
