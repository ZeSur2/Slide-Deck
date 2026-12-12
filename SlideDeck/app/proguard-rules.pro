-keepattributes *Annotation*, InnerClasses
-keep,includedescriptorclasses class com.ali.slidedeck.**$$serializer { *; }
-keepclassmembers class com.ali.slidedeck.** {
    *** Companion;
}
-keepclasseswithmembers class com.ali.slidedeck.** {
    kotlinx.serialization.KSerializer serializer(...);
}
# Instantiated by name inside the Shizuku user-service process.
-keep class com.ali.slidedeck.shell.ShellService { *; }
-keep class com.ali.slidedeck.shell.IShell* { *; }
