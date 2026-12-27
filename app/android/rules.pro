# The user copies stack traces from the error pop-up into a chat. They must show real names, files and lines.
# So R8 only removes unused code. Names, files and line numbers stay as they are.
-dontobfuscate
-dontoptimize
-keepattributes SourceFile,LineNumberTable
-dontwarn com.gemalto.jp2.**
