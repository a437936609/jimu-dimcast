-keep class com.ecarx.xui.adaptapi.** { *; }
-dontwarn com.ecarx.xui.adaptapi.**
-keep class android.car.** { *; }
-dontwarn android.car.**
-keep class android.cevt.** { *; }
-dontwarn android.cevt.**

# Keep unified logger entry points (R8 + optimize otherwise drops LogUtils.i as side-effect-free).
-keep class com.ecarx.log.LogUtils { *; }
-keepclassmembers class com.ecarx.log.LogUtils {
    public static *** *(...);
}
