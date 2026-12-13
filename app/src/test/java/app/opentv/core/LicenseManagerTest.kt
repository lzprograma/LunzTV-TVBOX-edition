package app.opentv.core

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [33])
class LicenseManagerTest {
    private val testTime = 1_797_120_000_000L

    @Test
    fun `valid permanent token is accepted`() {
        val license = LicenseManager.verifyToken(
            "lunz-eyJleHBpcmVzIjowLCJpZCI6InRlc3QtcGVybWFuZW50LTAwMSIsInR5cGUiOiJQRVJNQU5FTlQiLCJ2ZXJzaW9uIjoxfQ.MEQCIGBq9Ij4pT3I9FFfWPLg6nNLE2cjpSToRkoh5hBp1zL_AiAmAl9nxLD_R5asRKfNuX_vujuh_ajw6mzarx9911W-9g",
            testTime,
        )
        assertThat(license?.id).isEqualTo("test-permanent-001")
        assertThat(license?.type).isEqualTo("PERMANENT")
    }

    @Test
    fun `valid monthly token is accepted before expiry`() {
        val license = LicenseManager.verifyToken(
            "lunz-eyJleHBpcmVzIjoxNzk5NzEyMDAwMDAwLCJpZCI6InRlc3QtbW9udGhseS0wMDEiLCJ0eXBlIjoiTU9OVEhMWSIsInZlcnNpb24iOjF9.MEUCIQC-h6WBuN5EuJgpfov6hMlg627J2RRp0CsSJywnqNXwlAIgRDgnWCxMlmrV4KYJtmVnezDGod0eDRLLjXR3M_NXu3U",
            testTime,
        )
        assertThat(license?.type).isEqualTo("MONTHLY")
    }

    @Test
    fun `expired monthly token is rejected`() {
        val license = LicenseManager.verifyToken(
            "lunz-eyJleHBpcmVzIjoxNzk3MTE5OTk5MDAwLCJpZCI6InRlc3QtbW9udGhseS1leHBpcmVkIiwidHlwZSI6Ik1PTlRITFkiLCJ2ZXJzaW9uIjoxfQ.MEUCIQC4zzfC5j9NQN7muXh7s_D0k5TuxqY2APwm7n_Xv77xegIgc4wQY4fR4iICL0BGHmDfodcYPGvrUHdcaavTIEY2d58",
            testTime,
        )
        assertThat(license).isNull()
    }

    @Test
    fun `legacy four digit sample code is not a new signed license`() {
        assertThat(LicenseManager.verifyToken("6841", testTime)).isNull()
    }

    @Test
    fun `modified payload or signature is rejected`() {
        val valid = "lunz-eyJleHBpcmVzIjowLCJpZCI6InRlc3QtcGVybWFuZW50LTAwMSIsInR5cGUiOiJQRVJNQU5FTlQiLCJ2ZXJzaW9uIjoxfQ.MEQCIGBq9Ij4pT3I9FFfWPLg6nNLE2cjpSToRkoh5hBp1zL_AiAmAl9nxLD_R5asRKfNuX_vujuh_ajw6mzarx9911W-9g"
        assertThat(LicenseManager.verifyToken(valid.dropLast(1) + "A", testTime)).isNull()
    }
}
