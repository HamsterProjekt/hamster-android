# MSAL and Dropbox use reflection for their JSON models.
-keep class com.microsoft.identity.** { *; }
-dontwarn com.microsoft.identity.**
-keep class com.dropbox.core.** { *; }
-dontwarn com.dropbox.core.**
-dontwarn com.google.android.gms.**
# Nimbus JOSE (used by MSAL) has optional Tink-based algorithms that MSAL does not use.
-dontwarn com.google.crypto.tink.subtle.**
-dontwarn com.nimbusds.jose.**
