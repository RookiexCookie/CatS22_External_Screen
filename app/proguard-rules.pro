# Keep custom views inflated from XML layouts
-keep class com.android.s22present.mochi.QgifDrawableView { *; }
-keep class com.android.s22present.ui.SmoothMarqueeTextView { *; }
-keep class com.android.s22present.ui.NestedScrollableHost { *; }

# Keep Android entry points & services
-keep class com.android.s22present.MainActivity { *; }
-keep class com.android.s22present.SettingsActivity { *; }
-keep class com.android.s22present.AppSettingsActivity { *; }
-keep class com.android.s22present.AppFilterActivity { *; }
-keep class com.android.s22present.ListenerService { *; }
-keep class com.android.s22present.NotificationService { *; }
-keep class com.android.s22present.PresentationHandler { *; }

# Silence harmless optional warnings from AndroidX/Material
-dontwarn kotlin.**
-dontwarn androidx.**
