package com.jarvisai.assistant

import com.jarvisai.assistant.domain.vision.CameraAccessPolicy
import com.jarvisai.assistant.domain.vision.CameraButtonAction
import org.junit.Assert.assertEquals
import org.junit.Test

class CameraAccessPolicyTest {

    @Test
    fun activeCameraAlwaysOffersStop() {
        assertEquals(CameraButtonAction.STOP, CameraAccessPolicy.nextAction(cameraActive = true, permissionGranted = true))
        assertEquals(CameraButtonAction.STOP, CameraAccessPolicy.nextAction(cameraActive = true, permissionGranted = false))
    }

    @Test
    fun grantedPermissionStartsCamera() {
        assertEquals(CameraButtonAction.START, CameraAccessPolicy.nextAction(cameraActive = false, permissionGranted = true))
    }

    @Test
    fun revokedPermissionRequestsPermissionAgain() {
        assertEquals(
            CameraButtonAction.REQUEST_PERMISSION,
            CameraAccessPolicy.nextAction(cameraActive = false, permissionGranted = false)
        )
    }
}
