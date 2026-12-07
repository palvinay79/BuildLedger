# BuildLedger (Android)

Construction project tracker, expense manager, site materials & labour manager, engineering calculators, and PDF report generator built with Kotlin and Jetpack Compose.

## Debug Keystore Setup (macOS)

Debug builds in `app/build.gradle.kts` are configured to use a persistent `debug.keystore` file in the **project root** (`./debug.keystore`) with the standard Android debug credentials:

- **Keystore file:** `./debug.keystore` (project root)
- **Key alias:** `androiddebugkey`
- **Store password:** `android`
- **Key password:** `android`

Because `debug.keystore` is git-ignored so each developer machine keeps a consistent local signing key, run the setup script once after cloning or exporting the project on macOS.

### 1. Run the Setup Script

Open **Terminal** in the BuildLedger project root directory and run:

```bash
chmod +x setup-debug-keystore.sh
./setup-debug-keystore.sh
```

*(Alternatively, you can run `bash setup-debug-keystore.sh` directly.)*

### What the Script Does

- Checks whether `./debug.keystore` already exists in the project root.
- If `./debug.keystore` already exists, it exits immediately without modifying or overwriting it.
- If `./debug.keystore` is missing, it locates Java `keytool` (checking your `PATH`, `JAVA_HOME`, macOS `/usr/libexec/java_home`, and Android Studio's bundled JBR) and generates a valid 2048-bit RSA Android debug keystore at `./debug.keystore`.
- Prints the generated **SHA-1** and **SHA-256** fingerprints for reference (useful if you need to register your local debug fingerprint in Firebase Console).

### 2. Build or Run a Debug Build

Once `./debug.keystore` exists in the project root, build or install the debug APK normally from Android Studio or Terminal:

```bash
./gradlew assembleDebug
```

Debug builds will automatically sign using `./debug.keystore` (`debugConfig` in `app/build.gradle.kts`). Keep `./debug.keystore` in place so future debug installs update cleanly over previous debug installs on your device.

## Release Signing

Release builds use a separate upload keystore (`my-upload-key.jks` or the path specified by `KEYSTORE_PATH`) and credentials supplied via environment variables (`STORE_PASSWORD`, `KEY_PASSWORD`). Private release keystores and passwords must never be committed to source control.
