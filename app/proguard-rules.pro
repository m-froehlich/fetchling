# Shrinking and optimisation only: this is free software, and readable names keep stack traces legible.
-dontobfuscate

# Optional TLS providers that OkHttp looks for on other platforms.
-dontwarn org.bouncycastle.jsse.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
