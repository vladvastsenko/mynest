# Preserve native JNI entry points, Room generated database constructor, and native wrappers.
-keep class com.googlecode.tesseract.android.** { *; }
-keep class net.zetetic.database.sqlcipher.** { *; }
-keep class fi.vladi.mynest.data.NestDatabase_Impl { *; }
-keepclasseswithmembernames,includedescriptorclasses class * { native <methods>; }
