# Add project specific ProGuard rules here.
# Keep Room entities
-keep class com.periodicalarm.core.database.** { *; }
# Keep Hilt generated code
-keep class dagger.hilt.** { *; }
# Keep alarm receiver/service
-keep class com.periodicalarm.core.alarm.** { *; }
