# Readable crash reports matter more than a smaller name table.
-dontobfuscate
# The web page calls these by name.
-keepclassmembers class tr.com.keyboardheroes.tablet.** {
 @android.webkit.JavascriptInterface <methods>;
}
