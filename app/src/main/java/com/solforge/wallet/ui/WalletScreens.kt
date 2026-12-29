package com.solforge.wallet.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.solforge.wallet.network.EvmNetworks
import com.solforge.wallet.network.NetworkId
import com.solforge.wallet.security.ScreenShieldManager
import com.solforge.wallet.security.ScreenShieldState

private val CanvasBg = Color(0xFF0B0D10)
private val PanelBg = Color(0xFF111419)
private val ElevatedBg = Color(0xFF161A21)
private val BorderColor = Color(0x14FFFFFF)
private val PrimaryBlue = Color(0xFF3B82F6)
private val TextPrimary = Color(0xFFE8ECF1)
private val TextSecondary = Color(0xFF9AA4B2)
private val AmberWarn = Color(0xFFFBBF24)
private val GreenOk = Color(0xFF4ADE80)
private val RedErr = Color(0xFFFCA5A5)

@Composable
fun SolForgeWalletApp(
    viewModel: WalletViewModel,
    shieldManager: ScreenShieldManager,
    onRequestBiometricUnlock: (onSuccess: () -> Unit) -> Unit
) {
    val ui by viewModel.ui.collectAsState()
    val shield by shieldManager.state.collectAsState()
    val context = LocalContext.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CanvasBg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header + Screenshot Protection Status Banner
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "SolForge Wallet",
                                color = TextPrimary,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Hardware FLAG_SECURE active · Keystore encrypted",
                                color = GreenOk,
                                fontSize = 12.sp
                            )
                        }
                        if (ui.wallet != null) {
                            IconButton(
                                onClick = { viewModel.refreshBalances() },
                                enabled = !ui.loadingBalances
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Refresh balances",
                                    tint = TextPrimary
                                )
                            }
                        }
                    }

                    ShieldStatusCard(shield = shield, onDismissAlert = shieldManager::dismissAlert)
                }
            }

            if (ui.walletError != null) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0x1AEF4444))
                            .border(1.dp, Color(0x40EF4444), RoundedCornerShape(10.dp))
                            .padding(12.dp)
                    ) {
                        Text(text = ui.walletError!!, color = RedErr, fontSize = 12.sp)
                    }
                }
            }

            if (ui.wallet == null) {
                item {
                    WalletOnboardingCard(ui = ui, viewModel = viewModel)
                }
            } else {
                // Active Wallet Overview + AES-GCM Lock/Unlock + Protected Secret Reveal
                item {
                    ActiveWalletCard(
                        ui = ui,
                        shieldManager = shieldManager,
                        viewModel = viewModel,
                        onRequestBiometricReveal = {
                            onRequestBiometricUnlock { viewModel.toggleRevealSecrets() }
                        },
                        onExportBackup = {
                            val json = ui.wallet?.toJson()?.toString(2) ?: return@ActiveWalletCard
                            shieldManager.copyWithProtection("Wallet Backup JSON", json, isSensitive = true)
                        }
                    )
                }

                // Scan to Fund QR Card
                item {
                    QrFundingCard(address = ui.wallet!!.address)
                }

                // Multi-Network Balances
                item {
                    BalancesSection(ui = ui)
                }

                // Testnet Faucets (Sepolia & Amoy)
                item {
                    FaucetsSection(
                        address = ui.wallet!!.address,
                        onCopyAddress = {
                            shieldManager.copyWithProtection("Wallet Address", ui.wallet!!.address, isSensitive = false)
                        },
                        onOpenUrl = { url ->
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }
                    )
                }

                // Send Funds Form
                item {
                    SendFundsCard(
                        ui = ui,
                        viewModel = viewModel,
                        onOpenExplorer = { url ->
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }
                    )
                }

                // AI Fund & Gas Inspector (Public Data Only)
                item {
                    AiInspectorCard(ui = ui, viewModel = viewModel)
                }
            }
        }

        // Strict Privacy Veil when app moves to background or external display mirroring is active
        if (shield.shouldMaskSecretsOverlay) {
            PrivacyVeilOverlay(shield = shield)
        }
    }
}

@Composable
private fun ShieldStatusCard(shield: ScreenShieldState, onDismissAlert: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(PanelBg)
            .border(1.dp, Color(0x4D4ADE80), RoundedCornerShape(10.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = GreenOk, modifier = Modifier.size(16.dp))
            Text(
                text = "Screenshot & Recording Shield Active",
                color = TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }
        Text(
            text = "FLAG_SECURE · Recents Blanked · Backups Disabled · Attempts blocked: ${shield.screenshotAttemptCount}",
            color = TextSecondary,
            fontSize = 11.sp
        )
        if (shield.clipboardClearCountdownSec > 0) {
            Text(
                text = "Sensitive clipboard auto-wipe in ${shield.clipboardClearCountdownSec}s",
                color = AmberWarn,
                fontSize = 11.sp
            )
        }
        if (shield.lastAlertMessage != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = shield.lastAlertMessage, color = AmberWarn, fontSize = 11.sp, modifier = Modifier.weight(1f))
                Text(
                    text = "Dismiss",
                    color = PrimaryBlue,
                    fontSize = 11.sp,
                    modifier = Modifier.clickable { onDismissAlert() }
                )
            }
        }
    }
}

@Composable
private fun WalletOnboardingCard(ui: WalletUiState, viewModel: WalletViewModel) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(PanelBg)
            .border(1.dp, BorderColor, RoundedCornerShape(12.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Create Free Local Wallet", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "Generates a BIP-39 12-word mnemonic on-device stored in Android Keystore EncryptedSharedPreferences.",
            color = TextSecondary,
            fontSize = 12.sp
        )
        OutlinedTextField(
            value = ui.walletLabelInput,
            onValueChange = viewModel::updateWalletLabel,
            label = { Text("Wallet Label") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = viewModel::createWallet,
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue),
                modifier = Modifier.weight(1f)
            ) {
                Text("Create Wallet")
            }
            OutlinedButton(
                onClick = viewModel::toggleImportBox,
                modifier = Modifier.weight(1f)
            ) {
                Text("Import Secret", color = TextPrimary)
            }
        }
        if (ui.showImportBox) {
            OutlinedTextField(
                value = ui.importSecretInput,
                onValueChange = viewModel::updateImportSecret,
                label = { Text("12/24-word mnemonic, 0x key, or JSON backup") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = viewModel::importWallet,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Import into Encrypted Vault")
            }
        }
    }
}

@Composable
private fun ActiveWalletCard(
    ui: WalletUiState,
    shieldManager: ScreenShieldManager,
    viewModel: WalletViewModel,
    onRequestBiometricReveal: () -> Unit,
    onExportBackup: () -> Unit
) {
    val wallet = ui.wallet ?: return
    val unlocked = ui.unlockedPrivateKey != null

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(PanelBg)
            .border(1.dp, BorderColor, RoundedCornerShape(12.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${wallet.label} · ${if (unlocked) "Unlocked" else "AES-GCM Locked"}",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
                Text(
                    text = wallet.address,
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            Row {
                IconButton(onClick = {
                    shieldManager.copyWithProtection("Address", wallet.address, isSensitive = false)
                }) {
                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy Address", tint = TextSecondary)
                }
                IconButton(onClick = onExportBackup) {
                    Icon(Icons.Default.Download, contentDescription = "Copy Backup JSON", tint = TextSecondary)
                }
                IconButton(onClick = viewModel::removeWallet) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete Wallet", tint = RedErr)
                }
            }
        }

        // AES-GCM Lock / Unlock
        OutlinedTextField(
            value = ui.passphraseInput,
            onValueChange = viewModel::updatePassphrase,
            visualTransformation = PasswordVisualTransformation(),
            label = {
                Text(if (unlocked) "Passphrase (6+ chars) to encrypt & lock" else "Enter passphrase to unlock")
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        if (unlocked) {
            OutlinedButton(
                onClick = viewModel::encryptAndLock,
                enabled = ui.passphraseInput.length >= 6,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text("Encrypt & Lock Wallet")
            }
        } else {
            Button(
                onClick = viewModel::unlockWallet,
                enabled = ui.passphraseInput.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.LockOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text("Unlock Wallet")
            }
        }

        // Protected Secret Inspection (Biometric + FLAG_SECURE)
        if (unlocked) {
            HorizontalDivider(color = BorderColor)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Protected Secret Material", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                OutlinedButton(onClick = {
                    if (ui.revealSecrets) viewModel.toggleRevealSecrets() else onRequestBiometricReveal()
                }) {
                    Icon(
                        if (ui.revealSecrets) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                        contentDescription = null,
                        tint = AmberWarn,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (ui.revealSecrets) "Hide Keys" else "Reveal Keys", color = AmberWarn, fontSize = 12.sp)
                }
            }
            if (ui.revealSecrets) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(CanvasBg)
                        .border(1.dp, Color(0x40F59E0B), RoundedCornerShape(8.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!ui.unlockedMnemonic.isNullOrBlank()) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Recovery Phrase (12 words)", color = TextSecondary, fontSize = 11.sp)
                            Text(
                                "Copy (45s wipe)",
                                color = PrimaryBlue,
                                fontSize = 11.sp,
                                modifier = Modifier.clickable {
                                    shieldManager.copyWithProtection("Mnemonic", ui.unlockedMnemonic!!, isSensitive = true)
                                }
                            )
                        }
                        Text(ui.unlockedMnemonic!!, color = TextPrimary, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Private Key", color = TextSecondary, fontSize = 11.sp)
                        Text(
                            "Copy (45s wipe)",
                            color = PrimaryBlue,
                            fontSize = 11.sp,
                            modifier = Modifier.clickable {
                                shieldManager.copyWithProtection("Private Key", ui.unlockedPrivateKey!!, isSensitive = true)
                            }
                        )
                    }
                    Text(ui.unlockedPrivateKey!!, color = TextPrimary, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                    Text("Path: ${wallet.derivationPath}", color = TextSecondary, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun QrFundingCard(address: String) {
    val qrBitmap = remember(address) { QrCodeGenerator.generate(address) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(PanelBg)
            .border(1.dp, BorderColor, RoundedCornerShape(12.dp))
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White)
                .padding(10.dp)
        ) {
            Image(bitmap = qrBitmap, contentDescription = "Wallet QR", modifier = Modifier.size(136.dp))
        }
        Text("Scan to Fund Wallet", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Text("Sepolia ETH or Polygon Amoy POL", color = TextSecondary, fontSize = 11.sp)
    }
}

@Composable
private fun BalancesSection(ui: WalletUiState) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Multi-Network Balances (Public RPC)", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        EvmNetworks.all.forEach { net ->
            val info = ui.balances.find { it.network.id == net.id }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(PanelBg)
                    .border(1.dp, BorderColor, RoundedCornerShape(10.dp))
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("${net.name} · ${if (net.isTestnet) "Testnet" else "Mainnet"}", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Text("Nonce: ${info?.nonce ?: 0} · ~${info?.gasPriceGwei ?: net.typicalGwei} gwei", color = TextSecondary, fontSize = 11.sp)
                }
                Text(
                    text = "${info?.balanceFormatted ?: "..."} ${net.nativeSymbol}",
                    color = TextPrimary,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
            }
        }
    }
}

@Composable
private fun FaucetsSection(
    address: String,
    onCopyAddress: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(PanelBg)
            .border(1.dp, BorderColor, RoundedCornerShape(12.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Free Testnet Faucets", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text("Copy Address", color = PrimaryBlue, fontSize = 12.sp, modifier = Modifier.clickable { onCopyAddress() })
        }
        listOf(NetworkId.ETHEREUM_SEPOLIA, NetworkId.POLYGON_AMOY).forEach { id ->
            val net = EvmNetworks.byId(id)
            Text(net.name, color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            net.faucets.forEach { faucet ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(CanvasBg)
                        .border(1.dp, BorderColor, RoundedCornerShape(8.dp))
                        .clickable { onOpenUrl(faucet.url) }
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(faucet.name, color = TextPrimary, fontSize = 12.sp)
                        Text(faucet.note, color = TextSecondary, fontSize = 11.sp)
                    }
                    Icon(Icons.Default.OpenInNew, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun SendFundsCard(
    ui: WalletUiState,
    viewModel: WalletViewModel,
    onOpenExplorer: (String) -> Unit
) {
    val activeNet = EvmNetworks.byId(ui.sendNetworkId)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(PanelBg)
            .border(1.dp, BorderColor, RoundedCornerShape(12.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Send Funds", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            EvmNetworks.all.forEach { net ->
                FilterChip(
                    selected = ui.sendNetworkId == net.id,
                    onClick = { viewModel.selectSendNetwork(net.id) },
                    label = { Text(net.shortName, fontSize = 11.sp) }
                )
            }
        }
        OutlinedTextField(
            value = ui.sendTo,
            onValueChange = viewModel::updateSendTo,
            label = { Text("Recipient Address (0x...)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        if (ui.recipientInfo != null) {
            val info = ui.recipientInfo!!
            Text(
                text = if (info.isContract) "Smart contract detected (${info.codeSizeBytes} B)" else "Regular wallet address (EOA)",
                color = if (info.isContract) AmberWarn else GreenOk,
                fontSize = 11.sp
            )
        }
        OutlinedTextField(
            value = ui.sendAmount,
            onValueChange = viewModel::updateSendAmount,
            label = { Text("Amount (${activeNet.nativeSymbol})") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            text = if (ui.showAdvancedSend) "Hide advanced options" else "Show calldata & gas limit override",
            color = TextSecondary,
            fontSize = 11.sp,
            modifier = Modifier.clickable { viewModel.toggleAdvancedSend() }
        )
        if (ui.showAdvancedSend) {
            OutlinedTextField(
                value = ui.sendCalldata,
                onValueChange = viewModel::updateSendCalldata,
                label = { Text("Hex Calldata (0x..., optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = ui.sendGasLimit,
                onValueChange = viewModel::updateSendGasLimit,
                label = { Text("Gas Limit Override (>= 21000)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (ui.sendStatus != null) {
            val st = ui.sendStatus!!
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (st.ok) Color(0x1A10B981) else Color(0x1AEF4444))
                    .padding(10.dp)
            ) {
                Text(st.text, color = if (st.ok) GreenOk else RedErr, fontSize = 12.sp)
                if (st.explorerUrl != null) {
                    Text(
                        "View Transaction",
                        color = PrimaryBlue,
                        fontSize = 12.sp,
                        modifier = Modifier.clickable { onOpenExplorer(st.explorerUrl) }
                    )
                }
            }
        }
        Button(
            onClick = viewModel::sendTransaction,
            enabled = !ui.sending && ui.unlockedPrivateKey != null,
            colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (ui.sending) "Sending..." else "Send Transaction")
        }
    }
}

@Composable
private fun AiInspectorCard(ui: WalletUiState, viewModel: WalletViewModel) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(PanelBg)
            .border(1.dp, BorderColor, RoundedCornerShape(12.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("AI Fund & Data Inspector", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "Analyzes only public balances, nonces, and gas prices. Private keys never leave the device.",
            color = TextSecondary,
            fontSize = 11.sp
        )
        OutlinedTextField(
            value = ui.aiQuestion,
            onValueChange = viewModel::updateAiQuestion,
            label = { Text("Optional question") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = viewModel::inspectWithAi,
            enabled = !ui.inspectingAi,
            colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (ui.inspectingAi) "Inspecting..." else "Inspect Funds with AI")
        }
        if (ui.aiInspectError != null) {
            Text(ui.aiInspectError!!, color = RedErr, fontSize = 12.sp)
        }
        if (ui.aiInspection != null) {
            val report = ui.aiInspection!!
            Text(report.summary, color = TextPrimary, fontSize = 12.sp)
            Text(report.readinessAssessment, color = TextSecondary, fontSize = 12.sp)
        }
    }
}

@Composable
private fun PrivacyVeilOverlay(shield: ScreenShieldState) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CanvasBg),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(24.dp)
        ) {
            Icon(Icons.Default.Security, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(48.dp))
            Text(
                text = "SolForge Wallet Protected",
                color = TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = if (shield.externalDisplayMirroring) {
                    "Screen mirroring / virtual display active. Secrets hidden."
                } else {
                    "App backgrounded — Recent tasks snapshot masked."
                },
                color = TextSecondary,
                fontSize = 12.sp
            )
        }
    }
}
