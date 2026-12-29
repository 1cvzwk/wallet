package com.solforge.wallet.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.solforge.wallet.crypto.StoredWallet
import com.solforge.wallet.crypto.WalletCryptoEngine
import com.solforge.wallet.crypto.WalletVaultStorage
import com.solforge.wallet.network.AiWalletInspection
import com.solforge.wallet.network.EvmNetworkConfig
import com.solforge.wallet.network.EvmNetworks
import com.solforge.wallet.network.EvmRpcClient
import com.solforge.wallet.network.NetworkBalanceInfo
import com.solforge.wallet.network.NetworkId
import com.solforge.wallet.network.RecipientInspection
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SendStatusMessage(
    val ok: Boolean,
    val text: String,
    val explorerUrl: String? = null
)

data class WalletUiState(
    val wallet: StoredWallet? = null,
    val unlockedPrivateKey: String? = null,
    val unlockedMnemonic: String? = null,
    val walletLabelInput: String = "Studio Mobile Wallet",
    val importSecretInput: String = "",
    val showImportBox: Boolean = false,
    val passphraseInput: String = "",
    val revealSecrets: Boolean = false,
    val walletError: String? = null,
    val balances: List<NetworkBalanceInfo> = emptyList(),
    val loadingBalances: Boolean = false,
    val sendNetworkId: NetworkId = NetworkId.ETHEREUM_SEPOLIA,
    val sendTo: String = "",
    val sendAmount: String = "",
    val sendCalldata: String = "",
    val sendGasLimit: String = "",
    val showAdvancedSend: Boolean = false,
    val checkingRecipient: Boolean = false,
    val recipientInfo: RecipientInspection? = null,
    val sending: Boolean = false,
    val sendStatus: SendStatusMessage? = null,
    val aiQuestion: String = "",
    val inspectingAi: Boolean = false,
    val aiInspection: AiWalletInspection? = null,
    val aiInspectError: String? = null
)

class WalletViewModel(application: Application) : AndroidViewModel(application) {
    private val vault = WalletVaultStorage(application.applicationContext)
    private val _ui = MutableStateFlow(WalletUiState())
    val ui: StateFlow<WalletUiState> = _ui.asStateFlow()

    private var recipientInspectJob: Job? = null

    init {
        val saved = vault.loadWallet()
        if (saved != null) {
            _ui.update {
                it.copy(
                    wallet = saved,
                    unlockedPrivateKey = if (!saved.encrypted) saved.privateKey else null,
                    unlockedMnemonic = if (!saved.encrypted) saved.mnemonic else null
                )
            }
            refreshBalances(saved.address)
        }
    }

    fun updateWalletLabel(v: String) = _ui.update { it.copy(walletLabelInput = v) }
    fun updateImportSecret(v: String) = _ui.update { it.copy(importSecretInput = v) }
    fun toggleImportBox() = _ui.update { it.copy(showImportBox = !it.showImportBox) }
    fun updatePassphrase(v: String) = _ui.update { it.copy(passphraseInput = v) }
    fun updateSendAmount(v: String) = _ui.update { it.copy(sendAmount = v) }
    fun updateSendCalldata(v: String) = _ui.update { it.copy(sendCalldata = v) }
    fun updateSendGasLimit(v: String) = _ui.update { it.copy(sendGasLimit = v) }
    fun toggleAdvancedSend() = _ui.update { it.copy(showAdvancedSend = !it.showAdvancedSend) }
    fun updateAiQuestion(v: String) = _ui.update { it.copy(aiQuestion = v) }

    fun toggleRevealSecrets() {
        _ui.update { it.copy(revealSecrets = !it.revealSecrets) }
    }

    fun hideSecretsImmediately() {
        _ui.update { it.copy(revealSecrets = false) }
    }

    fun createWallet() {
        val label = _ui.value.walletLabelInput.trim().ifBlank { "Studio Mobile Wallet" }
        val created = WalletCryptoEngine.createWallet(label)
        vault.saveWallet(created)
        _ui.update {
            it.copy(
                wallet = created,
                unlockedPrivateKey = created.privateKey,
                unlockedMnemonic = created.mnemonic,
                revealSecrets = false,
                walletError = null,
                aiInspection = null
            )
        }
        refreshBalances(created.address)
    }

    fun importWallet() {
        val raw = _ui.value.importSecretInput
        val label = _ui.value.walletLabelInput.trim().ifBlank { "Imported Wallet" }
        runCatching {
            WalletCryptoEngine.importFromSecret(raw, label)
        }.onSuccess { imported ->
            vault.saveWallet(imported)
            _ui.update {
                it.copy(
                    wallet = imported,
                    unlockedPrivateKey = if (!imported.encrypted) imported.privateKey else null,
                    unlockedMnemonic = if (!imported.encrypted) imported.mnemonic else null,
                    importSecretInput = "",
                    showImportBox = false,
                    revealSecrets = false,
                    walletError = null
                )
            }
            refreshBalances(imported.address)
        }.onFailure { err ->
            _ui.update { it.copy(walletError = err.message ?: "Unable to import wallet.") }
        }
    }

    fun encryptAndLock() {
        val state = _ui.value
        val wallet = state.wallet ?: return
        runCatching {
            WalletCryptoEngine.encryptWallet(
                wallet = wallet,
                activePrivateKey = state.unlockedPrivateKey,
                activeMnemonic = state.unlockedMnemonic,
                passphrase = state.passphraseInput
            )
        }.onSuccess { encrypted ->
            vault.saveWallet(encrypted)
            _ui.update {
                it.copy(
                    wallet = encrypted,
                    unlockedPrivateKey = null,
                    unlockedMnemonic = null,
                    passphraseInput = "",
                    revealSecrets = false,
                    walletError = null
                )
            }
        }.onFailure { err ->
            _ui.update { it.copy(walletError = err.message ?: "Encryption failed.") }
        }
    }

    fun unlockWallet() {
        val state = _ui.value
        val wallet = state.wallet ?: return
        runCatching {
            WalletCryptoEngine.decryptWallet(wallet, state.passphraseInput)
        }.onSuccess { (pk, mn) ->
            _ui.update {
                it.copy(
                    unlockedPrivateKey = pk,
                    unlockedMnemonic = mn,
                    passphraseInput = "",
                    walletError = null
                )
            }
        }.onFailure { err ->
            _ui.update { it.copy(walletError = err.message ?: "Unlock failed.") }
        }
    }

    fun removeWallet() {
        vault.saveWallet(null)
        _ui.update {
            it.copy(
                wallet = null,
                unlockedPrivateKey = null,
                unlockedMnemonic = null,
                revealSecrets = false,
                balances = emptyList(),
                aiInspection = null,
                sendStatus = null,
                walletError = null
            )
        }
    }

    fun refreshBalances(addressOverride: String? = null) {
        val address = addressOverride ?: _ui.value.wallet?.address ?: return
        viewModelScope.launch {
            _ui.update { it.copy(loadingBalances = true) }
            val result = EvmRpcClient.fetchAllBalances(address)
            _ui.update { it.copy(balances = result, loadingBalances = false) }
        }
    }

    fun selectSendNetwork(networkId: NetworkId) {
        _ui.update { it.copy(sendNetworkId = networkId) }
        triggerRecipientInspection(_ui.value.sendTo, networkId)
    }

    fun updateSendTo(address: String) {
        _ui.update { it.copy(sendTo = address) }
        triggerRecipientInspection(address, _ui.value.sendNetworkId)
    }

    private fun triggerRecipientInspection(address: String, networkId: NetworkId) {
        recipientInspectJob?.cancel()
        val cleaned = address.trim()
        if (!Regex("^0x[a-fA-F0-9]{40}$").matches(cleaned)) {
            _ui.update { it.copy(checkingRecipient = false, recipientInfo = null) }
            return
        }
        recipientInspectJob = viewModelScope.launch {
            _ui.update { it.copy(checkingRecipient = true) }
            delay(350)
            val net = EvmNetworks.byId(networkId)
            val info = runCatching { EvmRpcClient.inspectRecipientAddress(net, cleaned) }.getOrNull()
            _ui.update { it.copy(checkingRecipient = false, recipientInfo = info) }
        }
    }

    fun sendTransaction() {
        val state = _ui.value
        val pk = state.unlockedPrivateKey
        if (pk.isNullOrBlank()) {
            _ui.update {
                it.copy(
                    sendStatus = SendStatusMessage(
                        ok = false,
                        text = "Unlock your wallet before sending funds."
                    )
                )
            }
            return
        }

        val network: EvmNetworkConfig = EvmNetworks.byId(state.sendNetworkId)
        viewModelScope.launch {
            _ui.update { it.copy(sending = true, sendStatus = null) }
            runCatching {
                EvmRpcClient.sendNativeTransfer(
                    network = network,
                    privateKey = pk,
                    toAddress = state.sendTo,
                    amountEth = state.sendAmount,
                    calldataHex = state.sendCalldata,
                    gasLimitOverride = state.sendGasLimit
                )
            }.onSuccess { res ->
                _ui.update {
                    it.copy(
                        sending = false,
                        sendAmount = "",
                        sendStatus = SendStatusMessage(
                            ok = true,
                            text = "Transfer confirmed: ${EvmNetworks.formatShortAddress(res.txHash, 6)}",
                            explorerUrl = res.explorerUrl
                        )
                    )
                }
                refreshBalances()
            }.onFailure { err ->
                val msg = err.message ?: "Transfer failed."
                _ui.update {
                    it.copy(
                        sending = false,
                        showAdvancedSend = it.showAdvancedSend || msg.contains("smart contract", ignoreCase = true),
                        sendStatus = SendStatusMessage(ok = false, text = msg)
                    )
                }
            }
        }
    }

    fun inspectWithAi() {
        val state = _ui.value
        val address = state.wallet?.address ?: return
        viewModelScope.launch {
            _ui.update { it.copy(inspectingAi = true, aiInspectError = null) }
            runCatching {
                EvmRpcClient.inspectWalletWithAi(
                    publicAddress = address,
                    balances = state.balances,
                    question = state.aiQuestion.trim().ifBlank { null }
                )
            }.onSuccess { report ->
                _ui.update { it.copy(inspectingAi = false, aiInspection = report) }
            }.onFailure { err ->
                _ui.update {
                    it.copy(
                        inspectingAi = false,
                        aiInspectError = err.message ?: "AI wallet inspection unavailable."
                    )
                }
            }
        }
    }
}
