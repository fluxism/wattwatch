# Keep Shizuku UserService entry point & AIDL interfaces
-keep class io.github.fluxism.wattwatch.shizuku.** { *; }
-keep class * implements android.os.IInterface { *; }
-keepclassmembers class * implements android.os.Parcelable {
    public static final android.os.Parcelable$Creator *;
}
