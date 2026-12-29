package com.solforge.wallet.network

import com.solforge.wallet.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.web3j.crypto.Credentials
import org.web3j.crypto.RawTransaction
import org.web3j.crypto.TransactionEncoder
import org.web3j.crypto.WalletUtils
import org.web3j.protocol.Web3j
import org.web3j.protocol.core.DefaultBlockParameterName
import org.web3j.protocol.core.methods.request.Transaction
import org.web3j.protocol.http.HttpService
import org.web3j.utils.Convert
import org.web3j.utils.Numeric
import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode
import java.util.concurrent.TimeUnit

data class NetworkBalanceInfo(
    val network: EvmNetworkConfig,
    val balanceWei: BigInteger,
    val balanceFormatted: String,
    val nonce: BigInteger,
    val gasPriceGwei: String,
    val error: String? = null
)

data class RecipientInspection(
    val isContract: Boolean,
    val codeSizeBytes: Int,
    val explorerUrl: String
)

data class TransferResult(
    val txHash: String,
    val explorerUrl: String
)

data class AiDeploymentEstimate(
    val networkName: String,
    val estimatedDeployCost: String,
    val canDeployNow: Boolean,
    val note: String
)

data class AiWalletInspection(
    val summary: String,
    val readinessAssessment: String,
    val deploymentEstimates: List<AiDeploymentEstimate>,
    val recommendations: List<String>,
    val securityChecklist: List<String>
)

object EvmRpcClient {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private suspend fun <T> withFailoverWeb3j(
        network: EvmNetworkConfig,
        block: (Web3j) -> T
    ): T = withContext(Dispatchers.IO) {
        var lastErr: Throwable? = null
        for (url in network.rpcUrls) {
            try {
                val web3 = Web3j.build(HttpService(url, httpClient, false))
                return@withContext block(web3)
            } catch (t: Throwable) {
                lastErr = t
            }
        }
        throw lastErr ?: IllegalStateException("Unable to reach ${network.name} public RPC.")
    }

    suspend fun fetchAllBalances(address: String): List<NetworkBalanceInfo> = coroutineScope {
        EvmNetworks.all.map { net ->
            async { fetchNetworkBalance(net, address) }
        }.awaitAll()
    }

    suspend fun fetchNetworkBalance(
        network: EvmNetworkConfig,
        address: String
    ): NetworkBalanceInfo = try {
        withFailoverWeb3j(network) { web3 ->
            val bal = web3.ethGetBalance(address, DefaultBlockParameterName.LATEST).send().balance
            val nonce = web3.ethGetTransactionCount(address, DefaultBlockParameterName.LATEST).send().transactionCount
            val gasWei = web3.ethGasPrice().send().gasPrice
            val ethDecimal = Convert.fromWei(BigDecimal(bal), Convert.Unit.ETHER)
                .setScale(6, RoundingMode.DOWN)
                .toPlainString()
            val gweiStr = if (gasWei > BigInteger.ZERO) {
                Convert.fromWei(BigDecimal(gasWei), Convert.Unit.GWEI)
                    .setScale(2, RoundingMode.HALF_UP)
                    .toPlainString()
            } else {
                network.typicalGwei
            }
            NetworkBalanceInfo(
                network = network,
                balanceWei = bal,
                balanceFormatted = ethDecimal,
                nonce = nonce,
                gasPriceGwei = gweiStr
            )
        }
    } catch (t: Throwable) {
        NetworkBalanceInfo(
            network = network,
            balanceWei = BigInteger.ZERO,
            balanceFormatted = "0.000000",
            nonce = BigInteger.ZERO,
            gasPriceGwei = network.typicalGwei,
            error = t.message ?: "RPC unavailable"
        )
    }

    suspend fun inspectRecipientAddress(
        network: EvmNetworkConfig,
        address: String
    ): RecipientInspection? {
        val cleaned = address.trim()
        if (!WalletUtils.isValidAddress(cleaned)) return null
        return withFailoverWeb3j(network) { web3 ->
            val code = web3.ethGetCode(cleaned, DefaultBlockParameterName.LATEST).send().code ?: "0x"
            val normalized = code.trim().lowercase()
            val isContract = normalized.startsWith("0x") && normalized.length > 2 && !Regex("^0x0+$").matches(normalized)
            RecipientInspection(
                isContract = isContract,
                codeSizeBytes = if (isContract) (normalized.length - 2) / 2 else 0,
                explorerUrl = "${network.explorerBaseUrl}/address/$cleaned"
            )
        }
    }

    suspend fun sendNativeTransfer(
        network: EvmNetworkConfig,
        privateKey: String,
        toAddress: String,
        amountEth: String,
        calldataHex: String = "",
        gasLimitOverride: String = ""
    ): TransferResult {
        val to = toAddress.trim()
        require(WalletUtils.isValidAddress(to)) { "Enter a valid 0x recipient address." }

        val valueWei = runCatching {
            Convert.toWei(amountEth.trim(), Convert.Unit.ETHER).toBigIntegerExact()
        }.getOrElse {
            throw IllegalArgumentException("Enter a valid ${network.nativeSymbol} amount.")
        }
        require(valueWei > BigInteger.ZERO) {
            "Amount must be greater than 0 ${network.nativeSymbol}."
        }

        val cleanData = calldataHex.trim()
        if (cleanData.isNotEmpty()) {
            require(Regex("^0x([a-fA-F0-9]{2})*$").matches(cleanData)) {
                "Calldata must be an even-length hex string starting with 0x."
            }
        }

        val overrideGas: BigInteger? = gasLimitOverride.trim().takeIf { it.isNotEmpty() }?.let { str ->
            val parsed = str.toBigIntegerOrNull()
                ?: throw IllegalArgumentException("Gas limit override must be a whole number >= 21000.")
            require(parsed >= BigInteger.valueOf(21_000L)) {
                "Gas limit override must be at least 21000."
            }
            parsed
        }

        val credentials = Credentials.create(privateKey)

        return withFailoverWeb3j(network) { web3 ->
            val balanceWei = web3.ethGetBalance(credentials.address, DefaultBlockParameterName.LATEST)
                .send().balance
            val recipientCode = web3.ethGetCode(to, DefaultBlockParameterName.LATEST).send().code ?: "0x"
            val toIsContract = recipientCode.length > 2 && !Regex("^0x0+$").matches(recipientCode.lowercase())

            require(balanceWei >= valueWei) {
                val balFmt = Convert.fromWei(BigDecimal(balanceWei), Convert.Unit.ETHER)
                    .setScale(6, RoundingMode.DOWN)
                "Insufficient ${network.nativeSymbol} on ${network.name}: balance is $balFmt ${network.nativeSymbol}."
            }

            val nonce = web3.ethGetTransactionCount(credentials.address, DefaultBlockParameterName.PENDING)
                .send().transactionCount
            val gasPrice = web3.ethGasPrice().send().gasPrice

            val effectiveGasLimit = overrideGas ?: run {
                val txForEstimate = Transaction.createFunctionCallTransaction(
                    credentials.address,
                    nonce,
                    gasPrice,
                    null,
                    to,
                    valueWei,
                    if (cleanData.isNotEmpty()) cleanData else ""
                )
                val estResponse = web3.ethEstimateGas(txForEstimate).send()
                if (estResponse.hasError()) {
                    if (!toIsContract && cleanData.isEmpty()) {
                        BigInteger.valueOf(21_000L)
                    } else if (toIsContract) {
                        throw IllegalStateException(
                            "Recipient $to is a smart contract on ${network.name} and rejected plain ${network.nativeSymbol}. Attach payable calldata or send to an EOA."
                        )
                    } else {
                        throw IllegalStateException(estResponse.error.message)
                    }
                } else {
                    estResponse.amountUsed.multiply(BigInteger.valueOf(12)).divide(BigInteger.TEN)
                }
            }

            val rawTx = RawTransaction.createTransaction(
                nonce,
                gasPrice,
                effectiveGasLimit,
                to,
                valueWei,
                if (cleanData.isNotEmpty()) cleanData else ""
            )
            val signedBytes = TransactionEncoder.signMessage(rawTx, network.chainId, credentials)
            val hexValue = Numeric.toHexString(signedBytes)

            val sendResp = web3.ethSendRawTransaction(hexValue).send()
            if (sendResp.hasError()) {
                throw IllegalStateException(sendResp.error.message)
            }
            val txHash = sendResp.transactionHash
                ?: throw IllegalStateException("Broadcast returned empty transaction hash.")

            TransferResult(
                txHash = txHash,
                explorerUrl = "${network.explorerBaseUrl}/tx/$txHash"
            )
        }
    }

    /**
     * Public-only AI inspection: transmits ONLY public address, balances, nonces, and gas prices.
     * Private keys and mnemonics NEVER leave the Android device.
     */
    suspend fun inspectWalletWithAi(
        publicAddress: String,
        balances: List<NetworkBalanceInfo>,
        question: String?
    ): AiWalletInspection = withContext(Dispatchers.IO) {
        val baseUrl = BuildConfig.AI_INSPECTOR_BASE_URL.trimEnd('/')
        val bodyJson = JSONObject().apply {
            put("address", publicAddress)
            put("deployedCount", 0)
            if (!question.isNullOrBlank()) put("question", question)
            put("balances", JSONArray().apply {
                balances.forEach { b ->
                    put(JSONObject().apply {
                        put("networkName", b.network.name)
                        put("symbol", b.network.nativeSymbol)
                        put("balance", b.balanceFormatted)
                        put("nonce", b.nonce.toInt())
                        put("gasPriceGwei", b.gasPriceGwei)
                        put("isTestnet", b.network.isTestnet)
                    })
                }
            })
        }

        val req = Request.Builder()
            .url("$baseUrl/api/ai/wallet-inspect")
            .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
            .build()

        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val errMsg = runCatching { JSONObject(raw).optString("error") }.getOrNull()
                throw IllegalStateException(errMsg?.ifBlank { null } ?: "AI wallet inspection failed (HTTP ${resp.code}).")
            }
            val json = JSONObject(raw)
            val estList = mutableListOf<AiDeploymentEstimate>()
            val estArray = json.optJSONArray("deploymentEstimates") ?: JSONArray()
            for (i in 0 until estArray.length()) {
                val obj = estArray.getJSONObject(i)
                estList.add(
                    AiDeploymentEstimate(
                        networkName = obj.optString("networkName"),
                        estimatedDeployCost = obj.optString("estimatedDeployCost"),
                        canDeployNow = obj.optBoolean("canDeployNow", false),
                        note = obj.optString("note")
                    )
                )
            }
            val recs = mutableListOf<String>()
            val recsArray = json.optJSONArray("recommendations") ?: JSONArray()
            for (i in 0 until recsArray.length()) recs.add(recsArray.optString(i))

            val checklist = mutableListOf<String>()
            val secArray = json.optJSONArray("securityChecklist") ?: JSONArray()
            for (i in 0 until secArray.length()) checklist.add(secArray.optString(i))

            AiWalletInspection(
                summary = json.optString("summary"),
                readinessAssessment = json.optString("readinessAssessment"),
                deploymentEstimates = estList,
                recommendations = recs,
                securityChecklist = checklist
            )
        }
    }
}
