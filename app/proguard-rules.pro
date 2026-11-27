# SQLCipher's native code calls back into these classes by name.
-keep class net.zetetic.database.** { *; }
-keep class androidx.sqlite.** { *; }
# Plaid Link, OkHttp and WorkManager ship their own R8 rules.
