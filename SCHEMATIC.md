# SolForge Android Wallet — Architecture & Security Schematic

Scope: **Wallet Tab Only** (BIP-39 / Private Key Creation & Import, AES-256-GCM Vault, QR Funding, Multi-Network Public RPC Balances, Sepolia & Amoy Testnet Faucets, Native ETH/POL + Contract Calldata Transfers, Public-Only AI Fund Inspector) + Multi-Layer Android Screenshot Protection.

```
+-----------------------------------------------------------------------------------+
|                   ANDROID SCREENSHOT & CAPTURE PROTECTION LAYER                   |
|                                                                                   |
|  1. WindowManager.LayoutParams.FLAG_SECURE (Hardware frame buffer protection)     |
|  2. Activity.setRecentsScreenshotEnabled(false) (API 33+ Recent-Apps blacked out) |
|  3. Activity.ScreenCaptureCallback (API 34+ masks keys + counts capture attempts) |
|  4. DisplayManager DisplayListener (Detects Miracast / Virtual Recording Screen)  |
|  5. DefaultLifecycleObserver -> PrivacyVeilOverlay (Blanks UI on background)      |
|  6. ClipDescription.EXTRA_IS_SENSITIVE + 45s Coroutine Auto-Clipboard Wipe        |
|  7. AndroidManifest: allowBackup="false" & fullBackupContent="false"              |
+-----------------------------------------------------------------------------------+
                                          |
                                          v
+-----------------------------------------------------------------------------------+
|                 JETPACK COMPOSE UI LAYER (MainActivity -> WalletScreens)          |
|  [Create/Import] -> [AES Lock/Unlock] -> [Biometric Key Reveal] -> [ZXing QR]     |
|  [Multi-RPC Balances] -> [Sepolia/Amoy Faucets] -> [Send ETH/POL] -> [AI Inspect] |
+-----------------------------------------------------------------------------------+
                                          |
                    +---------------------+---------------------+
                    |                                           |
                    v                                           v
+----------------------------------------+   +--------------------------------------+
|       ON-DEVICE CRYPTO & VAULT         |   |      PUBLIC EVM RPC & AI ENGINE      |
|   (Private Keys NEVER Leave Device)    |   |  (Signed Raw Tx & Public Data Only)  |
|                                        |   |                                      |
| - BIP-39 12-Word Mnemonic              |   | - Sepolia (11155111) / Amoy (80002)  |
| - BIP-44 m/44'/60'/0'/0/0 Derivation   |   | - Ethereum (1) / Polygon PoS (137)   |
| - PBKDF2-HMAC-SHA256 (120,000 iters)   |   | - Concurrent Balance / Nonce / Gas   |
| - AES-256-GCM (Web Backup Compatible)  |   | - eth_getCode (Contract vs EOA Check)|
| - Android Keystore EncryptedPrefs      |   | - eth_sendRawTransaction (Signed Tx) |
| - Local RawTransaction Signing         |   | - /api/ai/wallet-inspect (Public)    |
+----------------------------------------+   +--------------------------------------+
```
