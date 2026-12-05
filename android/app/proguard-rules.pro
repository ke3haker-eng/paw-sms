-keepattributes *Annotation*
-keepclassmembers class * {
    @kotlinx.serialization.Serializable <methods>;
}
-keepclassmembers class com.paw.sms.domain.model.** { *; }
-keepclassmembers class com.paw.sms.bridge.protocol.** { *; }
