# SolForge Wallet (Android)

Standalone Kotlin + Jetpack Compose Android implementation of the **SolForge Wallet Tab** with multi-layer screenshot and screen-recording protection.

## Included Modules (Wallet Tab Only)
- **Screenshot & Recording Shield (`ScreenShieldManager.kt`)**: Hardware `FLAG_SECURE`, Android 13+ `setRecentsScreenshotEnabled(false)`, Android 14+ `ScreenCaptureCallback`, virtual display detection veil, `EXTRA_IS_SENSITIVE` clipboard + 45s auto-wipe, and `allowBackup="false"`.
- **On-Device Crypto & Vault (`WalletCryptoEngine.kt`)**: BIP-39 12-word generation, mnemonic / private key / SolForge JSON backup import, PBKDF2 (120k) + AES-256-GCM encryption interoperable with SolForge Web backups, backed by `EncryptedSharedPreferences`.
- **Multi-Network Public RPC Client (`EvmRpcClient.kt`)**: Zero Alchemy key required. Supports Ethereum Sepolia, Polygon Amoy, Ethereum Mainnet, and Polygon PoS with automatic failover RPCs, EOA vs contract `eth_getCode` inspection, custom calldata, gas limit overrides, and offline transaction signing.
- **Testnet Faucets & QR Funding**: ZXing QR generator + one-tap Sepolia & Amoy faucet links.

## Open in Android Studio
1. Extract this ZIP archive and open the folder in **Android Studio Ladybug (2024.2)+**.
2. Let Gradle sync (compileSdk 35, minSdk 26, JDK 17).
3. Update `AI_INSPECTOR_BASE_URL` in `app/build.gradle.kts` if you want the AI Fund Inspector connected to your SolForge server.
4. Click **Run** on a physical Android device or emulator.
