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
            "lunz-eyJleHBpcmVzIjowLCJpZCI6InRlc3QtcGVybWFuZW50LTAwMSIsInR5cGUiOiJQRVJNQU5FTlQiLCJ2ZXJzaW9uIjoxfQ.MEUCIFA8Vor_8I7nmgR2PcUL1xbbWgU093fzJDRjrDGzZ3MsAiEArvJqtdstbTdX_gk5DRAQ54PqfTb8zjSjNThfVSttCE8",
            testTime,
        )
        assertThat(license?.id).isEqualTo("test-permanent-001")
        assertThat(license?.type).isEqualTo("PERMANENT")
    }

    @Test
    fun `valid monthly token is accepted before expiry`() {
        val license = LicenseManager.verifyToken(
            "lunz-eyJleHBpcmVzIjoxNzk5NzEyMDAwMDAwLCJpZCI6InRlc3QtbW9udGhseS0wMDEiLCJ0eXBlIjoiTU9OVEhMWSIsInZlcnNpb24iOjF9.MEQCIDakC91rlb1jKj_sQmZaEtZXp6lTIY9zoWImghFJG0F7AiA62i_QWaEBBFO4I9Ou05LK5B-qCPIbVo6_1u5hmT_AJA",
            testTime,
        )
        assertThat(license?.type).isEqualTo("MONTHLY")
    }

    @Test
    fun `expired monthly token is rejected`() {
        val license = LicenseManager.verifyToken(
            "lunz-eyJleHBpcmVzIjoxNzk3MTE5OTk5MDAwLCJpZCI6InRlc3QtbW9udGhseS1leHBpcmVkIiwidHlwZSI6Ik1PTlRITFkiLCJ2ZXJzaW9uIjoxfQ.MEYCIQCPRtnJKjp5fHcHanrDDV9LgcvAEm1gfAIMbXvpMSI8OQIhAL4h4IVgEILET7YbMH60xJgwfepZU5Oq_PBL3x6k7d2o",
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
