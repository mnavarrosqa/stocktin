package app.stocktin.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class AssetIdentityTest {
    @Test fun knownCedearAndAliases() {
        assertEquals("AAPL", assetIdentity("AAPL.BA"))
        assertEquals("NVDA", assetIdentity("nvda.ba"))
        assertEquals("YPF", assetIdentity("YPFD.BA"))
        assertEquals("BTC-USD", assetIdentity("BTC-ARS"))
        assertEquals("BRK", assetIdentity("BRKB.BA"))
    }

    @Test fun unrelatedMarketIsNotGuessed() {
        assertEquals("AAPL.L", assetIdentity("AAPL.L"))
        assertEquals("BTC-CHF", assetIdentity("BTC-CHF"))
        assertEquals("ABC", assetIdentity("ABC"))
    }
}
