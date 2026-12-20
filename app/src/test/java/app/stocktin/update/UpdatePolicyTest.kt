package app.stocktin.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatePolicyTest {
    @Test fun officialPackageAllowsUpdates() {
        assertTrue(UpdatePolicy.allowsProductionUpdates("app.stocktin"))
    }

    @Test fun qaPackageAndUnknownPackagesCannotUseProductionUpdater() {
        assertFalse(UpdatePolicy.allowsProductionUpdates("app.stocktin.qa"))
        assertFalse(UpdatePolicy.allowsProductionUpdates("app.stocktin.debug"))
        assertFalse(UpdatePolicy.allowsProductionUpdates(""))
    }
}
