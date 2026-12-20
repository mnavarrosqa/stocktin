package app.stocktin.update

import android.Manifest
import android.content.pm.PackageManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class QaVariantTest {
    @Test fun qaCannotAccessProductionUpdater() = runBlocking {
        val app = RuntimeEnvironment.getApplication()
        assertEquals("app.stocktin.qa", app.packageName)
        val updater = Updater(app)
        assertFalse(updater.supportsSelfUpdate)
        assertFalse(updater.canInstall())
        assertNull(updater.checkForUpdate())
        assertTrue(updater.releases().isEmpty())
        assertNull(updater.release(104))
        assertThrows(IllegalStateException::class.java) { updater.installPermissionIntent() }
        val permissions = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
            .requestedPermissions.orEmpty()
        assertFalse(permissions.contains(Manifest.permission.REQUEST_INSTALL_PACKAGES))
    }
}
