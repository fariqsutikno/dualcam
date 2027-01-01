package com.fariq.dualcam.camera

import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceReportTest {
    @Test fun `ukuran menampilkan megapiksel dan fps`() =
        assertEquals("3840x2160 (8.3 MP, 30 fps)", formatSize(SizeCapability(3840, 2160, 33_333_333)))

    @Test fun `durasi nol berarti fps tidak diketahui`() =
        assertEquals("8160x6120 (49.9 MP, fps ?)", formatSize(SizeCapability(8160, 6120, 0)))
}
