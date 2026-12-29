package com.solforge.wallet.network

enum class NetworkId(val rawId: String) {
    ETHEREUM_SEPOLIA("ethereum-sepolia"),
    POLYGON_AMOY("polygon-amoy"),
    ETHEREUM_MAINNET("ethereum-mainnet"),
    POLYGON_MAINNET("polygon-mainnet")
}

data class FaucetLink(
    val name: String,
    val url: String,
    val note: String
)

data class EvmNetworkConfig(
    val id: NetworkId,
    val name: String,
    val shortName: String,
    val chainId: Long,
    val isTestnet: Boolean,
    val nativeSymbol: String,
    val typicalGwei: String,
    val rpcUrls: List<String>,
    val explorerBaseUrl: String,
    val faucets: List<FaucetLink>
)

object EvmNetworks {
    val all: List<EvmNetworkConfig> = listOf(
        EvmNetworkConfig(
            id = NetworkId.ETHEREUM_SEPOLIA,
            name = "Ethereum Sepolia",
            shortName = "Sepolia",
            chainId = 11155111L,
            isTestnet = true,
            nativeSymbol = "ETH",
            typicalGwei = "1.5",
            rpcUrls = listOf(
                "https://ethereum-sepolia-rpc.publicnode.com",
                "https://rpc.sepolia.org",
                "https://1rpc.io/sepolia"
            ),
            explorerBaseUrl = "https://sepolia.etherscan.io",
            faucets = listOf(
                FaucetLink(
                    name = "Google Cloud Web3 Faucet",
                    url = "https://cloud.google.com/application/web3/faucet/ethereum/sepolia",
                    note = "Free Sepolia ETH with Google login"
                ),
                FaucetLink(
                    name = "Chainlink Faucet",
                    url = "https://faucets.chain.link/sepolia",
                    note = "Reliable Sepolia ETH drip"
                ),
                FaucetLink(
                    name = "Sepolia PoW Faucet",
                    url = "https://sepolia-faucet.pk910.de/",
                    note = "No login required, browser mining"
                )
            )
        ),
        EvmNetworkConfig(
            id = NetworkId.POLYGON_AMOY,
            name = "Polygon Amoy",
            shortName = "Amoy",
            chainId = 80002L,
            isTestnet = true,
            nativeSymbol = "POL",
            typicalGwei = "30",
            rpcUrls = listOf(
                "https://polygon-amoy-bor-rpc.publicnode.com",
                "https://rpc-amoy.polygon.technology",
                "https://1rpc.io/polygon/amoy"
            ),
            explorerBaseUrl = "https://amoy.polygonscan.com",
            faucets = listOf(
                FaucetLink(
                    name = "Polygon Official Faucet",
                    url = "https://faucet.polygon.technology/",
                    note = "Free testnet POL for Amoy"
                ),
                FaucetLink(
                    name = "Chainlink Amoy Faucet",
                    url = "https://faucets.chain.link/polygon-amoy",
                    note = "Free POL drip without Alchemy key"
                ),
                FaucetLink(
                    name = "QuickNode Amoy Faucet",
                    url = "https://faucet.quicknode.com/polygon/amoy",
                    note = "Fast multi-chain testnet drip"
                )
            )
        ),
        EvmNetworkConfig(
            id = NetworkId.ETHEREUM_MAINNET,
            name = "Ethereum Mainnet",
            shortName = "Ethereum",
            chainId = 1L,
            isTestnet = false,
            nativeSymbol = "ETH",
            typicalGwei = "12",
            rpcUrls = listOf(
                "https://ethereum-rpc.publicnode.com",
                "https://1rpc.io/eth",
                "https://cloudflare-eth.com"
            ),
            explorerBaseUrl = "https://etherscan.io",
            faucets = emptyList()
        ),
        EvmNetworkConfig(
            id = NetworkId.POLYGON_MAINNET,
            name = "Polygon PoS",
            shortName = "Polygon",
            chainId = 137L,
            isTestnet = false,
            nativeSymbol = "POL",
            typicalGwei = "35",
            rpcUrls = listOf(
                "https://polygon-bor-rpc.publicnode.com",
                "https://polygon-rpc.com",
                "https://1rpc.io/matic"
            ),
            explorerBaseUrl = "https://polygonscan.com",
            faucets = emptyList()
        )
    )

    fun byId(id: NetworkId): EvmNetworkConfig = all.first { it.id == id }

    fun formatShortAddress(address: String, chars: Int = 4): String {
        if (address.length < 10) return address
        return "${address.take(chars + 2)}...${address.takeLast(chars)}"
    }
}
